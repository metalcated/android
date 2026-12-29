package dev.metalcated.mirador.features.calendar

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EventAnswer
import dev.metalcated.mirador.core.EventDetails
import dev.metalcated.mirador.core.EventGuest
import dev.metalcated.mirador.core.EventPerson
import dev.metalcated.mirador.core.EventPrivacy
import dev.metalcated.mirador.core.EventScope
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.features.thread.web.MailNavigation
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.CalendarSheet
import dev.metalcated.mirador.model.answerEvent
import dev.metalcated.mirador.model.days
import dev.metalcated.mirador.model.deleteEvent
import dev.metalcated.mirador.model.duplicateEvent
import dev.metalcated.mirador.model.editEvent
import dev.metalcated.mirador.model.isAllDay
import dev.metalcated.mirador.model.writeToGuests

/** An event (desktop: `popup.rs`): when and where it is, who comes, and what can be done with it. */
@Composable
internal fun EventPage(model: AppModel, state: AppState, sheet: CalendarSheet.Event, clock: CalendarClock, close: () -> Unit) {
    val colors = MiradorTheme.colors
    val context = LocalContext.current
    val row = sheet.row
    val details = sheet.details
    val calendar = state.calendar.calendar(row.key.calendarId)
    var deleting by remember { mutableStateOf(false) }
    var answering by remember { mutableStateOf<EventAnswer?>(null) }
    Column(Modifier.fillMaxSize()) {
        SheetBar(stringResource(R.string.calendar_event), close) {
            if (details == null) return@SheetBar
            if (row.writable) GlassIconButton(MiradorIcon.Pencil, stringResource(R.string.calendar_edit), { model.editEvent(row) })
            More(
                onDuplicate = { model.duplicateEvent(row) },
                onWrite = { model.writeToGuests(sheet) }.takeIf { details.guests.any { !it.isMe } },
                onDelete = { deleting = true }.takeIf { row.writable },
            )
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                row.titleShown(),
                style = MiradorTextStyle.Subject.style.struck(row), color = colors.textPrimary,
                modifier = Modifier.padding(top = 4.dp).semantics { heading() },
            )
            if (row.cancelled) Text(stringResource(R.string.calendar_cancelled), style = MiradorTextStyle.SubheadMedium.style, color = colors.accentRose)
            GroupCard {
                Fact(MiradorIcon.Clock, divider = false) {
                    Text(whenText(context, row.startsAtMs, row.endsAtMs, row.isAllDay), style = MiradorTextStyle.Body.style, color = colors.textPrimary)
                    if (row.isAllDay) Quiet(stringResource(R.string.calendar_all_day))
                    details?.rule?.let { Quiet(ruleText(it, row.days().start, clock)) }
                    details?.zone?.let { Quiet(stringResource(R.string.calendar_other_zone, it)) }
                }
                if (row.place.isNotEmpty()) {
                    // A place that is a link opens as one; any other in the phone's maps.
                    Fact(MiradorIcon.House, onClick = { openPlace(context, row.place) }) {
                        Text(row.place, style = MiradorTextStyle.Body.style, color = colors.textPrimary)
                    }
                }
                if (details != null && details.link.isNotEmpty() && details.link != details.join) {
                    Fact(MiradorIcon.Link, onClick = { openLink(context, details.link) }) {
                        Text(details.link, style = MiradorTextStyle.Subhead.style, color = colors.accent, maxLines = 2)
                    }
                }
                if (calendar != null) {
                    Fact(MiradorIcon.Calendar, tint = calendarColor(calendar.color)) {
                        Text(calendar.name.ifEmpty { stringResource(R.string.calendar_unnamed) }, style = MiradorTextStyle.Body.style, color = colors.textPrimary)
                        val source = state.calendar.source(calendar.sourceId)
                        if (source != null && source.title() != calendar.name) Quiet(source.title())
                        if (row.waits) Quiet(stringResource(R.string.calendar_waits))
                    }
                }
                if (details != null) Reminders(details, clock)
            }
            details?.join?.let { link -> PrimaryButton(stringResource(R.string.calendar_join), { openLink(context, link) }) }
            if (row.answer != null && row.writable && !row.cancelled && details != null) {
                Answers(row.answer!!, details) { answer ->
                    if (row.occurrence != null) answering = answer else model.answerEvent(row, answer, all = true, subject = replySubject(context))
                }
            }
            if (details == null) return@Column
            if (details.guests.isNotEmpty() || details.organizer != null) Guests(details)
            if (details.notes.isNotBlank()) {
                GroupCard {
                    Fact(MiradorIcon.FileText, divider = false) {
                        SelectionContainer { Text(details.notes.trim(), style = MiradorTextStyle.Subhead.style, color = colors.textPrimary) }
                    }
                }
            }
        }
    }
    val told = if (details?.guestsTold == true && details.guests.any { !it.isMe }) stringResource(R.string.calendar_guests_cancelled) else null
    if (deleting && row.occurrence != null) {
        ScopeDialog(stringResource(R.string.calendar_series_delete), EventScope.entries, told, {
            deleting = false
            model.deleteEvent(row, it)
        }) { deleting = false }
    } else if (deleting) {
        AskDialog(
            title = stringResource(R.string.calendar_delete_title, row.titleShown()),
            text = told,
            confirm = stringResource(R.string.calendar_delete),
            isDestructive = true,
            onConfirm = {
                deleting = false
                model.deleteEvent(row, EventScope.ALL)
            },
            onDismiss = { deleting = false },
        )
    }
    answering?.let { answer ->
        ScopeDialog(stringResource(R.string.calendar_series_answer), listOf(EventScope.ONE, EventScope.ALL), null, {
            answering = null
            model.answerEvent(row, answer, all = it == EventScope.ALL, subject = replySubject(context))
        }) { answering = null }
    }
}

