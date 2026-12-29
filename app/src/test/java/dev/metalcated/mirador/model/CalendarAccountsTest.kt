package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.background.NotificationStore
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.core.AppPasswordProvider
import dev.metalcated.mirador.core.CalendarMailLogin
import dev.metalcated.mirador.core.CalendarOrigin
import dev.metalcated.mirador.core.CalendarProblem
import dev.metalcated.mirador.core.CalendarProvider
import dev.metalcated.mirador.core.CalendarSource
import dev.metalcated.mirador.core.EventCalendar
import dev.metalcated.mirador.core.MailCalendars
import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.OAuthConfig
import dev.metalcated.mirador.engine.OAuthProvider
import dev.metalcated.mirador.model.FakeEngine.Companion.imap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The calendars' accounts: one changed, Google's by an app password, and those that come with the mail of theirs. */
class CalendarAccountsTest {
    private val today = LocalDate.of(2026, 12, 9)
    private val outlook = Account(id = "m1", email = "ana@outlook.com", kind = AccountKind.MICROSOFT, isDefault = true, aliases = emptyList())
    private val microsoft = OAuthConfig.make("", "11111111-2222-3333-4444-555555555555", "x")
    private val offer = CalendarMailLogin("m1", "ana@outlook.com", CalendarProvider.MICROSOFT)
    private val edit = AddWay.Edit("account", "https://dav.example.org", "ana@example.org")

    /** The sample's calendars, and one of the Microsoft account that uses its mail's sign-in. */
    private fun withMail(): SampleCalendar = SampleCalendar(
        today,
        sources = SampleCalendar.sampleSources + CalendarSource(
            "graph", CalendarOrigin.Microsoft("ana@outlook.com", "m1"), "ana@outlook.com",
            sendsInvitations = true, oneReminder = true, oneCalendar = false, problem = null,
        ),
        calendars = SampleCalendar.sampleCalendars + EventCalendar("graph-1", "graph", "Calendar", 0x2F9BFFu, writable = true, shown = true),
    )

    private fun engine(keeper: SampleCalendar = SampleCalendar(today)) =
        CalendarEngine(FakeEngine(listOf(outlook, imap)), keeper).also { it.providers = listOf(CalendarProvider.MICROSOFT) }

    /** Started, and the calendar in front. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun shown(engine: CalendarEngine, scope: TestScope, oauth: OAuthConfig = microsoft) = AppModel(
        open = { EngineHost(engine, oauth, Dispatchers.Unconfined, functions = FakeFunctions(), sleep = {}) },
        scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
        upkeep = Upkeep(FakeNotifier(), NotificationStore(), FakeScheduler(), now = { 1_797_000_000_000 }, sleep = {}),
    ).also {
        it.start()
        it.calendarShown()
        engine.calls.clear()
    }

    private val AppModel.calendar get() = state.value.calendar

    /** What Microsoft's page comes back with. */
    private fun AppModel.answered() {
        signInPageOpened()
        finishSignIn("${pending!!.scheme}://auth?code=ok")
    }

    // An account changed

