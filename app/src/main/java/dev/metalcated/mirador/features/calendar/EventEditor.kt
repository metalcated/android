package dev.metalcated.mirador.features.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.CalendarOrigin
import dev.metalcated.mirador.core.EventPrivacy
import dev.metalcated.mirador.core.EventRule
import dev.metalcated.mirador.core.EventScope
import dev.metalcated.mirador.core.RuleFrequency
import dev.metalcated.mirador.core.RuleWeekday
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowValue
import dev.metalcated.mirador.design.MenuRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.NoticeRow
import dev.metalcated.mirador.design.ToggleRow
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.EventForm
import dev.metalcated.mirador.model.saveEvent
import java.time.DayOfWeek
import java.time.LocalDate

/** An event being written or changed (desktop: `editor.rs`). Saving asks which of a series it is for, and before its guests are told. */
@Composable
internal fun EventEditor(model: AppModel, state: AppState, form: EventForm, clock: CalendarClock, close: () -> Unit) {
    val colors = MiradorTheme.colors
    val draft = form.draft
    val calendar = state.calendar.calendar(form.calendarId)
    val source = calendar?.let { state.calendar.source(it.sourceId) }
    var asksScope by remember { mutableStateOf(false) }
    var tells by remember { mutableStateOf<EventScope?>(null) }
    val title = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (form.isNew && draft.title.isEmpty()) title.requestFocus() }

    fun save(scope: EventScope) {
        if (form.tellsGuests) tells = scope else model.saveEvent(form, scope)
    }

    Column(Modifier.fillMaxSize()) {
        SheetBar(stringResource(if (form.isNew) R.string.calendar_new_event else R.string.calendar_edit_event), close) {
            TextButton(
                onClick = { if (form.check()) form.scopes.singleOrNull()?.let(::save) ?: run { asksScope = true } },
                enabled = !form.isSaving,
            ) { Text(stringResource(R.string.save), style = MiradorTextStyle.BodyMedium.style, color = colors.accent) }
        }
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            form.refusal?.let { why -> GroupCard { NoticeRow(MiradorIcon.Alert, colors.accentRose, why.text()) } }
            GroupCard {
                PlainField(
                    draft.title, { text -> form.change { it.copy(title = text) } }, stringResource(R.string.calendar_title), stringResource(R.string.calendar_title_hint),
                    style = MiradorTextStyle.Headline.style, divider = false, fieldModifier = Modifier.focusRequester(title),
                )
            }
            Times(form, clock)
            Repeats(form, clock)
            GroupCard {
                val choices = state.calendar.calendars.filter { it.writable }
                MenuRow(
                    stringResource(R.string.calendar_calendar), form.calendarId,
                    choices.map { it.id to it.name.ifEmpty { stringResource(R.string.calendar_unnamed) } },
                    { form.calendarId = it },
                    icon = MiradorIcon.Calendar, divider = false,
                )
                PlainField(
                    draft.place, { text -> form.change { it.copy(place = text) } }, stringResource(R.string.calendar_place), stringResource(R.string.calendar_place_hint), icon = MiradorIcon.House,
                )
                PlainField(
                    draft.link, { text -> form.change { it.copy(link = text) } }, stringResource(R.string.calendar_event_link), stringResource(R.string.calendar_link_hint), icon = MiradorIcon.Link,
                    keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                )
            }
            Reminders(form, clock, onlyOne = source?.oneReminder == true)
            // A calendar only here has no server to ask anyone: guests can still be listed.
            Guests(form, sends = source?.sendsInvitations == true)
            GroupCard {
                PlainField(
                    draft.notes, { text -> form.change { it.copy(notes = text) } }, stringResource(R.string.calendar_notes), stringResource(R.string.calendar_notes_hint),
                    icon = MiradorIcon.FileText, divider = false, isLong = true,
                )
            }
            GroupCard {
                MenuRow(
                    stringResource(R.string.calendar_shows_as), draft.free,
                    listOf(false to stringResource(R.string.calendar_busy), true to stringResource(R.string.calendar_free)),
                    { free -> form.change { it.copy(free = free) } }, icon = MiradorIcon.Briefcase, divider = false,
                )
                if (source?.origin != CalendarOrigin.Device) {
                    MenuRow(
                        stringResource(R.string.calendar_privacy), draft.privacy,
                        listOf(
                            EventPrivacy.PUBLIC to stringResource(R.string.calendar_public),
                            EventPrivacy.PRIVATE to stringResource(R.string.calendar_private),
                            EventPrivacy.CONFIDENTIAL to stringResource(R.string.calendar_confidential),
                        ),
                        { privacy -> form.change { it.copy(privacy = privacy) } }, icon = MiradorIcon.Lock,
                    )
                }
            }
        }
    }
    if (asksScope) {
        ScopeDialog(stringResource(R.string.calendar_series_edit), form.scopes, null, {
            asksScope = false
            save(it)
        }) { asksScope = false }
    }
    tells?.let { scope ->
        AskDialog(
            title = stringResource(R.string.calendar_guests_title),
            text = stringResource(R.string.calendar_guests_told),
            confirm = stringResource(R.string.calendar_guests_save),
            onConfirm = {
                tells = null
                model.saveEvent(form, scope)
            },
            onDismiss = { tells = null },
        )
    }
}

