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

// V-Merge icon-inspired palettes (obsidian slate-navy dark & pearlescent ice-white light with sky-blue & coral-salmon accents)
val MaterialYouDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF6EA8FF),
    onPrimary = Color(0xFF0A2142),
    primaryContainer = Color(0xFF1F3554),
    onPrimaryContainer = Color(0xFFD9E9FF),
    secondary = Color(0xFFF28E82),
    onSecondary = Color(0xFF3E1412),
    secondaryContainer = Color(0xFF42262A),
    onSecondaryContainer = Color(0xFFFFDAD5),
    tertiary = Color(0xFF56D4B8),
    onTertiary = Color(0xFF04362B),
    tertiaryContainer = Color(0xFF123E35),
    onTertiaryContainer = Color(0xFFBDF5E6),
    error = Color(0xFFFF7B72),
    onError = Color(0xFF470B08),
    errorContainer = Color(0xFF472022),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF151A24),
    onBackground = Color(0xFFEEF2F8),
    surface = Color(0xFF1F2735),
    onSurface = Color(0xFFEEF2F8),
    surfaceVariant = Color(0xFF2B3548),
    onSurfaceVariant = Color(0xFF9EAAC0),
    surfaceContainerLowest = Color(0xFF151A24),
    surfaceContainerLow = Color(0xFF1B2230),
    surfaceContainer = Color(0xFF212A3A),
    surfaceContainerHigh = Color(0xFF293345),
    surfaceContainerHighest = Color(0xFF333E50),
    outline = Color(0xFF51607A),
    outlineVariant = Color(0xFF3A465C)
)

val MaterialYouLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF3B7CEB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1ECFF),
    onPrimaryContainer = Color(0xFF103166),
    secondary = Color(0xFFE36F63),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFCE9E6),
    onSecondaryContainer = Color(0xFF5D1D17),
    tertiary = Color(0xFF1FA889),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD8F5EC),
    onTertiaryContainer = Color(0xFF064234),
    error = Color(0xFFDC4C42),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDECE9),
    onErrorContainer = Color(0xFF5F1410),
    background = Color(0xFFEEF1F6),
    onBackground = Color(0xFF1E2635),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1E2635),
    surfaceVariant = Color(0xFFE3E8F2),
    onSurfaceVariant = Color(0xFF5C687E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF1F6),
    surfaceContainer = Color(0xFFE5EAF3),
    surfaceContainerHigh = Color(0xFFDCE3EF),
    surfaceContainerHighest = Color(0xFFD1DAE8),
    outline = Color(0xFFAEB9CC),
    outlineVariant = Color(0xFFC8D3E4)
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
        border = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.7f),
        greenPrimary = colorScheme.primary,
        greenActive = colorScheme.primary,
        greenText = if (isDark) colorScheme.primary else colorScheme.onPrimaryContainer,
        greenSubtle = colorScheme.primaryContainer,
        textPrimary = colorScheme.onSurface,
        textSecondary = colorScheme.onSurfaceVariant,
        textEmphasis = colorScheme.onSurface,
        onAccent = colorScheme.onPrimary,
        onError = colorScheme.onError,
        yellow = if (isDark) Color(0xFFF6C667) else Color(0xFF9A6200),
        yellowSubtle = if (isDark) Color(0xFF352A14) else Color(0xFFFFF4DC),
        red = colorScheme.error,
        redButton = colorScheme.error,
        redSubtle = colorScheme.errorContainer,
        blueAccent = colorScheme.tertiary,
        protoVless = colorScheme.primary,
        protoVmess = if (isDark) Color(0xFFA7B5FF) else Color(0xFF4F5FD1),
        protoTrojan = colorScheme.secondary,
        protoHysteria = colorScheme.tertiary,
        protoShadowsocks = if (isDark) Color(0xFFF49AB5) else Color(0xFFB53B62),
        protoWireGuard = if (isDark) Color(0xFFFF9385) else Color(0xFFC9443A),
        protoSocks = if (isDark) Color(0xFF90D4A8) else Color(0xFF287C51),
        protoHttp = if (isDark) Color(0xFF8CC4FF) else Color(0xFF2B6EC9)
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