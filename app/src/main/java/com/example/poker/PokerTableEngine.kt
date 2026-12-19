package com.example.poker

import com.example.data.PokerTableConfig
import com.example.data.TableMode
import java.security.SecureRandom
import kotlin.math.max
import kotlin.math.min

enum class Street(val label: String) {
    PREFLOP("Pre-Flop"),
    FLOP("Flop"),
    TURN("Turn"),
    RIVER("River"),
    SHOWDOWN("Showdown"),
}

enum class AiPersona(val aggression: Double, val looseness: Double, val title: String) {
    HUMAN(0.0, 0.0, "You"),
    TIGHT_AGGRESSIVE(0.65, 0.35, "TAG Pro"),
    LOOSE_AGGRESSIVE(0.85, 0.65, "Shark"),
    BALANCED(0.55, 0.48, "Strategist"),
}

data class SeatState(
    val seatIndex: Int,
    val name: String,
    val isHuman: Boolean,
    val persona: AiPersona,
    val stack: Long,
    val holeCards: List<Card> = emptyList(),
    val roundBet: Long = 0L,
    val totalCommitted: Long = 0L,
    val hasFolded: Boolean = false,
    val isAllIn: Boolean = false,
    val hasActedThisStreet: Boolean = false,
    val lastActionLabel: String = "",
    val isEliminated: Boolean = false,
    val isWinner: Boolean = false,
    val wonAmount: Long = 0L,
)

sealed interface PlayerAction {
    data object Fold : PlayerAction
    data object Check : PlayerAction
    data object Call : PlayerAction
    data class BetOrRaise(val totalRoundBet: Long) : PlayerAction
}

data class HandResolutionSummary(
    val playerNetDelta: Long,
    val playerFinalStack: Long,
    val potSize: Long,
    val winningHandLabel: String,
    val outcome: String,
    val holeCardsText: String,
    val communityCardsText: String,
    val seedCommitment: String,
    val revealedSeed: String,
    val deckOrder: String,
    val tournamentFinished: Boolean = false,
    val tournamentPlacement: Long = 4L,
    val tournamentPrize: Long = 0L,
)

data class PokerTableState(
    val config: PokerTableConfig,
    val handNumber: Int = 0,
    val seats: List<SeatState>,
    val dealerSeatIndex: Int = 0,
    val currentTurnIndex: Int = -1,
    val street: Street = Street.PREFLOP,
    val communityCards: List<Card> = emptyList(),
    val plannedBoard: List<Card> = emptyList(),
    val pot: Long = 0L,
    val currentBet: Long = 0L,
    val minRaiseIncrement: Long = 0L,
    val seedCommitment: String = "",
    val revealedSeed: String = "",
    val deckOrder: String = "",
    val bannerMessage: String = "",
    val handResolved: Boolean = false,
    val humanStartStackForHand: Long = 0L,
    val lastResolution: HandResolutionSummary? = null,
    val tournamentCompleted: Boolean = false,
    val tournamentPlacement: Long = 4L,
    val tournamentPrizeWon: Long = 0L,
) {
    val humanSeat: SeatState get() = seats[0]
    val isHumanTurn: Boolean get() = !handResolved && currentTurnIndex == 0
    val callAmount: Long
        get() = max(0L, currentBet - humanSeat.roundBet).coerceAtMost(humanSeat.stack)
    val minRaiseTarget: Long
        get() = if (currentBet == 0L) config.bigBlind else currentBet + max(config.bigBlind, minRaiseIncrement)
    val maxRaiseTarget: Long
        get() = humanSeat.roundBet + humanSeat.stack
}

object PokerTableEngine {
    private val rng = SecureRandom()

