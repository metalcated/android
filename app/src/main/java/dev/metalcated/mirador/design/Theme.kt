package dev.metalcated.mirador.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Mirador's colors for the system's light or dark mode, in the [theme] picked in Settings ›
 * Appearance › Colors with its labels' icons as [labelIcons] has them, and a Material scheme made from them for the system pieces Material
 * draws (sheets, menus, switches, the progress indicator).
 */
@Composable
fun MiradorTheme(
    dark: Boolean = isSystemInDarkTheme(),
    theme: ThemeColors = ThemeColors.Mirador,
    labelIcons: LabelIcons = LabelIcons.Theme,
    content: @Composable () -> Unit,
) {
    val colors = MiradorColors.of(theme, dark, labelIcons)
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
    CompositionLocalProvider(LocalMiradorColors provides colors) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

object MiradorTheme {
    val colors: MiradorColors
        @Composable @ReadOnlyComposable
        get() = LocalMiradorColors.current
}
