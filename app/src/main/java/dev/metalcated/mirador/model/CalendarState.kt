package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.CalendarList
import dev.metalcated.mirador.core.CalendarMailLogin
import dev.metalcated.mirador.core.CalendarOrigin
import dev.metalcated.mirador.core.CalendarProvider
import dev.metalcated.mirador.core.CalendarSource
import dev.metalcated.mirador.core.EventCalendar
import dev.metalcated.mirador.core.EventDetails
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventRow
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** How the calendar is looked at: a month, the hours of a few days or of one, or a list. */
enum class CalendarView { Month, Week, Day, Agenda }

/** The calendar as its screens show it (AppModelCalendar). */
data class CalendarState(
    val view: CalendarView = CalendarView.Month,
    /** The day in front: its month, its week, or itself, as [view] shows it. */
    val day: LocalDate = LocalDate.now(),
    val today: LocalDate = LocalDate.now(),
    /** The calendars and where they come from; null until read. */
    val list: CalendarList? = null,
    /** The events of [loaded]'s days, by day: those of whole days first, then by when they start. */
    val events: Map<LocalDate, List<EventRow>> = emptyMap(),
    val loaded: ClosedRange<LocalDate>? = null,
    /** How many days the agenda lists from [day] on. */
    val agendaDays: Long = AGENDA_DAYS,
    val isSyncing: Boolean = false,
    /** What is searched for, and the events found; null while nothing is. */
    val query: String = "",
    val found: List<EventRow>? = null,
    /** What is open over the calendar, or over the mail (an invitation, a reminder tapped). */
    val sheet: CalendarSheet? = null,
    /** Adding a calendar, or signing in to one again, while its page is up. */
    val adding: AddingCalendar? = null,
    /** The mail accounts whose calendars can be added, and the providers with a sign-in of their own here. */
    val logins: List<CalendarMailLogin> = emptyList(),
    val providers: List<CalendarProvider> = emptyList(),
    /** The Microsoft accounts that signed in for their mail alone: their calendars are offered, until they are here or not wanted. */
    val offers: List<CalendarMailLogin> = emptyList(),
    /** How many times something asked for the calendar to be in front: the layouts follow each. */
    val openings: Int = 0,
) {
    val sources: List<CalendarSource> get() = list?.sources.orEmpty()
    val calendars: List<EventCalendar> get() = list?.calendars.orEmpty()

    /** Read, and there is none: the calendar says how to add one. */
    val isEmpty: Boolean get() = list != null && calendars.isEmpty() && sources.none { it.origin != CalendarOrigin.Device }

    /** Something here has a server to sync with. */
    val syncs: Boolean get() = sources.any { it.origin != CalendarOrigin.Device }

    fun calendar(id: String): EventCalendar? = calendars.firstOrNull { it.id == id }
    fun source(id: String): CalendarSource? = sources.firstOrNull { it.id == id }
    fun calendarsOf(sourceId: String): List<EventCalendar> = calendars.filter { it.sourceId == sourceId }
    fun on(day: LocalDate): List<EventRow> = events[day].orEmpty()
}

/** What is open over the calendar. */
sealed interface CalendarSheet {
    /** An event: its row at once, the rest once read. */
    data class Event(val row: EventRow, val details: EventDetails? = null) : CalendarSheet
    /** An event being written or changed. */
    data class Edit(val form: EventForm) : CalendarSheet
    /** The calendars: shown or hidden, named, added and removed. */
    data object Calendars : CalendarSheet
}

