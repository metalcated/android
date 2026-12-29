package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.background.EventAlert
import dev.metalcated.mirador.background.NotificationPermission
import dev.metalcated.mirador.background.NotificationStore
import dev.metalcated.mirador.core.CalendarProblem
import dev.metalcated.mirador.core.CalendarProvider
import dev.metalcated.mirador.core.EventAnswer
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventPerson
import dev.metalcated.mirador.core.EventReminder
import dev.metalcated.mirador.core.EventReply
import dev.metalcated.mirador.core.EventScope
import dev.metalcated.mirador.core.InvitationStand
import dev.metalcated.mirador.core.RefusedEventChange
import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.engine.OAuthConfig
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail
import dev.metalcated.mirador.model.FakeEngine.Companion.imap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The calendar: what it shows, events written, changed, deleted and answered, the calendars themselves, syncing and reminders. */
class CalendarTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 9)
    private var now = today.atTime(10, 20).atZone(zone).toInstant().toEpochMilli()
    private val notifier = FakeNotifier()
    private val store = NotificationStore()
    private val google = OAuthConfig.make("123-abc.apps.googleusercontent.com", "", "com.googleusercontent.apps.123-abc")

    private fun engine(keeper: SampleCalendar = SampleCalendar(today)) = CalendarEngine(FakeEngine(listOf(gmail, imap)), keeper)

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun model(engine: CalendarEngine, scope: TestScope, oauth: OAuthConfig = OAuthConfig.make("", "", "x")) = AppModel(
        open = { EngineHost(engine, oauth, Dispatchers.Unconfined, functions = FakeFunctions(), sleep = {}) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        upkeep = Upkeep(notifier, store, FakeScheduler(), now = { now }, sleep = {}),
    )

    /** Started, and the calendar in front. */
    private fun shown(engine: CalendarEngine, scope: TestScope, oauth: OAuthConfig = OAuthConfig.make("", "", "x")) = model(engine, scope, oauth).also {
        it.start()
        it.calendarShown()
    }

    private val AppModel.calendar get() = state.value.calendar
    private val AppModel.opened get() = calendar.sheet as CalendarSheet.Event
    private val AppModel.form get() = (calendar.sheet as CalendarSheet.Edit).form
    private fun AppModel.titles(day: LocalDate = today) = calendar.on(day).map { it.title }
    private fun AppModel.row(title: String, day: LocalDate = today) = calendar.on(day).first { it.title == title }

    // Looking at it

    @Test fun itShowsTodayAndSyncsAsItComesInFront() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        assertEquals(today, model.calendar.day)
        assertEquals(listOf("Standup", "Design review", "Focus time", "Lunch with Ana", "Evening run"), model.titles())
        assertEquals(listOf("sync null"), engine.calls)
        assertFalse(model.calendar.isSyncing)
        // In front again right after: not again.
        model.calendarShown()
        assertEquals(1, engine.calls.size)
        // A while later it is; and at once when a change waits.
        now += CALENDAR_SHOWN_MS
        model.calendarShown()
        assertEquals(2, engine.calls.size)
        engine.waits = true
        model.calendarShown()
        assertEquals(3, engine.calls.size)
    }

    @Test fun aCalendarOnlyHereSyncsWithNothing() = runTest {
        val engine = engine(SampleCalendar(today, sources = emptyList(), calendars = emptyList(), events = emptyList()))
        val model = shown(engine, this)
        assertTrue(model.calendar.isEmpty)
        model.startAdding(AddWay.Device)
        model.addDeviceCalendar(" Family ", 0x7C5CFFu)
        assertEquals(listOf("Family"), model.calendar.calendars.map { it.name })
        assertFalse(model.calendar.isEmpty)
        assertFalse(model.calendar.syncs)
        assertNull(model.calendar.adding)
    }

    @Test fun anotherMonthIsReadAsItComesInFront() = runTest {
        val model = shown(engine(), this)
        val later = today.plusMonths(5).withDayOfMonth(1)
        assertEquals(emptyList<String>(), model.titles(LocalDate.of(2027, 5, 3)))
        model.showDay(later)
        // Standup, every Monday, Wednesday and Friday.
        assertEquals(listOf("Standup"), model.titles(LocalDate.of(2027, 5, 3)))
        model.showToday()
        assertEquals(today, model.calendar.day)
    }

    @Test fun theViewPickedIsTheOneShownNextTime() = runTest {
        val model = shown(engine(), this)
        model.setCalendarView(CalendarView.Agenda)
        assertEquals(CalendarView.Agenda, model.device.settings.calendarView)
        val before = model.calendar.loaded!!.endInclusive
        model.showLaterEvents()
        assertTrue(model.calendar.loaded!!.endInclusive > before)
        assertEquals(2 * AGENDA_DAYS, model.calendar.agendaDays)
    }

    @Test fun aSearchFindsWhatIsToCome() = runTest {
        val model = shown(engine(), this)
        model.searchCalendar("lisbon")
        assertEquals(setOf("Team offsite", "Flight to Lisbon"), model.calendar.found!!.map { it.title }.toSet())
        model.searchCalendar("nothing like it")
        assertEquals(emptyList<String>(), model.calendar.found!!.map { it.title })
        model.searchCalendar("")
        assertNull(model.calendar.found)
    }

    // Writing events

    @Test fun aNewEventIsAddedShownAndSent() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.startEvent()
        val form = model.form
        assertEquals(today.atTime(11, 0), form.start)
        assertEquals(today.atTime(12, 0), form.end)
        assertEquals(listOf(STANDARD_REMINDER), form.draft.reminders)
        assertFalse(form.isChanged)
        form.change { it.copy(title = "Call") }
        form.calendarId = SampleCalendar.PERSONAL
        engine.calls.clear()
        model.saveEvent(form, EventScope.ALL)
        assertNull(model.calendar.sheet)
        assertTrue("Call" in model.titles())
        assertEquals(listOf("add personal Call", "sync null"), engine.calls)
        assertEquals(Toast.What.EventAdded, model.state.value.toast?.what)
        // The next one is offered the same calendar, and a reminder asks for notifications once.
        assertEquals(SampleCalendar.PERSONAL, model.device.settings.calendarForEvents)
        assertTrue(model.state.value.notifications.isAsking)
        assertTrue(model.state.value.notifications.asksForEvents)
    }

    @Test fun oneThatCannotBeSavedStaysOpenAndSaysWhy() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.startEvent()
        val form = model.form
        form.change { it.copy(title = "Call") }
        engine.fail(CalendarProblem.Repeat)
        model.saveEvent(form, EventScope.ALL)
        assertEquals(form, model.form)
        assertFalse(form.isSaving)
        assertEquals(Words.Resource(R.string.calendar_failure_repeat), form.refusal)
        // Tried again, it goes.
        model.saveEvent(form, EventScope.ALL)
        assertNull(model.calendar.sheet)
        assertTrue("Call" in model.titles())
    }

    @Test fun withNoCalendarToWriteInNewEventOffersToAddOne() = runTest {
        val model = shown(engine(SampleCalendar(today, sources = emptyList(), calendars = emptyList(), events = emptyList())), this)
        model.startEvent()
        assertEquals(CalendarSheet.Calendars, model.calendar.sheet)
    }

    @Test fun anEventOfASeriesIsChangedAsAsked() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        val row = model.row("Standup")
        model.openEvent(row)
        assertEquals("Standup", model.opened.details?.row?.title)
        model.editEvent(row)
        val form = model.form
        assertEquals(today.atTime(9, 30), form.start)
        form.change { it.copy(title = "Daily") }
        engine.calls.clear()
        model.saveEvent(form, EventScope.FOLLOWING)
        assertEquals("change standup 2026-12-09 FOLLOWING", engine.calls.first())
        assertEquals(Toast.What.EventSaved, model.state.value.toast?.what)
        assertTrue("Daily" in model.titles())
    }

    @Test fun anotherCalendarMovesTheEventThere() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.editEvent(model.row("Focus time"))
        model.form.calendarId = SampleCalendar.PERSONAL
        engine.calls.clear()
        model.saveEvent(model.form, EventScope.ALL)
        assertEquals(listOf("change focus null ALL", "move focus personal"), engine.calls.take(2))
        assertEquals(SampleCalendar.PERSONAL, model.row("Focus time").key.calendarId)
    }

    @Test fun aCopyLeavesTheGuestsOut() = runTest {
        val model = shown(engine(), this)
        model.duplicateEvent(model.row("Design review"))
        val form = model.form
        assertTrue(form.isNew)
        assertEquals("Design review", form.draft.title)
        assertEquals("Studio, second floor", form.draft.place)
        assertEquals(emptyList<EventPerson>(), form.draft.guests)
        assertEquals(SampleCalendar.WORK, form.calendarId)
    }

    @Test fun aDeletedEventIsGoneAndItsPageCloses() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        val row = model.row("Evening run")
        model.openEvent(row)
        engine.calls.clear()
        model.deleteEvent(row, EventScope.ALL)
        assertNull(model.calendar.sheet)
        assertFalse("Evening run" in model.titles())
        assertEquals(listOf("delete run null ALL", "sync null"), engine.calls)
    }

    @Test fun anOpenEventDeletedElsewhereCloses() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        val row = model.row("Evening run")
        model.openEvent(row)
        engine.keeper.delete(row.key)
        model.readCalendar()
        assertNull(model.calendar.sheet)
    }

    // Answers

    @Test fun anAnswerTheServerTellsNeedsNoEmail() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        val row = model.row("Design review")
        model.openEvent(row)
        model.answerEvent(row, EventAnswer.YES, all = true) { "Accepted" }
        assertEquals(EventAnswer.YES, model.row("Design review").answer)
        assertEquals(EventAnswer.YES, model.opened.details?.row?.answer)
        assertNull(model.state.value.composer)
    }

    @Test fun anAnswerItDoesNotTellOpensAsAnEmailToSend() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        val row = model.row("Design review")
        engine.reply = EventReply(EventPerson("Maya Chen", "maya@example.com"), "Design review", EventAnswer.NO, imap.id, imap.email, byteArrayOf(1))
        model.answerEvent(row, EventAnswer.NO, all = true) { "Declined: ${it.title}" }
        val composer = model.state.value.composer
        assertEquals(listOf("maya@example.com"), composer?.to)
        assertEquals("Declined: Design review", composer?.subject)
        assertEquals(listOf("invite.ics"), composer?.files?.map { it.name })
        assertEquals(imap.id, composer?.from)
        assertNull(model.calendar.sheet)
    }

    // The calendars

    @Test fun aHiddenCalendarsEventsGoAndComeBack() = runTest {
        val model = shown(engine(), this)
        val work = model.calendar.calendar(SampleCalendar.WORK)!!
        model.showCalendar(work, false)
        assertEquals(listOf("Lunch with Ana", "Evening run"), model.titles())
        model.showOnly(work)
        assertEquals(listOf("Standup", "Design review", "Focus time"), model.titles())
        assertEquals(listOf(SampleCalendar.WORK), model.calendar.calendars.filter { it.shown }.map { it.id })
    }

    @Test fun onlyWhatChangedOfItsLookIsKept() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        val work = model.calendar.calendar(SampleCalendar.WORK)!!
        engine.calls.clear()
        model.setCalendarLook(work, "  ", work.color)
        assertEquals(emptyList<String>(), engine.calls)
        model.setCalendarLook(work, "Studio", 0x2F9BFFu)
        assertEquals("Studio", model.calendar.calendar(SampleCalendar.WORK)?.name)
        assertEquals(0x2F9BFFu, model.row("Focus time").color)
    }

    @Test fun aServerElsewhereGetsThePasswordOnlyWithAYes() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.startAdding(AddWay.Account)
        engine.fail(CalendarProblem.Elsewhere("https://dav.example.net"))
        engine.calls.clear()
        model.addCalendarAccount("", "ana@example.org", "secret")
        assertEquals("https://dav.example.net", model.calendar.adding?.elsewhere)
        assertEquals(1, engine.calls.size)
        model.addCalendarAccount("https://dav.example.net", "ana@example.org", "secret")
        assertNull(model.calendar.adding)
        assertEquals(listOf("account https://dav.example.net ana@example.org secret", "sync account"), engine.calls.drop(1))
    }

    @Test fun aWrongPasswordSaysSoOnItsPage() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.startAdding(AddWay.Edit("account", "dav.example.org", "ana@example.org"))
        engine.fail(CalendarProblem.SignIn)
        model.changeCalendarAccount("account", "dav.example.org", "ana@example.org", "wrong")
        assertEquals(Words.Resource(R.string.calendar_failure_sign_in), model.calendar.adding?.refusal)
        assertFalse(model.calendar.adding!!.isBusy)
        assertNull(model.state.value.alert)
    }

    @Test fun aGmailAddressIsAskedAtGoogle() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.startAdding(AddWay.Account)
        engine.calls.clear()
        // Without a sign-in on Google's page in this build, an app password opens them.
        engine.fail(CalendarProblem.SignIn)
        model.addCalendarAccount("", "ana@gmail.com", "its password")
        assertEquals(Words.Resource(R.string.calendar_google_refused), model.calendar.adding?.refusal)
        assertEquals(AddWay.Account, model.calendar.adding?.way)
        model.addCalendarAccount("", "ana@gmail.com ", "abcd efgh ijkl mnop")
        assertEquals(
            listOf("account google.com ana@gmail.com its password", "account google.com ana@gmail.com abcd efgh ijkl mnop", "sync account"),
            engine.calls,
        )
        assertNull(model.calendar.adding)
    }

    @Test fun aGmailAddressGoesToGooglesPageWhereThereIsOne() = runTest {
        val engine = engine()
        engine.providers = listOf(CalendarProvider.GOOGLE)
        val model = shown(engine, this, google)
        model.loadCalendarOffers()
        model.startAdding(AddWay.Account)
        engine.calls.clear()
        model.addCalendarAccount("", "ana@gmail.com", "secret")
        assertEquals(AddWay.Provider(CalendarProvider.GOOGLE, hint = "ana@gmail.com"), model.calendar.adding?.way)
        assertEquals(listOf("begin GOOGLE null ana@gmail.com"), engine.calls)
    }

    @Test fun googlesPageAddsItsCalendars() = runTest {
        val engine = engine()
        engine.providers = listOf(CalendarProvider.GOOGLE, CalendarProvider.MICROSOFT)
        val model = shown(engine, this, google)
        model.loadCalendarOffers()
        // Microsoft has no sign-in in this build.
        assertEquals(listOf(CalendarProvider.GOOGLE), model.calendar.providers)
        engine.calls.clear()
        model.startAdding(AddWay.Provider(CalendarProvider.GOOGLE))
        model.signInToCalendars(AddWay.Provider(CalendarProvider.GOOGLE))
        assertTrue(model.calendar.adding!!.inBrowser)
        assertFalse(model.state.value.isSigningIn)
        assertEquals("https://accounts.example.com/sign-in", model.pages.first())
        model.finishSignIn("com.googleusercontent.apps.123-abc:/oauth2redirect?code=ok")
        assertNull(model.calendar.adding)
        assertEquals(listOf("begin GOOGLE null null", "finish r1", "sync account"), engine.calls)
    }

    @Test fun aSignInLeftIsCancelled() = runTest {
        val engine = engine()
        engine.providers = listOf(CalendarProvider.GOOGLE)
        val model = shown(engine, this, google)
        val way = AddWay.Provider(CalendarProvider.GOOGLE, "account", "ana@gmail.com")
        model.startAdding(way)
        model.signInToCalendars(way)
        model.stopAdding()
        assertNull(model.calendar.adding)
        assertEquals("cancel r1", engine.calls.last())
        // Its page, answered after all, does nothing.
        engine.calls.clear()
        model.finishSignIn("com.googleusercontent.apps.123-abc:/oauth2redirect?code=late")
        assertEquals(emptyList<String>(), engine.calls)
    }

    @Test fun aChangeAServerRefusedIsSaidOnce() = runTest {
        val engine = engine()
        engine.refused = listOf(RefusedEventChange("Launch planning", CalendarProblem.Changed))
        val model = shown(engine, this)
        assertEquals("Launch planning", model.calendar.list?.refused?.single()?.title)
        model.refusedChangesSeen()
        assertEquals(0, model.calendar.list?.refused?.size)
        model.readCalendar()
        assertEquals(0, model.calendar.list?.refused?.size)
    }

    // Invitations

    private val ics = """
        BEGIN:VCALENDAR
        BEGIN:VEVENT
        SUMMARY:Offsite dinner
        LOCATION:Lisbon
        DTSTART:20261209T190000
        DTEND:20261209T210000
        END:VEVENT
        END:VCALENDAR
    """.trimIndent().toByteArray()

    @Test fun anInvitationIsAddedToACalendarHere() = runTest {
        val engine = engine()
        val model = model(engine, this).also { it.start() }
        val event = model.invitationsIn(ics).single()
        assertEquals(InvitationStand.Add(SampleCalendar.WORK), event.stand)
        assertTrue(model.addInvitation(ics, event.uid, SampleCalendar.PERSONAL))
        assertEquals(Toast.What.AddedToCalendar("Personal"), model.state.value.toast?.what)
        val there = model.invitationsIn(ics).single().stand as InvitationStand.There
        assertEquals(SampleCalendar.PERSONAL, there.key.calendarId)
        // Its page comes over the calendar, which comes in front.
        val openings = model.calendar.openings
        model.openEvent(there.key, null)
        assertEquals(openings + 1, model.calendar.openings)
        assertEquals("Offsite dinner", model.opened.row.title)
        assertEquals(today, model.calendar.day)
    }

    @Test fun aFileThatIsNoInvitationHasNone() = runTest {
        val model = model(engine(), this).also { it.start() }
        assertEquals(0, model.invitationsIn("hello".toByteArray()).size)
    }

    // Reminders

    @Test fun remindersAheadAreHandedToTheSystem() = runTest {
        notifier.status = NotificationPermission.Allowed
        val engine = engine()
        val model = shown(engine, this)
        val row = model.row("Design review")
        val at = row.startsAtMs - 10 * 60_000
        engine.reminders = listOf(EventReminder(at, row), EventReminder(at, row.copy(cancelled = true)))
        model.scheduleEventAlerts()
        val alert = notifier.eventAlerts.single()
        assertEquals("Design review" to at, alert.title to alert.fireAtMs)
        // An event that moved gets another alarm, and the same notification.
        val moved = EventAlert.of(EventReminder(at + 60_000, row.copy(startsAtMs = row.startsAtMs + 60_000)))
        assertFalse(alert.id == moved.id)
        assertEquals(alert.tag, moved.tag)
        assertEquals(alert.id, EventAlert.of(EventReminder(at, row)).id)
    }

    @Test fun aTappedReminderOpensItsEventOnceSignedIn() = runTest {
        val model = model(engine(), this)
        model.openEvent(EventKey(SampleCalendar.WORK, "standup"), "2026-12-11")
        assertNull(model.calendar.sheet)
        model.start()
        assertEquals("2026-12-11", model.opened.row.occurrence)
        assertEquals(LocalDate.of(2026, 12, 11), model.calendar.day)
        assertNotNull(model.calendar.list)
    }

    @Test fun aReminderOfAnEventThatIsGoneSaysSo() = runTest {
        val model = model(engine(), this).also { it.start() }
        model.openEvent(EventKey(SampleCalendar.WORK, "gone"), null)
        assertNull(model.calendar.sheet)
        assertEquals(MailError.NotFound, model.state.value.alert)
    }

    // The keyboard

    @Test fun mailShortcutsWaitWhileAnEventIsOpen() = runTest {
        val model = shown(engine(), this)
        assertTrue(model.state.value.mailIsInFront(isSearching = false))
        model.openEvent(model.row("Focus time"))
        assertFalse(model.state.value.mailIsInFront(isSearching = false))
        model.closeCalendarSheet()
        assertTrue(model.state.value.mailIsInFront(isSearching = false))
    }

    @Test fun anEventAtAnHourPickedStartsThen() = runTest {
        val model = shown(engine(), this)
        model.startEvent(today.plusDays(1).atTime(LocalTime.of(16, 30)))
        assertEquals(today.plusDays(1).atTime(16, 30), model.form.start)
        model.startEvent(today.atStartOfDay(), allDay = true)
        assertTrue(model.form.draft.allDay)
        assertEquals(emptyList<Long>(), model.form.draft.reminders)
    }
}