// When

@Composable
private fun Times(form: EventForm, clock: CalendarClock) {
    val draft = form.draft
    var picking by remember { mutableStateOf<Picking?>(null) }
    val isWrong = form.end < form.start || draft.allDay && form.end.toLocalDate() < form.startDay
    val starts = stringResource(R.string.calendar_starts)
    val ends = stringResource(R.string.calendar_ends)
    GroupCard {
        ToggleRow(stringResource(R.string.calendar_all_day), draft.allDay, { form.setAllDay(it) }, icon = MiradorIcon.Sun, divider = false)
        MomentRow(starts) {
            PickButton(clock.shortDay(form.startDay), starts) { picking = Picking.StartDay }
            if (!draft.allDay) PickButton(clock.time(form.start.toLocalTime()), starts) { picking = Picking.StartTime }
        }
        MomentRow(ends) {
            PickButton(clock.shortDay(form.end.toLocalDate()), ends, isWrong) { picking = Picking.EndDay }
            if (!draft.allDay) PickButton(clock.time(form.end.toLocalTime()), ends, isWrong) { picking = Picking.EndTime }
        }
        if (!draft.allDay) {
            ListRow(stringResource(R.string.calendar_zone), icon = MiradorIcon.Clock, onClick = { picking = Picking.Zone }) {
                ListRowValue(draft.zone?.let(::zoneCity) ?: stringResource(R.string.calendar_zone_floating))
            }
        }
    }
    val done = { picking = null }
    when (picking) {
        null -> Unit
        Picking.StartDay -> DayDialog(form.startDay, { form.startsOn(it) }, done)
        Picking.EndDay -> DayDialog(form.end.toLocalDate(), { form.endsOn(it) }, done)
        Picking.StartTime -> TimeDialog(form.start.toLocalTime(), clock, { form.startsAt(it) }, done)
        Picking.EndTime -> TimeDialog(form.end.toLocalTime(), clock, { form.endsAt(it) }, done)
        // The end is on the same clock, unless it had one of its own.
        Picking.Zone -> ZoneDialog(draft.zone, clock, { zone -> form.change { it.copy(zone = zone, endZone = if (it.endZone == it.zone) zone else it.endZone) } }, done)
    }
}

private enum class Picking { StartDay, StartTime, EndDay, EndTime, Zone }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MomentRow(title: String, content: @Composable () -> Unit) {
    val colors = MiradorTheme.colors
    HorizontalDivider(color = colors.borderSubtle)
    Row(
        Modifier.fillMaxWidth().rowHeight().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MiradorTextStyle.Body.style, color = colors.textPrimary)
        // The time goes under the day where they do not fit side by side.
        FlowRow(
            Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { content() }
    }
}

// How often

