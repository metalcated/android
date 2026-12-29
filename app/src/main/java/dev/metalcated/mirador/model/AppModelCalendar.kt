package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.background.EventAlert
import dev.metalcated.mirador.background.NotificationPermission
import dev.metalcated.mirador.core.EventAnswer
import dev.metalcated.mirador.core.EventInvitation
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventReply
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.core.EventScope
import dev.metalcated.mirador.engine.MailEngine
import dev.metalcated.mirador.engine.MailError
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

// The calendar (desktop: `src/calendar`): what its screens show, its events and what is done
// with them, syncing and reminders. The engine keeps the events, on the phone, and sends the
// changes; the calendars themselves are added in AppModelCalendars.

internal fun AppModel.updateCalendar(change: (CalendarState) -> CalendarState) =
    _state.update { it.copy(calendar = change(it.calendar)) }

private fun AppModel.nowHere(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(upkeep.now()), ZoneId.systemDefault())

// Reading

/** The days read around [day]: what a swipe or two away shows is there already. */
private fun CalendarState.span(): ClosedRange<LocalDate> = when (view) {
    CalendarView.Agenda -> day..day.plusDays(agendaDays - 1)
    else -> {
        val month = YearMonth.from(day)
        month.minusMonths(1).atDay(1).minusDays(7)..month.plusMonths(1).atEndOfMonth().plusDays(14)
    }
}

/** The calendars and the events around the day in front, as the phone has them. Disk the first time. */
internal suspend fun AppModel.readCalendar(report: Boolean = false) {
    val zone = ZoneId.systemDefault()
    val span = _state.value.calendar.span()
    val turn = ++calendarReads
    val (list, events) = engine(null, report = report) { engine ->
        engine.setCalendarTimeZone(zone.id)
        val from = span.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = span.endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        engine.calendars() to engine.events(from, to)
    } ?: return
    // One read started later has what is newer.
    if (turn != calendarReads) return
    updateCalendar {
        it.copy(list = list, events = byDay(events, span, zone), loaded = span, today = nowHere().toLocalDate())
    }
    readSearch()
    readOpenEvent()
}

/** The event that is open, read again: it may have been changed, or be gone. */
private suspend fun AppModel.readOpenEvent() {
    val open = _state.value.calendar.sheet as? CalendarSheet.Event ?: return
    readEvent(open.row.key, open.row.occurrence)
}

private suspend fun AppModel.readEvent(key: EventKey, occurrence: String?): Boolean {
    val host = host ?: return false
    val details = try {
        host.call { it.event(key, occurrence) }
    } catch (error: MailError) {
        if (error == MailError.NotFound) {
            updateCalendar { state -> if (state.shows(key, occurrence)) state.copy(sheet = null) else state }
        } else {
            handle(error, null, report = true)
        }
        return false
    }
    updateCalendar { state ->
        if (state.shows(key, occurrence)) state.copy(sheet = CalendarSheet.Event(details.row, details)) else state
    }
    return true
}

private fun CalendarState.shows(key: EventKey, occurrence: String?): Boolean =
    (sheet as? CalendarSheet.Event)?.row?.isSame(key, occurrence) == true

// Looking at it

/** The calendar came in front: as the phone has it, then synced when that was a while ago. */
fun AppModel.calendarShown() {
    work.launch {
        if (_state.value.calendar.list == null) {
            updateCalendar { it.copy(view = device.settings.calendarView, day = nowHere().toLocalDate()) }
        }
        readCalendar(report = true)
        launch { bringMailCalendars() }
        syncCalendarsIfDue(CALENDAR_SHOWN_MS)
    }
}

fun AppModel.setCalendarView(view: CalendarView) {
    if (_state.value.calendar.view == view) return
    device.settings.calendarView = view
    updateCalendar { it.copy(view = view, agendaDays = AGENDA_DAYS) }
    readMissing()
}

