package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.CalendarList
import dev.metalcated.mirador.core.CalendarOrigin
import dev.metalcated.mirador.core.CalendarSource
import dev.metalcated.mirador.core.EventAnswer
import dev.metalcated.mirador.core.EventCalendar
import dev.metalcated.mirador.core.EventDetails
import dev.metalcated.mirador.core.EventDraft
import dev.metalcated.mirador.core.EventGuest
import dev.metalcated.mirador.core.EventInvitation
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventPerson
import dev.metalcated.mirador.core.EventPrivacy
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.core.EventRule
import dev.metalcated.mirador.core.InvitationStand
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.RuleFrequency
import dev.metalcated.mirador.core.RuleWeekday
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * The calendar of the sample engine and of the tests': a few calendars, and events around
 * [today]. It repeats an event on days of the week, every day or every year, and takes a change
 * to one of a series as a change to all of them; the engine knows the rest (`mirador-calendar`).
 */
class SampleCalendar(
    private val today: LocalDate = LocalDate.now(),
    private val zone: ZoneId = ZoneId.systemDefault(),
    private var sources: List<CalendarSource> = sampleSources,
    private var calendars: List<EventCalendar> = sampleCalendars,
    events: List<Event> = sample(today),
) {
    /** An event as it is kept: what is written in it, and what its server says of it. */
    data class Event(
        val calendarId: String,
        val address: String,
        val draft: EventDraft,
        val organizer: EventPerson? = null,
        val answers: Map<String, EventAnswer> = emptyMap(),
        /** The user is one of its guests, and said this. */
        val answer: EventAnswer? = null,
        val join: String? = null,
    ) {
        val key: EventKey get() = EventKey(calendarId, address)
    }

    private var events = events
    private var nextId = 1

    fun list(): CalendarList = CalendarList(sources, calendars, refused = emptyList(), updatedMs = null)

    fun rows(fromMs: Long, toMs: Long): List<EventRow> {
        val from = Instant.ofEpochMilli(fromMs).atZone(zone).toLocalDate()
        val to = Instant.ofEpochMilli(toMs).atZone(zone).toLocalDate()
        val shown = calendars.filter { it.shown }.map { it.id }.toSet()
        return events.filter { it.calendarId in shown }
            .flatMap { event -> starts(event, from, to).map { row(event, it) } }
            .filter { it.startsAtMs < toMs && it.endsAtMs > fromMs }
            .sortedBy { it.startsAtMs }
    }

    fun search(query: String, most: Int): List<EventRow> {
        val words = query.lowercase().split(' ').filter { it.isNotEmpty() }
        return events.filter { event -> words.all { word -> word in "${event.draft.title} ${event.draft.place} ${event.draft.notes}".lowercase() } }
            .mapNotNull { event -> starts(event, today, today.plusYears(1)).firstOrNull()?.let { row(event, it) } }
            .sortedBy { it.startsAtMs }.take(most)
    }

    fun details(key: EventKey, occurrence: String?): EventDetails {
        val event = kept(key)
        val draft = event.draft
        val calendar = calendar(event.calendarId)
        val source = sources.first { it.id == calendar.sourceId }
        val guests = draft.guests.map { EventGuest(it, event.answers[it.email] ?: EventAnswer.NONE, optional = false, isMe = false) }
        val me = event.answer?.let { EventGuest(EventPerson(SampleData.work.nickname, SampleData.work.email), it, optional = false, isMe = true) }
        return EventDetails(
            row = row(event, occurrence?.let(LocalDate::parse) ?: LocalDateTime.parse(draft.start).toLocalDate()),
            notes = draft.notes, link = draft.link, join = event.join, rule = draft.rule,
            zone = draft.zone?.takeIf { it != zone.id }, organizer = event.organizer, guests = guests + listOfNotNull(me),
            reminders = draft.reminders, privacy = draft.privacy, categories = draft.categories,
            serverTells = source.sendsInvitations, guestsTold = source.sendsInvitations && event.organizer?.email == SampleData.work.email,
        )
    }

    fun draft(key: EventKey, occurrence: String?): EventDraft {
        val draft = kept(key).draft
        val day = occurrence?.let(LocalDate::parse) ?: return draft
        val start = LocalDateTime.parse(draft.start)
        val moved = java.time.Duration.between(start, start.with(day))
        return draft.copy(start = (start + moved).written, end = (LocalDateTime.parse(draft.end) + moved).written)
    }

    fun newDraft(start: String, end: String, allDay: Boolean): EventDraft =
        event(LocalDateTime.parse(start), LocalDateTime.parse(end), allDay = allDay).copy(zone = if (allDay) null else zone.id, reminders = if (allDay) emptyList() else listOf(10))

    fun forNew(chosen: String?): String? = calendars.filter { it.writable }.let { all -> (all.firstOrNull { it.id == chosen } ?: all.firstOrNull())?.id }

    fun add(calendarId: String, draft: EventDraft): EventKey {
        val source = sources.first { it.id == calendar(calendarId).sourceId }
        val organizer = if (draft.guests.isNotEmpty() && source.sendsInvitations) EventPerson(null, SampleData.work.email) else null
        val event = Event(calendarId, "added-${nextId++}", draft, organizer)
        events = events + event
        return event.key
    }

    fun change(key: EventKey, draft: EventDraft) {
        val kept = kept(key)
        events = events.map { if (it.key == key) kept.copy(draft = draft) else it }
    }

    fun move(key: EventKey, calendarId: String): EventKey {
        val moved = kept(key).copy(calendarId = calendar(calendarId).id)
        events = events.map { if (it.key == key) moved else it }
        return moved.key
    }

    fun delete(key: EventKey) {
        kept(key)
        events = events.filter { it.key != key }
    }

    fun answer(key: EventKey, answer: EventAnswer) {
        val kept = kept(key)
        events = events.map { if (it.key == key) kept.copy(answer = answer) else it }
    }

    fun show(calendarId: String, shown: Boolean) = look(calendarId) { it.copy(shown = shown) }
    fun color(calendarId: String, color: UInt) = look(calendarId) { it.copy(color = color) }
    fun name(calendarId: String, name: String) = look(calendarId) { it.copy(name = name) }

    private fun look(calendarId: String, change: (EventCalendar) -> EventCalendar) {
        calendar(calendarId)
        calendars = calendars.map { if (it.id == calendarId) change(it) else it }
    }

    fun addDevice(name: String, color: UInt): String {
        val source = CalendarSource("device", CalendarOrigin.Device, "", sendsInvitations = false, oneReminder = false, oneCalendar = false, problem = null)
        if (sources.none { it.id == source.id }) sources = listOf(source) + sources
        calendars = calendars + EventCalendar("here-${nextId++}", source.id, name, color, writable = true, shown = true)
        return source.id
    }

    fun deleteCalendar(calendarId: String) {
        calendars = calendars.filter { it.id != calendarId }
        events = events.filter { it.calendarId != calendarId }
    }

    fun removeSource(sourceId: String) {
        calendars.filter { it.sourceId == sourceId }.forEach { deleteCalendar(it.id) }
        sources = sources.filter { it.id != sourceId }
    }

    // An invitation in an email

    /** The one event of a sample's file: offered to the calendar, and there once it was added. */
    fun invitations(file: ByteArray): List<EventInvitation> {
        val invite = CalendarInvite.of(file) ?: return emptyList()
        val there = events.firstOrNull { it.address == INVITED }
        val stand = when {
            there != null -> InvitationStand.There(there.key, newer = false)
            else -> forNew(null)?.let { InvitationStand.Add(it) } ?: InvitationStand.Elsewhere
        }
        return listOf(
            EventInvitation(
                INVITED, invite.title, invite.location.orEmpty(), invite.startMs, invite.endMs, null, null,
                repeats = false, cancelled = false, organizer = null, stand = stand,
            ),
        )
    }

    fun addInvitation(file: ByteArray, calendarId: String): EventKey {
        val invite = CalendarInvite.of(file) ?: throw MiradorException.Invalid("No event in the file.")
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
        val event = Event(calendarId, INVITED, event(local(invite.startMs), local(invite.endMs), invite.title, invite.location.orEmpty()))
        events = events + event
        return event.key
    }

    // Rows

    private fun kept(key: EventKey): Event = events.firstOrNull { it.key == key } ?: throw MiradorException.NotFound()

    private fun calendar(id: String): EventCalendar = calendars.firstOrNull { it.id == id } ?: throw MiradorException.NotFound()

    /** The days an event starts on from [from] to [to]; one that lasts days may have started before. */
    private fun starts(event: Event, from: LocalDate, to: LocalDate): List<LocalDate> {
        val first = LocalDateTime.parse(event.draft.start).toLocalDate()
        val rule = event.draft.rule ?: return listOf(first)
        val days = rule.weekdays.map { DayOfWeek.of(it.weekday.toInt()) }
        val last = listOfNotNull(to, rule.until?.let(LocalDate::parse)).min()
        return generateSequence(maxOf(first, from.minusDays(7))) { it.plusDays(1) }.takeWhile { it <= last }.filter { day ->
            when (rule.frequency) {
                RuleFrequency.DAILY -> true
                RuleFrequency.WEEKLY -> if (days.isEmpty()) day.dayOfWeek == first.dayOfWeek else day.dayOfWeek in days
                RuleFrequency.MONTHLY -> day.dayOfMonth == first.dayOfMonth
                RuleFrequency.YEARLY -> day.dayOfYear == first.dayOfYear
            }
        }.toList()
    }

    private fun row(event: Event, day: LocalDate): EventRow {
        val draft = event.draft
        val calendar = calendar(event.calendarId)
        val length = java.time.Duration.between(LocalDateTime.parse(draft.start), LocalDateTime.parse(draft.end))
        val start = LocalDateTime.parse(draft.start).with(day)
        val end = start + length
        // The draft's last day is its own; the row ends at the midnight after it.
        val until = if (draft.allDay) end.toLocalDate().plusDays(1).atStartOfDay() else end
        return EventRow(
            key = event.key, occurrence = if (draft.rule != null) day.toString() else null,
            title = draft.title, place = draft.place,
            startsAtMs = start.atZone(zone).toInstant().toEpochMilli(), endsAtMs = until.atZone(zone).toInstant().toEpochMilli(),
            firstDay = if (draft.allDay) day.toString() else null, lastDay = if (draft.allDay) end.toLocalDate().toString() else null,
            color = calendar.color, writable = calendar.writable, cancelled = false, free = draft.free, answer = event.answer, waits = false,
        )
    }

    companion object {
        private const val INVITED = "invited"

        const val WORK = "work"
        const val PERSONAL = "personal"
        const val HOLIDAYS = "holidays"

        val sampleSources = listOf(
            CalendarSource(
                "account", CalendarOrigin.Account("https://caldav.riangle.com", SampleData.work.email, SampleData.work.id), SampleData.work.email,
                sendsInvitations = true, oneReminder = false, oneCalendar = false, problem = null,
            ),
            CalendarSource("link", CalendarOrigin.Link("https://example.com/holidays.ics"), "", sendsInvitations = false, oneReminder = false, oneCalendar = false, problem = null),
        )

        val sampleCalendars = listOf(
            EventCalendar(WORK, "account", "Work", 0x7C5CFFu, writable = true, shown = true),
            EventCalendar(PERSONAL, "account", "Personal", 0x1FA88Au, writable = true, shown = true),
            EventCalendar(HOLIDAYS, "link", "Holidays", 0xE0862Bu, writable = false, shown = true),
        )

        fun event(
            start: LocalDateTime,
            end: LocalDateTime,
            title: String = "",
            place: String = "",
            allDay: Boolean = false,
            notes: String = "",
            rule: EventRule? = null,
            reminders: List<Long> = emptyList(),
            guests: List<EventPerson> = emptyList(),
        ) = EventDraft(
            title = title, place = place, notes = notes, link = "", allDay = allDay, start = start.written, end = end.written,
            zone = null, endZone = null, rule = rule, reminders = reminders, guests = guests, free = false,
            privacy = EventPrivacy.PUBLIC, categories = emptyList(), was = "",
        )

        fun weekly(vararg days: DayOfWeek) =
            EventRule(RuleFrequency.WEEKLY, 1u, days.map { RuleWeekday(it.value.toUByte(), 0) }, until = null, count = null, custom = false, text = "")

        /** What the demo has planned around [today]. */
        fun sample(today: LocalDate): List<Event> {
            val monday = today.with(DayOfWeek.MONDAY)
            fun at(day: LocalDate, hour: Int, minute: Int = 0): LocalDateTime = day.atTime(LocalTime.of(hour, minute))
            val maya = EventPerson("Maya Chen", "maya@northwind.studio")
            val jonas = EventPerson("Jonas Weber", "jonas@northwind.studio")
            return listOf(
                Event(
                    WORK, "standup",
                    event(at(monday.minusWeeks(8), 9, 30), at(monday.minusWeeks(8), 9, 45), "Standup", rule = weekly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), reminders = listOf(5)),
                    join = "https://meet.google.com/abc-defg-hij",
                ),
                Event(
                    WORK, "review",
                    event(at(today, 11), at(today, 12), "Design review", "Studio, second floor", notes = "The new icon, then the calendar.", reminders = listOf(10), guests = listOf(maya, jonas)),
                    organizer = maya, answers = mapOf(maya.email to EventAnswer.YES, jonas.email to EventAnswer.MAYBE), answer = EventAnswer.NONE,
                ),
                Event(WORK, "focus", event(at(today, 11, 30), at(today, 13), "Focus time")),
                Event(PERSONAL, "lunch", event(at(today, 13), at(today, 14), "Lunch with Ana", "Café Lomi")),
                Event(PERSONAL, "run", event(at(today, 18, 30), at(today, 19, 30), "Evening run")),
                Event(PERSONAL, "dentist", event(at(today.plusDays(1), 8, 15), at(today.plusDays(1), 9), "Dentist", reminders = listOf(60, 1440))),
                Event(WORK, "launch", event(at(today.plusDays(2), 15), at(today.plusDays(2), 16, 30), "Launch planning", reminders = listOf(15))),
                Event(WORK, "offsite", event(at(today.plusDays(5), 0), at(today.plusDays(7), 0), "Team offsite", "Lisbon", allDay = true)),
                Event(PERSONAL, "birthday", event(at(today.plusDays(3), 0), at(today.plusDays(3), 0), "Mina’s birthday", allDay = true)),
                Event(HOLIDAYS, "holiday", event(at(today.plusDays(9), 0), at(today.plusDays(9), 0), "Public holiday", allDay = true)),
                Event(PERSONAL, "flight", event(at(today.plusDays(4), 22), at(today.plusDays(5), 1, 30), "Flight to Lisbon")),
                Event(PERSONAL, "concert", event(at(today.minusDays(6), 20), at(today.minusDays(6), 22, 30), "Concert")),
            )
        }
    }
}