@Composable
private fun More(onDuplicate: () -> Unit, onWrite: (() -> Unit)?, onDelete: (() -> Unit)?) {
    val colors = MiradorTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        GlassIconButton(MiradorIcon.More, stringResource(R.string.more), { open = true })
        DropdownMenu(open, { open = false }, containerColor = colors.surfaceRaised) {
            MenuItem(MiradorIcon.Copy, stringResource(R.string.calendar_duplicate)) { open = false; onDuplicate() }
            if (onWrite != null) MenuItem(MiradorIcon.Mail, stringResource(R.string.calendar_write_guests)) { open = false; onWrite() }
            if (onDelete != null) MenuItem(MiradorIcon.Trash, stringResource(R.string.calendar_delete), colors.accentRose) { open = false; onDelete() }
        }
    }
}

/** A calendar menu's item: its glyph and what it does. */
@Composable
internal fun MenuItem(icon: MiradorIcon, title: String, tint: Color = MiradorTheme.colors.textPrimary, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(title, style = MiradorTextStyle.Body.style, color = tint) },
        leadingIcon = { Icon(icon, tint = tint) },
        onClick = onClick,
    )
}

/** A line of an event: its glyph, then what it says; tapped where it opens something. */
@Composable
internal fun Fact(icon: MiradorIcon, divider: Boolean = true, tint: Color = MiradorTheme.colors.textSecondary, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    if (divider) HorizontalDivider(color = MiradorTheme.colors.borderSubtle)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {}
            .rowHeight()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, Modifier.padding(top = 2.dp), tint = tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
    }
}

@Composable
internal fun Quiet(text: String) = Text(text, style = MiradorTextStyle.Subhead.style, color = MiradorTheme.colors.textSecondary)

@Composable
private fun Reminders(details: EventDetails, clock: CalendarClock) {
    val shown = details.reminders.map { alarmText(it, details.row.isAllDay, clock) }
    val lines = shown + listOfNotNull(
        when (details.privacy) {
            EventPrivacy.PUBLIC -> null
            EventPrivacy.PRIVATE -> stringResource(R.string.calendar_private)
            EventPrivacy.CONFIDENTIAL -> stringResource(R.string.calendar_confidential)
        },
        if (details.row.free) stringResource(R.string.calendar_free) else null,
    )
    if (shown.isNotEmpty()) Fact(MiradorIcon.Bell) { for (line in shown) Text(line, style = MiradorTextStyle.Body.style, color = MiradorTheme.colors.textPrimary) }
    val rest = lines.drop(shown.size) + details.categories
    if (rest.isNotEmpty()) Fact(MiradorIcon.Info) { Quiet(rest.joinToString(" · ")) }
}

