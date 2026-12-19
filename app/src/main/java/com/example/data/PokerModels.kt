package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Player",
    val chipBalance: Long = 10_000L,
    val totalWon: Long = 0L,
    val handsPlayed: Long = 0L,
    val handsWon: Long = 0L,
    val tournamentsWon: Long = 0L,
    val lastBonusDay: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class HandRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val tableName: String = "",
    val stakeLabel: String = "",
    val holeCards: String = "",
    val communityCards: String = "",
    val winningHand: String = "",
    val netDelta: Long = 0L,
    val potSize: Long = 0L,
    val seedCommitment: String = "",
    val revealedSeed: String = "",
    val deckOrder: String = "",
    val outcome: String = "FOLD",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class TournamentResult(
    @DocumentId val id: String = "",
    val userId: String = "",
    val tableName: String = "",
    val buyIn: Long = 0L,
    val prizeWon: Long = 0L,
    val placement: Long = 4L,
    val playersCount: Long = 4L,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

enum class TableMode {
    CASH_RING,
    SIT_AND_GO,
}

data class PokerTableConfig(
    val id: String,
    val title: String,
    val subtitle: String,
    val mode: TableMode,
    val smallBlind: Long,
    val bigBlind: Long,
    val buyIn: Long,
    val startingStack: Long = buyIn,
    val firstPrize: Long,
    val secondPrize: Long,
    val seatCount: Int = 4,
) {
    val stakeLabel: String
        get() = "$smallBlind / $bigBlind"
}

object PokerTablesCatalog {
    val tables = listOf(
        PokerTableConfig(
            id = "daily_freeroll",
            title = "Daily Freeroll Cup",
            subtitle = "Zero Buy-In • Win 1,500 Chip Prize",
            mode = TableMode.SIT_AND_GO,
            smallBlind = 25L,
            bigBlind = 50L,
            buyIn = 0L,
            startingStack = 1_500L,
            firstPrize = 1_500L,
            secondPrize = 500L,
        ),
        PokerTableConfig(
            id = "emerald_lounge",
            title = "Emerald Lounge",
            subtitle = "4-Max Virtual Ring Table",
            mode = TableMode.CASH_RING,
            smallBlind = 25L,
            bigBlind = 50L,
            buyIn = 1_000L,
            startingStack = 1_000L,
            firstPrize = 0L,
            secondPrize = 0L,
        ),
        PokerTableConfig(
            id = "monte_carlo_high",
            title = "Monte Carlo High",
            subtitle = "High-Stakes Virtual Ring",
            mode = TableMode.CASH_RING,
            smallBlind = 100L,
            bigBlind = 200L,
            buyIn = 4_000L,
            startingStack = 4_000L,
            firstPrize = 0L,
            secondPrize = 0L,
        ),
        PokerTableConfig(
            id = "royal_sit_go",
            title = "Royal Sit & Go",
            subtitle = "4-Player Knockout Cup • 4,200 Prize",
            mode = TableMode.SIT_AND_GO,
            smallBlind = 50L,
            bigBlind = 100L,
            buyIn = 1_500L,
            startingStack = 1_500L,
            firstPrize = 4_200L,
            secondPrize = 1_500L,
        ),
        PokerTableConfig(
            id = "grand_prix_elite",
            title = "Grand Prix Elite",
            subtitle = "Championship Cup • 14,000 Top Prize",
            mode = TableMode.SIT_AND_GO,
            smallBlind = 150L,
            bigBlind = 300L,
            buyIn = 5_000L,
            startingStack = 5_000L,
            firstPrize = 14_000L,
            secondPrize = 5_000L,
        ),
    )
}
