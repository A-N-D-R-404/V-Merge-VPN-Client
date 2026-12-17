package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.model.AppThemeMode

val LocalGhColors = staticCompositionLocalOf { GhDarkPalette }

object GhTheme {
    val colors: GhColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalGhColors.current
}

@Composable
fun resolveIsDarkTheme(themeMode: AppThemeMode): Boolean {
    return when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
}

@Composable
fun resolveMaterialYouColorScheme(
    isDark: Boolean,
    dynamicColor: Boolean = true,
    customColorInt: Int? = null
): ColorScheme {
    val context = LocalContext.current
    return when {
        customColorInt != null -> createColorSchemeFromSeed(Color(customColorInt), isDark)
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> if (isDark) MaterialYouDarkColorScheme else MaterialYouLightColorScheme
    }
}

@Composable
fun VMergeVpnTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    customColorInt: Int? = null,
    content: @Composable () -> Unit
) {
    val isDark = resolveIsDarkTheme(themeMode)
    val colorScheme = resolveMaterialYouColorScheme(
        isDark = isDark,
        dynamicColor = dynamicColor,
        customColorInt = customColorInt
    )
    val palette = remember(colorScheme, isDark) {
        materialYouPaletteFromScheme(colorScheme = colorScheme, isDark = isDark)
    }

    CompositionLocalProvider(LocalGhColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}