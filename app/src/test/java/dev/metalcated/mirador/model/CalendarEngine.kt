package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.CalendarAccount
import dev.metalcated.mirador.core.CalendarList
import dev.metalcated.mirador.core.CalendarMailLogin
import dev.metalcated.mirador.core.CalendarProblem
import dev.metalcated.mirador.core.CalendarProvider
import dev.metalcated.mirador.core.EventAnswer
import dev.metalcated.mirador.core.EventDetails
import dev.metalcated.mirador.core.EventDraft
import dev.metalcated.mirador.core.EventInvitation
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventReminder
import dev.metalcated.mirador.core.EventReply
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.core.EventScope
import dev.metalcated.mirador.core.MailCalendars
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.RefusedEventChange
import dev.metalcated.mirador.core.SignInRequest
import dev.metalcated.mirador.engine.MailEngine

/** [base] with a calendar: [keeper] holds it, and each change is written in [calls]. */
class CalendarEngine(val base: FakeEngine, var keeper: SampleCalendar) : MailEngine by base {
    val calls = mutableListOf<String>()
    var reminders = listOf<EventReminder>()
    var refused = listOf<RefusedEventChange>()
    var waits = false
    var providers = listOf<CalendarProvider>()
    var logins = listOf<CalendarMailLogin>()
    /** What the next look for the calendars of the Microsoft accounts of the mail finds. */
    var brought = MailCalendars(emptyList(), emptyList())
    /** What an answer has to tell by email; null where the server does. */
    var reply: EventReply? = null
    private var failing: MiradorException? = null

    /** The next change is refused with [problem]. */
    fun fail(problem: CalendarProblem) {
        failing = MiradorException.Calendar(problem)
    }

    private fun called(vararg call: Any?) {
        calls += call.joinToString(" ")
        failing?.also { failing = null }?.let { throw it }
    }

    override fun setCalendarTimeZone(name: String) = true
    override fun calendars(): CalendarList = keeper.list().copy(refused = refused, updatedMs = 1_000)
    override fun seenRefusedEventChanges() { refused = emptyList() }
    override fun calendarMailLogins() = logins
    override fun calendarProviders() = providers
    override fun calendarProviderOf(address: String) = if (address.endsWith("@gmail.com")) CalendarProvider.GOOGLE else null
    override fun showCalendar(calendarId: String, shown: Boolean) = called("show", calendarId, shown).also { keeper.show(calendarId, shown) }
    override fun setCalendarColor(calendarId: String, color: UInt) = called("color", calendarId, color).also { keeper.color(calendarId, color) }
    override fun setCalendarName(calendarId: String, name: String) = called("name", calendarId, name).also { keeper.name(calendarId, name) }
    override fun removeCalendarSource(sourceId: String) = called("remove", sourceId).also { keeper.removeSource(sourceId) }
    override fun addDeviceCalendar(name: String, color: UInt): String = called("device", name).let { keeper.addDevice(name, color) }
    override fun addCalendarLink(link: String, name: String): String = called("link", link, name).let { "link" }
    override fun addCalendarAccount(account: CalendarAccount): String = called("account", account.server, account.user, account.password).let { "account" }
    override fun addMailAccountCalendars(accountId: String, server: String): String = called("mail", accountId, server).let { "account" }
    override fun changeCalendarAccount(sourceId: String, account: CalendarAccount) = called("change", sourceId, account.server, account.user, account.password)
    override fun showWholeCalendarAccount(sourceId: String) = called("whole", sourceId)
    override fun bringMailCalendars(): MailCalendars = brought.also { brought = it.copy(added = emptyList()) }
    override fun declineMailCalendars(accountId: String) = called("decline", accountId).also { brought = brought.copy(offers = brought.offers.filter { it.accountId != accountId }) }
    override fun beginMicrosoftSignIn(redirectUri: String, accountId: String?, hint: String?): SignInRequest = called("mail alone", accountId).let { SignInRequest("m1", "https://login.example.com/mail") }
    override fun beginMicrosoftSignInWithCalendars(redirectUri: String, accountId: String?, hint: String?): SignInRequest = called("both", accountId).let { SignInRequest("m2", "https://login.example.com/both") }
    override fun finishMicrosoftSignIn(requestId: String, callbackUrl: String): Account = called("finish", requestId).let { base.accounts().first() }
    override fun beginCalendarSignIn(provider: CalendarProvider, redirectUri: String, sourceId: String?, hint: String?): SignInRequest {
        called("begin", provider, sourceId, hint)
        return SignInRequest("r1", "https://accounts.example.com/sign-in")
    }
    override fun finishCalendarSignIn(requestId: String, callbackUrl: String): String = called("finish", requestId).let { "account" }
    override fun cancelSignIn(requestId: String) = called("cancel", requestId)
    override fun syncCalendars(sourceId: String?) = called("sync", sourceId)
    override fun eventChangesWait() = waits
    override fun events(fromMs: Long, toMs: Long): List<EventRow> = keeper.rows(fromMs, toMs)
    override fun searchEvents(query: String, most: UInt) = keeper.search(query, most.toInt())
    override fun event(key: EventKey, occurrence: String?): EventDetails = keeper.details(key, occurrence)
    override fun eventReminders(fromMs: Long, toMs: Long) = reminders
    override fun calendarForNewEvent(chosen: String?) = keeper.forNew(chosen)
    override fun newEventDraft(start: String, end: String, allDay: Boolean) = keeper.newDraft(start, end, allDay)
    override fun eventDraft(key: EventKey, occurrence: String?) = keeper.draft(key, occurrence)
    override fun addEvent(calendarId: String, draft: EventDraft): EventKey = called("add", calendarId, draft.title).let { keeper.add(calendarId, draft) }
    override fun changeEvent(key: EventKey, occurrence: String?, scope: EventScope, draft: EventDraft) =
        called("change", key.address, occurrence, scope).also { keeper.change(key, draft) }
    override fun moveEvent(key: EventKey, calendarId: String): EventKey = called("move", key.address, calendarId).let { keeper.move(key, calendarId) }
    override fun deleteEvent(key: EventKey, occurrence: String?, scope: EventScope) = called("delete", key.address, occurrence, scope).also { keeper.delete(key) }
    override fun answerEvent(key: EventKey, occurrence: String?, answer: EventAnswer): EventReply? {
        called("answer", key.address, occurrence, answer)
        keeper.answer(key, answer)
        return reply
    }
    override fun eventInvitations(file: ByteArray, chosen: String?): List<EventInvitation> = keeper.invitations(file)
    override fun addFromInvitation(file: ByteArray, uid: String, calendarId: String): EventKey = called("invited", calendarId).let { keeper.addInvitation(file, calendarId) }
}
