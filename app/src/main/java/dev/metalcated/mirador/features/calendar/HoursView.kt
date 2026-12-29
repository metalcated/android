package dev.metalcated.mirador.features.calendar

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.model.CalendarState
import dev.metalcated.mirador.model.DAY_MINUTES
import dev.metalcated.mirador.model.SHORTEST_MINUTES
import dev.metalcated.mirador.model.beside
import dev.metalcated.mirador.model.isLong
import dev.metalcated.mirador.model.longPlaces
import dev.metalcated.mirador.model.minutesOn
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** An hour's height, and the width kept for the hours' names. */
private val HourHeight = 56.dp
private val HoursWidth = 52.dp
/** The most lines of whole-day events before they scroll. */
private const val LONG_LINES = 4

/** The hours open where the day is: an hour before now, or at seven, with the whole of that hour's name. Once, then they stay as they are left. */
@Composable
internal fun HoursScroll(scroll: ScrollState, calendar: CalendarState) {
    var opened by rememberSaveable { mutableStateOf(false) }
    val hour = with(LocalDensity.current) { HourHeight.toPx() }
    LaunchedEffect(scroll.maxValue) {
        if (opened || scroll.maxValue == 0 || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        opened = true
        val at = if (calendar.day == calendar.today) (LocalTime.now().hour - 1).coerceIn(0, 23) else 7
        scroll.scrollTo(((at - 0.2f) * hour).toInt().coerceAtLeast(0))
    }
}

/** The hours of one, three or seven days, with what is planned in them (desktop: `grids.rs`). Held where nothing is, a new event. */
@Composable
internal fun HoursView(
    days: List<LocalDate>,
    calendar: CalendarState,
    clock: CalendarClock,
    scroll: ScrollState,
    bottomInset: Dp,
    onOpen: (EventRow) -> Unit,
    onDay: (LocalDate) -> Unit,
    onNew: (start: LocalDateTime, allDay: Boolean) -> Unit,
) {
    val colors = MiradorTheme.colors
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 4.dp)) {
            Box(Modifier.width(HoursWidth))
            for (day in days) DayHead(day, calendar, clock, days.size == 1, Modifier.weight(1f)) { onDay(day) }
        }
        WholeDays(days, calendar, clock, onOpen) { onNew(it.atTime(9, 0), true) }
        HorizontalDivider(color = colors.borderSubtle)
        Row(Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 8.dp, bottom = bottomInset)) {
            HourNames(clock)
            for (day in days) {
                DayColumn(day, calendar, clock, days.size, Modifier.weight(1f), onOpen) { onNew(it, false) }
            }
        }
    }
}

/** A day's name and number over its hours. */
@Composable
private fun DayHead(day: LocalDate, calendar: CalendarState, clock: CalendarClock, isAlone: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val spoken = clock.day(day)
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (isAlone) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .clearAndSetSemantics {
                contentDescription = spoken
                if (!isAlone) {
                    role = Role.Button
                    onClick { onClick(); true }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            (if (isAlone) clock.weekday(day.dayOfWeek) else clock.shortWeekday(day.dayOfWeek)).uppercase(clock.locale),
            style = MiradorTextStyle.Overline.style, color = colorOf(day == calendar.today), maxLines = 1,
        )
        DayNumber(day, isToday = day == calendar.today, isPicked = false, isFaint = false)
    }
}

@Composable
private fun colorOf(isToday: Boolean) = if (isToday) MiradorTheme.colors.accent else MiradorTheme.colors.textTertiary

/** The events of whole days, over the hours. */
@Composable
private fun WholeDays(days: List<LocalDate>, calendar: CalendarState, clock: CalendarClock, onOpen: (EventRow) -> Unit, onNew: (LocalDate) -> Unit) {
    val places = longPlaces(days, calendar::on)
    if (places.isEmpty()) return
    val line = with(LocalDensity.current) { MiradorTextStyle.Caption.style.lineHeight.toDp() } + 8.dp
    val lines = places.maxOf { it.line } + 1
    val latest by rememberUpdatedState(onNew)
    Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 4.dp)) {
        Text(
            stringResource(R.string.calendar_all_day_short),
            style = MiradorTextStyle.Tab.style, color = MiradorTheme.colors.textTertiary, textAlign = TextAlign.End, maxLines = 2,
            modifier = Modifier.width(HoursWidth).padding(end = 8.dp, top = 5.dp),
        )
        BoxWithConstraints(
            Modifier.weight(1f).height((line + 2.dp) * lines.coerceAtMost(LONG_LINES)).verticalScroll(rememberScrollState()),
        ) {
            val dayWidth = maxWidth / days.size
            Box(
                Modifier.fillMaxWidth().height((line + 2.dp) * lines).pointerInput(days) {
                    detectTapGestures(onLongPress = { at -> latest(days[(at.x / size.width * days.size).toInt().coerceIn(days.indices)]) })
                },
            )
            LongEvents(places, days, line, dayWidth, clock, onOpen = onOpen)
        }
    }
}

