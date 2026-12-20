package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = SeaTealPrimary,
    onPrimary = SeaTealOnPrimary,
    primaryContainer = SeaTealContainer,
    onPrimaryContainer = SeaTealOnContainer,
    secondary = RescueCyanSecondary,
    onSecondary = RescueCyanOnSecondary,
    secondaryContainer = RescueCyanContainer,
    onSecondaryContainer = RescueCyanOnContainer,
    tertiary = BeaconAmberTertiary,
    onTertiary = BeaconAmberOnTertiary,
    tertiaryContainer = BeaconAmberContainer,
    onTertiaryContainer = BeaconAmberOnContainer,
    background = FogBackground,
    onBackground = SlateInk,
    surface = SurfaceWhite,
    onSurface = SlateInk,
    surfaceVariant = SurfaceSubtle,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = SurfaceWhite,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = SurfaceSubtle,
    surfaceContainerHigh = SurfaceCardHigh,
    surfaceContainerHighest = Color(0xFFD9E3EC),
    outline = SlateOutline,
    outlineVariant = SlateOutlineVariant,
    error = CriticalCrimson,
    onError = Color.White,
    errorContainer = CriticalCrimsonBg,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkColorScheme = darkColorScheme(
    primary = NightPrimary,
    onPrimary = NightOnPrimary,
    primaryContainer = NightPrimaryContainer,
    onPrimaryContainer = NightOnPrimaryContainer,
    secondary = NightSecondary,
    onSecondary = NightOnSecondary,
    secondaryContainer = NightSecondaryContainer,
    onSecondaryContainer = NightOnSecondaryContainer,
    tertiary = NightTertiary,
    onTertiary = NightOnTertiary,
    tertiaryContainer = NightTertiaryContainer,
    onTertiaryContainer = NightOnTertiaryContainer,
    background = NightBackground,
    onBackground = NightInk,
    surface = NightSurface,
    onSurface = NightInk,
    surfaceVariant = NightSurfaceSubtle,
    onSurfaceVariant = NightMuted,
    surfaceContainerLowest = Color(0xFF0A1219),
    surfaceContainerLow = NightSurface,
    surfaceContainer = NightSurfaceSubtle,
    surfaceContainerHigh = NightSurfaceHigh,
    surfaceContainerHighest = Color(0xFF2B4154),
    outline = NightOutline,
    outlineVariant = NightOutlineVariant,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

val FloodGuardShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Immutable
data class SemanticEmergencyColors(
    val critical: Color,
    val criticalBg: Color,
    val high: Color,
    val highBg: Color,
    val moderate: Color,
    val moderateBg: Color,
    val safe: Color,
    val safeBg: Color,
    val info: Color,
    val infoBg: Color,
    val isDark: Boolean
)

val LocalEmergencyColors = staticCompositionLocalOf {
    SemanticEmergencyColors(
        critical = CriticalCrimson,
        criticalBg = CriticalCrimsonBg,
        high = HighAmber,
        highBg = HighAmberBg,
        moderate = ModerateOchre,
        moderateBg = ModerateOchreBg,
        safe = SafeEmerald,
        safeBg = SafeEmeraldBg,
        info = InfoIndigo,
        infoBg = InfoIndigoBg,
        isDark = false
    )
}

@Composable
fun FloodGuardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val emergencyColors = if (darkTheme) {
        SemanticEmergencyColors(
            critical = Color(0xFFF87171),
            criticalBg = Color(0xFF4A1818),
            high = Color(0xFFFBBF24),
            highBg = Color(0xFF452A08),
            moderate = Color(0xFFFB923C),
            moderateBg = Color(0xFF43210B),
            safe = Color(0xFF4ADE80),
            safeBg = Color(0xFF103A22),
            info = Color(0xFF60A5FA),
            infoBg = Color(0xFF122C54),
            isDark = true
        )
    } else {
        SemanticEmergencyColors(
            critical = CriticalCrimson,
            criticalBg = CriticalCrimsonBg,
            high = HighAmber,
            highBg = HighAmberBg,
            moderate = ModerateOchre,
            moderateBg = ModerateOchreBg,
            safe = SafeEmerald,
            safeBg = SafeEmeraldBg,
            info = InfoIndigo,
            infoBg = InfoIndigoBg,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalEmergencyColors provides emergencyColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FloodGuardTypography,
            shapes = FloodGuardShapes,
            content = content
        )
    }
}