    fun createInitialTable(
        config: PokerTableConfig,
        humanDisplayName: String,
        humanBuyInStack: Long,
    ): PokerTableState {
        val cleanHumanName = humanDisplayName.trim().ifBlank { "You" }.take(18)
        val initialSeats = listOf(
            SeatState(0, cleanHumanName, isHuman = true, AiPersona.HUMAN, stack = humanBuyInStack),
            SeatState(1, "Elena V.", isHuman = false, AiPersona.TIGHT_AGGRESSIVE, stack = config.startingStack),
            SeatState(2, "Marcus K.", isHuman = false, AiPersona.LOOSE_AGGRESSIVE, stack = config.startingStack),
            SeatState(3, "Sora T.", isHuman = false, AiPersona.BALANCED, stack = config.startingStack),
        )
        return startNextHand(
            PokerTableState(
                config = config,
                handNumber = 0,
                seats = initialSeats,
                dealerSeatIndex = 3,
                minRaiseIncrement = config.bigBlind,
            )
        )
    }

    fun startNextHand(prev: PokerTableState): PokerTableState {
        val cfg = prev.config
        val refreshedSeats = prev.seats.map { seat ->
            val restacked = if (!seat.isHuman && cfg.mode == TableMode.CASH_RING && seat.stack < cfg.bigBlind) {
                cfg.buyIn
            } else {
                seat.stack
            }
            val eliminated = if (cfg.mode == TableMode.SIT_AND_GO) restacked <= 0L else false
            seat.copy(
                stack = restacked,
                holeCards = emptyList(),
                roundBet = 0L,
                totalCommitted = 0L,
                hasFolded = eliminated,
                isAllIn = false,
                hasActedThisStreet = false,
                lastActionLabel = if (eliminated) "Out" else "",
                isEliminated = eliminated,
                isWinner = false,
                wonAmount = 0L,
            )
        }

        val activeIndices = refreshedSeats.filter { !it.isEliminated && it.stack > 0L }.map { it.seatIndex }
        if (activeIndices.size < 2 || refreshedSeats[0].isEliminated) {
            return prev.copy(seats = refreshedSeats, handResolved = true, currentTurnIndex = -1)
        }

        val nextDealer = nextActiveIndex(activeIndices, prev.dealerSeatIndex)
        val deckBundle = ProvablyFairDeck.dealShuffledDeck()
        var cursor = 0

        val mutableSeats = refreshedSeats.toMutableList()
        for (idx in activeIndices) {
            val cards = listOf(deckBundle.cards[cursor], deckBundle.cards[cursor + 1])
            cursor += 2
            mutableSeats[idx] = mutableSeats[idx].copy(holeCards = cards)
        }
        val board = deckBundle.cards.subList(cursor, cursor + 5)

        val sbSeatIdx = if (activeIndices.size == 2) nextDealer else nextActiveIndex(activeIndices, nextDealer)
        val bbSeatIdx = nextActiveIndex(activeIndices, sbSeatIdx)

        var pot = 0L
        fun postBlind(seatIdx: Int, blindAmount: Long, label: String): Long {
            val s = mutableSeats[seatIdx]
            val posted = min(s.stack, blindAmount)
            mutableSeats[seatIdx] = s.copy(
                stack = s.stack - posted,
                roundBet = posted,
                totalCommitted = posted,
                isAllIn = (s.stack - posted) == 0L,
                lastActionLabel = label
            )
            pot += posted
            return posted
        }

        val sbPosted = postBlind(sbSeatIdx, cfg.smallBlind, "SB ${cfg.smallBlind}")
        val bbPosted = postBlind(bbSeatIdx, cfg.bigBlind, "BB ${cfg.bigBlind}")
        val highestBet = max(sbPosted, bbPosted)

        val firstTurn = findNextActor(mutableSeats, bbSeatIdx)
        val state = PokerTableState(
            config = cfg,
            handNumber = prev.handNumber + 1,
            seats = mutableSeats,
            dealerSeatIndex = nextDealer,
            currentTurnIndex = firstTurn,
            street = Street.PREFLOP,
            communityCards = emptyList(),
            plannedBoard = board,
            pot = pot,
            currentBet = highestBet,
            minRaiseIncrement = cfg.bigBlind,
            seedCommitment = deckBundle.commitmentSha256,
            revealedSeed = deckBundle.revealedSeed,
            deckOrder = deckBundle.deckOrder,
            bannerMessage = "Hand #${prev.handNumber + 1} • SHA-256 Committed",
            handResolved = false,
            humanStartStackForHand = refreshedSeats[0].stack,
        )

        return if (firstTurn == -1) runOutAndResolve(state) else state
    }