@Composable
private fun Repeats(form: EventForm, clock: CalendarClock) {
    val rule = form.draft.rule
    val start = form.startDay
    val choices = form.ruleChoices
    var isCustom by rememberSaveable { mutableStateOf(rule != null && !rule.custom && choices.none { it.isLike(rule) }) }
    var open by remember { mutableStateOf(false) }
    GroupCard {
        Box {
            ListRow(stringResource(R.string.calendar_repeat), icon = MiradorIcon.Reload, divider = false, onClick = { open = true }) {
                Text(
                    if (rule == null) stringResource(R.string.calendar_repeat_never) else ruleText(rule, start, clock),
                    style = MiradorTextStyle.Subhead.style, color = MiradorTheme.colors.textTertiary, textAlign = TextAlign.End,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                )
            }
            Box(Modifier.align(Alignment.BottomEnd)) {
                DropdownMenu(open, { open = false }, containerColor = MiradorTheme.colors.surfaceRaised) {
                    fun pick(chosen: EventRule?) {
                        open = false
                        isCustom = false
                        form.repeats(chosen)
                    }
                    PickItem(stringResource(R.string.calendar_repeat_never), rule == null) { pick(null) }
                    for (choice in choices) PickItem(ruleText(choice, start, clock), !isCustom && rule != null && choice.isLike(rule)) { pick(choice) }
                    PickItem(stringResource(R.string.calendar_repeat_custom), isCustom) {
                        open = false
                        isCustom = true
                        if (rule == null || rule.custom) form.repeats(choices.firstOrNull { it.frequency == RuleFrequency.WEEKLY } ?: choices.firstOrNull())
                    }
                }
            }
        }
        if (rule != null && isCustom && !rule.custom) CustomRule(form, rule, clock)
        if (rule != null) RuleEnd(form, rule, clock)
    }
}

/** The same rule but for how it ends. */
private fun EventRule.isLike(other: EventRule): Boolean =
    frequency == other.frequency && interval == other.interval && weekdays.toSet() == other.weekdays.toSet() && custom == other.custom

@Composable
internal fun PickItem(title: String, isPicked: Boolean, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    DropdownMenuItem(
        text = { Text(title, style = MiradorTextStyle.Body.style, color = if (isPicked) colors.accent else colors.textPrimary) },
        trailingIcon = if (isPicked) ({ Icon(MiradorIcon.Check, tint = colors.accent) }) else null,
        onClick = onClick,
    )
}

@Composable
private fun CustomRule(form: EventForm, rule: EventRule, clock: CalendarClock) {
    val start = form.startDay
    val every = rule.interval.toInt().coerceAtLeast(1)
    fun units(frequency: RuleFrequency) = when (frequency) {
        RuleFrequency.DAILY -> R.plurals.calendar_unit_days
        RuleFrequency.WEEKLY -> R.plurals.calendar_unit_weeks
        RuleFrequency.MONTHLY -> R.plurals.calendar_unit_months
        RuleFrequency.YEARLY -> R.plurals.calendar_unit_years
    }
    Counter(stringResource(R.string.calendar_every), every, 1..99, { n -> form.repeats(rule.copy(interval = n.toUInt(), text = "")) }) {
        UnitMenu(rule.frequency, RuleFrequency.entries.map { it to pluralStringResource(units(it), every) }) { frequency ->
            if (frequency != rule.frequency) form.repeats(rule.copy(frequency = frequency, weekdays = emptyList(), text = ""))
        }
    }
    when (rule.frequency) {
        RuleFrequency.WEEKLY -> Weekdays(form, rule, clock)
        RuleFrequency.MONTHLY -> {
            val nth = RuleWeekday(start.dayOfWeek.value.toUByte(), (start.dayOfMonth - 1) / 7 + 1)
            val last = RuleWeekday(start.dayOfWeek.value.toUByte(), -1)
            val ways = listOfNotNull(null, nth.takeIf { it.which <= 4 }, last.takeIf { start.plusDays(7).month != start.month })
            MenuRow(
                stringResource(R.string.calendar_monthly), rule.weekdays.firstOrNull(),
                (listOf<RuleWeekday?>(null) + ways).distinct().map { way ->
                    way to if (way == null) stringResource(R.string.calendar_monthly_day, start.dayOfMonth.toString())
                    else stringResource(R.string.calendar_monthly_on, whichText(way, clock).orEmpty())
                },
                { way -> form.repeats(rule.copy(weekdays = listOfNotNull(way), text = "")) },
            )
        }
        else -> Unit
    }
}

