package dev.metalcated.mirador.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EventDraft
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventPerson
import dev.metalcated.mirador.core.EventRule
import dev.metalcated.mirador.core.EventScope
import dev.metalcated.mirador.engine.EngineFunctions
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * An event being written or changed (desktop: `form.rs`). It keeps what the editor shows as the
 * engine's own [EventDraft], so what the editor has no field for goes back as it came.
 */
class EventForm(
    draft: EventDraft,
    calendarId: String,
    /** The event being changed; null for a new one. */
    val key: EventKey? = null,
    /** Which of its series it is. */
    val occurrence: String? = null,
    /** The calendar's server tells the guests when it is changed. */
    val guestsTold: Boolean = false,
    private val functions: EngineFunctions,
) {
    val id: Long = ids.incrementAndGet()
    private val first = draft
    private val firstCalendar = calendarId

    var draft by mutableStateOf(draft)
        private set
    var calendarId by mutableStateOf(calendarId)
    /** A guest typed and not added yet. */
    var typingGuest by mutableStateOf("")
    var isSaving by mutableStateOf(false)
    /** Why it cannot be saved as it is. */
    var refusal by mutableStateOf<Words?>(null)

    val isNew: Boolean get() = key == null
    val isChanged: Boolean get() = draft != first || calendarId != firstCalendar || typingGuest.isNotBlank()
    val changesCalendar: Boolean get() = !isNew && calendarId != firstCalendar

    val start: LocalDateTime get() = LocalDateTime.parse(draft.start)
    val end: LocalDateTime get() = LocalDateTime.parse(draft.end)
    val startDay: LocalDate get() = start.toLocalDate()

    fun change(change: (EventDraft) -> EventDraft) {
        draft = change(draft)
        refusal = null
    }

    /** Another start: the end keeps its distance, and a rule its days. */
    fun startsAt(start: LocalDateTime) = change { functions.eventDraftStarting(it, start.written) }

    fun startsOn(day: LocalDate) = startsAt(day.atTime(start.toLocalTime()))
    fun startsAt(time: LocalTime) = startsAt(startDay.atTime(time))
    fun endsOn(day: LocalDate) = change { it.copy(end = day.atTime(end.toLocalTime()).written) }
    fun endsAt(time: LocalTime) = change { it.copy(end = end.toLocalDate().atTime(time).written) }

    /**
     * Whole days, or times again: the days stay. Its reminders are of the other kind then
     * (minutes before a start at midnight), so they start over.
     */
    fun setAllDay(on: Boolean) {
        if (draft.allDay == on) return
        val hour = LocalTime.of(9, 0)
        change {
            if (on) {
                it.copy(allDay = true, reminders = emptyList())
            } else {
                // A day for one of whole days, an hour for one with times.
                val last = end.toLocalDate()
                it.copy(
                    allDay = false,
                    start = startDay.atTime(hour).written,
                    end = last.atTime(hour.plusHours(1)).written,
                    reminders = emptyList(),
                )
            }
        }
    }

    fun repeats(rule: EventRule?) = change { it.copy(rule = rule) }

    /** Weekly: the day taken in or out; never its last one. */
    fun toggle(weekday: Int) = draft.rule?.let { rule -> repeats(functions.eventRuleToggling(rule, weekday.toUByte(), draft.start)) }

    /** The usual rules for the day it starts on. */
    val ruleChoices: List<EventRule> get() = functions.eventRuleChoices(startDay.toString())

    fun remind(minutes: Long, onlyOne: Boolean) = change {
        it.copy(reminders = if (onlyOne) listOf(minutes) else (it.reminders + minutes).distinct().sorted())
    }

    fun forget(reminder: Long) = change { it.copy(reminders = it.reminders - reminder) }

    /** Adds the guest typed; false, and why, for one with no whole address. */
    fun addTypedGuest(): Boolean {
        val typed = typingGuest.trim().trimEnd(',', ';').trim()
        if (typed.isEmpty()) return true
        // "Ana Ruiz <ana@example.com>" as a contact is pasted.
        val address = typed.substringAfterLast('<').substringBefore('>').trim()
        if (!functions.isEmailAddress(address)) {
            refusal = Words.Resource(R.string.calendar_guest_wrong)
            return false
        }
        val name = typed.substringBeforeLast('<', "").trim().trim('"').ifEmpty { null }
        change { draft ->
            if (draft.guests.any { it.email.equals(address, ignoreCase = true) }) draft
            else draft.copy(guests = draft.guests + EventPerson(name, address))
        }
        typingGuest = ""
        return true
    }

    fun takeAway(guest: EventPerson) = change { it.copy(guests = it.guests - guest) }

    /** What is wrong with it, before it is saved. */
    fun check(): Boolean {
        if (!addTypedGuest()) return false
        if (functions.eventEndsBeforeStart(draft)) {
            refusal = Words.Resource(R.string.calendar_ends_before)
            return false
        }
        return true
    }

    /**
     * How much of a series the change can be for: nothing to ask of an event that does not
     * repeat, or of one that goes to another calendar (all of it does). A rule is the series',
     * so with another one "Only this event" is no choice.
     */
    val scopes: List<EventScope>
        get() = when {
            isNew || occurrence == null || changesCalendar -> listOf(EventScope.ALL)
            draft.rule != first.rule -> listOf(EventScope.FOLLOWING, EventScope.ALL)
            else -> listOf(EventScope.ONE, EventScope.FOLLOWING, EventScope.ALL)
        }

    /** The guests hear of it: there are some, or were, and the calendar's server tells them. */
    val tellsGuests: Boolean get() = !isNew && guestsTold && (first.guests.isNotEmpty() || draft.guests.isNotEmpty())

    private companion object {
        val ids = AtomicLong()
    }
}

/** A time as the engine's drafts have it: "2026-12-27T14:00". */
val LocalDateTime.written: String get() = writtenTime.format(truncatedTo(ChronoUnit.MINUTES))

private val writtenTime: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm", java.util.Locale.ROOT)