    fun applyAction(state: PokerTableState, seatIndex: Int, action: PlayerAction): PokerTableState {
        if (state.handResolved || state.currentTurnIndex != seatIndex) return state
        val mutableSeats = state.seats.toMutableList()
        val actor = mutableSeats[seatIndex]
        if (actor.hasFolded || actor.isAllIn || actor.isEliminated) return state

        var newPot = state.pot
        var newCurrentBet = state.currentBet
        var newMinRaise = state.minRaiseIncrement
        var resetOthersActed = false

        val updatedActor = when (action) {
            is PlayerAction.Fold -> {
                actor.copy(
                    hasFolded = true,
                    hasActedThisStreet = true,
                    lastActionLabel = "Fold"
                )
            }
            is PlayerAction.Check -> {
                val needed = max(0L, state.currentBet - actor.roundBet)
                if (needed > 0L) {
                    val paid = min(needed, actor.stack)
                    newPot += paid
                    actor.copy(
                        stack = actor.stack - paid,
                        roundBet = actor.roundBet + paid,
                        totalCommitted = actor.totalCommitted + paid,
                        isAllIn = (actor.stack - paid) == 0L,
                        hasActedThisStreet = true,
                        lastActionLabel = if (actor.stack - paid == 0L) "All-In" else "Call $paid"
                    )
                } else {
                    actor.copy(
                        hasActedThisStreet = true,
                        lastActionLabel = "Check"
                    )
                }
            }
            is PlayerAction.Call -> {
                val needed = max(0L, state.currentBet - actor.roundBet)
                val paid = min(needed, actor.stack)
                newPot += paid
                val allIn = (actor.stack - paid) == 0L
                actor.copy(
                    stack = actor.stack - paid,
                    roundBet = actor.roundBet + paid,
                    totalCommitted = actor.totalCommitted + paid,
                    isAllIn = allIn,
                    hasActedThisStreet = true,
                    lastActionLabel = when {
                        needed == 0L -> "Check"
                        allIn -> "All-In ${actor.roundBet + paid}"
                        else -> "Call $paid"
                    }
                )
            }
            is PlayerAction.BetOrRaise -> {
                val maxTotal = actor.roundBet + actor.stack
                val clampedTarget = action.totalRoundBet.coerceIn(actor.roundBet, maxTotal)
                val added = clampedTarget - actor.roundBet
                newPot += added
                val allIn = (actor.stack - added) == 0L
                if (clampedTarget > newCurrentBet) {
                    val raiseDelta = clampedTarget - newCurrentBet
                    if (raiseDelta >= newMinRaise) {
                        newMinRaise = raiseDelta
                    }
                    newCurrentBet = clampedTarget
                    resetOthersActed = true
                }
                val verb = if (state.currentBet == 0L) "Bet" else "Raise"
                actor.copy(
                    stack = actor.stack - added,
                    roundBet = clampedTarget,
                    totalCommitted = actor.totalCommitted + added,
                    isAllIn = allIn,
                    hasActedThisStreet = true,
                    lastActionLabel = if (allIn) "All-In $clampedTarget" else "$verb $clampedTarget"
                )
            }
        }

        mutableSeats[seatIndex] = updatedActor
        if (resetOthersActed) {
            for (i in mutableSeats.indices) {
                if (i != seatIndex && !mutableSeats[i].hasFolded && !mutableSeats[i].isAllIn && !mutableSeats[i].isEliminated) {
                    mutableSeats[i] = mutableSeats[i].copy(hasActedThisStreet = false)
                }
            }
        }

        val activeContenders = mutableSeats.filter { !it.hasFolded && !it.isEliminated }
        if (activeContenders.size == 1) {
            return resolveSingleWinner(
                state.copy(
                    seats = mutableSeats,
                    pot = newPot,
                    currentBet = newCurrentBet,
                    minRaiseIncrement = newMinRaise,
                ),
                winner = activeContenders.first()
            )
        }

        val nextState = state.copy(
            seats = mutableSeats,
            pot = newPot,
            currentBet = newCurrentBet,
            minRaiseIncrement = newMinRaise,
        )

        val bettingOpenActors = mutableSeats.filter { !it.hasFolded && !it.isAllIn && !it.isEliminated }
        val streetComplete = bettingOpenActors.all { it.hasActedThisStreet && it.roundBet == newCurrentBet }

        if (streetComplete) {
            return advanceStreet(nextState)
        }

        val nextTurn = findNextActor(mutableSeats, seatIndex)
        return if (nextTurn == -1) {
            advanceStreet(nextState)
        } else {
            nextState.copy(currentTurnIndex = nextTurn)
        }
    }

