package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class GhColorPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceHover: Color,
    val surfaceElevated: Color,
    val border: Color,
    val greenPrimary: Color,
    val greenActive: Color,
    val greenText: Color,
    val greenSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textEmphasis: Color,
    val onAccent: Color,
    val onError: Color,
    val yellow: Color,
    val yellowSubtle: Color,
    val red: Color,
    val redButton: Color,
    val redSubtle: Color,
    val blueAccent: Color,
    val protoVless: Color,
    val protoVmess: Color,
    val protoTrojan: Color,
    val protoHysteria: Color,
    val protoShadowsocks: Color,
    val protoWireGuard: Color,
    val protoSocks: Color,
    val protoHttp: Color
)

// HyperOS-inspired fallback palettes used on Android < 12 or when dynamic color is disabled
val MaterialYouDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF479BFF),
    onPrimary = Color(0xFF00244D),
    primaryContainer = Color(0xFF143A66),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFF8EC5FF),
    onSecondary = Color(0xFF00325A),
    secondaryContainer = Color(0xFF1B3552),
    onSecondaryContainer = Color(0xFFD1E7FF),
    tertiary = Color(0xFF4FD8A0),
    onTertiary = Color(0xFF003824),
    tertiaryContainer = Color(0xFF0C4832),
    onTertiaryContainer = Color(0xFFC2F5DF),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF4D0006),
    errorContainer = Color(0xFF4B181B),
    onErrorContainer = Color(0xFFFFDAD9),
    background = Color(0xFF060709),
    onBackground = Color(0xFFF2F3F5),
    surface = Color(0xFF141518),
    onSurface = Color(0xFFF2F3F5),
    surfaceVariant = Color(0xFF282A30),
    onSurfaceVariant = Color(0xFF9EA2AD),
    surfaceContainerLowest = Color(0xFF060709),
    surfaceContainerLow = Color(0xFF141519),
    surfaceContainer = Color(0xFF1B1D22),
    surfaceContainerHigh = Color(0xFF25282F),
    surfaceContainerHighest = Color(0xFF31343D),
    outline = Color(0xFF565A66),
    outlineVariant = Color(0xFF2D3038)
)

val MaterialYouLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0D84FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3F0FF),
    onPrimaryContainer = Color(0xFF00356B),
    secondary = Color(0xFF2A6CE8),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6EEFF),
    onSecondaryContainer = Color(0xFF0A2A66),
    tertiary = Color(0xFF13A86E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDDF7EC),
    onTertiaryContainer = Color(0xFF04442B),
    error = Color(0xFFE53935),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFEAEA),
    onErrorContainer = Color(0xFF6B0B0B),
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF141518),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141518),
    surfaceVariant = Color(0xFFE8EAF0),
    onSurfaceVariant = Color(0xFF666B77),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F5F7),
    surfaceContainer = Color(0xFFECEEF3),
    surfaceContainerHigh = Color(0xFFE3E6ED),
    surfaceContainerHighest = Color(0xFFD8DCE6),
    outline = Color(0xFFB5B9C4),
    outlineVariant = Color(0xFFE2E4EB)
)

fun materialYouPaletteFromScheme(
    colorScheme: ColorScheme,
    isDark: Boolean
): GhColorPalette {
    val canvasBackground = if (isDark) colorScheme.surfaceContainerLowest else colorScheme.surfaceContainerLow
    val cardSurface = if (isDark) colorScheme.surfaceContainer else colorScheme.surfaceContainerLowest
    val innerWell = if (isDark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainer
    val selectedSurface = if (isDark) colorScheme.surfaceContainerHighest else colorScheme.surfaceContainerHigh

    return GhColorPalette(
        isDark = isDark,
        background = canvasBackground,
        surface = cardSurface,
        surfaceHover = selectedSurface,
        surfaceElevated = innerWell,
        border = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.45f else 0.55f),
        greenPrimary = colorScheme.primary,
        greenActive = colorScheme.primary,
        greenText = if (isDark) colorScheme.primary else colorScheme.onPrimaryContainer,
        greenSubtle = colorScheme.primaryContainer,
        textPrimary = colorScheme.onSurface,
        textSecondary = colorScheme.onSurfaceVariant,
        textEmphasis = colorScheme.onSurface,
        onAccent = colorScheme.onPrimary,
        onError = colorScheme.onError,
        yellow = if (isDark) Color(0xFFFFCA45) else Color(0xFF945B00),
        yellowSubtle = if (isDark) Color(0xFF332609) else Color(0xFFFFF3D6),
        red = colorScheme.error,
        redButton = colorScheme.error,
        redSubtle = colorScheme.errorContainer,
        blueAccent = colorScheme.tertiary,
        protoVless = colorScheme.primary,
        protoVmess = if (isDark) Color(0xFFB8A3FF) else Color(0xFF6347D1),
        protoTrojan = if (isDark) Color(0xFFFFAD75) else Color(0xFFB04A00),
        protoHysteria = if (isDark) Color(0xFF56DFC9) else Color(0xFF007A6E),
        protoShadowsocks = if (isDark) Color(0xFFFF9EC2) else Color(0xFFA6305E),
        protoWireGuard = if (isDark) Color(0xFFFF9B94) else Color(0xFFC62828),
        protoSocks = if (isDark) Color(0xFFA4D96C) else Color(0xFF477814),
        protoHttp = colorScheme.secondary
    )
}

val GhDarkPalette: GhColorPalette = materialYouPaletteFromScheme(
    colorScheme = MaterialYouDarkColorScheme,
    isDark = true
)

val GhLightPalette: GhColorPalette = materialYouPaletteFromScheme(
    colorScheme = MaterialYouLightColorScheme,
    isDark = false
)