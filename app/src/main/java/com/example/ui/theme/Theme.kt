package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class TeleStreamExtendedColors(
    val streamGreen: Color = EmeraldStream,
    val badgeAmber: Color = WarmAmber,
    val glassOverlay: Color = GlassOverlay,
    val frostedPill: Color = FrostedGlassPill,
    val frostedBorder: Color = FrostedGlassBorder,
    val dimText: Color = DimText,
    val focusRing: Color = PureWhiteFocus,
    val accentGlow: Color = CyanBright,
    val cinemaAccent: Color = CinemaAccent
)

val LocalTeleStreamColors = staticCompositionLocalOf { TeleStreamExtendedColors() }

private val AppleTvCinemaColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = CyanContainer,
    onPrimaryContainer = OnCyanContainer,
    secondary = WarmAmber,
    onSecondary = ObsidianVoid,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = OnAmberContainer,
    tertiary = EmeraldStream,
    onTertiary = ObsidianVoid,
    background = DeepCinema,
    onBackground = SnowText,
    surface = MidnightSlate,
    onSurface = SnowText,
    surfaceVariant = ElevatedCardSurface,
    onSurfaceVariant = SilverText,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = MidnightSlate,
    surfaceContainer = ElevatedCardSurface,
    surfaceContainerHigh = HighSurface,
    surfaceContainerHighest = Color(0xFF2D364A),
    outline = SubtleBorder,
    outlineVariant = Color(0xFF1E2433),
    error = CoralError,
    onError = ObsidianVoid,
    errorContainer = CoralContainer,
    onErrorContainer = Color(0xFFFFD9DF)
)

val TeleStreamShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun TeleStreamTheme(
    content: @Composable () -> Unit
) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalTeleStreamColors provides TeleStreamExtendedColors()
    ) {
        MaterialTheme(
            colorScheme = AppleTvCinemaColorScheme,
            typography = TeleStreamTypography,
            shapes = TeleStreamShapes,
            content = content
        )
    }
}
