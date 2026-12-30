package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.model.AppThemeMode

val LocalGhColors = staticCompositionLocalOf { GhDarkPalette }

object GhTheme {
    val colors: GhColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalGhColors.current
}

val HyperOsShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun resolveIsDarkTheme(themeMode: AppThemeMode): Boolean {
    return when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }
}

@Composable
fun resolveMaterialYouColorScheme(
    isDark: Boolean,
    dynamicColor: Boolean = true
): ColorScheme {
    val context = LocalContext.current
    return if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (isDark) MaterialYouDarkColorScheme else MaterialYouLightColorScheme
    }
}

@Composable
fun VMergeVpnTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    transparentBackground: Boolean = true,
    content: @Composable () -> Unit
) {
    val isDark = resolveIsDarkTheme(themeMode)
    val colorScheme = resolveMaterialYouColorScheme(
        isDark = isDark,
        dynamicColor = dynamicColor
    )
    val palette = remember(colorScheme, isDark, transparentBackground) {
        materialYouPaletteFromScheme(
            colorScheme = colorScheme,
            isDark = isDark,
            transparentBackground = transparentBackground
        )
    }

    CompositionLocalProvider(LocalGhColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = HyperOsShapes,
            content = content
        )
    }
}