/** [day] in front, in the view shown. */
fun AppModel.showDay(day: LocalDate, view: CalendarView? = null) {
    if (view != null) device.settings.calendarView = view
    updateCalendar { it.copy(day = day, view = view ?: it.view, agendaDays = AGENDA_DAYS) }
    readMissing()
}

fun AppModel.showToday() = showDay(nowHere().toLocalDate())

/** The agenda's "Show later events". */
fun AppModel.showLaterEvents() {
    updateCalendar { it.copy(agendaDays = it.agendaDays + AGENDA_DAYS) }
    readMissing()
}

/** Reads the events when the days shown are not all among those read. */
private fun AppModel.readMissing() {
    val state = _state.value.calendar
    val span = state.span()
    val loaded = state.loaded
    if (loaded == null || span.start < loaded.start || span.endInclusive > loaded.endInclusive) work.launch { readCalendar() }
}

/** Searches the events, those to come first; nothing typed closes the search. */
fun AppModel.searchCalendar(query: String) {
    updateCalendar { it.copy(query = query, found = if (query.isBlank()) null else it.found.orEmpty()) }
    work.launch { readSearch() }
}

private suspend fun AppModel.readSearch() {
    val query = _state.value.calendar.query
    if (query.isBlank()) return
    val found = engine(null) { it.searchEvents(query.trim(), MOST_FOUND) } ?: return
    updateCalendar { if (it.query == query) it.copy(found = found) else it }
}

private const val MOST_FOUND = 60u

// An event

fun AppModel.openEvent(row: EventRow) {
    updateCalendar { it.copy(sheet = CalendarSheet.Event(row)) }
    work.launch { readEvent(row.key, row.occurrence) }
}

/** An event found by its key alone: a reminder that was tapped, or an invitation's. The calendar comes in front on its day. */
fun AppModel.openEvent(key: EventKey, occurrence: String?) {
    work.launch {
        state.first { it.phase == Phase.SignedIn }
        val details = engine(null, report = true) { engine ->
            engine.setCalendarTimeZone(ZoneId.systemDefault().id)
            engine.event(key, occurrence)
        } ?: return@launch
        updateCalendar {
            it.copy(
                view = if (it.list == null) device.settings.calendarView else it.view,
                day = details.row.days().start,
                sheet = CalendarSheet.Event(details.row, details),
                openings = it.openings + 1,
            )
        }
        readCalendar()
    }
}

fun AppModel.showCalendars() = updateCalendar { it.copy(sheet = CalendarSheet.Calendars) }

/** Closes what is open over the calendar. An event being written is let go: its page asks first. */
fun AppModel.closeCalendarSheet() = updateCalendar { it.copy(sheet = null) }

/** A new event at [start], or at the next hour of the day in front; with no calendar to put it in, the way to add one. */
fun AppModel.startEvent(start: LocalDateTime? = null, allDay: Boolean = false) {
    work.launch {
        val day = _state.value.calendar.let { if (it.list == null) nowHere().toLocalDate() else it.day }
        val from = start ?: nextStart(day, nowHere())
        val made = engine(null, report = true) { engine ->
            engine.setCalendarTimeZone(ZoneId.systemDefault().id)
            val calendar = engine.calendarForNewEvent(device.settings.calendarForEvents)
            val draft = engine.newEventDraft(from.written, (if (allDay) from else from.plusHours(1)).written, allDay)
            calendar to if (allDay) draft else draft.copy(reminders = listOf(STANDARD_REMINDER))
        } ?: return@launch
        if (_state.value.calendar.list == null) readCalendar()
        val calendar = made.first
        updateCalendar {
            if (calendar == null) it.copy(sheet = CalendarSheet.Calendars)
            else it.copy(sheet = CalendarSheet.Edit(EventForm(made.second, calendar, functions = functions)))
        }
    }
}

/** Minutes before a new event that its reminder comes, until changed (desktop: `form.rs`). */
internal const val STANDARD_REMINDER = 15L

