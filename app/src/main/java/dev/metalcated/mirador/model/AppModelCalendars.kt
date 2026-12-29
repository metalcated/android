package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AppPasswordProvider
import dev.metalcated.mirador.core.CalendarAccount
import dev.metalcated.mirador.core.CalendarMailLogin
import dev.metalcated.mirador.core.CalendarProblem
import dev.metalcated.mirador.core.CalendarProvider
import dev.metalcated.mirador.core.EventCalendar
import dev.metalcated.mirador.engine.MailEngine
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.engine.OAuthProvider
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The calendars themselves (desktop: `side.rs`, `sheets.rs`): shown, named and coloured here,
// added and removed. A provider's sign-in is on its own page in the browser, as an account's is
// (AppModelAccounts), and is for its calendars only.

// Shown, named, removed

fun AppModel.showCalendar(calendar: EventCalendar, shown: Boolean) = changeCalendars { it.showCalendar(calendar.id, shown) }

fun AppModel.showOnly(calendar: EventCalendar) {
    val others = _state.value.calendar.calendars.filter { it.id != calendar.id && it.shown }
    changeCalendars { engine ->
        engine.showCalendar(calendar.id, true)
        for (other in others) engine.showCalendar(other.id, false)
    }
}

/** Its name and colour here, whatever its server says. */
fun AppModel.setCalendarLook(calendar: EventCalendar, name: String, color: UInt) = changeCalendars { engine ->
    if (name.isNotBlank() && name.trim() != calendar.name) engine.setCalendarName(calendar.id, name.trim())
    if (color != calendar.color) engine.setCalendarColor(calendar.id, color)
}

/** A calendar kept only here, deleted with its events. */
fun AppModel.deleteCalendar(calendar: EventCalendar) = changeCalendars { it.deleteDeviceCalendar(calendar.id) }

/** An account's calendars, or one by link, leave Mirador; nothing changes on the server. */
fun AppModel.removeCalendarSource(sourceId: String) = changeCalendars { it.removeCalendarSource(sourceId) }

private fun AppModel.changeCalendars(change: (MailEngine) -> Unit) {
    work.launch {
        engine(null, report = true) { change(it) }
        readCalendar()
        scheduleEventAlerts()
    }
}

// Adding

/** What Add a calendar can offer: the mail accounts whose calendars can be asked for, and the providers with a sign-in in this build. */
fun AppModel.loadCalendarOffers() {
    work.launch {
        val (logins, providers) = engine(null) { it.calendarMailLogins() to it.calendarProviders() } ?: return@launch
        updateCalendar { state ->
            // Only those this build can come back from.
            state.copy(logins = logins, providers = providers.filter { host?.oauth?.redirect(it.oauth) != null })
        }
    }
}

fun AppModel.startAdding(way: AddWay) = updateCalendar { it.copy(adding = AddingCalendar(way)) }

/** Its page closed: a sign-in still out is cancelled. */
fun AppModel.stopAdding() {
    val waiting = pending?.takeIf { it.calendar != null }
    if (waiting != null) {
        pending = null
        work.launch { engine(null) { it.cancelSignIn(waiting.requestId) } }
    }
    updateCalendar { it.copy(adding = null) }
}

fun AppModel.addDeviceCalendar(name: String, color: UInt) = add { it.addDeviceCalendar(name.trim(), color) }

fun AppModel.addCalendarLink(link: String, name: String) = add { it.addCalendarLink(link.trim(), name.trim()) }

fun AppModel.addMailAccountCalendars(accountId: String, server: String = "") = add { it.addMailAccountCalendars(accountId, server.trim()) }

/** A Google account's calendars, with an app password made for it. */
fun AppModel.addGoogleCalendars(user: String, appPassword: String) =
    add(ofGoogle = true) { it.addCalendarAccount(CalendarAccount(GOOGLE_SERVER, user.trim(), appPassword)) }

/**
 * An account on a CalDAV server. An address of Google or Microsoft goes to their own page where
 * this build can sign in there. Where it can't, Google takes an app password, and Microsoft none.
 */
fun AppModel.addCalendarAccount(server: String, user: String, password: String) {
    work.launch {
        val provider = if (server.isBlank()) engine(null) { it.calendarProviderOf(user.trim()) } else null
        when {
            provider == null -> add(isGoogles(server)) { it.addCalendarAccount(CalendarAccount(server.trim(), user.trim(), password)) }
            provider in _state.value.calendar.providers -> {
                val way = AddWay.Provider(provider, hint = user.trim())
                startAdding(way)
                signInToCalendars(way)
            }
            provider == CalendarProvider.GOOGLE -> addGoogleCalendars(user, password)
            else -> refuse(Words.Resource(R.string.calendar_microsoft))
        }
    }
}

