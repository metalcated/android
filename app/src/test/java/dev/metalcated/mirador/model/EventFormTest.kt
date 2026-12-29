package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EventDraft
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventPerson
import dev.metalcated.mirador.core.EventScope
import dev.metalcated.mirador.engine.EngineFunctions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** An event being written: its times, its guests, and which of a series a change is for. */
class EventFormTest {
    private val day = LocalDate.of(2026, 12, 9)

    /** The engine's rule for another start, roughly: the end goes along. */
    private val functions = object : EngineFunctions by FakeFunctions() {
        override fun eventDraftStarting(draft: EventDraft, start: String): EventDraft {
            val length = Duration.between(LocalDateTime.parse(draft.start), LocalDateTime.parse(draft.end))
            return draft.copy(start = start, end = (LocalDateTime.parse(start) + length).written)
        }
        override fun eventEndsBeforeStart(draft: EventDraft) = draft.end < draft.start
        override fun isEmailAddress(text: String) = Fixture.isAddress(text)
    }

    private val lunch = SampleCalendar.event(day.atTime(13, 0), day.atTime(14, 0), "Lunch")

    private fun form(draft: EventDraft = lunch, key: EventKey? = null, occurrence: String? = null, guestsTold: Boolean = false) =
        EventForm(draft, "work", key, occurrence, guestsTold, functions)

    private val key = EventKey("work", "lunch")

    @Test fun theEndGoesAlongWithTheStart() {
        val form = form()
        form.startsAt(LocalTime.of(15, 30))
        assertEquals(day.atTime(16, 30), form.end)
        form.startsOn(day.plusDays(2))
        assertEquals(day.plusDays(2).atTime(15, 30), form.start)
        assertEquals(day.plusDays(2).atTime(16, 30), form.end)
        form.endsAt(LocalTime.of(18, 0))
        assertEquals(day.plusDays(2).atTime(18, 0), form.end)
        assertTrue(form.isChanged)
    }

    @Test fun anEndBeforeTheStartIsNotSaved() {
        val form = form()
        form.endsAt(LocalTime.of(12, 0))
        assertFalse(form.check())
        assertEquals(Words.Resource(R.string.calendar_ends_before), form.refusal)
        // Put right, the reason goes.
        form.endsAt(LocalTime.of(14, 30))
        assertNull(form.refusal)
        assertTrue(form.check())
    }

    @Test fun wholeDaysAndTimesHaveRemindersOfTheirOwn() {
        val form = form(lunch.copy(reminders = listOf(10)))
        form.setAllDay(true)
        assertTrue(form.draft.allDay)
        assertEquals(emptyList<Long>(), form.draft.reminders)
        form.setAllDay(false)
        assertEquals(day.atTime(9, 0), form.start)
        assertEquals(day.atTime(10, 0), form.end)
    }

    @Test fun aCalendarWithOneReminderChangesTheOneItHas() {
        val form = form()
        form.remind(30, onlyOne = false)
        form.remind(10, onlyOne = false)
        form.remind(10, onlyOne = false)
        assertEquals(listOf(10L, 30L), form.draft.reminders)
        form.remind(60, onlyOne = true)
        assertEquals(listOf(60L), form.draft.reminders)
        form.forget(60)
        assertEquals(emptyList<Long>(), form.draft.reminders)
    }

    @Test fun aGuestIsAddedByAddressAndOnlyOnce() {
        val form = form()
        form.typingGuest = "Ana Ruiz <ana@example.com>,"
        assertTrue(form.addTypedGuest())
        assertEquals(listOf(EventPerson("Ana Ruiz", "ana@example.com")), form.draft.guests)
        assertEquals("", form.typingGuest)
        form.typingGuest = "ANA@example.com"
        assertTrue(form.addTypedGuest())
        assertEquals(1, form.draft.guests.size)
        form.takeAway(form.draft.guests.single())
        assertEquals(emptyList<EventPerson>(), form.draft.guests)
    }

    @Test fun aGuestStillInTheFieldIsAddedAsItIsSavedOrHoldsItBack() {
        val form = form()
        form.typingGuest = "ana@example.com"
        assertTrue(form.isChanged)
        assertTrue(form.check())
        assertEquals("ana@example.com", form.draft.guests.single().email)
        form.typingGuest = "ana"
        assertFalse(form.check())
        assertEquals(Words.Resource(R.string.calendar_guest_wrong), form.refusal)
        assertEquals("ana", form.typingGuest)
    }

    @Test fun onlyAnEventOfASeriesAsksWhichOfThem() {
        val series = lunch.copy(rule = SampleCalendar.weekly(DayOfWeek.WEDNESDAY))
        assertEquals(listOf(EventScope.ALL), form().scopes)
        assertEquals(listOf(EventScope.ALL), form(key = key).scopes)
        val one = form(series, key, "2026-12-09")
        assertEquals(EventScope.entries.toSet(), one.scopes.toSet())
        // Another rule is for more than one of them.
        one.repeats(SampleCalendar.weekly(DayOfWeek.THURSDAY))
        assertEquals(listOf(EventScope.FOLLOWING, EventScope.ALL), one.scopes)
        // Another calendar is for all.
        one.calendarId = "personal"
        assertEquals(listOf(EventScope.ALL), one.scopes)
    }

    @Test fun guestsAreToldOnlyWhereTheServerTellsThem() {
        val invited = lunch.copy(guests = listOf(EventPerson(null, "ana@example.com")))
        assertTrue(form(invited, key, guestsTold = true).tellsGuests)
        assertFalse(form(invited, key).tellsGuests)
        assertFalse(form(lunch, key, guestsTold = true).tellsGuests)
        // The last one taken away hears that too.
        val emptied = form(invited, key, guestsTold = true)
        emptied.takeAway(emptied.draft.guests.single())
        assertTrue(emptied.tellsGuests)
    }
}