fun AppModel.editEvent(row: EventRow) {
    work.launch {
        val (draft, details) = engine(null, report = true) { it.eventDraft(row.key, row.occurrence) to it.event(row.key, row.occurrence) } ?: return@launch
        val form = EventForm(draft, row.key.calendarId, row.key, row.occurrence, details.guestsTold, functions)
        updateCalendar { it.copy(sheet = CalendarSheet.Edit(form)) }
    }
}

/** The same again as a new event, without its guests: they were asked to the other one. */
fun AppModel.duplicateEvent(row: EventRow) {
    work.launch {
        val (draft, calendar) = engine(null, report = true) { engine ->
            val from = engine.eventDraft(row.key, row.occurrence)
            val new = engine.newEventDraft(from.start, from.end, from.allDay)
            val copy = new.copy(
                title = from.title, place = from.place, notes = from.notes, link = from.link, zone = from.zone, endZone = from.endZone,
                reminders = from.reminders, free = from.free, privacy = from.privacy, categories = from.categories,
            )
            copy to engine.calendarForNewEvent(row.key.calendarId)
        } ?: return@launch
        if (calendar == null) return@launch
        updateCalendar { it.copy(sheet = CalendarSheet.Edit(EventForm(draft, calendar, functions = functions))) }
    }
}

/** Saves what the editor has, for as much of its series as [scope] says, and closes it. */
fun AppModel.saveEvent(form: EventForm, scope: EventScope) {
    if (form.isSaving || !form.check()) return
    form.isSaving = true
    work.launch {
        val key = form.key
        val calendar = form.calendarId
        val draft = form.draft
        val saved = tried { engine ->
            if (key == null) {
                engine.addEvent(calendar, draft)
            } else {
                engine.changeEvent(key, form.occurrence, scope, draft)
                if (form.changesCalendar) engine.moveEvent(key, calendar)
            }
        }
        form.isSaving = false
        saved.onFailure {
            form.refusal = (it as MailError).words
            return@launch
        }
        device.settings.calendarForEvents = calendar
        updateCalendar {
            // Where it is now, when that is not what the calendar shows.
            val day = form.startDay
            it.copy(sheet = null, day = if (key == null && it.view != CalendarView.Agenda) day else it.day)
        }
        show(Toast(if (key == null) Toast.What.EventAdded else Toast.What.EventSaved))
        calendarChanged()
        if (draft.reminders.isNotEmpty()) askToRemind()
    }
}

/** Reminders need Android's leave to notify: the first event with one asks, as the first new mail does. */
private suspend fun AppModel.askToRemind() {
    if (upkeep.store.asked || upkeep.notifier.permission() != NotificationPermission.NotAsked) return
    updateNotifications { it.copy(isAsking = true, asksForEvents = true) }
}

fun AppModel.deleteEvent(row: EventRow, scope: EventScope) {
    work.launch {
        engine(null, report = true) { it.deleteEvent(row.key, row.occurrence, scope) } ?: return@launch
        updateCalendar { it.copy(sheet = null) }
        show(Toast(Toast.What.EventDeleted))
        calendarChanged()
    }
}

/**
 * The person's answer to an event they are invited to, for all of a series or the one shown.
 * Where the calendar's server does not tell the organizer, the answer opens as an email with
 * [subject] to send.
 */
fun AppModel.answerEvent(row: EventRow, answer: EventAnswer, all: Boolean, subject: (EventReply) -> String) {
    work.launch {
        val host = host ?: return@launch
        val reply = try {
            host.call { it.answerEvent(row.key, if (all) null else row.occurrence, answer) }
        } catch (error: MailError) {
            handle(error, null, report = true)
            return@launch
        }
        calendarChanged()
        if (reply != null) writeAnswer(reply, subject(reply))
    }
}

/** An answer as an email to the organizer, with the calendar file that tells their calendar, for the person to send. */
internal suspend fun AppModel.writeAnswer(reply: EventReply, subject: String) {
    val from = reply.accountId?.takeIf { id -> _state.value.accounts.any { it.id == id } } ?: _state.value.defaultFrom ?: return
    val composer = Composer(Composer.Kind.New, from, functions)
    composer.alias = _state.value.account(from)?.alias(reply.from)
    composer.to = listOf(reply.to.email)
    composer.subject = subject
    composer.signature = startingSignature(from, composer.alias)
    composer.applyAlwaysBcc(_state.value.alwaysBcc(from))
    composer.files += Composer.File("invite.ics", "text/calendar", reply.file)
    startProtected(composer)
    updateCalendar { it.copy(sheet = null) }
    present(composer)
}

