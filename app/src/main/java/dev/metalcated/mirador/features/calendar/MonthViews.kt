package dev.metalcated.mirador.features.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EventAnswer
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.model.CalendarState
import dev.metalcated.mirador.model.LongPlace
import dev.metalcated.mirador.model.days
import dev.metalcated.mirador.model.isLong
import dev.metalcated.mirador.model.longPlaces
import java.time.LocalDate
import java.time.YearMonth

// A month: the phone's, dots under each day over the list of the one picked, and the wide one,
// the events themselves in the days.

/** The names of the days over a month's grid. */
@Composable
private fun Weekdays(clock: CalendarClock, narrow: Boolean) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).clearAndSetSemantics {}) {
        for (day in clock.weekdays) {
            Text(
                (if (narrow) clock.narrowWeekday(day) else clock.shortWeekday(day)).uppercase(clock.locale),
                style = MiradorTextStyle.Overline.style, color = MiradorTheme.colors.textTertiary,
                textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f),
            )
        }
    }
}

/** A day's number: today's on the accent, the one picked on the accent's tint. */
@Composable
internal fun DayNumber(day: LocalDate, isToday: Boolean, isPicked: Boolean, isFaint: Boolean) {
    val colors = MiradorTheme.colors
    val back = when {
        isToday -> colors.accent
        isPicked -> colors.surfaceSelected
        else -> Color.Transparent
    }
    val text = when {
        isToday -> colors.onAccent
        isPicked -> colors.accent
        isFaint -> colors.textFaint
        else -> colors.textPrimary
    }
    // As wide as the number needs at a large font size.
    Box(Modifier.sizeIn(minWidth = 32.dp, minHeight = 32.dp).background(back, CircleShape), contentAlignment = Alignment.Center) {
        Text(day.dayOfMonth.toString(), style = MiradorTextStyle.SubheadMedium.style, color = text, maxLines = 1)
    }
}

