package dev.metalcated.mirador.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/**
 * The kit's Field Row: a labelled text field in a grouped card. The label is 96 wide (growing
 * with the font size, and up to 150 when a label in the same [GroupCard] needs it, so it stays
 * on one line and every row's field starts at the same place) in Subhead; the value is Body, its placeholder faint; an optional
 * accessory (the eye that shows a password) at the end. A hairline above every row but the
 * first. The label is over the value where beside it would leave no room: at the largest font
 * sizes, or for a value that is always long ([stacked]).
 *
 * The label is drawn inside the field, so a tap on it types in the field and TalkBack reads
 * it with the field, as one element.
 */
@Composable
fun FieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    divider: Boolean,
    modifier: Modifier = Modifier,
    /** For the field itself: its focus, its autofill type. */
    fieldModifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    stacked: Boolean = false,
    accessory: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = MiradorTheme.colors
    val density = LocalDensity.current
    val labelStyle = MiradorTextStyle.Subhead.style
    // The label's width on one line, for the card to line its rows up by.
    val measurer = rememberTextMeasurer()
    val oneLine = remember(label, labelStyle, density) {
        with(density) { measurer.measure(label, labelStyle, maxLines = 1, softWrap = false).size.width.toDp() }
    }
    val card = LocalFieldLabels.current
    SideEffect { card?.report(label, oneLine.value + LABEL_GAP) }
    val labelWidth = (LABEL_WIDTH * density.fontScale).coerceAtLeast(card?.widest ?: 0f)
        .coerceAtMost(WIDEST_LABEL * density.fontScale).dp
    val stacks = stacked || density.fontScale >= STACKING_SCALE
    Column(modifier.fillMaxWidth()) {
        if (divider) RowDivider()
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = if (stacks) Alignment.Bottom else Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = MiradorTextStyle.Body.style.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                modifier = Modifier.weight(1f).then(fieldModifier),
                decorationBox = { field ->
                    val name = @Composable { width: Modifier -> Text(label, width, style = labelStyle, color = colors.textTertiary) }
                    val typed = @Composable { width: Modifier ->
                        Box(width) {
                            if (value.isEmpty()) {
                                Text(placeholder, style = MiradorTextStyle.Body.style, color = colors.textFaint, maxLines = 1)
                            }
                            field()
                        }
                    }
                    if (stacks) {
                        Column(Modifier.padding(vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            name(Modifier)
                            typed(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(Modifier.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            name(Modifier.width(labelWidth).padding(end = LABEL_GAP.dp))
                            typed(Modifier.weight(1f))
                        }
                    }
                },
            )
            if (stacks && accessory != null) {
                // As tall as the value's line with the space around it, so it is beside the value.
                val line = with(density) { MiradorTextStyle.Body.style.lineHeight.toDp() }
                Row(Modifier.heightIn(min = line + 26.dp), verticalAlignment = Alignment.CenterVertically, content = accessory)
            } else {
                accessory?.invoke(this)
            }
        }
    }
}

/** The label's width before the font size scales it: Figma's 96 with the 12 to the value. */
private const val LABEL_WIDTH = 108f

/** The widest a label column grows to fit a longer label, before it wraps: 150 and the 12. */
private const val WIDEST_LABEL = 162f

/** The font size, against the usual, from which a label is over its value. */
private const val STACKING_SCALE = 1.5f

/** The space between the label and the value. */
private const val LABEL_GAP = 12f

/** The labels of a [GroupCard]'s field rows, by their one-line widths (with the gap after). */
@Stable
class FieldLabels {
    private val widths = mutableStateMapOf<String, Float>()

    /** The widest label in the card, in dp. */
    val widest: Float get() = widths.values.maxOrNull() ?: 0f

    fun report(label: String, width: Float) {
        if (widths[label] != width) widths[label] = width
    }
}

/** The labels of the [GroupCard] around, so its field rows line up. */
val LocalFieldLabels = compositionLocalOf<FieldLabels?> { null }