/** Accept, Maybe and Decline, the one given filled, and who hears of it. */
@Composable
private fun Answers(answer: EventAnswer, details: EventDetails, onAnswer: (EventAnswer) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AnswerButtons(answer, onAnswer)
        details.organizer?.let { AnswerNote(it, details.serverTells) }
    }
}

@Composable
internal fun AnswerButtons(answer: EventAnswer, onAnswer: (EventAnswer) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AnswerButton(MiradorIcon.Check, stringResource(R.string.calendar_accept), answer == EventAnswer.YES) { onAnswer(EventAnswer.YES) }
        AnswerButton(MiradorIcon.Clock, stringResource(R.string.calendar_maybe), answer == EventAnswer.MAYBE) { onAnswer(EventAnswer.MAYBE) }
        AnswerButton(MiradorIcon.X, stringResource(R.string.calendar_decline), answer == EventAnswer.NO) { onAnswer(EventAnswer.NO) }
    }
}

@Composable
internal fun AnswerNote(organizer: EventPerson, serverTells: Boolean) =
    GroupFootnote(stringResource(if (serverTells) R.string.calendar_answer_told else R.string.calendar_answer_email, organizer.shown))

@Composable
private fun RowScope.AnswerButton(icon: MiradorIcon, title: String, isPicked: Boolean, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    val tint = if (isPicked) colors.onAccent else colors.textPrimary
    Surface(
        onClick = onClick,
        modifier = Modifier.weight(1f).semantics { this[SemanticsProperties.Selected] = isPicked },
        shape = RoundedCornerShape(14.dp),
        color = if (isPicked) colors.accent else colors.surfaceHover,
        contentColor = tint,
    ) {
        Row(
            Modifier.rowHeight().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, size = 16.dp, tint = tint)
            Text(title, style = MiradorTextStyle.SubheadMedium.style, color = tint, maxLines = 1)
        }
    }
}

@Composable
private fun Guests(details: EventDetails) {
    GroupCard {
        val organizer = details.organizer
        if (organizer != null) {
            Fact(MiradorIcon.User, divider = false) {
                Text(organizer.shown, style = MiradorTextStyle.Body.style, color = MiradorTheme.colors.textPrimary)
                Quiet(stringResource(R.string.calendar_organizer))
            }
        }
        val guests = details.guests.filterNot { it.person.email.equals(organizer?.email, ignoreCase = true) }
        guests.forEachIndexed { index, guest -> Guest(guest, divider = organizer != null || index > 0) }
    }
}

@Composable
private fun Guest(guest: EventGuest, divider: Boolean) {
    val colors = MiradorTheme.colors
    val (icon, tint) = when (guest.answer) {
        EventAnswer.YES -> MiradorIcon.Check to colors.accentMint
        EventAnswer.NO -> MiradorIcon.X to colors.accentRose
        EventAnswer.MAYBE -> MiradorIcon.Clock to colors.accentAmber
        EventAnswer.NONE -> MiradorIcon.User to colors.textTertiary
    }
    Fact(icon, divider, tint) {
        Text(guest.person.shown, style = MiradorTextStyle.Body.style, color = colors.textPrimary)
        Quiet(listOfNotNull(guest.answer.text(), if (guest.optional) stringResource(R.string.calendar_optional) else null).joinToString(" · "))
    }
}

internal val EventPerson.shown: String get() = name?.takeIf { it.isNotBlank() } ?: email

/** A link of an event in the browser: only http and https ones. */
internal fun openLink(context: Context, url: String) {
    if (!MailNavigation.leavesApp(url) || url.startsWith("mailto:", ignoreCase = true)) return
    start(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
}

private fun openPlace(context: Context, place: String) {
    if (place.startsWith("https://", ignoreCase = true) || place.startsWith("http://", ignoreCase = true)) openLink(context, place.substringBefore(' '))
    else start(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))))
}

private fun start(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No app on this phone for it.
    }
}
