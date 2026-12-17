package com.example.ui.theme

import android.graphics.Color as AndroidColor
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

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
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF44474E),
    onSurfaceVariant = Color(0xFFC4C6D0),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF44474E)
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
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF1B1B1F),
    surface = Color(0xFFF8F9FA),
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFE1E2EC),
    onSurfaceVariant = Color(0xFF44474E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F3F8),
    surfaceContainer = Color(0xFFECEEF3),
    surfaceContainerHigh = Color(0xFFE6E8EE),
    surfaceContainerHighest = Color(0xFFE0E2E8),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0)
)

fun createColorSchemeFromSeed(
    seedColor: Color,
    isDark: Boolean
): ColorScheme {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(seedColor.toArgb(), hsv)
    val hue = hsv[0]
    val sat = hsv[1].coerceIn(0.18f, 0.95f)
    val secondaryHue = (hue + 32f) % 360f
    val tertiaryHue = (hue + 68f) % 360f

    return if (isDark) {
        val primary = if (seedColor.luminance() < 0.25f) {
            Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.65f).coerceAtLeast(0.35f), 0.88f)))
        } else {
            seedColor
        }
        val onPrimary = if (primary.luminance() > 0.48f) Color(0xFF0B0E14) else Color(0xFFFFFFFF)
        val primaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.85f).coerceAtLeast(0.3f), 0.34f)))
        val onPrimaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.35f).coerceAtLeast(0.12f), 0.96f)))

        val secondary = Color(AndroidColor.HSVToColor(floatArrayOf(secondaryHue, (sat * 0.45f).coerceAtLeast(0.22f), 0.85f)))
        val onSecondary = Color(0xFF101820)
        val secondaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(secondaryHue, (sat * 0.55f).coerceAtLeast(0.2f), 0.28f)))
        val onSecondaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(secondaryHue, 0.25f, 0.93f)))

        val tertiary = Color(AndroidColor.HSVToColor(floatArrayOf(tertiaryHue, (sat * 0.50f).coerceAtLeast(0.24f), 0.86f)))
        val onTertiary = Color(0xFF101820)
        val tertiaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(tertiaryHue, 0.45f, 0.28f)))
        val onTertiaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(tertiaryHue, 0.25f, 0.93f)))

        val bg = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.14f).coerceAtMost(0.14f), 0.08f)))
        val surfaceLow = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.16f).coerceAtMost(0.16f), 0.12f)))
        val surfaceStd = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.16f).coerceAtMost(0.16f), 0.14f)))
        val surfaceHigh = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.18f).coerceAtMost(0.18f), 0.18f)))
        val surfaceHighest = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.18f).coerceAtMost(0.18f), 0.22f)))
        val outlineVariant = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.20f).coerceAtMost(0.22f), 0.30f)))

        MaterialYouDarkColorScheme.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = bg,
            surface = bg,
            surfaceContainerLowest = Color(0xFF0A0B0E),
            surfaceContainerLow = surfaceLow,
            surfaceContainer = surfaceStd,
            surfaceContainerHigh = surfaceHigh,
            surfaceContainerHighest = surfaceHighest,
            outlineVariant = outlineVariant
        )
    } else {
        val primary = if (seedColor.luminance() > 0.65f) {
            Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.95f).coerceAtLeast(0.55f), 0.58f)))
        } else {
            seedColor
        }
        val onPrimary = if (primary.luminance() > 0.55f) Color(0xFF101318) else Color(0xFFFFFFFF)
        val primaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.25f).coerceAtLeast(0.14f), 0.95f)))
        val onPrimaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.9f).coerceAtLeast(0.5f), 0.26f)))

        val secondary = Color(AndroidColor.HSVToColor(floatArrayOf(secondaryHue, (sat * 0.65f).coerceAtLeast(0.35f), 0.50f)))
        val secondaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(secondaryHue, 0.22f, 0.93f)))
        val onSecondaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(secondaryHue, 0.70f, 0.24f)))

        val tertiary = Color(AndroidColor.HSVToColor(floatArrayOf(tertiaryHue, (sat * 0.65f).coerceAtLeast(0.35f), 0.48f)))
        val tertiaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(tertiaryHue, 0.22f, 0.93f)))
        val onTertiaryContainer = Color(AndroidColor.HSVToColor(floatArrayOf(tertiaryHue, 0.70f, 0.24f)))

        val bg = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.04f).coerceAtMost(0.05f), 0.98f)))
        val surfaceLow = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.06f).coerceAtMost(0.07f), 0.95f)))
        val surfaceStd = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.07f).coerceAtMost(0.08f), 0.93f)))
        val surfaceHigh = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.08f).coerceAtMost(0.09f), 0.90f)))
        val surfaceHighest = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.09f).coerceAtMost(0.10f), 0.88f)))
        val outlineVariant = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (sat * 0.14f).coerceAtMost(0.16f), 0.78f)))

        MaterialYouLightColorScheme.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = bg,
            surface = bg,
            surfaceContainerLow = surfaceLow,
            surfaceContainer = surfaceStd,
            surfaceContainerHigh = surfaceHigh,
            surfaceContainerHighest = surfaceHighest,
            outlineVariant = outlineVariant
        )
    }
}

fun materialYouPaletteFromScheme(
    colorScheme: ColorScheme,
    isDark: Boolean
): GhColorPalette {
    return GhColorPalette(
        isDark = isDark,
        background = colorScheme.background,
        surface = colorScheme.surfaceContainerLow,
        surfaceHover = colorScheme.surfaceContainerHigh,
        surfaceElevated = colorScheme.surfaceContainer,
        border = colorScheme.outlineVariant,
        greenPrimary = colorScheme.primary,
        greenActive = colorScheme.primary,
        greenText = colorScheme.onPrimaryContainer,
        greenSubtle = colorScheme.primaryContainer,
        textPrimary = colorScheme.onSurface,
        textSecondary = colorScheme.onSurfaceVariant,
        textEmphasis = colorScheme.onSurface,
        onAccent = colorScheme.onPrimary,
        onError = colorScheme.onError,
        yellow = if (isDark) Color(0xFFF7C948) else Color(0xFF825500),
        yellowSubtle = if (isDark) Color(0xFF3A2D06) else Color(0xFFFFE7A8),
        red = colorScheme.error,
        redButton = colorScheme.error,
        redSubtle = colorScheme.errorContainer,
        blueAccent = colorScheme.tertiary,
        protoVless = colorScheme.primary,
        protoVmess = if (isDark) Color(0xFFD0BCFF) else Color(0xFF6750A4),
        protoTrojan = if (isDark) Color(0xFFFFB784) else Color(0xFF9C4200),
        protoHysteria = if (isDark) Color(0xFF70DFD0) else Color(0xFF006A60),
        protoShadowsocks = if (isDark) Color(0xFFEFB8C8) else Color(0xFF8E3B59),
        protoWireGuard = if (isDark) Color(0xFFFFB4AB) else Color(0xFFBA1A1A),
        protoSocks = if (isDark) Color(0xFFB5D67D) else Color(0xFF476810),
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