@Composable
private fun HourNames(clock: CalendarClock) {
    Box(Modifier.width(HoursWidth).height(HourHeight * 24).clearAndSetSemantics {}) {
        for (hour in 1..23) {
            Text(
                clock.hour(hour),
                style = MiradorTextStyle.Tab.style, color = MiradorTheme.colors.textTertiary, textAlign = TextAlign.End, maxLines = 1, softWrap = false,
                modifier = Modifier.fillMaxWidth().offset(y = HourHeight * hour - 6.dp).padding(end = 8.dp),
            )
        }
    }
}

/** One day's hours: its events where and as long as they are, side by side where they overlap, and a line at now. */
@Composable
private fun DayColumn(
    day: LocalDate,
    calendar: CalendarState,
    clock: CalendarClock,
    columns: Int,
    modifier: Modifier,
    onOpen: (EventRow) -> Unit,
    onNew: (LocalDateTime) -> Unit,
) {
    val colors = MiradorTheme.colors
    val latest by rememberUpdatedState(onNew)
    val timed = calendar.on(day).filterNot { it.isLong }
        .mapNotNull { event -> event.minutesOn(day)?.let { event to it } }
        .sortedWith(compareBy({ it.second.first }, { -it.second.last }))
    val places = beside(timed.map { it.second })
    BoxWithConstraints(
        modifier.height(HourHeight * 24).pointerInput(day) {
            // Held on an hour: a new event there, on the half hour.
            detectTapGestures(onLongPress = { at ->
                val halves = (at.y / size.height * 48).toInt().coerceIn(0, 46)
                latest(day.atTime(halves / 2, halves % 2 * 30))
            })
        },
    ) {
        for (hour in 0..23) HorizontalDivider(Modifier.offset(y = HourHeight * hour), color = colors.borderSubtle)
        if (columns > 1) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.borderSubtle))
        timed.forEachIndexed { index, (event, minutes) ->
            val place = places[index]
            val column = (maxWidth - 2.dp) / place.of
            val length = maxOf(minutes.last, minutes.first + SHORTEST_MINUTES).coerceAtMost(DAY_MINUTES) - minutes.first
            EventBlock(
                event, day, clock, isShort = length < 45, isNarrow = columns > 3 || place.of > 2,
                modifier = Modifier
                    .offset(x = column * place.column + 2.dp, y = HourHeight * (minutes.first / 60f))
                    .size(column * place.wide - 2.dp, HourHeight * (length / 60f) - 1.dp),
            ) { onOpen(event) }
        }
        if (day == calendar.today) Now(maxWidth)
    }
}

/** An event among the hours: its title, and when and where it is as far as it has room. */
@Composable
private fun EventBlock(event: EventRow, day: LocalDate, clock: CalendarClock, isShort: Boolean, isNarrow: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    val shape = RoundedCornerShape(8.dp)
    val spoken = event.spoken(day, clock)
    Row(
        modifier
            .clip(shape)
            .eventBack(event, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick { onClick(); true }
            },
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(event.tint))
        Column(Modifier.padding(horizontal = if (isNarrow) 3.dp else 6.dp, vertical = if (isShort) 2.dp else 4.dp)) {
            Text(
                event.titleShown(),
                style = MiradorTextStyle.Caption.style.struck(event), color = if (event.isDim) colors.textTertiary else colors.textPrimary,
                maxLines = if (isShort) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            if (!isShort) {
                Text(
                    listOf(event.timeOn(day, clock), event.place).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MiradorTextStyle.Tab.style, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A line across today at the time it is, moved on each minute. */
@Composable
private fun Now(width: Dp) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - now.second * 1000L)
            now = LocalTime.now()
        }
    }
    val color = MiradorTheme.colors.accentRose
    val y = HourHeight * ((now.hour * 60 + now.minute) / 60f)
    Box(Modifier.offset(x = (-3).dp, y = y - 4.dp).size(8.dp).background(color, CircleShape))
    Box(Modifier.offset(y = y - 0.75.dp).size(width, 1.5.dp).background(color))
}
