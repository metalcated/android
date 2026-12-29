package dev.metalcated.mirador.features.filters

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.MailFilter
import dev.metalcated.mirador.core.RuleHow
import dev.metalcated.mirador.model.FilterField
import dev.metalcated.mirador.model.FilterLine
import dev.metalcated.mirador.model.FilterSearch
import dev.metalcated.mirador.model.MailLabel
import dev.metalcated.mirador.model.isNot

/** The field's name. */
val FilterField.label: Int
    get() = when (this) {
        FilterField.From -> R.string.filters_from
        FilterField.To -> R.string.filters_to
        FilterField.Cc -> R.string.filters_cc
        FilterField.Recipient -> R.string.filters_recipient
        FilterField.Subject -> R.string.filters_subject
        FilterField.Body -> R.string.filters_body
        FilterField.Text -> R.string.filters_text
        FilterField.File -> R.string.filters_file
        FilterField.Attachment -> R.string.filters_attachment
        FilterField.Words -> R.string.filters_words
    }

/** The field's name in a line; one that says how it is compared, the other way around too. */
fun FilterField.label(how: RuleHow): Int = when {
    how.isNot && this == FilterField.Attachment -> R.string.filters_no_attachment
    how.isNot && this == FilterField.Words -> R.string.filters_without_words
    else -> label
}

/** How a line's values are compared, after its field's name: "From contains". */
val RuleHow.label: Int
    get() = when (this) {
        RuleHow.HAS -> R.string.filters_how_has
        RuleHow.IS -> R.string.filters_how_is
        RuleHow.AT -> R.string.filters_how_at
        RuleHow.STARTS -> R.string.filters_how_starts
        RuleHow.ENDS -> R.string.filters_how_ends
        RuleHow.PATTERN -> R.string.filters_how_pattern
        RuleHow.HAS_NOT -> R.string.filters_how_has_not
        RuleHow.IS_NOT -> R.string.filters_how_is_not
        RuleHow.AT_NOT -> R.string.filters_how_at_not
        RuleHow.STARTS_NOT -> R.string.filters_how_starts_not
        RuleHow.ENDS_NOT -> R.string.filters_how_ends_not
        RuleHow.PATTERN_NOT -> R.string.filters_how_pattern_not
    }

/** Several of a line's values: any is enough. */
@Composable
internal fun either(values: List<String>): String = values.joinToString(" ${stringResource(R.string.filters_or)} ")

/** What a filter matches, in words: "Subject invoice or receipt, Has an attachment, except From is ana@example.com". */
@Composable
internal fun matchInWords(filter: MailFilter): String {
    val ask = remember(filter) { FilterSearch.ask(filter) }
    val (exceptions, wanted) = ask.lines.partition { it.isException }
    val or = " ${stringResource(R.string.filters_or)} "
    val matches = wanted.map { inWords(it) }.joinToString(if (ask.any) or else ", ")
    if (exceptions.isEmpty()) return matches
    val left = exceptions.map { inWords(it) }.joinToString(or)
    return if (matches.isEmpty()) stringResource(R.string.filters_all_but, left) else stringResource(R.string.filters_but, matches, left)
}

@Composable
private fun inWords(line: FilterLine): String {
    val label = stringResource(line.field.label(line.how))
    return when {
        line.field == FilterField.Words -> if (line.how.isNot) "$label ${either(line.values)}" else either(line.values)
        line.field == FilterField.Attachment -> label
        line.how == RuleHow.HAS -> "$label ${either(line.values)}"
        else -> "$label ${stringResource(line.how.label)} ${either(line.values)}"
    }
}

/** What a filter does: "Skip the inbox, label Finance"; empty when all of it was for a label that is gone. */
@Composable
internal fun actionsInWords(filter: MailFilter, labels: List<MailLabel>, hasLabels: Boolean): String {
    val names = labels.associate { it.id to it.name }
    val does = buildList {
        if (filter.trash) add(stringResource(R.string.filters_does_trash))
        // On an account with labels, moving is a label and out of the inbox.
        if (!filter.trash && (filter.archive || (hasLabels && filter.moveTo != null))) add(stringResource(R.string.filters_does_archive))
        if (filter.markRead) add(stringResource(R.string.filters_does_read))
        if (filter.star) add(stringResource(R.string.filters_does_star))
        val places = (filter.labelIds + listOfNotNull(filter.moveTo)).distinct().mapNotNull(names::get)
        if (!filter.trash) for (name in places) add(stringResource(if (hasLabels) R.string.filters_does_label else R.string.filters_does_move, name))
    }
    return does.joinToString(", ").replaceFirstChar { it.titlecase() }
}
