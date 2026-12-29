package dev.metalcated.mirador.design

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A Footnote under a grouped list: what its rows do, in text/tertiary. */
@Composable
fun GroupFootnote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MiradorTextStyle.Footnote.style,
        color = MiradorTheme.colors.textTertiary,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp),
    )
}
