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

// V-Merge palettes: translucent glass over live wallpaper with neon emerald-mint, cyan, and coral accents
val MaterialYouDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF00E699),
    onPrimary = Color(0xFF031A12),
    primaryContainer = Color(0xFF0B3B2B),
    onPrimaryContainer = Color(0xFF72F7C8),
    secondary = Color(0xFF00D4FF),
    onSecondary = Color(0xFF002430),
    secondaryContainer = Color(0xFF0B2A33),
    onSecondaryContainer = Color(0xFF88ECFA),
    tertiary = Color(0xFF22D3EE),
    onTertiary = Color(0xFF02262E),
    tertiaryContainer = Color(0xFF0A2E36),
    onTertiaryContainer = Color(0xFF88ECFA),
    error = Color(0xFFFF6B70),
    onError = Color(0xFF3E080B),
    errorContainer = Color(0xFF3A1216),
    onErrorContainer = Color(0xFFFFD5D7),
    background = Color.Transparent,
    onBackground = Color(0xFFF3F6F8),
    surface = Color(0xC5070A0D),
    onSurface = Color(0xFFF3F6F8),
    surfaceVariant = Color(0xCC0D1216),
    onSurfaceVariant = Color(0xFFB5C2C8),
    surfaceContainerLowest = Color.Transparent,
    surfaceContainerLow = Color(0xA9050709),
    surfaceContainer = Color(0xC5070A0D),
    surfaceContainerHigh = Color(0xCC0E1419),
    surfaceContainerHighest = Color(0xDC14201E),
    outline = Color(0x45FFFFFF),
    outlineVariant = Color(0x30FFFFFF)
)

val MaterialYouLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF00A870),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xDCCCF3E4),
    onPrimaryContainer = Color(0xFF044630),
    secondary = Color(0xFF0891B2),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xDCD0F0F8),
    onSecondaryContainer = Color(0xFF084252),
    tertiary = Color(0xFF0891B2),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xDCD0F0F8),
    onTertiaryContainer = Color(0xFF084252),
    error = Color(0xFFDC4C42),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xDCFDE4E0),
    onErrorContainer = Color(0xFF5F1410),
    background = Color.Transparent,
    onBackground = Color(0xFF14211E),
    surface = Color(0xCFFFFFFF),
    onSurface = Color(0xFF14211E),
    surfaceVariant = Color(0xCFEAF3F1),
    onSurfaceVariant = Color(0xFF2F4440),
    surfaceContainerLowest = Color.Transparent,
    surfaceContainerLow = Color(0xA9FFFFFF),
    surfaceContainer = Color(0xCFFFFFFF),
    surfaceContainerHigh = Color(0xD3F0F6F5),
    surfaceContainerHighest = Color(0xDCD4F0E6),
    outline = Color(0x5914211E),
    outlineVariant = Color(0x2B14211E)
)

fun materialYouPaletteFromScheme(
    colorScheme: ColorScheme,
    isDark: Boolean
): GhColorPalette {
    val canvasBackground = Color.Transparent
    val cardSurface = if (isDark) Color(0xC1070A0D) else Color(0xCFFFFFFF)
    val innerWell = if (isDark) Color(0xC20D1216) else Color(0xC6F2F7F6)
    val selectedSurface = if (isDark) Color(0xD90F211C) else Color(0xDCD4F0E6)

    return GhColorPalette(
        isDark = isDark,
        background = canvasBackground,
        surface = cardSurface,
        surfaceHover = selectedSurface,
        surfaceElevated = innerWell,
        border = if (isDark) Color(0x33FFFFFF) else Color(0x3314211E),
        greenPrimary = colorScheme.primary,
        greenActive = colorScheme.primary,
        greenText = if (isDark) colorScheme.primary else colorScheme.onPrimaryContainer,
        greenSubtle = if (isDark) Color(0xDC0A3B2A) else Color(0xDCCCF3E4),
        textPrimary = colorScheme.onSurface,
        textSecondary = colorScheme.onSurfaceVariant,
        textEmphasis = colorScheme.onSurface,
        onAccent = colorScheme.onPrimary,
        onError = colorScheme.onError,
        yellow = if (isDark) Color(0xFFFFC15E) else Color(0xFF8C5800),
        yellowSubtle = if (isDark) Color(0xC5332308) else Color(0xDCFFF1D0),
        red = colorScheme.error,
        redButton = colorScheme.error,
        redSubtle = if (isDark) Color(0xC73A1216) else Color(0xDCFDE4E0),
        blueAccent = colorScheme.tertiary,
        protoVless = colorScheme.primary,
        protoVmess = if (isDark) Color(0xFF8FB0FF) else Color(0xFF4F5FD1),
        protoTrojan = if (isDark) Color(0xFFFF9A8B) else Color(0xFFC9443A),
        protoHysteria = colorScheme.tertiary,
        protoShadowsocks = if (isDark) Color(0xFFF797B8) else Color(0xFFB53B62),
        protoWireGuard = if (isDark) Color(0xFFFFB86B) else Color(0xFFB85D00),
        protoSocks = if (isDark) Color(0xFF7CE8C0) else Color(0xFF1A7A58),
        protoHttp = if (isDark) Color(0xFF7CD8FF) else Color(0xFF0A6FA8)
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