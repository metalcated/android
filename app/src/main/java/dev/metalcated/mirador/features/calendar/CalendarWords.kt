package dev.metalcated.mirador.features.calendar

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.CalendarOrigin
import dev.metalcated.mirador.core.CalendarSource
import dev.metalcated.mirador.core.EventAnswer
import dev.metalcated.mirador.core.EventReply
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.core.EventRule
import dev.metalcated.mirador.core.RuleFrequency
import dev.metalcated.mirador.core.RuleWeekday
import dev.metalcated.mirador.model.CalendarView
import dev.metalcated.mirador.model.Words
import dev.metalcated.mirador.model.days
import dev.metalcated.mirador.model.isAllDay
import dev.metalcated.mirador.model.isLong
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

// What the calendar says about days, times, rules and reminders, in the phone's language and
// clock (desktop: `words.rs`).

/** The phone's language and its 12 or 24 hour clock, for the calendar's days and times. */
class CalendarClock(val context: Context, val locale: Locale) {
    val firstWeekday: DayOfWeek = WeekFields.of(locale).firstDayOfWeek
    val is24Hour: Boolean = DateFormat.is24HourFormat(context)

    private fun pattern(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    private val times = pattern(if (is24Hour) "Hm" else "hmm")
    private val hours = pattern(if (is24Hour) "Hm" else "h")
    private val monthYear = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "LLLLyyyy"), locale)
    private val shortMonth = DateTimeFormatter.ofPattern("LLL", locale)
    private val shortMonthYear = pattern("LLLyyyy")
    private val weekdayMonthDay = pattern("EEEEMMMMd")
    private val weekdayMonthDayShort = pattern("EEEMMMd")
    private val dayMonthYear = pattern("EEEMMMdyyyy")
    private val monthDay = pattern("MMMd")
    private val monthDayYear = pattern("MMMdyyyy")

    fun time(time: LocalTime): String = times.format(time)
    fun time(atMs: Long): String = time(Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault()).toLocalTime())
    fun hour(hour: Int): String = hours.format(LocalTime.of(hour, 0))
    fun month(month: YearMonth): String = monthYear.format(month).replaceFirstChar { it.titlecase(locale) }
    /** "Thursday, November 5". */
    fun day(day: LocalDate): String = weekdayMonthDay.format(day).replaceFirstChar { it.titlecase(locale) }
    /** "Thu, Nov 5, 2026". */
    fun dayInYear(day: LocalDate): String = dayMonthYear.format(day)
    /** "Thu, Nov 5", with its year only when that is not this one: a day and its time fit beside each other. */
    fun shortDay(day: LocalDate): String = if (day.year == LocalDate.now().year) weekdayMonthDayShort.format(day) else dayInYear(day)
    fun monthDay(day: LocalDate): String = monthDay.format(day)
    fun monthDayYear(day: LocalDate): String = monthDayYear.format(day)
    fun shortMonth(day: LocalDate): String = shortMonth.format(day)
    fun shortMonthYear(day: LocalDate): String = shortMonthYear.format(day)
    fun weekday(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL_STANDALONE, locale)
    fun shortWeekday(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT_STANDALONE, locale)
    fun narrowWeekday(day: DayOfWeek): String = day.getDisplayName(TextStyle.NARROW_STANDALONE, locale)

    /** The days of the week as this language starts it. */
    val weekdays: List<DayOfWeek> = List(7) { firstWeekday.plus(it.toLong()) }
}

@Composable
fun rememberCalendarClock(): CalendarClock {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration, context) { CalendarClock(context, configuration.locales[0]) }
}

/** An event's colour: its calendar's. */
val EventRow.tint: Color get() = calendarColor(color)

fun calendarColor(color: UInt): Color = Color(0xFF000000L or color.toLong())

/** The colours a calendar can be given, the desktop's, and what TalkBack calls each. */
val calendarColors: List<Pair<UInt, Int>> = listOf(
    0x7C5CFFu to R.string.calendar_color_violet,
    0x2F9BFFu to R.string.calendar_color_blue,
    0x1FA88Au to R.string.calendar_color_green,
    0xE0862Bu to R.string.calendar_color_orange,
    0xD9566Au to R.string.calendar_color_red,
    0xB35BD6u to R.string.calendar_color_purple,
    0x5A8F29u to R.string.calendar_color_olive,
    0x8A7A5Cu to R.string.calendar_color_brown,
)

