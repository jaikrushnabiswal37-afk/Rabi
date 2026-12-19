package com.example.poker

import java.security.MessageDigest
import java.security.SecureRandom

enum class Suit(val symbol: String, val code: String, val isRed: Boolean) {
    SPADES("♠", "s", false),
    HEARTS("♥", "h", true),
    DIAMONDS("♦", "d", true),
    CLUBS("♣", "c", false),
}

enum class Rank(val value: Int, val label: String) {
    TWO(2, "2"),
    THREE(3, "3"),
    FOUR(4, "4"),
    FIVE(5, "5"),
    SIX(6, "6"),
    SEVEN(7, "7"),
    EIGHT(8, "8"),
    NINE(9, "9"),
    TEN(10, "10"),
    JACK(11, "J"),
    QUEEN(12, "Q"),
    KING(13, "K"),
    ACE(14, "A"),
}

data class Card(val rank: Rank, val suit: Suit) {
    val shortCode: String get() = "${rank.label}${suit.code}"
    val display: String get() = "${rank.label}${suit.symbol}"
}

data class FairDeckBundle(
    val cards: List<Card>,
    val revealedSeed: String,
    val deckOrder: String,
    val commitmentSha256: String,
)

object ProvablyFairDeck {
    private val secureRandom = SecureRandom()

    fun dealShuffledDeck(): FairDeckBundle {
        val deck = mutableListOf<Card>()
        for (suit in Suit.entries) {
            for (rank in Rank.entries) {
                deck.add(Card(rank, suit))
            }
        }
        // Cryptographic Fisher-Yates shuffle
        for (i in deck.lastIndex downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = deck[i]
            deck[i] = deck[j]
            deck[j] = tmp
        }

        val seedBytes = ByteArray(16)
        secureRandom.nextBytes(seedBytes)
        val revealedSeed = seedBytes.joinToString("") { "%02x".format(it) }
        val deckOrder = deck.joinToString(",") { it.shortCode }
        val commitment = sha256Hex("$revealedSeed|$deckOrder")

        return FairDeckBundle(
            cards = deck,
            revealedSeed = revealedSeed,
            deckOrder = deckOrder,
            commitmentSha256 = commitment
        )
    }

