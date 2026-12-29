package dev.metalcated.mirador.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Everything the app draws is one flat color, and what sits on it reads. */
class FlatColorsTest {
    @Test fun nothingIsDrawnInAGradient() {
        // A mask that lets a row run out of sight at its ends, and the app's icon, light and dark.
        val allowed = setOf("SpacesBar.kt", "ic_launcher_background.xml", "ic_app_mirador_dark_background.xml")
        val drawn = Regex("""\b(linear|radial|sweep|horizontal|vertical)Gradient\b|\b(Linear|Radial|Sweep)Gradient\(|<gradient|-gradient\(""")
        val found = File("src/main").walk()
            .filter { it.isFile && it.extension in setOf("kt", "xml", "css", "html", "js") && it.name !in allowed }
            .filter { drawn.containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }

    @Test fun initialsReadOnEveryAvatar() {
        for (tone in Tone.entries) assertEquals(tone.name, Color.White, inkOn(tone.color))
        // A color someone picked stays as it was picked: only what is on it changes.
        for (picked in listOf(0xFF000000, 0xFFFFFFFF, 0xFFFFFF00, 0xFFFBBC04, 0xFF9AA0A6, 0xFFB3EFD3).map { Color(it) }) {
            assertTrue("$picked", contrast(inkOn(picked), picked) >= 2.99f)
        }
        assertEquals(Color.White, inkOn(Color.Black))
    }

    @Test fun thePrimaryButtonsWordsReadInEveryTheme() {
        for (theme in ThemeColors.entries) for (dark in listOf(false, true)) {
            val colors = MiradorColors.of(theme, dark)
            val ratio = contrast(colors.onAccent, colors.brandButton)
            assertTrue("$theme dark=$dark: $ratio", ratio >= 4.5f)
            // Mono's brand is dark grey: what shows work going on takes the text's color there.
            assertTrue("$theme dark=$dark", contrast(colors.working, colors.surfaceRaised) >= 2f)
        }
    }

    @Test fun aThemesTwoSidesShareTheBrand() {
        for (theme in ThemeColors.entries) {
            assertEquals(theme.values(false).brand, theme.values(true).brand)
            assertEquals(theme.values(false).button, theme.values(true).button)
            assertEquals(MiradorColors.of(theme, true).brandButton.toArgb(), 0xFF000000.toInt() or theme.values(true).button)
        }
    }
}
