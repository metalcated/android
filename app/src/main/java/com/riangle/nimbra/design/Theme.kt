package com.riangle.nimbra.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Nimbra's colors for the system's light or dark mode, in the [theme] picked in Settings ›
 * Appearance › Colors with its labels' icons as [labelIcons] has them, and a Material scheme made from them for the system pieces Material
 * draws (sheets, menus, switches, the progress indicator).
 */
@Composable
fun NimbraTheme(
    dark: Boolean = isSystemInDarkTheme(),
    theme: ThemeColors = ThemeColors.Nimbra,
    labelIcons: LabelIcons = LabelIcons.Theme,
    content: @Composable () -> Unit,
) {
    val colors = NimbraColors.of(theme, dark, labelIcons)
    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            background = colors.bgList,
            onBackground = colors.textPrimary,
            surface = colors.bgList,
            onSurface = colors.textPrimary,
            surfaceContainer = colors.surfaceRaised,
            onSurfaceVariant = colors.textSecondary,
            outline = colors.borderStrong,
            outlineVariant = colors.borderSubtle,
            scrim = colors.scrim,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            background = colors.bgList,
            onBackground = colors.textPrimary,
            surface = colors.bgList,
            onSurface = colors.textPrimary,
            surfaceContainer = colors.surfaceRaised,
            onSurfaceVariant = colors.textSecondary,
            outline = colors.borderStrong,
            outlineVariant = colors.borderSubtle,
            scrim = colors.scrim,
        )
    }
    CompositionLocalProvider(LocalNimbraColors provides colors) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

object NimbraTheme {
    val colors: NimbraColors
        @Composable @ReadOnlyComposable
        get() = LocalNimbraColors.current
}