    fun verifyCommitment(seed: String, deckOrder: String, commitment: String): Boolean {
        if (seed.isBlank() || deckOrder.isBlank() || commitment.length != 64) return false
        return sha256Hex("$seed|$deckOrder").equals(commitment, ignoreCase = true)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

enum class HandCategory(val rankStrength: Int, val label: String) {
    HIGH_CARD(1, "High Card"),
    ONE_PAIR(2, "One Pair"),
    TWO_PAIR(3, "Two Pair"),
    THREE_OF_A_KIND(4, "Three of a Kind"),
    STRAIGHT(5, "Straight"),
    FLUSH(6, "Flush"),
    FULL_HOUSE(7, "Full House"),
    FOUR_OF_A_KIND(8, "Four of a Kind"),
    STRAIGHT_FLUSH(9, "Straight Flush"),
    ROYAL_FLUSH(10, "Royal Flush"),
}

data class EvaluatedHand(
    val category: HandCategory,
    val tiebreakers: List<Int>,
    val bestFive: List<Card>,
    val displayName: String,
) : Comparable<EvaluatedHand> {
    override fun compareTo(other: EvaluatedHand): Int {
        if (category.rankStrength != other.category.rankStrength) {
            return category.rankStrength.compareTo(other.category.rankStrength)
        }
        val maxLen = maxOf(tiebreakers.size, other.tiebreakers.size)
        for (i in 0 until maxLen) {
            val a = tiebreakers.getOrElse(i) { 0 }
            val b = other.tiebreakers.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }
}

object HandEvaluator {
    fun evaluateBestHand(cards: List<Card>): EvaluatedHand {
        require(cards.size >= 5) { "Need at least 5 cards to evaluate a poker hand" }
        if (cards.size == 5) return evaluateFive(cards)

        var best: EvaluatedHand? = null
        val n = cards.size
        for (a in 0 until n - 4) {
            for (b in a + 1 until n - 3) {
                for (c in b + 1 until n - 2) {
                    for (d in c + 1 until n - 1) {
                        for (e in d + 1 until n) {
                            val candidate = evaluateFive(
                                listOf(cards[a], cards[b], cards[c], cards[d], cards[e])
                            )
                            if (best == null || candidate > best) {
                                best = candidate
                            }
                        }
                    }
                }
            }
        }
        return best!!
    }

    fun describePartialHand(hole: List<Card>, community: List<Card>): String {
        val all = hole + community
        if (all.size >= 5) return evaluateBestHand(all).displayName
        if (hole.size < 2) return ""
        return if (hole[0].rank == hole[1].rank) {
            "Pocket ${hole[0].rank.label}s"
        } else if (hole[0].suit == hole[1].suit) {
            val high = maxOf(hole[0].rank, hole[1].rank)
            "Suited ${high.label}-High"
        } else {
            val high = maxOf(hole[0].rank, hole[1].rank)
            "${high.label}-High"
        }
    }

    private fun evaluateFive(five: List<Card>): EvaluatedHand {
        val sortedDesc = five.sortedByDescending { it.rank.value }
        val ranksDesc = sortedDesc.map { it.rank.value }
        val isFlush = sortedDesc.all { it.suit == sortedDesc[0].suit }
        val straightHigh = detectStraightHigh(ranksDesc)

        val groups = sortedDesc.groupBy { it.rank.value }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<Int, List<Card>>> { it.value.size }
                    .thenByDescending { it.key }
            )

        if (isFlush && straightHigh != null) {
            val category = if (straightHigh == 14) HandCategory.ROYAL_FLUSH else HandCategory.STRAIGHT_FLUSH
            return EvaluatedHand(
                category = category,
                tiebreakers = listOf(straightHigh),
                bestFive = sortedDesc,
                displayName = category.label
            )
        }

        if (groups[0].value.size == 4) {
            val quadRank = groups[0].key
            val kicker = groups[1].key
            return EvaluatedHand(
                category = HandCategory.FOUR_OF_A_KIND,
                tiebreakers = listOf(quadRank, kicker),
                bestFive = sortedDesc,
                displayName = "Four of a Kind (${rankLabel(quadRank)}s)"
            )
        }

        if (groups[0].value.size == 3 && groups[1].value.size == 2) {
            val tripRank = groups[0].key
            val pairRank = groups[1].key
            return EvaluatedHand(
                category = HandCategory.FULL_HOUSE,
                tiebreakers = listOf(tripRank, pairRank),
                bestFive = sortedDesc,
                displayName = "Full House (${rankLabel(tripRank)}s full of ${rankLabel(pairRank)}s)"
            )
        }

        if (isFlush) {
            return EvaluatedHand(
                category = HandCategory.FLUSH,
                tiebreakers = ranksDesc,
                bestFive = sortedDesc,
                displayName = "Flush (${rankLabel(ranksDesc[0])} High)"
            )
        }

        if (straightHigh != null) {
            return EvaluatedHand(
                category = HandCategory.STRAIGHT,
                tiebreakers = listOf(straightHigh),
                bestFive = sortedDesc,
                displayName = "Straight (${rankLabel(straightHigh)} High)"
            )
        }

        if (groups[0].value.size == 3) {
            val tripRank = groups[0].key
            val kickers = groups.drop(1).map { it.key }
            return EvaluatedHand(
                category = HandCategory.THREE_OF_A_KIND,
                tiebreakers = listOf(tripRank) + kickers,
                bestFive = sortedDesc,
                displayName = "Three of a Kind (${rankLabel(tripRank)}s)"
            )
        }

        if (groups[0].value.size == 2 && groups[1].value.size == 2) {
            val highPair = groups[0].key
            val lowPair = groups[1].key
            val kicker = groups[2].key
            return EvaluatedHand(
                category = HandCategory.TWO_PAIR,
                tiebreakers = listOf(highPair, lowPair, kicker),
                bestFive = sortedDesc,
                displayName = "Two Pair (${rankLabel(highPair)}s & ${rankLabel(lowPair)}s)"
            )
        }

        if (groups[0].value.size == 2) {
            val pairRank = groups[0].key
            val kickers = groups.drop(1).map { it.key }
            return EvaluatedHand(
                category = HandCategory.ONE_PAIR,
                tiebreakers = listOf(pairRank) + kickers,
                bestFive = sortedDesc,
                displayName = "Pair of ${rankLabel(pairRank)}s"
            )
        }

        return EvaluatedHand(
            category = HandCategory.HIGH_CARD,
            tiebreakers = ranksDesc,
            bestFive = sortedDesc,
            displayName = "${rankLabel(ranksDesc[0])} High"
        )
    }

    private fun detectStraightHigh(ranksDesc: List<Int>): Int? {
        val unique = ranksDesc.distinct()
        if (unique.size != 5) return null
        if (unique[0] - unique[4] == 4) return unique[0]
        // Wheel straight: A-5-4-3-2
        if (unique == listOf(14, 5, 4, 3, 2)) return 5
        return null
    }

    private fun rankLabel(value: Int): String =
        Rank.entries.firstOrNull { it.value == value }?.label ?: value.toString()
}
