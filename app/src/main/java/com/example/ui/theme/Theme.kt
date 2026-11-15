package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class TapFlowExtendedColors(
    val activeGreen: Color,
    val activeGreenContainer: Color,
    val pauseAmber: Color,
    val pauseAmberContainer: Color,
    val stopRed: Color,
    val stopRedContainer: Color,
    val gridLine: Color,
    val cardBorder: Color,
    val isDark: Boolean,
)

val LocalTapFlowColors = staticCompositionLocalOf {
    TapFlowExtendedColors(
        activeGreen = EmeraldActive,
        activeGreenContainer = EmeraldContainer,
        pauseAmber = AmberPause,
        pauseAmberContainer = AmberContainer,
        stopRed = CoralStop,
        stopRedContainer = CoralContainer,
        gridLine = SlateBorder.copy(alpha = 0.4f),
        cardBorder = SlateBorder,
        isDark = true,
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = CyanNeon,
    onPrimary = Color(0xFF002026),
    primaryContainer = Color(0xFF003B47),
    onPrimaryContainer = Color(0xFFA6F4FF),
    secondary = EmeraldActive,
    onSecondary = Color(0xFF002110),
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = Color(0xFF9DF8C3),
    tertiary = AmberPause,
    onTertiary = Color(0xFF281900),
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = Color(0xFFFFDF9B),
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = CarbonSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = CarbonSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = SlateBorder,
    outlineVariant = Color(0xFF1E293B),
    error = CoralStop,
    onError = Color(0xFF310004),
    errorContainer = CoralContainer,
    onErrorContainer = Color(0xFFFFB4AB),
)

private val LightColorScheme = lightColorScheme(
    primary = CyanLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2F3FA),
    onPrimaryContainer = Color(0xFF002A36),
    secondary = EmeraldLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1F7E2),
    onSecondaryContainer = Color(0xFF002914),
    tertiary = AmberLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFEDC2),
    onTertiaryContainer = Color(0xFF2B1900),
    background = LightBg,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = CoralLight,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val TapFlowShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TapFlowTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) {
        TapFlowExtendedColors(
            activeGreen = EmeraldActive,
            activeGreenContainer = EmeraldContainer,
            pauseAmber = AmberPause,
            pauseAmberContainer = AmberContainer,
            stopRed = CoralStop,
            stopRedContainer = CoralContainer,
            gridLine = SlateBorder.copy(alpha = 0.45f),
            cardBorder = SlateBorder,
            isDark = true,
        )
    } else {
        TapFlowExtendedColors(
            activeGreen = EmeraldLight,
            activeGreenContainer = Color(0xFFD1F7E2),
            pauseAmber = AmberLight,
            pauseAmberContainer = Color(0xFFFFEDC2),
            stopRed = CoralLight,
            stopRedContainer = Color(0xFFFFDAD6),
            gridLine = LightBorder.copy(alpha = 0.65f),
            cardBorder = LightBorder,
            isDark = false,
        )
    }

    CompositionLocalProvider(LocalTapFlowColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TapFlowTypography,
            shapes = TapFlowShapes,
            content = content,
        )
    }
}
