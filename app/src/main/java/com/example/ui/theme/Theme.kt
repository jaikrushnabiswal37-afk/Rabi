package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val RoyalDarkColorScheme = darkColorScheme(
    primary = ChampagneGold,
    onPrimary = OnGold,
    primaryContainer = EmeraldFeltMid,
    onPrimaryContainer = ChampagneGoldBright,
    secondary = EmeraldWin,
    onSecondary = ObsidianBg,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = IvoryText,
    tertiary = CrimsonSuit,
    onTertiary = IvoryText,
    background = ObsidianBg,
    onBackground = IvoryText,
    surface = SurfaceDark,
    onSurface = IvoryText,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = SlateMuted,
    outline = OutlineSubtle,
    error = CrimsonSuit,
    onError = IvoryText
)

private val RoyalShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RoyalFeltTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = RoyalDarkColorScheme,
        typography = AppTypography,
        shapes = RoyalShapes,
        content = content
    )
}
