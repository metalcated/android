package dev.metalcated.mirador.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * Mirador's brand colors, which are not Figma variables (as `Design/BrandColors.swift` and
 * `Model/Tone.swift` on iOS). Each is one flat color, as everything the app draws.
 */
object Brand {
    /** The kit's primary Button (iOS/Button, Kind=Primary), deep enough for its white words. */
    val button: Color
        @Composable @ReadOnlyComposable
        get() = MiradorTheme.colors.brandButton

    /** Microsoft's four squares. */
    val microsoft = listOf(Color(0xFFF25022), Color(0xFF7FBA00), Color(0xFF00A4EF), Color(0xFFFFB900))

    /** The sun over Inbox zero, as on the Mac: the same in every theme and mode. */
    val sun = Color(0xFFFFCF87)
}

/**
 * The color of a glyph or of initials on a flat [fill]: white where it stands out 3:1, else
 * [fill]'s own hue darkened until it does (the Mac's `ink_on`).
 */
fun inkOn(fill: Color): Color = if (contrast(Color.White, fill) >= NonTextContrast) Color.White else readableOn(fill, fill, dark = false)

/** An avatar's color, the same six the desktop and iOS apps use: each deep enough for white initials. */
enum class Tone(val color: Color) {
    Violet(Color(0xFF6E5CF6)),
    Rose(Color(0xFFE0457F)),
    Amber(Color(0xFFD9691E)),
    Mint(Color(0xFF12936A)),
    Sky(Color(0xFF2F7FE0)),
    Graphite(Color(0xFF5B5A66));

    companion object {
        /** The same tone for the same name, every time (the sum of its code points). */
        fun of(name: String): Tone {
            var sum = 0
            name.codePoints().forEach { sum += it }
            return entries[Math.floorMod(sum, entries.size)]
        }
    }
}
