package dev.metalcated.mirador.features.filters

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.RuleHow
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.model.FilterField
import dev.metalcated.mirador.model.FilterForm
import dev.metalcated.mirador.model.FilterFormLine
import dev.metalcated.mirador.model.isNot
import dev.metalcated.mirador.model.plain

/**
 * A line of a filter's page (iOS: FilterLineRow): its field and how it is compared, × that
 * takes the line away, and under them its values as tags with "or" between them and the field
 * that adds one; then what the mail it is made from offers. "and" ("or" where any line is
 * enough, and between exceptions) sits on the hairline over every line but the first.
 */
@Composable
internal fun FilterLineRow(form: FilterForm, line: FilterFormLine, isFirst: Boolean) {
    val colors = MiradorTheme.colors
    val label = stringResource(line.field.label(line.how))
    val isAttachment = line.field == FilterField.Attachment
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            if (!isFirst) RowDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!line.field.saysHow) Text(label, style = MiradorTextStyle.SubheadMedium.style, color = colors.textPrimary)
                    HowMenu(form, line)
                }
                RemoveLine(form, line, label)
            }
            if (!isAttachment) Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) { Values(form, line, label) }
            val bad = form.badPattern?.takeIf { line.how.plain == RuleHow.PATTERN && it.pattern in line.all }
            if (bad != null) {
                Text(
                    stringResource(R.string.filters_bad_pattern, bad.why),
                    style = MiradorTextStyle.Footnote.style,
                    color = colors.accentRose,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Suggestions(form, line)
        }
        if (!isFirst) {
            Text(
                stringResource(if (form.any || line.isException) R.string.filters_or else R.string.filters_and),
                style = MiradorTextStyle.Caption.style,
                color = colors.textSecondary,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-9).dp)
                    .background(colors.surfaceRaised, CircleShape)
                    .border(1.dp, colors.borderSubtle, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 1.dp),
            )
        }
    }
}

/** How the line is compared, beside its name, or for a field whose name says how, in place of it ("Has an attachment"): a tap lists the ways its field has. */
@Composable
private fun HowMenu(form: FilterForm, line: FilterFormLine) {
    val colors = MiradorTheme.colors
    val saysHow = line.field.saysHow
    fun name(how: RuleHow) = if (saysHow) line.field.label(how) else how.label
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .heightIn(min = 44.dp)
                .clip(TagShape)
                .clickable(role = Role.DropdownList) { open = true }
                .padding(start = if (saysHow) 0.dp else 6.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(name(line.how)), style = (if (saysHow) MiradorTextStyle.SubheadMedium else MiradorTextStyle.Subhead).style, color = colors.accent)
            Icon(MiradorIcon.Down, size = 14.dp, tint = colors.accent)
        }
        ChoiceMenu(open, { open = false }, line.field.hows.map { it to stringResource(name(it)) }, chosen = line.how) { form.compare(line, it) }
    }
}

/** The system's menu of [options], each a value and its name, with a check at the one [chosen]. */
@Composable
internal fun <T> ChoiceMenu(open: Boolean, onDismiss: () -> Unit, options: List<Pair<T, String>>, chosen: T? = null, onSelect: (T) -> Unit) {
    val colors = MiradorTheme.colors
    DropdownMenu(expanded = open, onDismissRequest = onDismiss, containerColor = colors.surfaceRaised) {
        for ((option, name) in options) {
            DropdownMenuItem(
                text = { Text(name, style = MiradorTextStyle.Body.style, color = colors.textPrimary) },
                trailingIcon = if (option == chosen) ({ Icon(MiradorIcon.Check, size = 16.dp, tint = colors.accent) }) else null,
                onClick = {
                    onDismiss()
                    onSelect(option)
                },
                modifier = Modifier.semantics { selected = option == chosen },
            )
        }
    }
}

@Composable
private fun RemoveLine(form: FilterForm, line: FilterFormLine, label: String) {
    val remove = stringResource(R.string.remove_named, label)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) { form.remove(line) }
            .semantics { contentDescription = remove },
        contentAlignment = Alignment.Center,
    ) { Icon(MiradorIcon.X, size = 14.dp, tint = MiradorTheme.colors.textTertiary) }
}

