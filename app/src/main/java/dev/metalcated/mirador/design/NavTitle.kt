package dev.metalcated.mirador.design

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * The kit's Nav Title: a screen's title in Headline in the top bar, with an optional
 * Overline under it (the date, the account, "If nobody replies"), read as one heading.
 * [subtitleColor] is tertiary, or amber while offline. With [shrinks] a title too long for its
 * place gets a little smaller before it is cut.
 */
@Composable
fun NavTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color = MiradorTheme.colors.textTertiary,
    alignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    shrinks: Boolean = false,
) {
    val colors = MiradorTheme.colors
    val style = MiradorTextStyle.Headline.style
    Column(modifier.semantics(mergeDescendants = true) { heading() }, horizontalAlignment = alignment) {
        Text(
            title,
            style = style,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = if (shrinks) TextAutoSize.StepBased(minFontSize = style.fontSize * 0.75f, maxFontSize = style.fontSize) else null,
        )
        if (subtitle != null) {
            Text(subtitle.uppercase(), style = MiradorTextStyle.Overline.style, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