/** A message to everyone on an event but the person themselves. */
fun AppModel.writeToGuests(open: CalendarSheet.Event) {
    val details = open.details ?: return
    val from = _state.value.defaultFrom ?: return
    val own = _state.value.ownAddresses.map { it.lowercase() }.toSet()
    val guests = (listOfNotNull(details.organizer?.email) + details.guests.filterNot { it.isMe }.map { it.person.email })
        .distinctBy { it.lowercase() }.filterNot { it.lowercase() in own }
    work.launch {
        val composer = Composer(Composer.Kind.New, from, functions)
        composer.alias = _state.value.account(from)?.newMessageAlias
        composer.to = guests
        composer.subject = open.row.title
        composer.signature = startingSignature(from, composer.alias)
        composer.applyAlwaysBcc(_state.value.alwaysBcc(from))
        startProtected(composer)
        updateCalendar { it.copy(sheet = null) }
        present(composer)
    }
}

// Invitations in an email

/** The events of a calendar [file] in an email, and what can be done with each here; none for a file that is not one. */
suspend fun AppModel.invitationsIn(file: ByteArray): List<EventInvitation> = engine(null) { engine ->
    engine.setCalendarTimeZone(ZoneId.systemDefault().id)
    engine.eventInvitations(file, device.settings.calendarForEvents)
}.orEmpty()

/** Puts an invitation's event in a calendar. Whether it is there. */
suspend fun AppModel.addInvitation(file: ByteArray, uid: String, calendarId: String): Boolean {
    engine(null, report = true) { it.addFromInvitation(file, uid, calendarId) } ?: return false
    if (_state.value.calendar.list == null) readCalendar()
    val name = _state.value.calendar.calendar(calendarId)?.name.orEmpty()
    show(Toast(Toast.What.AddedToCalendar(name)))
    calendarChanged()
    return true
}

/** Takes the newer copy an email has of an event over into the calendar. */
suspend fun AppModel.updateFromInvitation(file: ByteArray, uid: String, key: EventKey): Boolean {
    engine(null, report = true) { it.updateFromInvitation(file, uid, key) } ?: return false
    show(Toast(Toast.What.EventSaved))
    calendarChanged()
    return true
}

/** Takes an event that was called off out of the calendar. */
suspend fun AppModel.removeCalledOff(file: ByteArray, uid: String, key: EventKey): Boolean {
    engine(null, report = true) { it.removeCalledOff(file, uid, key) } ?: return false
    show(Toast(Toast.What.EventDeleted))
    calendarChanged()
    return true
}

/** Accept, Maybe or Decline on an invitation in an email that came to [accountId]. Whether it was taken. */
suspend fun AppModel.answerInvitation(
    file: ByteArray,
    uid: String,
    accountId: String,
    answer: EventAnswer,
    subject: (EventReply) -> String,
): Boolean {
    val host = host ?: return false
    val reply = try {
        host.call { it.answerInvitation(file, uid, accountId, device.settings.calendarForEvents, answer) }
    } catch (error: MailError) {
        handle(error, null, report = true)
        return false
    }
    calendarChanged()
    if (reply != null) writeAnswer(reply, subject(reply))
    return true
}

// Syncing

/** Something was changed here: shown at once, its reminders set again, and sent to its server. */
internal suspend fun AppModel.calendarChanged() {
    readCalendar()
    scheduleEventAlerts()
    if (_state.value.calendar.syncs) work.launch { syncCalendars() }
}

/**
 * Sends what was changed here and brings what is new, for one source or all of them. What went
 * wrong is shown on each calendar's account, and a change a server refused in a dialog; never
 * an alert for being offline. Network.
 */