/** An account's server, user or password changed; an empty [password] keeps the one there is. */
fun AppModel.changeCalendarAccount(sourceId: String, server: String, user: String, password: String) = add(isGoogles(server)) { engine ->
    engine.changeCalendarAccount(sourceId, CalendarAccount(server.trim(), user.trim(), password))
    sourceId
}

/** An account added by one calendar's address has all of its calendars from now on: tried on [way]'s page, which stays when it cannot. */
fun AppModel.showWholeCalendarAccount(way: AddWay.Edit) {
    startAdding(way)
    add { engine ->
        engine.showWholeCalendarAccount(way.sourceId)
        way.sourceId
    }
}

/**
 * Runs what adds a source, saying in its page how it goes; once it is in, its page closes and it
 * syncs. [ofGoogle]: Google's server is asked, which takes app passwords only.
 */
private fun AppModel.add(ofGoogle: Boolean = false, call: (MailEngine) -> String) {
    val adding = _state.value.calendar.adding ?: return
    if (adding.isBusy) return
    updateCalendar { it.copy(adding = adding.copy(isBusy = true, refusal = null, elsewhere = null)) }
    work.launch {
        val added = tried(call)
        val source = added.getOrElse { error ->
            val problem = (error as? MailError.Calendar)?.problem
            val mail = adding.way as? AddWay.MailAccount
            val googles = googleRefusal(problem).takeIf { ofGoogle || mail != null && isAtGoogle(mail.accountId) }
            when {
                problem is CalendarProblem.Elsewhere ->
                    updateCalendar { it.copy(adding = it.adding?.copy(isBusy = false, elsewhere = problem.url)) }
                // Its mail's password is no use there: another can be entered, unless its page was closed meanwhile.
                googles != null && mail != null -> updateCalendar { state ->
                    if (state.adding?.way == mail) state.copy(adding = AddingCalendar(AddWay.Google(mail.email), refusal = googles)) else state
                }
                else -> refuse(googles ?: (error as MailError).words)
            }
            return@launch
        }
        calendarAdded(source)
    }
}

private fun AppModel.refuse(why: Words) = updateCalendar { it.copy(adding = it.adding?.copy(isBusy = false, inBrowser = false, refusal = why)) }

/** Google's server for calendars, as the engine is asked for it: it knows the address there. */
private const val GOOGLE_SERVER = "google.com"

/** [server] is one of Google's, by the host of its address: the ones the engine takes for it. */
internal fun isGoogles(server: String): Boolean {
    val host = server.trim().lowercase().substringAfter("://").substringBefore('/').substringBefore(':')
    return listOf(GOOGLE_SERVER, "gmail.com", "googlemail.com").any { host == it || host.endsWith(".$it") }
}

/** The mail account signs in at Google with an app password. */
private fun AppModel.isAtGoogle(accountId: String): Boolean = _state.value.appPasswords[accountId] == AppPasswordProvider.GOOGLE

/** What Google's no means for an app password; null for what is not about Google, such as no network. */
private fun googleRefusal(problem: CalendarProblem?): Words? = when (problem) {
    CalendarProblem.SignIn -> Words.Resource(R.string.calendar_google_refused)
    is CalendarProblem.Refused, CalendarProblem.Gone, CalendarProblem.NoCalendars -> Words.Resource(R.string.calendar_google_closed)
    else -> null
}

private suspend fun AppModel.calendarAdded(sourceId: String) {
    readCalendar()
    updateCalendar { it.copy(adding = null) }
    // One of those offered may be the one that is here now.
    if (_state.value.calendar.offers.isNotEmpty()) bringMailCalendars()
    syncCalendars(sourceId)
}

// With the mail of an account

/**
 * The calendars of the Microsoft accounts whose mail is here come with it, each account's
 * once, where its sign-in was for both, and those of a Google account once it took an app
 * password; the others' are offered. Asks no server when there is nothing to look for.
 */
internal suspend fun AppModel.bringMailCalendars() {
    val found = engine(null) { it.bringMailCalendars() } ?: return
    // Microsoft's only where this build can come back from its page.
    val offers = found.offers.filter { it.provider == null || host?.oauth?.redirect(OAuthProvider.Microsoft) != null }
    updateCalendar { it.copy(offers = offers) }
    if (found.added.isEmpty()) return
    readCalendar()
    show(Toast(Toast.What.CalendarsCame(found.added.joinToString())))
    syncCalendars()
}

