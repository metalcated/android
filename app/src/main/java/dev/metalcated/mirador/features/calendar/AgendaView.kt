package dev.metalcated.mirador.features.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.model.CalendarState
import dev.metalcated.mirador.model.id
import java.time.LocalDate

/** What is planned from the day in front on, day by day; "Show later events" at its end reads on. */
@Composable
internal fun AgendaView(calendar: CalendarState, clock: CalendarClock, bottomInset: Dp, onOpen: (EventRow) -> Unit, onLater: () -> Unit) {
    val colors = MiradorTheme.colors
    val last = calendar.day.plusDays(calendar.agendaDays - 1)
    val days = calendar.events.keys.filter { it in calendar.day..last }.sorted()
    val list = rememberLazyListState()
    // Another day in front starts at its top.
    LaunchedEffect(calendar.day) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = bottomInset)) {
        if (days.isEmpty() && calendar.loaded != null) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.calendar_agenda_empty, clock.monthDay(calendar.day)),
                    style = MiradorTextStyle.Subhead.style, color = colors.textTertiary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        }
        for (day in days) {
            item(key = "day-$day") { DayHeader(day, calendar.today, clock) }
            items(calendar.on(day), key = { "$day-${it.id}" }) { event -> EventLine(event, day, clock) { onOpen(event) } }
        }
        if (calendar.loaded != null) {
            item(key = "later") {
                TextButton(onLater, Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.calendar_later_events), style = MiradorTextStyle.SubheadMedium.style, color = colors.accent)
                }
            }
        }
    }
}

/** The events of one day, under the phone's month. */
@Composable
internal fun DayList(calendar: CalendarState, day: LocalDate, clock: CalendarClock, bottomInset: Dp, modifier: Modifier, onOpen: (EventRow) -> Unit) {
    val events = calendar.on(day)
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = bottomInset)) {
        item(key = "head") { DayHeader(day, calendar.today, clock) }
        if (events.isEmpty() && calendar.loaded != null) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.calendar_day_empty),
                    style = MiradorTextStyle.Subhead.style, color = MiradorTheme.colors.textTertiary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
        items(events, key = EventRow::id) { event -> EventLine(event, day, clock) { onOpen(event) } }
    }
}

/** "TODAY · THURSDAY, NOVEMBER 5". */
@Composable
private fun DayHeader(day: LocalDate, today: LocalDate, clock: CalendarClock) {
    val near = when (day) {
        today -> stringResource(R.string.calendar_today)
        today.plusDays(1) -> stringResource(R.string.calendar_tomorrow)
        else -> null
    }
    Text(
        listOfNotNull(near, clock.day(day)).joinToString(" · ").uppercase(clock.locale),
        style = MiradorTextStyle.Overline.style,
        color = if (day == today) MiradorTheme.colors.accent else MiradorTheme.colors.textTertiary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp).semantics { heading() },
    )
}

/** An event in a list: its calendar's colour, its title, and when (with its day in Search, [showsDay]) and where it is. */
@Composable
internal fun EventLine(event: EventRow, day: LocalDate, clock: CalendarClock, showsDay: Boolean = false, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .rowHeight()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(event.tint.copy(alpha = if (event.isDim) 0.4f else 1f)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                event.titleShown(),
                style = MiradorTextStyle.BodyMedium.style.struck(event), color = if (event.isDim) colors.textTertiary else colors.textPrimary,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val time = if (showsDay) whenText(clock.context, event.startsAtMs, event.endsAtMs, event.firstDay != null, short = true) else event.timeOn(day, clock)
            Text(
                listOf(time, event.place).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MiradorTextStyle.Subhead.style, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (event.occurrence != null) Icon(MiradorIcon.Reload, size = 14.dp, tint = colors.textFaint)
        if (event.waits) {
            val waits = stringResource(R.string.calendar_waits)
            Icon(MiradorIcon.Upload, Modifier.semantics { contentDescription = waits }, size = 14.dp, tint = colors.textTertiary)
        }
    }
}
