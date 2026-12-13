package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Brand Accents
val VyroxCyan = Color(0xFF35D9FF)
val VyroxCyanLight = Color(0xFF078CCB)
val VyroxBlue = Color(0xFF2878F0)

// Dark Palette (Exact Stitch Design System)
val DarkBackground = Color(0xFF080E1B)
val DarkOnBackground = Color(0xFFFFFFFF)
val DarkSurface = Color(0xFF0D1626)
val DarkOnSurface = Color(0xFFFFFFFF)
val DarkSurfaceVariant = Color(0xFF111D30)
val DarkOnSurfaceVariant = Color(0xFFA7B5C9)
val DarkPrimary = Color(0xFF35D9FF)
val DarkOnPrimary = Color(0xFF001F27)
val DarkPrimaryContainer = Color(0xFF003641)
val DarkOnPrimaryContainer = Color(0xFFB1ECFF)
val DarkSecondary = Color(0xFF2878F0)
val DarkOnSecondary = Color(0xFF080E1B)
val DarkOutline = Color(0xFF253145)
val DarkOutlineVariant = Color(0xFF1B283D)
val DarkSuccess = Color(0xFF34D399)
val DarkOnSuccess = Color(0xFF002114)
val DarkWarning = Color(0xFFFBBF24)
val DarkOnWarning = Color(0xFF271900)
val DarkError = Color(0xFFF87171)
val DarkOnError = Color(0xFF410002)

// Light Palette (Exact Stitch Design System)
val LightBackground = Color(0xFFF3F7FC)
val LightOnBackground = Color(0xFF172438)
val LightSurface = Color(0xFFEAF1F9)
val LightOnSurface = Color(0xFF172438)
val LightSurfaceVariant = Color(0xFFFFFFFF)
val LightOnSurfaceVariant = Color(0xFF56657A)
val LightPrimary = Color(0xFF0670A3)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFDAF5FF)
val LightOnPrimaryContainer = Color(0xFF001F27)
val LightSecondary = Color(0xFF1E5EC4)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightOutline = Color(0xFFCBD5E1)
val LightOutlineVariant = Color(0xFFE2E8F0)
val LightSuccess = Color(0xFF047857)
val LightOnSuccess = Color(0xFFFFFFFF)
val LightWarning = Color(0xFFB45309)
val LightOnWarning = Color(0xFFFFFFFF)
val LightError = Color(0xFFDC2626)
val LightOnError = Color(0xFFFFFFFF)

@Immutable
data class VyroxExtendedColors(
    val isDark: Boolean,
    val cyanAccent: Color,
    val blueAccent: Color,
    val success: Color,
    val onSuccess: Color,
    val warning: Color,
    val onWarning: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassBorder: Color,
    val subtleDivider: Color,
    val ambientGlow: Color
) {
    val connectedGreen: Color get() = success
    val warningAmber: Color get() = warning
}

val DarkVyroxExtendedColors = VyroxExtendedColors(
    isDark = true,
    cyanAccent = VyroxCyan,
    blueAccent = VyroxBlue,
    success = DarkSuccess,
    onSuccess = DarkOnSuccess,
    warning = DarkWarning,
    onWarning = DarkOnWarning,
    glassSurface = DarkSurfaceVariant.copy(alpha = 0.84f),
    glassSurfaceStrong = DarkSurfaceVariant.copy(alpha = 0.94f),
    glassBorder = Color(0xFF253145),
    subtleDivider = Color(0xFF1B283D),
    ambientGlow = VyroxCyan.copy(alpha = 0.14f)
)

val LightVyroxExtendedColors = VyroxExtendedColors(
    isDark = false,
    cyanAccent = VyroxCyanLight,
    blueAccent = VyroxBlue,
    success = LightSuccess,
    onSuccess = LightOnSuccess,
    warning = LightWarning,
    onWarning = LightOnWarning,
    glassSurface = LightSurfaceVariant.copy(alpha = 0.90f),
    glassSurfaceStrong = LightSurfaceVariant.copy(alpha = 0.96f),
    glassBorder = Color(0xFFCBD5E1).copy(alpha = 0.72f),
    subtleDivider = Color(0xFFE2E8F0),
    ambientGlow = VyroxCyanLight.copy(alpha = 0.10f)
)

val LocalVyroxColors = staticCompositionLocalOf { DarkVyroxExtendedColors }