    fun chooseAiAction(state: PokerTableState, seatIndex: Int): PlayerAction {
        val seat = state.seats[seatIndex]
        val toCall = max(0L, state.currentBet - seat.roundBet)
        val bb = state.config.bigBlind.coerceAtLeast(1L)

        val strength = estimateHandStrength(seat.holeCards, state.communityCards)
        val noise = (rng.nextDouble() - 0.5) * 0.14
        val effectiveStrength = (strength + noise + (seat.persona.aggression - 0.5) * 0.08).coerceIn(0.0, 1.0)
        val potOdds = if (toCall == 0L) 0.0 else toCall.toDouble() / (state.pot + toCall).coerceAtLeast(1L)

        if (toCall == 0L) {
            return if (effectiveStrength > 0.62 && seat.stack > bb) {
                val betSize = ((state.pot * (0.45 + seat.persona.aggression * 0.35)).toLong() / bb).coerceAtLeast(1L) * bb
                val target = (seat.roundBet + min(seat.stack, betSize))
                PlayerAction.BetOrRaise(target)
            } else {
                PlayerAction.Check
            }
        }

        if (effectiveStrength < potOdds - seat.persona.looseness * 0.15 && toCall > bb) {
            return PlayerAction.Fold
        }

        val shouldRaise = effectiveStrength > 0.78 && seat.stack > toCall + bb && rng.nextDouble() < seat.persona.aggression
        return if (shouldRaise) {
            val raiseTarget = (state.minRaiseTarget + bb).coerceAtMost(seat.roundBet + seat.stack)
            PlayerAction.BetOrRaise(raiseTarget)
        } else if (effectiveStrength >= potOdds - 0.12 || toCall <= bb) {
            PlayerAction.Call
        } else {
            PlayerAction.Fold
        }
    }

    private fun estimateHandStrength(hole: List<Card>, community: List<Card>): Double {
        if (hole.size < 2) return 0.3
        if (community.size >= 3) {
            val evaluated = HandEvaluator.evaluateBestHand(hole + community)
            return when (evaluated.category) {
                HandCategory.ROYAL_FLUSH, HandCategory.STRAIGHT_FLUSH -> 0.99
                HandCategory.FOUR_OF_A_KIND -> 0.96
                HandCategory.FULL_HOUSE -> 0.90
                HandCategory.FLUSH -> 0.82
                HandCategory.STRAIGHT -> 0.76
                HandCategory.THREE_OF_A_KIND -> 0.68
                HandCategory.TWO_PAIR -> 0.58
                HandCategory.ONE_PAIR -> 0.42 + (evaluated.tiebreakers.firstOrNull() ?: 7) / 100.0
                HandCategory.HIGH_CARD -> 0.22 + (evaluated.tiebreakers.firstOrNull() ?: 7) / 100.0
            }
        }
        val r1 = hole[0].rank.value
        val r2 = hole[1].rank.value
        val high = max(r1, r2)
        val low = min(r1, r2)
        val paired = r1 == r2
        val suited = hole[0].suit == hole[1].suit
        val gap = high - low
        var score = (high + low) / 34.0
        if (paired) score += 0.30 + (high / 50.0)
        if (suited) score += 0.08
        if (gap in 1..2) score += 0.06
        return score.coerceIn(0.15, 0.95)
    }

