package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class LiquidGlassColors(
    val cardFill: Color,
    val cardBorder: Color,
    val cardGlow: Color,
    val navFill: Color,
    val iconContainerFill: Color,
    val iconContainerBorder: Color,
    val backgroundTop: Color,
    val backgroundMid: Color,
    val backgroundBottom: Color,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val isDark: Boolean
)

private val LightGlassColors = LiquidGlassColors(
    cardFill = Color(0xCCFFFFFF),
    cardBorder = Color(0x668B5CF6),
    cardGlow = Color(0x228B5CF6),
    navFill = Color(0xE6FFFFFF),
    iconContainerFill = Color(0xCCEDE9FE),
    iconContainerBorder = Color(0x88A78BFA),
    backgroundTop = SoftLavender,
    backgroundMid = PureWhite,
    backgroundBottom = LightLavender,
    orbPrimary = Color(0x368B5CF6),
    orbSecondary = Color(0x2EA78BFA),
    isDark = false
)

private val DarkGlassColors = LiquidGlassColors(
    cardFill = Color(0xB8191638),
    cardBorder = Color(0x5CA78BFA),
    cardGlow = Color(0x338B5CF6),
    navFill = Color(0xE614112E),
    iconContainerFill = Color(0x99312E81),
    iconContainerBorder = Color(0x88A78BFA),
    backgroundTop = DarkCanvasDeep,
    backgroundMid = Color(0xFF171336),
    backgroundBottom = Color(0xFF211A4D),
    orbPrimary = Color(0x458B5CF6),
    orbSecondary = Color(0x38312E81),
    isDark = true
)

val LocalLiquidGlassColors = staticCompositionLocalOf { LightGlassColors }

private val LightColorScheme = lightColorScheme(
    primary = PrimaryPurple,
    onPrimary = PureWhite,
    primaryContainer = LightLavender,
    onPrimaryContainer = DeepPurple,
    secondary = DeepPurple,
    onSecondary = PureWhite,
    secondaryContainer = SoftLavender,
    onSecondaryContainer = MainTextIndigo,
    tertiary = AccentViolet,
    onTertiary = PureWhite,
    tertiaryContainer = Color(0xFFE0E7FF),
    onTertiaryContainer = DeepPurple,
    background = SoftLavender,
    onBackground = MainTextIndigo,
    surface = PureWhite,
    onSurface = MainTextIndigo,
    surfaceVariant = LightLavender,
    onSurfaceVariant = SecondaryTextSlate,
    outline = AccentViolet,
    outlineVariant = Color(0xFFD8D0FA),
    error = PosturePoorRed,
    onError = PureWhite,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B)
)

private val DarkColorScheme = darkColorScheme(
    primary = AccentViolet,
    onPrimary = MainTextIndigo,
    primaryContainer = DeepPurple,
    onPrimaryContainer = LightLavender,
    secondary = PrimaryPurple,
    onSecondary = PureWhite,
    secondaryContainer = DarkSurfaceElevated,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = Color(0xFFC4B5FD),
    onTertiary = MainTextIndigo,
    background = DarkCanvasDeep,
    onBackground = DarkTextPrimary,
    surface = DarkSurfaceIndigo,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = PrimaryPurple,
    outlineVariant = Color(0xFF3B3573),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val glassColors = if (darkTheme) DarkGlassColors else LightGlassColors

    CompositionLocalProvider(LocalLiquidGlassColors provides glassColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
