package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.TableMode
import com.example.poker.HandEvaluator
import com.example.poker.PlayerAction
import com.example.poker.PokerTableState
import com.example.poker.ProvablyFairDeck
import com.example.poker.SeatState
import com.example.ui.theme.BrassRail
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldBright
import com.example.ui.theme.CrimsonSuit
import com.example.ui.theme.EmeraldFeltDark
import com.example.ui.theme.EmeraldFeltLight
import com.example.ui.theme.EmeraldFeltMid
import com.example.ui.theme.EmeraldWin
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import kotlin.math.roundToLong

@Composable
fun PokerTableScreen(
    table: PokerTableState,
    onAction: (PlayerAction) -> Unit,
    onDealNextHand: () -> Unit,
    onLeaveTable: () -> Unit,
) {
    var showFairnessDialog by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }

    val handleBack = {
        if (!table.handResolved || (table.config.mode == TableMode.SIT_AND_GO && !table.tournamentCompleted)) {
            showLeaveConfirm = true
        } else {
            onLeaveTable()
        }
    }

    BackHandler { handleBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Table Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = handleBack,
                    modifier = Modifier.testTag("leave_table_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Leave table",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column {
                    Text(
                        text = table.config.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Hand #${table.handNumber} • Blinds ${table.config.stakeLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChampagneGold
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, EmeraldWin.copy(alpha = 0.5f)),
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { showFairnessDialog = true }
                    .testTag("fairness_shield_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "Inspect SHA-256 Seed Commitment",
                        tint = EmeraldWin,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "SHA-256",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldWin
                    )
                }
            }
        }

        // Opponents Arc
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            table.seats.drop(1).forEach { opponent ->
                OpponentSeatCard(
                    seat = opponent,
                    isTurn = !table.handResolved && table.currentTurnIndex == opponent.seatIndex,
                    isDealer = table.dealerSeatIndex == opponent.seatIndex,
                    revealCards = table.handResolved && !opponent.hasFolded && !opponent.isEliminated,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Emerald Felt Table Canvas
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val cardWidth = if (maxWidth < 360.dp) 46.dp else 54.dp
            val cardHeight = if (maxWidth < 360.dp) 66.dp else 76.dp

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val railInset = 10.dp.toPx()
                        val corner = CornerRadius(84.dp.toPx(), 84.dp.toPx())
                        drawRoundRect(
                            color = Color(0xFF2B1C0E),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = BrassRail,
                            topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                            size = Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx()),
                            cornerRadius = corner,
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(EmeraldFeltLight, EmeraldFeltMid, EmeraldFeltDark),
                                center = Offset(size.width / 2f, size.height / 2f),
                                radius = maxOf(size.width, size.height) * 0.65f
                            ),
                            topLeft = Offset(railInset, railInset),
                            size = Size(size.width - railInset * 2f, size.height - railInset * 2f),
                            cornerRadius = CornerRadius(74.dp.toPx(), 74.dp.toPx())
                        )
                        drawRoundRect(
                            color = ChampagneGold.copy(alpha = 0.25f),
                            topLeft = Offset(railInset + 8.dp.toPx(), railInset + 8.dp.toPx()),
                            size = Size(
                                size.width - (railInset + 8.dp.toPx()) * 2f,
                                size.height - (railInset + 8.dp.toPx()) * 2f
                            ),
                            cornerRadius = CornerRadius(66.dp.toPx(), 66.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Street + Pot Badge
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = ObsidianBg.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = table.street.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = ChampagneGoldBright,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        ChipPill(
                            amount = table.pot,
                            prefix = "POT ",
                            accentColor = ChampagneGold
                        )
                    }

                    // 5 Community Cards
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (idx in 0 until 5) {
                            val card = table.communityCards.getOrNull(idx)
                            if (card != null) {
                                PlayingCardView(
                                    card = card,
                                    width = cardWidth,
                                    height = cardHeight
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(width = cardWidth, height = cardHeight)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            1.dp,
                                            ChampagneGold.copy(alpha = 0.22f),
                                            RoundedCornerShape(10.dp)
                                        )
                                        .background(ObsidianBg.copy(alpha = 0.18f))
                                )
                            }
                        }
                    }

                    // Live Banner
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianBg.copy(alpha = 0.78f)
                    ) {
                        Text(
                            text = table.bannerMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (table.humanSeat.isWinner) EmeraldWin else ChampagneGoldBright,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Player Seat + Hand Strength + Action Console
        PlayerConsoleSection(
            table = table,
            onAction = onAction,
            onDealNextHand = onDealNextHand,
            onLeaveTable = onLeaveTable
        )
    }

    if (showFairnessDialog) {
        FairnessCommitmentDialog(
            table = table,
            onDismiss = { showFairnessDialog = false }
        )
    }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            containerColor = SurfaceCard,
            title = { Text("Leave Poker Table?") },
            text = {
                Text(
                    if (table.config.mode == TableMode.SIT_AND_GO && !table.tournamentCompleted) {
                        "Leaving an active Sit & Go forfeits your current tournament seat."
                    } else {
                        "Leaving mid-hand folds your current cards and settles remaining chips to your bankroll."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLeaveConfirm = false
                        onLeaveTable()
                    }
                ) {
                    Text("Leave Table", color = CrimsonSuit)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) {
                    Text("Stay")
                }
            }
        )
    }
}

