package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.HandRecord
import com.example.data.PokerRepository
import com.example.data.PokerTableConfig
import com.example.data.TableMode
import com.example.data.TournamentResult
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.poker.PlayerAction
import com.example.poker.PokerTableEngine
import com.example.poker.PokerTableState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ClubTab {
    LOBBY,
    AUDIT,
    PROFILE,
}

class PokerViewModel(
    private val repository: PokerRepository,
    private val currentUserId: String,
    private val currentDisplayName: String,
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing profile", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load club profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val handRecordsState: StateFlow<UiState<List<HandRecord>>> = repository.observeHandRecords(currentUserId)
        .map<List<HandRecord>, UiState<List<HandRecord>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing hand records", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load audit ledger"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val tournamentsState: StateFlow<UiState<List<TournamentResult>>> = repository.observeTournaments(currentUserId)
        .map<List<TournamentResult>, UiState<List<TournamentResult>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing tournaments", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load tournaments"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _selectedTab = MutableStateFlow(ClubTab.LOBBY)
    val selectedTab: StateFlow<ClubTab> = _selectedTab.asStateFlow()

    private val _activeTable = MutableStateFlow<PokerTableState?>(null)
    val activeTable: StateFlow<PokerTableState?> = _activeTable.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var walletReserveDuringSession: Long = 0L
    private var lastPersistedHandNumber: Int = 0
    private var aiTurnJob: Job? = null

    init {
        viewModelScope.launch {
            val res = repository.ensureProfileInitialized(currentUserId, currentDisplayName)
            res.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to initialize profile"
            }
        }
    }

    fun selectTab(tab: ClubTab) {
        _selectedTab.value = tab
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun todayDateKey(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date())
    }

    fun claimDailyBonus() {
        val profile = (profileState.value as? UiState.Success)?.data ?: return
        val today = todayDateKey()
        if (profile.lastBonusDay == today) {
            _snackbarMessage.value = "Daily chip reload already claimed today."
            return
        }
        viewModelScope.launch {
            val result = repository.claimDailyBonus(currentUserId, today, 2_500L)
            result.onSuccess {
                _snackbarMessage.value = "+2,500 virtual chips added to your bankroll!"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Could not claim daily reload."
            }
        }
    }

    fun joinTable(config: PokerTableConfig) {
        val profile = (profileState.value as? UiState.Success)?.data
        if (profile == null) {
            _snackbarMessage.value = "Still syncing your club bankroll..."
            return
        }
        if (profile.chipBalance < config.buyIn) {
            _snackbarMessage.value = "Need ${config.buyIn} chips to enter ${config.title}. Claim a daily reload!"
            return
        }

        walletReserveDuringSession = profile.chipBalance - config.buyIn
        lastPersistedHandNumber = 0
        val table = PokerTableEngine.createInitialTable(
            config = config,
            humanDisplayName = profile.displayName,
            humanBuyInStack = config.startingStack
        )
        _activeTable.value = table

        if (config.mode == TableMode.SIT_AND_GO) {
            // Deduct entry fee immediately on cloud balance so Sit & Go buy-in is committed
            viewModelScope.launch {
                val initRecord = HandRecord(
                    userId = currentUserId,
                    tableName = config.title,
                    stakeLabel = "Entry ${config.buyIn}",
                    holeCards = "--",
                    communityCards = "",
                    winningHand = "Sit & Go Buy-In",
                    netDelta = -config.buyIn,
                    potSize = config.buyIn,
                    seedCommitment = table.seedCommitment,
                    revealedSeed = "pending_entry_commit",
                    deckOrder = "SitAndGoEntry",
                    outcome = "FOLD"
                )
                // We only adjust chipBalance directly after first hand resolves, or leave reserve tracked
                // Keeping walletReserveDuringSession avoids premature hand_record pollution!
                Log.d(TAG, "Joined Sit & Go ${config.title}, reserve=$walletReserveDuringSession")
            }
        }

        scheduleAiIfNeeded(table)
    }

    fun onHumanAction(action: PlayerAction) {
        val current = _activeTable.value ?: return
        if (!current.isHumanTurn) return
        val next = PokerTableEngine.applyAction(current, 0, action)
        _activeTable.value = next
        handlePostActionState(next)
    }

    fun dealNextHand() {
        val current = _activeTable.value ?: return
        if (!current.handResolved || current.tournamentCompleted) return
        if (current.config.mode == TableMode.CASH_RING && current.humanSeat.stack < current.config.bigBlind) {
            if (walletReserveDuringSession >= current.config.buyIn) {
                walletReserveDuringSession -= current.config.buyIn
                val reloaded = current.copy(
                    seats = current.seats.map {
                        if (it.isHuman) it.copy(stack = it.stack + current.config.buyIn) else it
                    }
                )
                val next = PokerTableEngine.startNextHand(reloaded)
                _activeTable.value = next
                scheduleAiIfNeeded(next)
                _snackbarMessage.value = "Auto-rebought ${current.config.buyIn} chips from bankroll."
            } else {
                _snackbarMessage.value = "Insufficient chips to continue at this table."
                leaveTable()
            }
            return
        }
        val next = PokerTableEngine.startNextHand(current)
        _activeTable.value = next
        scheduleAiIfNeeded(next)
    }

    fun leaveTable() {
        aiTurnJob?.cancel()
        aiTurnJob = null
        val current = _activeTable.value
        if (current != null && !current.handResolved) {
            // Forfeit current hand cleanly if leaving mid-hand
            val folded = PokerTableEngine.applyAction(current, 0, PlayerAction.Fold)
            persistHandIfNeeded(folded)
        }
        _activeTable.value = null
    }

    private fun scheduleAiIfNeeded(state: PokerTableState) {
        aiTurnJob?.cancel()
        if (state.handResolved) {
            persistHandIfNeeded(state)
            return
        }
        if (state.currentTurnIndex > 0) {
            aiTurnJob = viewModelScope.launch {
                delay(520L)
                val latest = _activeTable.value ?: return@launch
                if (!latest.handResolved && latest.currentTurnIndex > 0) {
                    val aiAction = PokerTableEngine.chooseAiAction(latest, latest.currentTurnIndex)
                    val updated = PokerTableEngine.applyAction(latest, latest.currentTurnIndex, aiAction)
                    _activeTable.value = updated
                    handlePostActionState(updated)
                }
            }
        }
    }

    private fun handlePostActionState(state: PokerTableState) {
        if (state.handResolved) {
            persistHandIfNeeded(state)
        } else {
            scheduleAiIfNeeded(state)
        }
    }

    private fun persistHandIfNeeded(state: PokerTableState) {
        val summary = state.lastResolution ?: return
        if (state.handNumber <= lastPersistedHandNumber) return
        lastPersistedHandNumber = state.handNumber

        val newWalletBalance = when (state.config.mode) {
            TableMode.CASH_RING -> walletReserveDuringSession + summary.playerFinalStack
            TableMode.SIT_AND_GO -> {
                if (summary.tournamentFinished) {
                    walletReserveDuringSession + summary.tournamentPrize
                } else {
                    walletReserveDuringSession
                }
            }
        }

        val handRecord = HandRecord(
            userId = currentUserId,
            tableName = state.config.title,
            stakeLabel = state.config.stakeLabel,
            holeCards = summary.holeCardsText,
            communityCards = summary.communityCardsText,
            winningHand = summary.winningHandLabel,
            netDelta = summary.playerNetDelta,
            potSize = summary.potSize,
            seedCommitment = summary.seedCommitment,
            revealedSeed = summary.revealedSeed,
            deckOrder = summary.deckOrder,
            outcome = summary.outcome,
        )

        viewModelScope.launch {
            val handRes = repository.recordCompletedHand(
                userId = currentUserId,
                newChipBalance = newWalletBalance,
                netDelta = summary.playerNetDelta,
                wonHand = summary.outcome == "WIN" || summary.outcome == "SPLIT",
                record = handRecord,
            )
            handRes.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Failed to sync hand record"
            }

            if (summary.tournamentFinished) {
                val tourneyResult = TournamentResult(
                    userId = currentUserId,
                    tableName = state.config.title,
                    buyIn = state.config.buyIn,
                    prizeWon = summary.tournamentPrize,
                    placement = summary.tournamentPlacement,
                    playersCount = state.config.seatCount.toLong(),
                )
                val tourneyRes = repository.recordTournamentFinish(
                    userId = currentUserId,
                    newChipBalance = newWalletBalance,
                    result = tourneyResult,
                )
                tourneyRes.onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to sync tournament result"
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        aiTurnJob?.cancel()
    }

    private companion object {
        const val TAG = "PokerVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