suspend fun AppModel.syncCalendars(sourceId: String? = null) {
    if (_state.value.calendar.isSyncing) {
        // The one under way goes once more for it (the engine's own rule), and this returns at once.
        engine(null) { it.syncCalendars(sourceId) }
        return
    }
    updateCalendar { it.copy(isSyncing = true) }
    calendarSyncedAt = upkeep.now()
    engine(null) { it.syncCalendars(sourceId) }
    updateCalendar { it.copy(isSyncing = false) }
    readCalendar()
    scheduleEventAlerts()
}

/** Pulled down, or the button: synced now. */
fun AppModel.syncCalendarsNow() {
    work.launch { syncCalendars() }
}

/** Syncs when the last time was at least [everyMs] ago, or changes wait to be sent. */
private suspend fun AppModel.syncCalendarsIfDue(everyMs: Long) {
    if (_state.value.calendar.list == null) readCalendar()
    if (!_state.value.calendar.syncs || _state.value.calendar.isSyncing) return
    val waits = engine(null) { it.eventChangesWait() } == true
    if (waits || upkeep.now() - calendarSyncedAt >= everyMs) syncCalendars()
}

/** While Mirador is in front: the calendars synced, their reminders set, and today moved on at midnight. */
suspend fun AppModel.keepCalendarCurrent() {
    if (_state.value.phase != Phase.SignedIn) return
    readCalendar()
    scheduleEventAlerts()
    while (currentCoroutineContext().isActive) {
        syncCalendarsIfDue(CALENDAR_SYNC_MS)
        upkeep.sleep(60_000)
        if (nowHere().toLocalDate() == _state.value.calendar.today) continue
        readCalendar()
        scheduleEventAlerts()
    }
}

/** A background refresh's part: synced when due, and the reminders ahead set again. */
internal suspend fun AppModel.refreshCalendarInBackground() {
    readCalendar()
    syncCalendarsIfDue(CALENDAR_SYNC_MS)
    scheduleEventAlerts()
}

/** How often the calendars sync by themselves, and at least when the calendar comes in front. */
internal const val CALENDAR_SYNC_MS = 15 * 60_000L
internal const val CALENDAR_SHOWN_MS = 60_000L

/** What a server would not take was read: the notice goes. */
fun AppModel.refusedChangesSeen() {
    updateCalendar { state -> state.copy(list = state.list?.copy(refused = emptyList())) }
    work.launch { engine(null) { it.seenRefusedEventChanges() } }
}

// Reminders

/**
 * Hands the reminders of the coming days to the system, in place of those handed over before:
 * an alarm each, which shows it at its time also when Mirador is closed.
 */
internal suspend fun AppModel.scheduleEventAlerts() {
    val from = upkeep.now()
    val ahead = engine(null) { engine ->
        engine.setCalendarTimeZone(ZoneId.systemDefault().id)
        engine.eventReminders(from, from + ALERTS_AHEAD_MS)
    } ?: return
    upkeep.notifier.setEventAlerts(ahead.filterNot { it.event.cancelled }.take(MOST_ALERTS).map(EventAlert::of))
}

/** The clock's time zone changed, or the phone started again: the alarms are set for it. */
suspend fun AppModel.clockChanged() {
    if (!openEngine()) return
    scheduleEventAlerts()
    if (_state.value.calendar.list != null) readCalendar()
}

/** A refresh runs every 15 minutes or so and sets those that follow, so two weeks are ample. */
private const val ALERTS_AHEAD_MS = 14L * 24 * 60 * 60 * 1000
/** Android lets an app have 500 alarms waiting. */
private const val MOST_ALERTS = 100

/** Runs calendar calls whose failure is said in place, not in an alert. */
internal suspend fun <T> AppModel.tried(call: (MailEngine) -> T): Result<T> {
    val host = host ?: return Result.failure(MailError.Worded(R.string.error_failed))
    return try {
        Result.success(host.call(call))
    } catch (error: MailError) {
        Result.failure(error)
    }
}