    private fun advanceStreet(state: PokerTableState): PokerTableState {
        val resetSeats = state.seats.map {
            it.copy(
                roundBet = 0L,
                hasActedThisStreet = false,
                lastActionLabel = if (it.hasFolded || it.isEliminated || it.isAllIn) it.lastActionLabel else ""
            )
        }
        val nextStreet = when (state.street) {
            Street.PREFLOP -> Street.FLOP
            Street.FLOP -> Street.TURN
            Street.TURN -> Street.RIVER
            Street.RIVER, Street.SHOWDOWN -> Street.SHOWDOWN
        }

        if (nextStreet == Street.SHOWDOWN) {
            return resolveShowdown(state.copy(seats = resetSeats, street = Street.SHOWDOWN, currentBet = 0L))
        }

        val visibleCount = when (nextStreet) {
            Street.FLOP -> 3
            Street.TURN -> 4
            Street.RIVER -> 5
            else -> 0
        }
        val updatedBoard = state.plannedBoard.take(visibleCount)
        val activeCanBet = resetSeats.count { !it.hasFolded && !it.isAllIn && !it.isEliminated }

        val stepped = state.copy(
            seats = resetSeats,
            street = nextStreet,
            communityCards = updatedBoard,
            currentBet = 0L,
            minRaiseIncrement = state.config.bigBlind,
            bannerMessage = "${nextStreet.label} dealt • Pot ${state.pot}"
        )

        if (activeCanBet < 2) {
            return runOutAndResolve(stepped)
        }

        val firstActor = findNextActor(resetSeats, state.dealerSeatIndex)
        return if (firstActor == -1) {
            runOutAndResolve(stepped)
        } else {
            stepped.copy(currentTurnIndex = firstActor)
        }
    }

    private fun runOutAndResolve(state: PokerTableState): PokerTableState {
        val fullBoard = state.plannedBoard
        return resolveShowdown(
            state.copy(
                street = Street.SHOWDOWN,
                communityCards = fullBoard,
                currentBet = 0L,
                currentTurnIndex = -1,
            )
        )
    }

    private fun resolveSingleWinner(state: PokerTableState, winner: SeatState): PokerTableState {
        val mutableSeats = state.seats.toMutableList()
        mutableSeats[winner.seatIndex] = winner.copy(
            stack = winner.stack + state.pot,
            isWinner = true,
            wonAmount = state.pot,
            lastActionLabel = "Won ${state.pot}"
        )
        return finalizeHandSummary(
            state = state.copy(
                seats = mutableSeats,
                street = Street.SHOWDOWN,
                currentTurnIndex = -1,
                handResolved = true,
                bannerMessage = "${winner.name} takes pot (${state.pot} chips)"
            ),
            winningHandLabel = "Opponents Folded",
            splitWin = false
        )
    }