@Composable
private fun OpponentSeatCard(
    seat: SeatState,
    isTurn: Boolean,
    isDealer: Boolean,
    revealCards: Boolean,
    modifier: Modifier = Modifier,
) {
    val borderColor = when {
        seat.isWinner -> EmeraldWin
        isTurn -> ChampagneGold
        else -> OutlineSubtle
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (seat.hasFolded || seat.isEliminated) SurfaceCard.copy(alpha = 0.55f) else SurfaceCard,
        border = BorderStroke(if (isTurn || seat.isWinner) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isDealer) {
                    Surface(shape = CircleShape, color = ChampagneGold) {
                        Text(
                            text = "D",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianBg,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = seat.name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (seat.holeCards.size == 2 && !seat.isEliminated) {
                    PlayingCardView(
                        card = seat.holeCards[0],
                        faceDown = !revealCards,
                        highlighted = seat.isWinner,
                        width = 30.dp,
                        height = 42.dp
                    )
                    PlayingCardView(
                        card = seat.holeCards[1],
                        faceDown = !revealCards,
                        highlighted = seat.isWinner,
                        width = 30.dp,
                        height = 42.dp
                    )
                }
            }

            Text(
                text = formatChips(seat.stack),
                style = MaterialTheme.typography.labelMedium,
                color = ChampagneGoldBright
            )
            if (seat.lastActionLabel.isNotBlank()) {
                Text(
                    text = seat.lastActionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (seat.isWinner) EmeraldWin else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlayerConsoleSection(
    table: PokerTableState,
    onAction: (PlayerAction) -> Unit,
    onDealNextHand: () -> Unit,
    onLeaveTable: () -> Unit,
) {
    val human = table.humanSeat
    val handRankLabel = remember(human.holeCards, table.communityCards) {
        HandEvaluator.describePartialHand(human.holeCards, table.communityCards)
    }

    val minRaise = table.minRaiseTarget.coerceAtMost(table.maxRaiseTarget)
    val maxRaise = table.maxRaiseTarget
    var sliderTarget by remember(table.handNumber, table.street, table.currentBet) {
        mutableFloatStateOf(minRaise.toFloat())
    }

    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, OutlineSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Player Cards + Stack + Hand Strength
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    human.holeCards.forEach { card ->
                        PlayingCardView(
                            card = card,
                            highlighted = human.isWinner,
                            width = 52.dp,
                            height = 72.dp
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (table.dealerSeatIndex == 0) {
                                Surface(shape = CircleShape, color = ChampagneGold) {
                                    Text(
                                        text = "D",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianBg,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = human.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (handRankLabel.isNotBlank()) {
                            Text(
                                text = handRankLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldWin,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    ChipPill(amount = human.stack, accentColor = ChampagneGold)
                    if (human.lastActionLabel.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = human.lastActionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (human.isWinner) EmeraldWin else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            AnimatedVisibility(visible = table.tournamentCompleted) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = EmeraldFeltDark,
                    border = BorderStroke(1.dp, ChampagneGold)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.EmojiEvents,
                                contentDescription = "Tournament Finish",
                                tint = ChampagneGoldBright
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Finished #${table.tournamentPlacement}!",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ChampagneGoldBright
                                )
                                Text(
                                    text = if (table.tournamentPrizeWon > 0L) {
                                        "Prize Won: +${formatChips(table.tournamentPrizeWon)} chips"
                                    } else {
                                        "Better luck next tournament"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Button(
                            onClick = onLeaveTable,
                            colors = ButtonDefaults.buttonColors(containerColor = ChampagneGold),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Collect & Exit", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (table.handResolved && !table.tournamentCompleted) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onLeaveTable,
                        border = BorderStroke(1.dp, OutlineSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Text("Exit to Lobby")
                    }
                    Button(
                        onClick = onDealNextHand,
                        colors = ButtonDefaults.buttonColors(containerColor = ChampagneGold),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(50.dp)
                            .testTag("deal_next_hand_button")
                    ) {
                        Text("Deal Next Hand", fontWeight = FontWeight.Bold)
                    }
                }
            } else if (!table.handResolved) {
                val canAct = table.isHumanTurn
                val toCall = table.callAmount
                val canRaise = canAct && maxRaise > table.currentBet && human.stack > toCall

                if (canRaise) {
                    val safeMin = minRaise.toFloat()
                    val safeMax = maxRaise.toFloat().coerceAtLeast(safeMin + 1f)
                    val roundedTarget = sliderTarget.roundToLong().coerceIn(minRaise, maxRaise)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Wager Target: ${formatChips(roundedTarget)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ChampagneGoldBright
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val halfPot = (table.currentBet + (table.pot / 2L)).coerceIn(minRaise, maxRaise)
                                val fullPot = (table.currentBet + table.pot).coerceIn(minRaise, maxRaise)
                                PresetChip("1/2 Pot") { sliderTarget = halfPot.toFloat() }
                                PresetChip("Pot") { sliderTarget = fullPot.toFloat() }
                                PresetChip("All-In") { sliderTarget = maxRaise.toFloat() }
                            }
                        }
                        Slider(
                            value = sliderTarget.coerceIn(safeMin, safeMax),
                            onValueChange = { sliderTarget = it },
                            valueRange = safeMin..safeMax,
                            colors = SliderDefaults.colors(
                                thumbColor = ChampagneGoldBright,
                                activeTrackColor = ChampagneGold,
                                inactiveTrackColor = OutlineSubtle
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onAction(PlayerAction.Fold) },
                        enabled = canAct,
                        border = BorderStroke(1.dp, if (canAct) CrimsonSuit.copy(alpha = 0.7f) else OutlineSubtle),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("fold_button")
                    ) {
                        Text(
                            text = "Fold",
                            color = if (canAct) CrimsonSuit else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = {
                            if (toCall == 0L) onAction(PlayerAction.Check)
                            else onAction(PlayerAction.Call)
                        },
                        enabled = canAct,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldWin,
                            contentColor = ObsidianBg
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(50.dp)
                            .testTag("check_call_button")
                    ) {
                        Text(
                            text = if (toCall == 0L) "Check" else "Call ${formatChips(toCall)}",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    if (canRaise) {
                        val raiseAmt = sliderTarget.roundToLong().coerceIn(minRaise, maxRaise)
                        Button(
                            onClick = { onAction(PlayerAction.BetOrRaise(raiseAmt)) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ChampagneGold,
                                contentColor = ObsidianBg
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier
                                .weight(1.3f)
                                .height(50.dp)
                                .testTag("raise_button")
                        ) {
                            Text(
                                text = if (raiseAmt == maxRaise) "All-In" else if (table.currentBet == 0L) "Bet ${formatChips(raiseAmt)}" else "Raise ${formatChips(raiseAmt)}",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetChip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, OutlineSubtle),
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ChampagneGoldBright
            )
        }
    }
}

@Composable
private fun FairnessCommitmentDialog(
    table: PokerTableState,
    onDismiss: () -> Unit,
) {
    val verified = table.handResolved &&
        ProvablyFairDeck.verifyCommitment(table.revealedSeed, table.deckOrder, table.seedCommitment)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = "Provably Fair Verification",
                    tint = EmeraldWin
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Provably Fair Hand #${table.handNumber}")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "SHA-256 Commitment (Pre-Deal):",
                    style = MaterialTheme.typography.labelMedium,
                    color = ChampagneGold
                )
                Text(
                    text = table.seedCommitment,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (table.handResolved) {
                    Text(
                        text = "Revealed Seed:",
                        style = MaterialTheme.typography.labelMedium,
                        color = ChampagneGold
                    )
                    Text(
                        text = table.revealedSeed,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (verified) {
                            "Verified: SHA-256(seed|deck) matches pre-deal commitment."
                        } else {
                            "Verification pending."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldWin,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text = "Seed and full deck order will be revealed automatically at showdown so you can verify no cards were altered mid-hand.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = ChampagneGold)
            }
        }
    )
}