@Composable
fun EventRow.titleShown(): String = title.ifEmpty { stringResource(R.string.calendar_no_title) }

@Composable
fun CalendarView.title(isWide: Boolean): String = stringResource(
    when (this) {
        CalendarView.Month -> R.string.calendar_view_month
        CalendarView.Week -> if (isWide) R.string.calendar_view_week else R.string.calendar_view_three_days
        CalendarView.Day -> R.string.calendar_view_day
        CalendarView.Agenda -> R.string.calendar_view_agenda
    },
)

/** The title over the days shown: "December 2026", or "Nov – Dec 2026" where two months show. */
@Composable
fun monthsTitle(from: LocalDate, to: LocalDate, clock: CalendarClock): String = when {
    YearMonth.from(from) == YearMonth.from(to) -> clock.month(YearMonth.from(from))
    from.year == to.year -> stringResource(R.string.calendar_from_to, clock.shortMonth(from), clock.shortMonthYear(to))
    else -> stringResource(R.string.calendar_from_to, clock.shortMonthYear(from), clock.shortMonthYear(to))
}

/** An event's day and times in full: "Thursday, November 5, 9:00 – 10:00 AM", its days for whole days. [short] is for one line of a row. */
fun whenText(context: Context, startsAtMs: Long, endsAtMs: Long, isAllDay: Boolean, short: Boolean = false): String {
    val days = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or if (short) DateUtils.FORMAT_ABBREV_ALL else 0
    // An event of whole days ends at the midnight after its last.
    return if (isAllDay) DateUtils.formatDateRange(context, startsAtMs, maxOf(startsAtMs, endsAtMs - 1), days)
    else DateUtils.formatDateRange(context, startsAtMs, endsAtMs, days or DateUtils.FORMAT_SHOW_TIME)
}

/** When an event is on [day], beside its title: its times, "All day", or on one of several days from or until when. */
@Composable
fun EventRow.timeOn(day: LocalDate, clock: CalendarClock): String {
    val days = days()
    return when {
        isAllDay || day > days.start && day < days.endInclusive -> stringResource(R.string.calendar_all_day)
        days.start == days.endInclusive ->
            if (startsAtMs == endsAtMs) clock.time(startsAtMs) else DateUtils.formatDateRange(clock.context, startsAtMs, endsAtMs, DateUtils.FORMAT_SHOW_TIME)
        day == days.start -> stringResource(R.string.calendar_from, clock.time(startsAtMs))
        else -> stringResource(R.string.calendar_until, clock.time(endsAtMs))
    }
}

/** What TalkBack reads for an event on a grid. */
@Composable
fun EventRow.spoken(day: LocalDate, clock: CalendarClock): String =
    listOfNotNull(
        titleShown(),
        if (isLong) stringResource(R.string.calendar_all_day) else timeOn(day, clock),
        place.ifEmpty { null },
        if (cancelled) stringResource(R.string.calendar_cancelled) else null,
    ).joinToString(", ")

/** How often an event repeats, and until when: "Every 2 weeks on Monday and Wednesday, 10 times". */
@Composable
fun ruleText(rule: EventRule, start: LocalDate, clock: CalendarClock): String {
    val every = rule.interval.toInt().coerceAtLeast(1)
    val often = when {
        rule.custom -> return stringResource(R.string.calendar_repeats)
        rule.frequency == RuleFrequency.DAILY -> pluralStringResource(R.plurals.calendar_every_days, every, every)
        rule.frequency == RuleFrequency.WEEKLY -> {
            val days = rule.weekdays.map { DayOfWeek.of(it.weekday.toInt()) }.ifEmpty { listOf(start.dayOfWeek) }
            if (every == 1 && days.toSet() == WORKDAYS) stringResource(R.string.calendar_every_weekday)
            else pluralStringResource(R.plurals.calendar_every_weeks, every, every, Words.joined(clock.weekdays.filter { it in days }.map(clock::weekday), clock.locale))
        }
        rule.frequency == RuleFrequency.MONTHLY -> {
            val on = rule.weekdays.firstOrNull()
            if (on == null) pluralStringResource(R.plurals.calendar_every_months, every, every, start.dayOfMonth.toString())
            else pluralStringResource(R.plurals.calendar_every_months_on, every, every, whichText(on, clock) ?: return stringResource(R.string.calendar_repeats))
        }
        else -> pluralStringResource(R.plurals.calendar_every_years, every, every, clock.monthDay(start))
    }
    val count = rule.count?.toInt()
    val until = rule.until?.let(LocalDate::parse)
    return when {
        count != null -> pluralStringResource(R.plurals.calendar_rule_times, count, count, often)
        until != null -> stringResource(R.string.calendar_rule_until, often, clock.monthDayYear(until))
        else -> often
    }
}