    @Test fun anAccountMovedToAnotherServerSyncsThere() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.startAdding(edit)
        model.changeCalendarAccount("account", " https://new.example.org ", "ana@example.org ", "")
        assertEquals(listOf("change account https://new.example.org ana@example.org ", "sync account"), engine.calls)
        assertNull(model.calendar.adding)
    }

    @Test fun aChangeThatCannotBeMadeSaysWhyAndStays() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.startAdding(edit)
        for ((problem, words) in listOf(
            CalendarProblem.NeedsPassword to R.string.calendar_failure_needs_password,
            CalendarProblem.ChangesWait to R.string.calendar_failure_changes_wait,
            CalendarProblem.AlreadyHere to R.string.calendar_failure_already_here,
        )) {
            engine.fail(problem)
            model.changeCalendarAccount("account", "https://new.example.org", "ana@example.org", "")
            assertEquals(Words.Resource(words), model.calendar.adding?.refusal)
            assertEquals(edit, model.calendar.adding?.way)
            assertFalse(model.calendar.adding!!.isBusy)
        }
        assertTrue(engine.calls.none { it.startsWith("sync") })
        assertNull(model.state.value.alert)
    }

    @Test fun aNewServerElsewhereIsAskedAbout() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.startAdding(edit)
        engine.fail(CalendarProblem.Elsewhere("https://dav.example.net"))
        model.changeCalendarAccount("account", "example.net", "ana@example.org", "secret")
        assertEquals("https://dav.example.net", model.calendar.adding?.elsewhere)
        model.changeCalendarAccount("account", "https://dav.example.net", "ana@example.org", "secret")
        assertEquals(listOf("change account https://dav.example.net ana@example.org secret", "sync account"), engine.calls.drop(1))
        assertNull(model.calendar.adding)
    }

    @Test fun anAccountOfOneCalendarShowsAllOfThem() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        // Its page stays with the reason when they cannot be looked for.
        engine.fail(CalendarProblem.Offline)
        model.showWholeCalendarAccount(edit)
        assertEquals(edit, model.calendar.adding?.way)
        assertEquals(Words.Resource(R.string.calendar_failure_offline), model.calendar.adding?.refusal)
        engine.calls.clear()
        model.showWholeCalendarAccount(edit)
        assertEquals(listOf("whole account", "sync account"), engine.calls)
        assertNull(model.calendar.adding)
    }

    // The calendars of a Google account, by an app password

    private val gmail = CalendarMailLogin("g1", "ana@work.example", null)

    /** With a Google account of the mail that signs in with an app password. */
    private fun withGmail() = engine().also { engine ->
        engine.base.accountList += Account("g1", "ana@work.example", AccountKind.IMAP, false, emptyList())
        engine.base.appPasswords = mapOf("g1" to AppPasswordProvider.GOOGLE)
    }

    @Test fun googlesCalendarsOpenWithAnAppPassword() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        for ((problem, words) in listOf(
            CalendarProblem.SignIn to R.string.calendar_google_refused,
            CalendarProblem.Refused("403") to R.string.calendar_google_closed,
            CalendarProblem.NoCalendars to R.string.calendar_google_closed,
            CalendarProblem.Offline to R.string.calendar_failure_offline,
            CalendarProblem.AlreadyHere to R.string.calendar_failure_already_here,
        )) {
            model.startAdding(AddWay.Google())
            engine.fail(problem)
            model.addGoogleCalendars("ana@work.example", "abcd efgh ijkl mnop")
            assertEquals(Words.Resource(words), model.calendar.adding?.refusal)
            // What was typed stays: its page is the same one.
            assertEquals(AddWay.Google(), model.calendar.adding?.way)
            assertFalse(model.calendar.adding!!.isBusy)
        }
        engine.calls.clear()
        model.addGoogleCalendars(" ana@work.example ", "abcd efgh ijkl mnop")
        assertEquals(listOf("account google.com ana@work.example abcd efgh ijkl mnop", "sync account"), engine.calls)
        assertNull(model.calendar.adding)
        assertNull(model.state.value.alert)
    }

    @Test fun aGoogleAccountOfTheMailOpensWithItsPasswordOrAsksForAnother() = runTest {
        val engine = withGmail()
        val model = shown(engine, this)
        model.addCalendarsOf(gmail)
        // Its page looks for them at once.
        assertEquals(AddWay.MailAccount("g1", "ana@work.example"), model.calendar.adding?.way)
        engine.fail(CalendarProblem.Offline)
        model.addMailAccountCalendars("g1")
        assertEquals(AddWay.MailAccount("g1", "ana@work.example"), model.calendar.adding?.way)
        assertEquals(Words.Resource(R.string.calendar_failure_offline), model.calendar.adding?.refusal)

        engine.fail(CalendarProblem.SignIn)
        model.addMailAccountCalendars("g1")
        assertEquals(AddWay.Google("ana@work.example"), model.calendar.adding?.way)
        assertEquals(Words.Resource(R.string.calendar_google_refused), model.calendar.adding?.refusal)

        // Any other account of the mail keeps its page.
        model.startAdding(AddWay.MailAccount("i1", "ana@example.org"))
        engine.fail(CalendarProblem.SignIn)
        model.addMailAccountCalendars("i1")
        assertEquals(AddWay.MailAccount("i1", "ana@example.org"), model.calendar.adding?.way)
        assertEquals(Words.Resource(R.string.calendar_failure_sign_in), model.calendar.adding?.refusal)
    }

    @Test fun aGoogleAccountsCalendarsAreOfferedWithoutMicrosoftsSignIn() = runTest {
        val engine = withGmail().also { it.brought = MailCalendars(emptyList(), listOf(offer, gmail)) }
        val model = shown(engine, this, OAuthConfig.make("", "", "x"))
        assertEquals(listOf(gmail), model.calendar.offers)
        model.addOfferedCalendars(gmail)
        assertEquals(CalendarSheet.Calendars, model.calendar.sheet)
        assertEquals(AddWay.MailAccount("g1", "ana@work.example"), model.calendar.adding?.way)
        engine.brought = MailCalendars(emptyList(), emptyList())
        model.addMailAccountCalendars("g1")
        assertEquals(listOf("mail g1 ", "sync account"), engine.calls)
        assertEquals(emptyList<CalendarMailLogin>(), model.calendar.offers)
        assertNull(model.calendar.adding)
    }

    @Test fun aGoogleAccountsCalendarsComeOnceItTookAnAppPassword() = runTest {
        val engine = withGmail()
        val model = shown(engine, this)
        engine.brought = MailCalendars(listOf("ana@work.example"), emptyList())
        assertNull(model.updateImapPassword("g1", "abcd efgh ijkl mnop"))
        assertEquals(listOf("sync null"), engine.calls)
        assertEquals(Toast.What.CalendarsCame("ana@work.example"), model.state.value.toast?.what)
    }

    @Test fun aPasswordRefusedAtGoogleIsSaidInTheAccountsOwnPageToo() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        val google = AddWay.Edit("account", "https://www.google.com/calendar/dav/ana@work.example/user", "ana@work.example")
        model.startAdding(google)
        engine.fail(CalendarProblem.SignIn)
        model.changeCalendarAccount("account", google.server, google.user, "wrong")
        assertEquals(google, model.calendar.adding?.way)
        assertEquals(Words.Resource(R.string.calendar_google_refused), model.calendar.adding?.refusal)
    }

    @Test fun onlyGooglesOwnServersAreTakenForGoogles() {
        for (server in listOf("google.com", "gmail.com", " https://www.google.com/calendar/dav/a@b.example/user", "HTTPS://Calendar.Google.com:443")) {
            assertTrue(server, isGoogles(server))
        }
        for (server in listOf("", "https://dav.example.org/google.com", "notgoogle.com", "https://google.com.example.org")) {
            assertFalse(server, isGoogles(server))
        }
    }

    // The calendars of a Microsoft account

    @Test fun theCalendarsOfANewMicrosoftAccountComeWithItsMail() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.addAccount(AddAccountStart.Providers)
        model.signIn(OAuthProvider.Microsoft)
        assertEquals("https://login.example.com/both", model.pages.first())
        engine.brought = MailCalendars(listOf("ana@outlook.com"), emptyList())
        model.answered()
        assertEquals(listOf("both null", "finish m2", "sync null"), engine.calls)
        assertEquals(Toast.What.CalendarsCame("ana@outlook.com"), model.state.value.toast?.what)
        assertNull(model.state.value.addingAccount)
        assertFalse(model.state.value.offersMailAlone)
    }

    @Test fun anOrganizationThatAllowsOnlyTheMailIsOfferedItAlone() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.addAccount(AddAccountStart.Providers)
        model.signIn(OAuthProvider.Microsoft)
        // Left without an answer, as at "Need admin approval".
        model.signInPageOpened()
        model.signInPageClosed()
        assertTrue(model.state.value.offersMailAlone)
        assertNull(model.state.value.alert)
        assertEquals(AddAccountStart.Providers, model.state.value.addingAccount)

        engine.calls.clear()
        model.signIn(OAuthProvider.Microsoft, mailAlone = true)
        assertFalse(model.state.value.offersMailAlone)
        // Its calendars are offered in the calendar.
        engine.brought = MailCalendars(emptyList(), listOf(offer))
        model.answered()
        assertEquals(listOf("mail alone null", "finish m1"), engine.calls)
        assertEquals(listOf(offer), model.calendar.offers)
        assertNull(model.state.value.toast)
    }

    @Test fun aRefusedSignInOffersTheMailAloneAndAnotherStartForgetsIt() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.addAccount(AddAccountStart.Providers)
        model.signIn(OAuthProvider.Microsoft)
        engine.fail(CalendarProblem.SignIn)
        model.answered()
        assertTrue(model.state.value.offersMailAlone)
        assertFalse(model.state.value.isSigningIn)
        model.closeAddAccount()
        model.addAccount(AddAccountStart.Providers)
        assertFalse(model.state.value.offersMailAlone)
    }

    @Test fun signingInAgainAsksForTheCalendarsOnlyWhereTheyUseIt() = runTest {
        // None here uses its sign-in: they are not asked for.
        val alone = engine()
        shown(alone, this).signIn(OAuthProvider.Microsoft, again = "m1")
        assertEquals(listOf("mail alone m1"), alone.calls)

        val engine = engine(withMail())
        val model = shown(engine, this)
        model.signIn(OAuthProvider.Microsoft, again = "m1")
        assertEquals(listOf("both m1"), engine.calls)
        // It did not come back: the mail is not lost over them the next time.
        model.signInPageOpened()
        model.signInPageClosed()
        assertFalse(model.state.value.offersMailAlone)
        engine.calls.clear()
        model.signIn(OAuthProvider.Microsoft, again = "m1")
        assertEquals(listOf("mail alone m1"), engine.calls)
    }

    @Test fun signedInAgainItsCalendarsSync() = runTest {
        val engine = engine(withMail())
        val model = shown(engine, this)
        model.signIn(OAuthProvider.Microsoft, again = "m1")
        model.answered()
        assertEquals(listOf("both m1", "finish m2", "sync null"), engine.calls)
    }

    @Test fun anOfferIsTakenOnMicrosoftsPageOrTurnedDown() = runTest {
        val engine = engine().also { it.brought = MailCalendars(emptyList(), listOf(offer)) }
        val model = shown(engine, this)
        assertEquals(listOf(offer), model.calendar.offers)

        model.addOfferedCalendars(offer)
        assertEquals(CalendarSheet.Calendars, model.calendar.sheet)
        assertEquals(AddWay.Provider(CalendarProvider.MICROSOFT, hint = "ana@outlook.com"), model.calendar.adding?.way)
        assertTrue(model.calendar.adding!!.inBrowser)
        assertEquals("begin MICROSOFT null ana@outlook.com", engine.calls.last())
        // Closed without an answer: the offer stays.
        model.stopAdding()
        assertEquals(listOf(offer), model.calendar.offers)

        model.addOfferedCalendars(offer)
        engine.brought = MailCalendars(emptyList(), emptyList())
        model.answered()
        assertEquals(emptyList<CalendarMailLogin>(), model.calendar.offers)
        assertNull(model.calendar.adding)

        engine.brought = MailCalendars(emptyList(), listOf(offer))
        model.calendarShown()
        engine.calls.clear()
        model.declineMailCalendars(offer)
        assertEquals(listOf("decline m1"), engine.calls)
        assertEquals(emptyList<CalendarMailLogin>(), model.calendar.offers)
        model.calendarShown()
        assertEquals(emptyList<CalendarMailLogin>(), model.calendar.offers)
    }

    @Test fun aBuildWithoutMicrosoftsSignInOffersNothing() = runTest {
        val engine = engine().also { it.brought = MailCalendars(emptyList(), listOf(offer)) }
        val model = shown(engine, this, OAuthConfig.make("", "", "x"))
        assertEquals(emptyList<CalendarMailLogin>(), model.calendar.offers)
    }

    @Test fun aMicrosoftMailAccountIsTriedWithItsOwnSignInFirst() = runTest {
        val engine = engine()
        val model = shown(engine, this)
        model.addCalendarsOf(offer)
        assertEquals(listOf("mail m1 ", "sync account"), engine.calls)
        assertNull(model.calendar.adding)

        // Given for the mail alone: its page is next, once it is asked for.
        engine.calls.clear()
        engine.fail(CalendarProblem.SignIn)
        model.addCalendarsOf(offer)
        assertEquals(listOf("mail m1 "), engine.calls)
        assertEquals(AddWay.Provider(CalendarProvider.MICROSOFT, hint = "ana@outlook.com"), model.calendar.adding?.way)
        assertNull(model.calendar.adding?.refusal)
        assertFalse(model.calendar.adding!!.isBusy)

        engine.fail(CalendarProblem.Offline)
        model.addCalendarsOf(offer)
        assertEquals(Words.Resource(R.string.calendar_failure_offline), model.calendar.adding?.refusal)
    }

    @Test fun theCalendarsOfARemovedAccountGoWithIt() = runTest {
        val engine = engine(withMail()).also { it.brought = MailCalendars(emptyList(), listOf(offer)) }
        val model = shown(engine, this)
        assertTrue(model.calendar.calendars.any { it.id == "graph-1" })
        engine.keeper.removeSource("graph")
        model.removeAccount("m1")
        assertTrue(model.calendar.calendars.none { it.id == "graph-1" })
        assertEquals(emptyList<CalendarMailLogin>(), model.calendar.offers)
    }
}
