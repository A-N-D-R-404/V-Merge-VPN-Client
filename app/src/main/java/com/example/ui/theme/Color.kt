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

// Neutral Material You fallback schemes (Android 12+ dynamically overrides these with system wallpaper colors)
val MaterialYouDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFFC2E7FF),
    onSecondary = Color(0xFF003355),
    secondaryContainer = Color(0xFF004A77),
    onSecondaryContainer = Color(0xFFC2E7FF),
    tertiary = Color(0xFFC4EED0),
    onTertiary = Color(0xFF072711),
    tertiaryContainer = Color(0xFF0F5223),
    onTertiaryContainer = Color(0xFFC4EED0),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color.Transparent,
    onBackground = Color(0xFFE3E3E3),
    surface = Color(0xC5121316),
    onSurface = Color(0xFFE3E3E3),
    surfaceVariant = Color(0xCC1E2024),
    onSurfaceVariant = Color(0xFFC4C7C5),
    surfaceContainerLowest = Color(0xFF0B0C0E),
    surfaceContainerLow = Color(0xFF141619),
    surfaceContainer = Color(0xFF191B1F),
    surfaceContainerHigh = Color(0xFF23252A),
    surfaceContainerHighest = Color(0xFF2D3036),
    outline = Color(0xFF8E918F),
    outlineVariant = Color(0xFF444746)
)

val MaterialYouLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF00639B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC2E7FF),
    onSecondaryContainer = Color(0xFF001D35),
    tertiary = Color(0xFF146C2E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC4EED0),
    onTertiaryContainer = Color(0xFF072711),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color.Transparent,
    onBackground = Color(0xFF1F1F1F),
    surface = Color(0xCFFFFFFF),
    onSurface = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xCFE1E3E1),
    onSurfaceVariant = Color(0xFF444746),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F6FC),
    surfaceContainer = Color(0xFFEDF2FA),
    surfaceContainerHigh = Color(0xFFE7EDF6),
    surfaceContainerHighest = Color(0xFFDCE4F2),
    outline = Color(0xFF747775),
    outlineVariant = Color(0xFFC4C7C5)
)

fun materialYouPaletteFromScheme(
    colorScheme: ColorScheme,
    isDark: Boolean,
    transparentBackground: Boolean = true
): GhColorPalette {
    val fallbackSolidBackground = if (isDark) Color(0xFF10141A) else Color(0xFFF7F9FE)
    val solidBackground = if (colorScheme.background.alpha >= 0.99f) {
        colorScheme.background
    } else {
        fallbackSolidBackground
    }
    val canvasBackground = if (transparentBackground) Color.Transparent else solidBackground
    val cardSurface = if (transparentBackground) {
        if (isDark) {
            colorScheme.surfaceContainerLowest.copy(alpha = 0.76f)
        } else {
            colorScheme.surfaceContainerLowest.copy(alpha = 0.81f)
        }
    } else {
        colorScheme.surfaceContainerLow
    }
    val innerWell = if (transparentBackground) {
        if (isDark) {
            colorScheme.surfaceContainer.copy(alpha = 0.76f)
        } else {
            colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
        }
    } else {
        colorScheme.surfaceContainer
    }
    val selectedSurface = if (transparentBackground) {
        colorScheme.primaryContainer.copy(alpha = if (isDark) 0.85f else 0.86f)
    } else {
        colorScheme.primaryContainer
    }

    return GhColorPalette(
        isDark = isDark,
        background = canvasBackground,
        surface = cardSurface,
        surfaceHover = selectedSurface,
        surfaceElevated = innerWell,
        border = colorScheme.outline.copy(alpha = if (isDark) 0.34f else 0.30f),
        greenPrimary = colorScheme.primary,
        greenActive = colorScheme.primary,
        greenText = if (isDark) colorScheme.primary else colorScheme.onPrimaryContainer,
        greenSubtle = if (transparentBackground) {
            colorScheme.primaryContainer.copy(alpha = 0.86f)
        } else {
            colorScheme.primaryContainer
        },
        textPrimary = colorScheme.onSurface,
        textSecondary = colorScheme.onSurfaceVariant,
        textEmphasis = colorScheme.onSurface,
        onAccent = colorScheme.onPrimary,
        onError = colorScheme.onError,
        yellow = if (isDark) colorScheme.tertiary else colorScheme.onTertiaryContainer,
        yellowSubtle = colorScheme.tertiary.copy(alpha = if (isDark) 0.16f else 0.14f),
        red = colorScheme.error,
        redButton = colorScheme.error,
        redSubtle = if (transparentBackground) {
            colorScheme.errorContainer.copy(alpha = if (isDark) 0.78f else 0.86f)
        } else {
            colorScheme.errorContainer
        },
        blueAccent = colorScheme.secondary,
        protoVless = colorScheme.primary,
        protoVmess = colorScheme.secondary,
        protoTrojan = colorScheme.error,
        protoHysteria = colorScheme.tertiary,
        protoShadowsocks = colorScheme.secondary,
        protoWireGuard = colorScheme.tertiary,
        protoSocks = colorScheme.primary,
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