/** The values, then the field that adds one: Return, a comma or + does; Backspace in it, empty, takes the last away. */
@Composable
private fun Values(form: FilterForm, line: FilterFormLine, label: String) {
    val colors = MiradorTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(form.focus) {
        if (form.focus != line.id) return@LaunchedEffect
        form.focus = null
        focus.requestFocus()
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        line.values.forEachIndexed { index, value ->
            if (index > 0) Text(stringResource(R.string.filters_or), style = MiradorTextStyle.Footnote.style, color = colors.textTertiary)
            ValueTag(value) { form.remove(value, line) }
        }
        Row(Modifier.weight(1f).widthIn(min = 112.dp).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = 32.dp), contentAlignment = Alignment.CenterStart) {
                if (line.typed.isEmpty()) {
                    Text(
                        stringResource(placeholder(line)), style = MiradorTextStyle.Subhead.style, color = colors.textFaint,
                        // The field says its name; this only hints.
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                BasicTextField(
                    value = line.typed,
                    onValueChange = { form.type(line, it) },
                    textStyle = MiradorTextStyle.Subhead.style.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        // No keyboard of addresses has a pattern's marks.
                        keyboardType = if (line.field.isPeople && line.how.plain != RuleHow.PATTERN) KeyboardType.Email else KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    // Return adds what is typed; with nothing typed, the keyboard goes.
                    keyboardActions = KeyboardActions(onDone = { if (line.typed.isBlank()) defaultKeyboardAction(ImeAction.Done) else form.keep(line) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .onPreviewKeyEvent { it.key == Key.Backspace && it.type == KeyEventType.KeyDown && form.removeLast(line) }
                        .semantics { contentDescription = label },
                )
            }
            if (line.typed.isNotBlank()) {
                val add = stringResource(R.string.filters_another)
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable(role = Role.Button) { form.keep(line) }
                        .semantics { contentDescription = add },
                    contentAlignment = Alignment.Center,
                ) { Icon(MiradorIcon.Plus, size = 16.dp, tint = colors.onAccent) }
            }
        }
    }
}

private fun placeholder(line: FilterFormLine): Int = when {
    line.values.isNotEmpty() -> R.string.filters_another
    line.how.plain == RuleHow.PATTERN -> R.string.filters_pattern_placeholder
    line.how.plain == RuleHow.AT -> R.string.filters_domain_placeholder
    line.field.isPeople -> R.string.filters_from_placeholder
    line.field == FilterField.Words -> R.string.filters_words_placeholder
    line.field == FilterField.Subject && !line.isException && !line.how.isNot -> R.string.filters_any
    else -> R.string.filters_text_placeholder
}

/** A value of a line: a tap takes it away. */
@Composable
private fun ValueTag(value: String, onRemove: () -> Unit) {
    val colors = MiradorTheme.colors
    val remove = stringResource(R.string.remove_named, value)
    Row(
        Modifier
            .heightIn(min = 32.dp)
            .clip(TagShape)
            .background(colors.surfaceSelected)
            .clickable(onClick = onRemove)
            .clearAndSetSemantics {
                contentDescription = remove
                role = Role.Button
                onClick { onRemove(); true }
            }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            value, style = MiradorTextStyle.SubheadMedium.style, color = colors.accent, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(MiradorIcon.X, size = 11.dp, tint = colors.accent)
    }
}

/** What the mail a filter is made from offers: anyone at the sender's domain, and its subject's words. */
@Composable
private fun ColumnScope.Suggestions(form: FilterForm, line: FilterFormLine) {
    val source = form.source ?: return
    if (!form.isSuggested(line)) return
    val room = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
    when (line.field) {
        FilterField.From -> Box(room) {
            SuggestionChip(stringResource(R.string.filters_anyone, source.domain), form.takesDomain(line)) { form.toggleDomain(line) }
        }
        FilterField.Subject -> Column(room, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val picked = form.picked(line)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                source.words.words.forEachIndexed { index, word -> SuggestionChip(word, picked != null && index in picked) { form.tap(index, line) } }
            }
            val values = line.all
            Text(
                if (values.isEmpty()) stringResource(R.string.filters_tap)
                else stringResource(R.string.filters_only, either(values.map { stringResource(R.string.quoted_subject, it) })),
                style = MiradorTextStyle.Footnote.style,
                color = MiradorTheme.colors.textTertiary,
            )
        }
        else -> Unit
    }
}

@Composable
internal fun SuggestionChip(title: String, isOn: Boolean, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    val fill by animateColorAsState(if (isOn) colors.surfaceSelected else colors.surfaceRaised, label = "chip fill")
    val edge by animateColorAsState(if (isOn) colors.accent else colors.borderSubtle, label = "chip edge")
    Text(
        title,
        style = if (isOn) MiradorTextStyle.SubheadMedium.style else MiradorTextStyle.Subhead.style,
        color = if (isOn) colors.accent else colors.textPrimary,
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(TagShape)
            .background(fill)
            .border(1.dp, edge, TagShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = isOn }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

private val TagShape = RoundedCornerShape(9.dp)