/** How a calendar is added. */
sealed interface AddWay {
    /** The calendars of a mail account that is here already. */
    data class MailAccount(val accountId: String, val email: String) : AddWay
    /** Microsoft's or Google's own page; [sourceId] signs in to one that is here again, as [hint]. */
    data class Provider(val provider: CalendarProvider, val sourceId: String? = null, val hint: String? = null) : AddWay
    /** A Google account by its address and an app password, where this build has no sign-in on Google's page. */
    data class Google(val user: String = "") : AddWay
    /** Any CalDAV server, by address and password. */
    data object Account : AddWay
    /** A calendar by link; [ofGoogle], the secret one Google has for each. */
    data class Link(val ofGoogle: Boolean = false) : AddWay
    data object Device : AddWay
    /** The server, the user and the password of one that is here, changed. */
    data class Edit(val sourceId: String, val server: String, val user: String) : AddWay
}

/** A calendar being added. */
data class AddingCalendar(
    val way: AddWay,
    val isBusy: Boolean = false,
    /** Why it did not work. */
    val refusal: Words? = null,
    /** The calendars are on this other server: the password goes there only with a yes. */
    val elsewhere: String? = null,
    /** The provider's page is open in the browser. */
    val inBrowser: Boolean = false,
)

/** Days listed in the agenda at first, and more each time it is asked for later ones. */
const val AGENDA_DAYS = 60L

// Where events go

/** It lasts whole days, rather than from a time to a time. */
val EventRow.isAllDay: Boolean get() = firstDay != null

/** The first and last day it is on. One that ends at midnight is not on the day that starts then. */
fun EventRow.days(zone: ZoneId = ZoneId.systemDefault()): ClosedRange<LocalDate> {
    val first = firstDay?.let(LocalDate::parse)
    if (first != null) return first..maxOf(first, lastDay?.let(LocalDate::parse) ?: first)
    val start = Instant.ofEpochMilli(startsAtMs).atZone(zone).toLocalDateTime()
    val end = Instant.ofEpochMilli(endsAtMs).atZone(zone).toLocalDateTime()
    val last = if (end > start && end.toLocalTime().toSecondOfDay() == 0) end.toLocalDate().minusDays(1) else end.toLocalDate()
    return start.toLocalDate()..maxOf(start.toLocalDate(), last)
}

/** Whether it is drawn above the hours: whole days, or a day long and more. */
val EventRow.isLong: Boolean get() = isAllDay || endsAtMs - startsAtMs >= DAY_MS

/** What tells one event of a list from another: a series has one key for all of its events. */
val EventRow.id: String get() = "${key.calendarId}|${key.address}|${occurrence.orEmpty()}|$startsAtMs"

private const val DAY_MS = 24 * 60 * 60 * 1000L

/** The days of a range, in order. */
fun ClosedRange<LocalDate>.toList(): List<LocalDate> =
    generateSequence(start) { it.plusDays(1).takeIf { next -> next <= endInclusive } }.toList()