/** An offer taken: with the mail's own app password at Google, else on Microsoft's page, asked for the calendars. */
fun AppModel.addOfferedCalendars(offer: CalendarMailLogin) {
    if (offer.provider == null) {
        showCalendars()
        startAdding(AddWay.MailAccount(offer.accountId, offer.email))
        return
    }
    val way = AddWay.Provider(CalendarProvider.MICROSOFT, hint = offer.email)
    showCalendars()
    startAdding(way)
    signInToCalendars(way)
}

/** An offer turned down: not made again. They can still be added with the others. */
fun AppModel.declineMailCalendars(offer: CalendarMailLogin) {
    updateCalendar { state -> state.copy(offers = state.offers.filter { it.accountId != offer.accountId }) }
    work.launch { engine(null, report = true) { it.declineMailCalendars(offer.accountId) } }
}

/** A mail account left Mirador: the calendars that used its sign-in went with it. */
internal suspend fun AppModel.calendarsWithoutMail(accountId: String) {
    updateCalendar { state -> state.copy(offers = state.offers.filter { it.accountId != accountId }) }
    if (_state.value.calendar.list == null) return
    readCalendar()
    scheduleEventAlerts()
}

/**
 * The calendars of a mail account that is here: with its password, or on its provider's page.
 * Microsoft's mail may be signed in for both, which is tried before its page.
 */
fun AppModel.addCalendarsOf(login: CalendarMailLogin) {
    val provider = login.provider
    if (provider == null) {
        startAdding(AddWay.MailAccount(login.accountId, login.email))
        return
    }
    val way = AddWay.Provider(provider, hint = login.email)
    startAdding(way)
    if (provider != CalendarProvider.MICROSOFT) return
    updateCalendar { it.copy(adding = it.adding?.copy(isBusy = true)) }
    work.launch {
        val source = tried { it.addMailAccountCalendars(login.accountId, "") }.getOrElse { error ->
            // Its page was closed meanwhile, or another opened.
            if (_state.value.calendar.adding?.way != way) return@launch
            val asksItsPage = (error as? MailError.Calendar)?.problem == CalendarProblem.SignIn
            if (asksItsPage) updateCalendar { it.copy(adding = it.adding?.copy(isBusy = false)) } else refuse((error as MailError).words)
            return@launch
        }
        calendarAdded(source)
    }
}

// A provider's own page

internal val CalendarProvider.oauth: OAuthProvider
    get() = when (this) {
        CalendarProvider.MICROSOFT -> OAuthProvider.Microsoft
        CalendarProvider.GOOGLE -> OAuthProvider.Google
    }

/** Opens Microsoft's or Google's page for its calendars; [finishCalendarSignIn] takes its answer. */
fun AppModel.signInToCalendars(way: AddWay.Provider) {
    val redirect = host?.oauth?.redirect(way.provider.oauth)
    if (redirect == null) {
        refuse(MailError.NotConfigured(way.provider.oauth).words)
        return
    }
    updateCalendar { it.copy(adding = AddingCalendar(way, isBusy = true)) }
    work.launch {
        pending?.let { old -> engine(null) { it.cancelSignIn(old.requestId) } }
        pending = null
        _state.update { it.copy(isSigningIn = false) }
        val request = tried { it.beginCalendarSignIn(way.provider, redirect.uri, way.sourceId, way.hint) }.getOrElse {
            refuse((it as MailError).words)
            return@launch
        }
        pending = AppModel.PendingSignIn(way.provider.oauth, request.id, redirect.scheme, null, calendar = way)
        updateCalendar { it.copy(adding = it.adding?.copy(inBrowser = true)) }
        _pages.send(request.url)
    }
}

/** The provider's page came back: its calendars are added, or signed in to again. */
internal fun AppModel.finishCalendarSignIn(waiting: AppModel.PendingSignIn, callback: String) {
    updateCalendar { it.copy(adding = it.adding?.copy(inBrowser = false)) }
    work.launch {
        val source = tried { it.finishCalendarSignIn(waiting.requestId, callback) }.getOrElse {
            refuse((it as MailError).words)
            return@launch
        }
        calendarAdded(source)
    }
}

/** The page was closed without an answer, or could not open ([why]): its row can be tapped again. */
internal fun AppModel.calendarSignInEnded(why: Words? = null) =
    updateCalendar { it.copy(adding = it.adding?.copy(isBusy = false, inBrowser = false, refusal = why)) }
