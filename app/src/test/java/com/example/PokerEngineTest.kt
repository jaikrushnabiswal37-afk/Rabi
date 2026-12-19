package com.example

import com.example.data.PokerTablesCatalog
import com.example.poker.Card
import com.example.poker.HandCategory
import com.example.poker.HandEvaluator
import com.example.poker.PlayerAction
import com.example.poker.PokerTableEngine
import com.example.poker.ProvablyFairDeck
import com.example.poker.Rank
import com.example.poker.Suit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PokerEngineTest {

    @Test
    fun provablyFairDeck_verifiesSeedCommitment() {
        val bundle = ProvablyFairDeck.dealShuffledDeck()
        assertEquals(52, bundle.cards.distinct().size)
        assertEquals(64, bundle.commitmentSha256.length)
        assertTrue(
            ProvablyFairDeck.verifyCommitment(
                seed = bundle.revealedSeed,
                deckOrder = bundle.deckOrder,
                commitment = bundle.commitmentSha256
            )
        )
        assertFalse(
            ProvablyFairDeck.verifyCommitment(
                seed = "tampered_seed",
                deckOrder = bundle.deckOrder,
                commitment = bundle.commitmentSha256
            )
        )
    }

    @Test
    fun handEvaluator_detectsRoyalFlushAndWheelStraight() {
        val royal = HandEvaluator.evaluateBestHand(
            listOf(
                Card(Rank.ACE, Suit.SPADES),
                Card(Rank.KING, Suit.SPADES),
                Card(Rank.QUEEN, Suit.SPADES),
                Card(Rank.JACK, Suit.SPADES),
                Card(Rank.TEN, Suit.SPADES),
                Card(Rank.TWO, Suit.CLUBS),
                Card(Rank.THREE, Suit.DIAMONDS),
            )
        )
        assertEquals(HandCategory.ROYAL_FLUSH, royal.category)

        val wheel = HandEvaluator.evaluateBestHand(
            listOf(
                Card(Rank.ACE, Suit.HEARTS),
                Card(Rank.TWO, Suit.SPADES),
                Card(Rank.THREE, Suit.CLUBS),
                Card(Rank.FOUR, Suit.DIAMONDS),
                Card(Rank.FIVE, Suit.SPADES),
                Card(Rank.KING, Suit.CLUBS),
                Card(Rank.NINE, Suit.DIAMONDS),
            )
        )
        assertEquals(HandCategory.STRAIGHT, wheel.category)
        assertEquals(5, wheel.tiebreakers.first())
    }

    @Test
    fun tableEngine_freerollFoldResolvesCleanly() {
        val freeroll = PokerTablesCatalog.tables.first { it.buyIn == 0L }
        var state = PokerTableEngine.createInitialTable(freeroll, "Tester", freeroll.startingStack)
        assertTrue(state.seedCommitment.length == 64)
        while (!state.handResolved && state.currentTurnIndex > 0) {
            val aiAction = PokerTableEngine.chooseAiAction(state, state.currentTurnIndex)
            state = PokerTableEngine.applyAction(state, state.currentTurnIndex, aiAction)
        }
        if (!state.handResolved && state.isHumanTurn) {
            state = PokerTableEngine.applyAction(state, 0, PlayerAction.Fold)
            while (!state.handResolved && state.currentTurnIndex > 0) {
                val aiAction = PokerTableEngine.chooseAiAction(state, state.currentTurnIndex)
                state = PokerTableEngine.applyAction(state, state.currentTurnIndex, aiAction)
            }
        }
        assertTrue(state.handResolved)
        assertTrue(state.lastResolution != null)
    }
}