private val WORKDAYS = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

/** "first Thursday"; null for one it has no words for. */
@Composable
fun whichText(on: RuleWeekday, clock: CalendarClock): String? {
    val words = when (on.which) {
        1 -> R.string.calendar_which_1
        2 -> R.string.calendar_which_2
        3 -> R.string.calendar_which_3
        4 -> R.string.calendar_which_4
        -1 -> R.string.calendar_which_last
        else -> return null
    }
    return stringResource(words, clock.weekday(DayOfWeek.of(on.weekday.toInt())))
}

/** The reminders an event with times, and one of whole days, is offered, in minutes before its start (the desktop's). */
val alarmChoices = listOf(0L, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080, 20160)
val wholeDayAlarmChoices = listOf(-540L, 900, 2340, 9540)

/** When a reminder comes: "15 minutes before", "The day before at 9:00 AM". */
@Composable
fun alarmText(minutes: Long, wholeDays: Boolean, clock: CalendarClock): String {
    if (wholeDays) {
        // Minutes before the midnight it starts at: how many days before that is, and when that day.
        val days = Math.floorDiv(minutes + DAY - 1, DAY).toInt()
        val time = clock.time(LocalTime.ofSecondOfDay((days * DAY - minutes) * 60))
        return if (days <= 0) stringResource(R.string.calendar_alarm_same_day, time)
        else pluralStringResource(R.plurals.calendar_alarm_day_before, days, days, time)
    }
    if (minutes <= 0) return stringResource(R.string.calendar_alarm_at_start)
    val (words, n) = when {
        minutes % (7 * DAY) == 0L -> R.plurals.calendar_alarm_weeks to minutes / (7 * DAY)
        minutes % DAY == 0L -> R.plurals.calendar_alarm_days to minutes / DAY
        minutes % 60 == 0L -> R.plurals.calendar_alarm_hours to minutes / 60
        else -> R.plurals.calendar_alarm_minutes to minutes
    }
    return pluralStringResource(words, n.toInt(), n.toInt())
}

private const val DAY = 24 * 60L

@Composable
fun EventAnswer.text(): String = stringResource(
    when (this) {
        EventAnswer.NONE -> R.string.calendar_answer_none
        EventAnswer.YES -> R.string.calendar_answer_yes
        EventAnswer.MAYBE -> R.string.calendar_maybe
        EventAnswer.NO -> R.string.calendar_answer_no
    },
)

/** The subject of the email that answers an invitation. */
fun replySubject(context: Context): (EventReply) -> String = { reply ->
    val title = reply.title.ifEmpty { context.getString(R.string.calendar_no_title) }
    context.getString(
        when (reply.answer) {
            EventAnswer.NO -> R.string.calendar_reply_no
            EventAnswer.MAYBE -> R.string.calendar_reply_maybe
            else -> R.string.calendar_reply_yes
        },
        title,
    )
}

/** What a group of calendars is called: where they come from. */
@Composable
fun CalendarSource.title(): String = when (val from = origin) {
    CalendarOrigin.Device -> stringResource(R.string.calendar_on_device)
    is CalendarOrigin.Link -> stringResource(R.string.calendar_by_link)
    is CalendarOrigin.Microsoft -> from.user.ifEmpty { name }
    is CalendarOrigin.Google -> from.user.ifEmpty { name }
    is CalendarOrigin.Account -> from.user.ifEmpty { name }
}
