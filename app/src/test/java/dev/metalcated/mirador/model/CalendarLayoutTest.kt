package dev.metalcated.mirador.model

import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.design.TabBarMeasures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** Where events go: their days, the month's six weeks, the hours side by side, and the lines of long ones. */
class CalendarLayoutTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2026, 12, 9)

    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()

    private fun event(title: String, start: LocalDateTime, end: LocalDateTime) = EventRow(
        EventKey("c", title), null, title, "", ms(start), ms(end), null, null, 0u, writable = true, cancelled = false, free = false, answer = null, waits = false,
    )

    private fun whole(title: String, first: LocalDate, last: LocalDate) =
        event(title, first.atStartOfDay(), last.plusDays(1).atStartOfDay()).copy(firstDay = first.toString(), lastDay = last.toString())

    // Days

    @Test fun anEventThatEndsAtMidnightIsNotOnTheNextDay() {
        assertEquals(day..day, event("a", day.atTime(22, 0), day.plusDays(1).atStartOfDay()).days(zone))
        assertEquals(day..day.plusDays(1), event("b", day.atTime(22, 0), day.plusDays(1).atTime(0, 30)).days(zone))
        assertEquals(day..day, event("a moment", day.atStartOfDay(), day.atStartOfDay()).days(zone))
    }

    @Test fun oneOfWholeDaysKeepsItsDaysInEveryTimeZone() {
        val event = whole("a", day, day.plusDays(2))
        assertEquals(day..day.plusDays(2), event.days(zone))
        assertEquals(day..day.plusDays(2), event.days(ZoneId.of("America/Los_Angeles")))
    }

    @Test fun aDayListsLongEventsFirstThenByTheirStart() {
        val late = event("late", day.atTime(15, 0), day.atTime(16, 0))
        val early = event("early", day.atTime(9, 0), day.atTime(10, 0))
        val trip = whole("trip", day.minusDays(3), day)
        val days = byDay(listOf(late, early, trip), day.minusDays(1)..day.plusDays(1), zone)
        assertEquals(listOf("trip", "early", "late"), days.getValue(day).map { it.title })
        assertEquals(setOf(day.minusDays(1), day), days.keys)
    }

    // The month

    @Test fun aMonthIsSixWeeksFromTheWeekOfItsFirstDay() {
        val grid = monthGrid(YearMonth.of(2026, 12), DayOfWeek.MONDAY)
        assertEquals(42, grid.size)
        assertEquals(LocalDate.of(2026, 11, 30), grid.first())
        assertEquals(LocalDate.of(2026, 11, 29), monthGrid(YearMonth.of(2026, 12), DayOfWeek.SUNDAY).first())
        assertEquals(LocalDate.of(2026, 2, 1), monthGrid(YearMonth.of(2026, 2), DayOfWeek.SUNDAY).first())
    }

    // The hours

    @Test fun anEventOverMidnightIsOnBothDays() {
        val flight = event("flight", day.atTime(22, 0), day.plusDays(1).atTime(1, 30))
        assertEquals(22 * 60..DAY_MINUTES, flight.minutesOn(day, zone))
        assertEquals(0..90, flight.minutesOn(day.plusDays(1), zone))
        assertNull(flight.minutesOn(day.plusDays(2), zone))
    }

    @Test fun anHourThatComesTwiceDoesNotTurnAnEventAround() {
        // The night Berlin's clocks go back: 2:30 the first time to 2:15 the second.
        val back = LocalDate.of(2026, 10, 25)
        val start = back.atTime(2, 30).atZone(zone).withEarlierOffsetAtOverlap().toInstant().toEpochMilli()
        val end = back.atTime(2, 15).atZone(zone).withLaterOffsetAtOverlap().toInstant().toEpochMilli()
        val event = event("night", back.atTime(1, 0), back.atTime(1, 0)).copy(startsAtMs = start, endsAtMs = end)
        assertEquals(150..150, event.minutesOn(back, zone))
    }

    @Test fun eventsAtTheSameTimeStandSideBySide() {
        assertEquals(listOf(Beside(0, 1, 1), Beside(0, 1, 1)), beside(listOf(540..600, 600..660)))
        assertEquals(listOf(Beside(0, 2, 1), Beside(1, 2, 1)), beside(listOf(540..600, 570..660)))
        // The third fits under the first, beside the second still.
        assertEquals(listOf(Beside(0, 2, 1), Beside(1, 2, 1), Beside(0, 2, 1)), beside(listOf(540..600, 570..700, 600..660)))
        // One alone after three at once takes what is free beside it.
        assertEquals(Beside(1, 3, 2), beside(listOf(540..700, 540..570, 540..570, 600..660))[3])
    }

    @Test fun aShortEventTakesTheRoomItsTitleNeeds() {
        assertEquals(listOf(Beside(0, 2, 1), Beside(1, 2, 1)), beside(listOf(540..545, 550..600)))
    }

    // Long events

    @Test fun longEventsTakeTheFirstFreeLine() {
        val days = List(7) { day.plusDays(it.toLong()) }
        val before = whole("before", day.minusDays(4), day.plusDays(1))
        val over = whole("over", day.plusDays(1), day.plusDays(3))
        val after = whole("after", day.plusDays(2), day.plusDays(9))
        val short = event("short", day.atTime(9, 0), day.atTime(10, 0))
        val all = byDay(listOf(over, after, before, short), days.first()..days.last(), zone)
        val places = longPlaces(days, { all[it].orEmpty() }, zone).associate { it.event.title to Triple(it.from, it.days, it.line) }
        assertEquals(mapOf("before" to Triple(0, 2, 0), "over" to Triple(1, 3, 1), "after" to Triple(2, 5, 0)), places)
    }

    // A new event

    @Test fun aNewEventIsAtTheNextHourTodayAndAtNineOnAnotherDay() {
        assertEquals(day.atTime(15, 0), nextStart(day, day.atTime(14, 20)))
        assertEquals(day.plusDays(1).atTime(9, 0), nextStart(day.plusDays(1), day.atTime(14, 20)))
        assertEquals(day.atTime(9, 0), nextStart(day, day.atTime(23, 20)))
    }

    // The tab bar

    @Test fun threeTabsFitAPhoneAndTheFoldablesNarrowList() {
        val names = listOf(24.dp, 48.dp, 42.dp)
        // 360 dp and 300 dp, less the margins.
        assertTrue(TabBarMeasures.fit(names, 320.dp).showsNames)
        assertEquals(TabBarMeasures.itemPadding, TabBarMeasures.fit(names, 320.dp).itemPadding)
        val narrow = TabBarMeasures.fit(names, 260.dp)
        assertTrue(narrow.showsNames)
        assertTrue(narrow.itemWidth * 3 + TabBarMeasures.height + TabBarMeasures.gap <= 260.dp)
        // Two, where there is room, are as wide as they were.
        assertEquals(TabBarMeasures.itemWidth, TabBarMeasures.fit(names.take(2), 320.dp).itemWidth)
    }

    @Test fun namesTooLongForTheBarLeaveTheIconsAlone() {
        val names = listOf(50.dp, 90.dp, 60.dp)
        assertFalse(TabBarMeasures.fit(names, 260.dp).showsNames)
        assertTrue(TabBarMeasures.fit(names, 390.dp).showsNames)
    }
}