@Composable
private fun Weekdays(form: EventForm, rule: EventRule, clock: CalendarClock) {
    val colors = MiradorTheme.colors
    val picked = rule.weekdays.map { it.weekday.toInt() }.ifEmpty { listOf(form.startDay.dayOfWeek.value) }
    HorizontalDivider(color = colors.borderSubtle)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        for (day in clock.weekdays) WeekdayDot(day, day.value in picked, clock) { form.toggle(day.value) }
    }
}

@Composable
private fun WeekdayDot(day: DayOfWeek, isOn: Boolean, clock: CalendarClock, onToggle: () -> Unit) {
    val colors = MiradorTheme.colors
    val name = clock.weekday(day)
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (isOn) colors.accent else colors.surfaceHover)
            .toggleable(isOn, role = Role.Checkbox) { onToggle() }
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { Text(clock.narrowWeekday(day), style = MiradorTextStyle.SubheadMedium.style, color = if (isOn) colors.onAccent else colors.textSecondary) }
}

private enum class Ending { Never, On, After }

@Composable
private fun RuleEnd(form: EventForm, rule: EventRule, clock: CalendarClock) {
    val start = form.startDay
    val until = rule.until?.let(LocalDate::parse)
    val count = rule.count?.toInt()
    var picking by remember { mutableStateOf(false) }
    val ending = if (until != null) Ending.On else if (count != null) Ending.After else Ending.Never
    MenuRow(
        stringResource(R.string.calendar_series_ends), ending,
        listOf(
            Ending.Never to stringResource(R.string.calendar_ends_never),
            Ending.On to stringResource(R.string.calendar_ends_on),
            Ending.After to stringResource(R.string.calendar_ends_after),
        ),
        {
            form.repeats(
                when (it) {
                    Ending.Never -> rule.copy(until = null, count = null)
                    Ending.On -> rule.copy(until = (until ?: start.plusMonths(1)).toString(), count = null)
                    Ending.After -> rule.copy(until = null, count = (count ?: 10).toUInt())
                },
            )
        },
    )
    if (until != null) {
        MomentRow(stringResource(R.string.calendar_ends_day)) {
            PickButton(clock.dayInYear(until), stringResource(R.string.calendar_ends_day), isWrong = until < start) { picking = true }
        }
        if (picking) DayDialog(until, { form.repeats(rule.copy(until = it.toString())) }) { picking = false }
    }
    if (count != null) Counter(stringResource(R.string.calendar_ends_times), count, 1..999, { form.repeats(rule.copy(count = it.toUInt())) })
}

/** A number typed, or changed by one. */
@Composable
private fun Counter(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit, unit: (@Composable () -> Unit)? = null) {
    val colors = MiradorTheme.colors
    HorizontalDivider(color = colors.borderSubtle)
    Row(
        Modifier.fillMaxWidth().rowHeight().padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MiradorTextStyle.Body.style, color = colors.textPrimary, modifier = Modifier.weight(1f))
        var typed by remember(value) { mutableStateOf(value.toString()) }
        BasicTextField(
            typed,
            { text ->
                typed = text.filter(Char::isDigit).take(3)
                typed.toIntOrNull()?.takeIf { it in range }?.let(onChange)
            },
            singleLine = true,
            textStyle = MiradorTextStyle.BodyMedium.style.copy(color = colors.textPrimary, textAlign = TextAlign.End),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.size(48.dp, 28.dp).semantics { contentDescription = title },
        )
        unit?.invoke()
        Step(MiradorIcon.Down, stringResource(R.string.calendar_less), value > range.first) { onChange(value - 1) }
        Step(MiradorIcon.Up, stringResource(R.string.calendar_more_times), value < range.last) { onChange(value + 1) }
    }
}

/** What a custom rule counts in, in its own row: "week", picked from a menu under it. */
@Composable
private fun UnitMenu(frequency: RuleFrequency, units: List<Pair<RuleFrequency, String>>, onSelect: (RuleFrequency) -> Unit) {
    val colors = MiradorTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.DropdownList) { open = true }.rowHeight().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(units.first { it.first == frequency }.second, style = MiradorTextStyle.Body.style, color = colors.textSecondary)
            Icon(MiradorIcon.UpDown, size = 16.dp, tint = colors.textFaint)
        }
        DropdownMenu(open, { open = false }, containerColor = colors.surfaceRaised) {
            for ((unit, name) in units) PickItem(name, unit == frequency) {
                open = false
                onSelect(unit)
            }
        }
    }
}

