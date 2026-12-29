package dev.metalcated.mirador.design

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp

/**
 * The kit's Segmented: a choice of a few (Theme). The system's segmented buttons, in Mirador's
 * colors, so they follow the system's look, font size and accessibility on their own.
 */
@Composable
fun <T> SegmentedControl(options: List<Pair<T, String>>, selection: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = MiradorTheme.colors
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (option, title) ->
            SegmentedButton(
                selected = option == selection,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.surfaceSelected,
                    activeContentColor = colors.textPrimary,
                    activeBorderColor = colors.borderStrong,
                    inactiveContainerColor = colors.surfaceHover,
                    inactiveContentColor = colors.textSecondary,
                    inactiveBorderColor = colors.borderStrong,
                ),
                icon = {},
            ) {
                // Large text gets as small as it must to show the whole word.
                val style = MiradorTextStyle.SubheadMedium.style
                Text(title, style = style, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp))
            }
        }
    }
}