/** The phone's month: a tap picks a day, whose events the list under it shows. */
@Composable
internal fun MonthOfDots(month: YearMonth, calendar: CalendarState, clock: CalendarClock, onDay: (LocalDate) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Weekdays(clock, narrow = true)
        for (week in weeksOf(month, clock)) {
            Row(Modifier.fillMaxWidth()) {
                for (day in week) {
                    val events = calendar.on(day)
                    val spoken = pluralStringResource(R.plurals.calendar_day_events, events.size, clock.day(day), events.size)
                    val isPicked = day == calendar.day
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { onDay(day) }
                            .clearAndSetSemantics {
                                contentDescription = spoken
                                selected = isPicked
                                role = Role.Button
                                onClick { onDay(day); true }
                            }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        DayNumber(day, isToday = day == calendar.today, isPicked = isPicked, isFaint = YearMonth.from(day) != month)
                        Row(Modifier.height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (color in events.filterNot { it.cancelled }.map { it.color }.distinct().take(3)) {
                                Box(Modifier.size(5.dp).background(calendarColor(color), CircleShape))
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = MiradorTheme.colors.borderSubtle, modifier = Modifier.padding(top = 4.dp))
    }
}

/** The wide month: each day's events in it, as many as fit, and how many more. A tap on a day shows its hours; held, a new event. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WideMonth(
    month: YearMonth,
    calendar: CalendarState,
    clock: CalendarClock,
    onOpen: (EventRow) -> Unit,
    onDay: (LocalDate) -> Unit,
    onNew: (LocalDate) -> Unit,
) {
    val colors = MiradorTheme.colors
    val line = with(LocalDensity.current) { MiradorTextStyle.Caption.style.lineHeight.toDp() } + 6.dp
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp).padding(top = 6.dp)) {
        Weekdays(clock, narrow = false)
        val weeks = weeksOf(month, clock)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // A week keeps room for its number and two lines: in a low window (a phone on its side) the month scrolls.
            val head = 36.dp
            val height = maxOf(maxHeight / weeks.size, head + (line + 2.dp) * 2)
            val start = if (height * weeks.size > maxHeight) with(LocalDensity.current) { (height * weeks.indexOfFirst { calendar.day in it }.coerceAtLeast(0)).roundToPx() } else 0
            Column(Modifier.verticalScroll(rememberScrollState(start))) {
                for (week in weeks) {
                    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
                        HorizontalDivider(color = colors.borderSubtle)
                        val dayWidth = maxWidth / 7
                        // Lines of events under the number, one kept for "3 more".
                        val lines = ((maxHeight - head) / (line + 2.dp)).toInt().coerceAtLeast(1)
                        val long = longPlaces(week, calendar::on)
                        Row(Modifier.fillMaxSize()) {
                            for ((index, day) in week.withIndex()) {
                                val events = calendar.on(day)
                                val spoken = pluralStringResource(R.plurals.calendar_day_events, events.size, clock.day(day), events.size)
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .combinedClickable(role = Role.Button, onLongClick = { onNew(day) }, onClick = { onDay(day) })
                                        .semantics { contentDescription = spoken }
                                        .padding(horizontal = 2.dp, vertical = 2.dp),
                                ) {
                                    DayNumber(day, isToday = day == calendar.today, isPicked = false, isFaint = YearMonth.from(day) != month)
                                }
                            }
                        }
                        for ((index, day) in week.withIndex()) {
                            val here = long.filter { index in it.from until it.from + it.days }
                            val taken = here.associateBy { it.line }
                            val short = calendar.on(day).filterNot { it.isLong }
                            // The lines the long ones leave free, in order.
                            val free = generateSequence(0) { it + 1 }.filter { it !in taken }.take(short.size).toList()
                            val total = here.size + short.size
                            val last = maxOf(here.maxOfOrNull { it.line } ?: -1, free.lastOrNull() ?: -1)
                            val fits = if (last < lines) lines else lines - 1
                            var hidden = here.count { it.line >= fits }
                            short.forEachIndexed { at, event ->
                                if (free[at] >= fits) {
                                    hidden++
                                } else {
                                    EventBar(
                                        event, day, clock,
                                        Modifier
                                            .padding(start = dayWidth * index + 2.dp, top = head + (line + 2.dp) * free[at])
                                            .size(dayWidth - 4.dp, line),
                                        // One that goes on past midnight starts on its first day only.
                                        time = if (dayWidth >= TIMED_DAY && event.days().start == day) clock.time(event.startsAtMs) else null,
                                    ) { onOpen(event) }
                                }
                            }
                            if (hidden > 0 && total > 0) {
                                Text(
                                    stringResource(R.string.calendar_more, hidden),
                                    style = MiradorTextStyle.Caption.style, color = colors.textTertiary, maxLines = 1,
                                    modifier = Modifier
                                        .padding(start = dayWidth * index + 2.dp, top = head + (line + 2.dp) * fits)
                                        .size(dayWidth - 4.dp, line)
                                        .clickable(role = Role.Button) { onDay(day) }
                                        .padding(horizontal = 6.dp),
                                )
                            }
                        }
                        LongEvents(long, week, line, dayWidth, clock, top = head, fits = { place -> longFits(place, week, long, calendar, lines) }, onOpen = onOpen)
                    }
                }
            }
        }
    }
}

/** The narrowest day that has room for an event's time after its title. */
private val TIMED_DAY = 124.dp

/** Whether a long event's line shows: every day it is on keeps a line for what does not fit. */
private fun longFits(place: LongPlace, week: List<LocalDate>, long: List<LongPlace>, calendar: CalendarState, lines: Int): Boolean =
    (place.from until place.from + place.days).all { index ->
        val here = long.filter { index in it.from until it.from + it.days }
        val taken = here.map { it.line }.toSet()
        val short = calendar.on(week[index]).count { !it.isLong }
        val last = maxOf(here.maxOf { it.line }, generateSequence(0) { it + 1 }.filter { it !in taken }.take(short).lastOrNull() ?: -1)
        place.line < if (last < lines) lines else lines - 1
    }

/** Long events as bars over the days they are on. */
@Composable
internal fun LongEvents(
    places: List<LongPlace>,
    days: List<LocalDate>,
    line: Dp,
    dayWidth: Dp,
    clock: CalendarClock,
    top: Dp = 0.dp,
    fits: (LongPlace) -> Boolean = { true },
    onOpen: (EventRow) -> Unit,
) {
    for (place in places) {
        if (!fits(place)) continue
        EventBar(
            place.event, days[place.from], clock,
            Modifier
                .padding(start = dayWidth * place.from + 2.dp, top = top + (line + 2.dp) * place.line)
                .size(dayWidth * place.days - 4.dp, line),
            isFilled = true,
        ) { onOpen(place.event) }
    }
}

/**
 * An event on one line of a grid: its calendar's colour, its title and, for one with a [time],
 * when it starts. One not answered yet is outlined; a cancelled or declined one is struck out.
 */
@Composable
internal fun EventBar(
    event: EventRow,
    day: LocalDate,
    clock: CalendarClock,
    modifier: Modifier,
    isFilled: Boolean = false,
    time: String? = null,
    onClick: () -> Unit,
) {
    val colors = MiradorTheme.colors
    val spoken = event.spoken(day, clock)
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier
            .clip(shape)
            .then(if (isFilled) Modifier.eventBack(event, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick { onClick(); true }
            }
            .padding(horizontal = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isFilled) Box(Modifier.size(6.dp).background(event.tint, CircleShape))
        Text(
            event.titleShown(),
            style = MiradorTextStyle.Caption.style.struck(event), color = if (event.isDim) colors.textTertiary else colors.textPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = time != null),
        )
        if (time != null) Text(time, style = MiradorTextStyle.Caption.style, color = colors.textTertiary, maxLines = 1, softWrap = false)
    }
}

/** Not happening for the person: called off, or declined. */
internal val EventRow.isDim: Boolean get() = cancelled || answer == EventAnswer.NO

internal fun TextStyle.struck(event: EventRow) =
    if (event.isDim) copy(textDecoration = TextDecoration.LineThrough) else this

/** An event's ground: its colour, light enough for the text over it; only its outline while it waits for an answer. */
@Composable
internal fun Modifier.eventBack(event: EventRow, shape: RoundedCornerShape): Modifier {
    val colors = MiradorTheme.colors
    val waits = event.answer == EventAnswer.NONE
    val strength = when {
        event.isDim || event.free || waits -> 0.08f
        colors.isDark -> 0.34f
        else -> 0.2f
    }
    return background(colors.bgList, shape)
        .background(event.tint.copy(alpha = strength), shape)
        .then(if (waits) Modifier.border(1.dp, event.tint, shape) else Modifier)
}

/** At least a row's height, for what a finger taps. */
internal fun Modifier.rowHeight(): Modifier = heightIn(min = 48.dp)