@Composable
private fun Step(icon: MiradorIcon, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, size = 18.dp, tint = if (enabled) MiradorTheme.colors.accent else MiradorTheme.colors.textFaint) }
}

// Reminders and guests

@Composable
private fun Reminders(form: EventForm, clock: CalendarClock, onlyOne: Boolean) {
    val draft = form.draft
    var open by remember { mutableStateOf(false) }
    GroupCard {
        draft.reminders.forEachIndexed { index, minutes ->
            RemovableRow(alarmText(minutes, draft.allDay, clock), icon = MiradorIcon.Bell, divider = index > 0) { form.forget(minutes) }
        }
        Box {
            ListRow(
                stringResource(if (onlyOne && draft.reminders.isNotEmpty()) R.string.calendar_change_reminder else R.string.calendar_add_reminder),
                icon = if (draft.reminders.isEmpty()) MiradorIcon.Bell else MiradorIcon.Plus,
                divider = draft.reminders.isNotEmpty(),
                titleColor = MiradorTheme.colors.accent,
                onClick = { open = true },
            )
            DropdownMenu(open, { open = false }, containerColor = MiradorTheme.colors.surfaceRaised) {
                for (minutes in if (draft.allDay) wholeDayAlarmChoices else alarmChoices) {
                    if (minutes in draft.reminders) continue
                    PickItem(alarmText(minutes, draft.allDay, clock), false) {
                        open = false
                        form.remind(minutes, onlyOne)
                    }
                }
            }
        }
    }
}

@Composable
private fun Guests(form: EventForm, sends: Boolean) {
    val guests = form.draft.guests
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GroupCard {
            guests.forEachIndexed { index, guest -> RemovableRow(guest.shown, icon = MiradorIcon.User, divider = index > 0) { form.takeAway(guest) } }
            PlainField(
                form.typingGuest, { form.typingGuest = it }, stringResource(R.string.calendar_guests), stringResource(R.string.calendar_guest_hint),
                icon = MiradorIcon.Users, divider = guests.isNotEmpty(),
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                actions = KeyboardActions(onDone = { form.addTypedGuest() }),
            )
        }
        if (guests.isNotEmpty() || form.typingGuest.isNotBlank()) {
            GroupFootnote(stringResource(if (sends) R.string.calendar_guests_sent else R.string.calendar_guests_not_sent))
        }
    }
}

/** A guest or a reminder, with the button that takes it away. */
@Composable
private fun RemovableRow(title: String, icon: MiradorIcon, divider: Boolean, onRemove: () -> Unit) {
    val colors = MiradorTheme.colors
    val label = stringResource(R.string.calendar_take_away, title)
    if (divider) HorizontalDivider(color = colors.borderSubtle)
    Row(
        Modifier.fillMaxWidth().rowHeight().padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, tint = colors.accent)
        Text(title, style = MiradorTextStyle.Body.style, color = colors.textPrimary, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRemove).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Icon(MiradorIcon.X, size = 16.dp, tint = colors.textTertiary) }
    }
}

/** A field that is only its text, over the hint that says what goes in it. */
@Composable
internal fun PlainField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    hint: String,
    icon: MiradorIcon? = null,
    divider: Boolean = true,
    isLong: Boolean = false,
    style: TextStyle = MiradorTextStyle.Body.style,
    keyboard: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    actions: KeyboardActions = KeyboardActions.Default,
    fieldModifier: Modifier = Modifier,
) {
    val colors = MiradorTheme.colors
    if (divider) HorizontalDivider(color = colors.borderSubtle)
    Row(
        Modifier.fillMaxWidth().rowHeight().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top,
    ) {
        if (icon != null) Icon(icon, Modifier.padding(top = 2.dp), tint = colors.accent)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, style = style, color = colors.textFaint)
            BasicTextField(
                value, onChange,
                singleLine = !isLong,
                textStyle = style.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = keyboard,
                keyboardActions = actions,
                modifier = fieldModifier.fillMaxWidth().then(if (isLong) Modifier.heightIn(min = 72.dp) else Modifier).semantics { contentDescription = label },
            )
        }
    }
}
