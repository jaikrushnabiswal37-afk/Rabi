package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.poker.Card
import com.example.ui.theme.CardBackNavy
import com.example.ui.theme.CardInkBlack
import com.example.ui.theme.CardIvory
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldBright
import com.example.ui.theme.CrimsonSuit
import com.example.ui.theme.EmeraldFeltDark
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SurfaceElevated
import java.text.NumberFormat
import java.util.Locale

fun formatChips(amount: Long): String =
    NumberFormat.getNumberInstance(Locale.US).format(amount)

@Composable
fun PlayingCardView(
    card: Card?,
    faceDown: Boolean = false,
    highlighted: Boolean = false,
    width: Dp = 54.dp,
    height: Dp = 76.dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    if (card == null || faceDown) {
        Surface(
            modifier = modifier.size(width = width, height = height),
            shape = shape,
            color = CardBackNavy,
            border = BorderStroke(1.5.dp, ChampagneGold.copy(alpha = 0.65f)),
            shadowElevation = 4.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(CardBackNavy, EmeraldFeltDark)
                        )
                    )
                    .border(1.dp, ChampagneGold.copy(alpha = 0.35f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "♠",
                    color = ChampagneGold.copy(alpha = 0.7f),
                    fontSize = (width.value * 0.38f).sp
                )
            }
        }
        return
    }

    val suitColor = if (card.suit.isRed) CrimsonSuit else CardInkBlack
    val borderColor = if (highlighted) ChampagneGold else Color(0xFFD6D0C4)
    val borderWidth = if (highlighted) 2.5.dp else 1.dp

    Surface(
        modifier = modifier.size(width = width, height = height),
        shape = shape,
        color = CardIvory,
        border = BorderStroke(borderWidth, borderColor),
        shadowElevation = if (highlighted) 8.dp else 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.Start) {
                Text(
                    text = card.rank.label,
                    color = suitColor,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = (width.value * 0.27f).sp,
                    lineHeight = (width.value * 0.27f).sp
                )
                Text(
                    text = card.suit.symbol,
                    color = suitColor,
                    fontSize = (width.value * 0.23f).sp,
                    lineHeight = (width.value * 0.23f).sp
                )
            }
            Text(
                text = card.suit.symbol,
                color = suitColor,
                fontSize = (width.value * 0.42f).sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
fun ChipPill(
    amount: Long,
    modifier: Modifier = Modifier,
    prefix: String = "",
    accentColor: Color = ChampagneGold,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accentColor)
                    .border(1.5.dp, ChampagneGoldBright, CircleShape)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "$prefix${formatChips(amount)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
