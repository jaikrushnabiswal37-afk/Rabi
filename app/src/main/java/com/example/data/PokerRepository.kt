package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PokerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user access." }
        }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeHandRecords(userId: String): Flow<List<HandRecord>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/hand_records"
        emitAll(
            db.collection("users").document(uid).collection("hand_records")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        HandRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTournaments(userId: String): Flow<List<TournamentResult>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/tournaments"
        emitAll(
            db.collection("users").document(uid).collection("tournaments")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TournamentResult::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfileInitialized(userId: String, displayName: String): Result<Unit> {
        var docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val cleanName = displayName.trim().ifBlank { "Club Member" }.take(40)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "chipBalance" to 10_000L,
                    "totalWon" to 0L,
                    "handsPlayed" to 0L,
                    "handsWon" to 0L,
                    "tournamentsWon" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun claimDailyBonus(
        userId: String,
        todayStr: String,
        bonusAmount: Long = 2_500L,
    ): Result<Unit> {
        var docPath = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            require(todayStr.isNotBlank() && todayStr.length <= 20) { "Invalid date string" }
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "chipBalance" to FieldValue.increment(bonusAmount),
                    "lastBonusDay" to todayStr,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordCompletedHand(
        userId: String,
        newChipBalance: Long,
        netDelta: Long,
        wonHand: Boolean,
        record: HandRecord,
    ): Result<Unit> {
        var docPath = "users/$userId/hand_records"
        return try {
            val uid = requireUserId(userId)
            val userRef = db.collection("users").document(uid)
            val handRef = userRef.collection("hand_records").document()
            docPath = handRef.path

            val safeBalance = newChipBalance.coerceIn(0L, 100_000_000L)
            val safeNetDelta = netDelta.coerceIn(-10_000_000L, 10_000_000L)
            val safePot = record.potSize.coerceIn(0L, 50_000_000L)
            val safeOutcome = if (record.outcome in listOf("WIN", "LOSS", "SPLIT", "FOLD")) {
                record.outcome
            } else {
                "FOLD"
            }

            val handPayload = mapOf(
                "userId" to uid,
                "tableName" to record.tableName.trim().ifBlank { "Poker Table" }.take(60),
                "stakeLabel" to record.stakeLabel.trim().ifBlank { "25 / 50" }.take(30),
                "holeCards" to record.holeCards.trim().ifBlank { "--" }.take(20),
                "communityCards" to record.communityCards.trim().take(40),
                "winningHand" to record.winningHand.trim().ifBlank { "Showdown" }.take(40),
                "netDelta" to safeNetDelta,
                "potSize" to safePot,
                "seedCommitment" to record.seedCommitment.lowercase().take(64),
                "revealedSeed" to record.revealedSeed.take(128),
                "deckOrder" to record.deckOrder.take(256),
                "outcome" to safeOutcome,
                "createdAt" to FieldValue.serverTimestamp(),
            )

            val batch = db.batch()
            batch.update(
                userRef,
                mapOf(
                    "chipBalance" to safeBalance,
                    "totalWon" to FieldValue.increment(if (safeNetDelta > 0L) safeNetDelta else 0L),
                    "handsPlayed" to FieldValue.increment(1L),
                    "handsWon" to FieldValue.increment(if (wonHand) 1L else 0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(handRef, handPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordTournamentFinish(
        userId: String,
        newChipBalance: Long,
        result: TournamentResult,
    ): Result<Unit> {
        var docPath = "users/$userId/tournaments"
        return try {
            val uid = requireUserId(userId)
            val userRef = db.collection("users").document(uid)
            val tourneyRef = userRef.collection("tournaments").document()
            docPath = tourneyRef.path

            val safeBalance = newChipBalance.coerceIn(0L, 100_000_000L)
            val safePrize = result.prizeWon.coerceIn(0L, 50_000_000L)
            val safeBuyIn = result.buyIn.coerceIn(0L, 10_000_000L)
            val safePlacement = result.placement.coerceIn(1L, 10L)
            val safePlayers = result.playersCount.coerceIn(2L, 10L)

            val tourneyPayload = mapOf(
                "userId" to uid,
                "tableName" to result.tableName.trim().ifBlank { "Sit & Go" }.take(60),
                "buyIn" to safeBuyIn,
                "prizeWon" to safePrize,
                "placement" to safePlacement,
                "playersCount" to safePlayers,
                "createdAt" to FieldValue.serverTimestamp(),
            )

            val batch = db.batch()
            batch.update(
                userRef,
                mapOf(
                    "chipBalance" to safeBalance,
                    "totalWon" to FieldValue.increment(safePrize),
                    "tournamentsWon" to FieldValue.increment(if (safePlacement == 1L) 1L else 0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(tourneyRef, tourneyPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
