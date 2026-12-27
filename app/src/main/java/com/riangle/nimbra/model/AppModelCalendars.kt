package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.CalendarAccount
import com.riangle.nimbra.core.CalendarProblem
import com.riangle.nimbra.core.CalendarProvider
import com.riangle.nimbra.core.EventCalendar
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthProvider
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

/** An account's calendars, or one by link, leave Nimbra; nothing changes on the server. */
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

/**
 * An account on a CalDAV server. An address of Google or Microsoft goes to their own page where
 * this build can sign in there: they take no password for calendars.
 */
fun AppModel.addCalendarAccount(server: String, user: String, password: String) {
    work.launch {
        val provider = if (server.isBlank()) engine(null) { it.calendarProviderOf(user.trim()) } else null
        when {
            provider == null -> add { it.addCalendarAccount(CalendarAccount(server.trim(), user.trim(), password)) }
            provider in _state.value.calendar.providers -> {
                val way = AddWay.Provider(provider, hint = user.trim())
                startAdding(way)
                signInToCalendars(way)
            }
            else -> refuse(Words.Resource(if (provider == CalendarProvider.GOOGLE) R.string.calendar_google else R.string.calendar_microsoft))
        }
    }
}

fun AppModel.changeCalendarPassword(sourceId: String, password: String) = add { engine ->
    engine.setCalendarPassword(sourceId, password)
    sourceId
}

/** Runs what adds a source, saying in its page how it goes; once it is in, its page closes and it syncs. */
private fun AppModel.add(call: (MailEngine) -> String) {
    val adding = _state.value.calendar.adding ?: return
    if (adding.isBusy) return
    updateCalendar { it.copy(adding = adding.copy(isBusy = true, refusal = null, elsewhere = null)) }
    work.launch {
        val added = tried(call)
        val source = added.getOrElse { error ->
            val problem = (error as? MailError.Calendar)?.problem
            if (problem is CalendarProblem.Elsewhere) {
                updateCalendar { it.copy(adding = it.adding?.copy(isBusy = false, elsewhere = problem.url)) }
            } else {
                refuse((error as MailError).words)
            }
            return@launch
        }
        calendarAdded(source)
    }
}

private fun AppModel.refuse(why: Words) = updateCalendar { it.copy(adding = it.adding?.copy(isBusy = false, inBrowser = false, refusal = why)) }

private suspend fun AppModel.calendarAdded(sourceId: String) {
    readCalendar()
    updateCalendar { it.copy(adding = null) }
    syncCalendars(sourceId)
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