/** The events by each day they are on within [range]. */
fun byDay(events: List<EventRow>, range: ClosedRange<LocalDate>, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, List<EventRow>> {
    val byDay = mutableMapOf<LocalDate, MutableList<EventRow>>()
    for (event in events) {
        val days = event.days(zone)
        val from = maxOf(days.start, range.start)
        val to = minOf(days.endInclusive, range.endInclusive)
        if (from <= to) for (day in (from..to).toList()) byDay.getOrPut(day) { mutableListOf() } += event
    }
    for (list in byDay.values) list.sortWith(compareBy({ !it.isLong }, { it.startsAtMs }, { -it.endsAtMs }, { it.title }))
    return byDay
}

/** The first day of the week [day] is in. */
fun weekStart(day: LocalDate, first: DayOfWeek): LocalDate = day.minusDays(((day.dayOfWeek.value - first.value + 7) % 7).toLong())

/** The six weeks a month is drawn as, from the week its first day is in. */
fun monthGrid(month: YearMonth, first: DayOfWeek): List<LocalDate> {
    val start = weekStart(month.atDay(1), first)
    return List(42) { start.plusDays(it.toLong()) }
}

/** An event's minutes on [day], when it is on it: 0 at its start, 1440 at its end. */
fun EventRow.minutesOn(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): IntRange? {
    val days = days(zone)
    if (day !in days) return null
    fun minute(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().toSecondOfDay() / 60
    val from = if (day == days.start) minute(startsAtMs) else 0
    val end = Instant.ofEpochMilli(endsAtMs).atZone(zone)
    val to = if (day == days.endInclusive && end.toLocalDate() == day) minute(endsAtMs) else DAY_MINUTES
    // A clock set back can have it end before it starts.
    return from..maxOf(from, to)
}

const val DAY_MINUTES = 24 * 60

/** An event shorter than this is drawn as if it took this long, so its title shows. */
const val SHORTEST_MINUTES = 30

/** A place beside the others at the same time: its column, of how many, and how many it takes. */
data class Beside(val column: Int, val of: Int, val wide: Int)

/** Puts events that overlap side by side, as the desktop's grids do. [times] are minutes, in order of start. */
fun beside(times: List<IntRange>): List<Beside> {
    fun shown(at: IntRange) = at.first..maxOf(at.last, at.first + SHORTEST_MINUTES)
    val places = MutableList(times.size) { Beside(0, 1, 1) }
    var start = 0
    while (start < times.size) {
        // Those that hang together: each starts before one before it ends.
        var end = start
        var until = Int.MIN_VALUE
        while (end < times.size && (end == start || times[end].first < until)) {
            until = maxOf(until, shown(times[end]).last)
            end++
        }
        // Each in the first column that is free by then.
        val columns = mutableListOf<Int>()
        for (i in start until end) {
            val at = shown(times[i])
            var column = columns.indexOfFirst { it <= at.first }
            if (column < 0) {
                columns += 0
                column = columns.lastIndex
            }
            columns[column] = at.last
            places[i] = Beside(column, 1, 1)
        }
        for (i in start until end) {
            val at = shown(times[i])
            // As far to the right as nothing else is at that time.
            val next = (start until end)
                .filter { it != i && places[it].column > places[i].column }
                .filter { shown(times[it]).let { other -> other.first < at.last && at.first < other.last } }
                .minOfOrNull { places[it].column } ?: columns.size
            places[i] = places[i].copy(of = columns.size, wide = next - places[i].column)
        }
        start = end
    }
    return places
}

/** A long event's line over the days shown: from which of them, over how many, and on which line. */
data class LongPlace(val event: EventRow, val from: Int, val days: Int, val line: Int)

/** The long events of [days] (side by side, in order), each on the first line that is free. */
fun longPlaces(days: List<LocalDate>, events: (LocalDate) -> List<EventRow>, zone: ZoneId = ZoneId.systemDefault()): List<LongPlace> {
    val busy = mutableListOf<LocalDate>()
    return days.flatMap(events).filter { it.isLong }.distinctBy { it.id }
        .sortedWith(compareBy({ it.days(zone).start }, { it.days(zone).let { on -> -ChronoUnit.DAYS.between(on.start, on.endInclusive) } }, { it.title }))
        .map { event ->
            val on = event.days(zone)
            val from = maxOf(on.start, days.first())
            val to = minOf(on.endInclusive, days.last())
            var line = busy.indexOfFirst { it < from }
            if (line < 0) {
                busy += to
                line = busy.lastIndex
            } else {
                busy[line] = to
            }
            LongPlace(event, ChronoUnit.DAYS.between(days.first(), from).toInt(), ChronoUnit.DAYS.between(from, to).toInt() + 1, line)
        }
}

/** The next whole hour of [day] for a new event: from now today, else at nine. */
fun nextStart(day: LocalDate, now: LocalDateTime): LocalDateTime =
    if (day == now.toLocalDate() && now.hour < 23) now.truncatedTo(ChronoUnit.HOURS).plusHours(1) else day.atTime(9, 0)

/** The same event, as its key and its place in its series say. */
fun EventRow.isSame(key: EventKey, occurrence: String?): Boolean = this.key == key && this.occurrence == occurrence