    private fun resolveShowdown(state: PokerTableState): PokerTableState {
        val fullBoard = state.plannedBoard
        val mutableSeats = state.seats.toMutableList()
        val contenders = mutableSeats.filter { !it.hasFolded && !it.isEliminated }
        val evaluations = contenders.associate { seat ->
            seat.seatIndex to HandEvaluator.evaluateBestHand(seat.holeCards + fullBoard)
        }

        // Side-pot aware distribution
        val remainingCommitted = mutableSeats.associate { it.seatIndex to it.totalCommitted }.toMutableMap()
        val winnings = mutableMapOf<Int, Long>().withDefault { 0L }

        while (true) {
            val activeLevels = remainingCommitted.filter { it.value > 0L }
            if (activeLevels.isEmpty()) break
            val minLevel = activeLevels.values.minOrNull() ?: break
            var slicePot = 0L
            for ((idx, amt) in activeLevels) {
                slicePot += minLevel
                remainingCommitted[idx] = amt - minLevel
            }
            val eligible = contenders.filter { (activeLevels[it.seatIndex] ?: 0L) > 0L }
            if (eligible.isEmpty()) continue
            val bestEval = eligible.maxOf { evaluations.getValue(it.seatIndex) }
            val sliceWinners = eligible.filter { evaluations.getValue(it.seatIndex).compareTo(bestEval) == 0 }
            val share = slicePot / sliceWinners.size
            var remainder = slicePot % sliceWinners.size
            for (w in sliceWinners) {
                val extra = if (remainder > 0L) { remainder--; 1L } else 0L
                winnings[w.seatIndex] = winnings.getValue(w.seatIndex) + share + extra
            }
        }

        val topWinningSeat = winnings.maxByOrNull { it.value }?.key ?: contenders.first().seatIndex
        val winningLabel = evaluations[topWinningSeat]?.displayName ?: "Showdown"
        val splitWin = winnings.count { it.value > 0L } > 1

        for (i in mutableSeats.indices) {
            val won = winnings.getValue(i)
            if (won > 0L) {
                mutableSeats[i] = mutableSeats[i].copy(
                    stack = mutableSeats[i].stack + won,
                    isWinner = true,
                    wonAmount = won,
                    lastActionLabel = "Won $won"
                )
            }
        }

        val winnerNames = mutableSeats.filter { it.isWinner }.joinToString(" & ") { it.name }
        return finalizeHandSummary(
            state = state.copy(
                seats = mutableSeats,
                communityCards = fullBoard,
                street = Street.SHOWDOWN,
                currentTurnIndex = -1,
                handResolved = true,
                bannerMessage = "$winnerNames won ${state.pot} • $winningLabel"
            ),
            winningHandLabel = winningLabel,
            splitWin = splitWin
        )
    }

    private fun finalizeHandSummary(
        state: PokerTableState,
        winningHandLabel: String,
        splitWin: Boolean,
    ): PokerTableState {
        val human = state.seats[0]
        val netDelta = human.stack - state.humanStartStackForHand
        val outcome = when {
            human.hasFolded -> "FOLD"
            human.isWinner && splitWin -> "SPLIT"
            human.isWinner -> "WIN"
            else -> "LOSS"
        }

        var tourneyDone = false
        var placement = 4L
        var prizeWon = 0L

        if (state.config.mode == TableMode.SIT_AND_GO) {
            val aliveCount = state.seats.count { it.stack > 0L }
            if (human.stack <= 0L) {
                tourneyDone = true
                placement = (aliveCount + 1).toLong().coerceIn(2L, 4L)
                prizeWon = if (placement == 2L) state.config.secondPrize else 0L
            } else if (aliveCount == 1) {
                tourneyDone = true
                placement = 1L
                prizeWon = state.config.firstPrize
            }
        }

        val summary = HandResolutionSummary(
            playerNetDelta = netDelta,
            playerFinalStack = human.stack,
            potSize = state.pot,
            winningHandLabel = winningHandLabel,
            outcome = outcome,
            holeCardsText = human.holeCards.joinToString(" ") { it.display }.ifBlank { "--" },
            communityCardsText = state.communityCards.joinToString(" ") { it.display },
            seedCommitment = state.seedCommitment,
            revealedSeed = state.revealedSeed,
            deckOrder = state.deckOrder,
            tournamentFinished = tourneyDone,
            tournamentPlacement = placement,
            tournamentPrize = prizeWon,
        )

        return state.copy(
            lastResolution = summary,
            tournamentCompleted = tourneyDone,
            tournamentPlacement = placement,
            tournamentPrizeWon = prizeWon,
        )
    }

    private fun nextActiveIndex(activeIndices: List<Int>, fromIndex: Int): Int {
        val sorted = activeIndices.sorted()
        return sorted.firstOrNull { it > fromIndex } ?: sorted.first()
    }

    private fun findNextActor(seats: List<SeatState>, fromIndex: Int): Int {
        val n = seats.size
        for (offset in 1..n) {
            val idx = (fromIndex + offset) % n
            val s = seats[idx]
            if (!s.hasFolded && !s.isAllIn && !s.isEliminated) {
                return idx
            }
        }
        return -1
    }
}
