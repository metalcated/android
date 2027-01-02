package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.core.CalendarOrigin
import dev.metalcated.mirador.core.Discovery
import dev.metalcated.mirador.core.JmapDiscovery
import dev.metalcated.mirador.core.MailServers
import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.engine.OAuthProvider
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Accounts (iOS: AppModel+Accounts.swift): listing them, the one shown, signing in with
// Google or Microsoft, adding one with its own servers, the default and removing one.

/**
 * The accounts as the engine has them, in its order, with each one's mailboxes and counts
 * as kept, and the Spaces with them (AppModelSpaces). The account shown stays while it is in
 * the Space shown, else the Space's default is shown (none in an empty Space).
 */
internal suspend fun AppModel.reloadAccounts() {
    var all = engine(null) { it.accounts() } ?: return
    if (upkeep.store.keptMutes != null) {
        adoptKeptMutes(all)
        all = engine(null) { it.accounts() } ?: return
    }
    val accounts = all.filterNot { it.off }
    val spaces = readSpaces(accounts)
    val appPasswords = engine(null) { engine ->
        all.mapNotNull { account -> engine.appPasswordProvider(account.id)?.let { account.id to it } }.toMap()
    }.orEmpty()
    val known = all.map { it.id }.toSet()
    val ids = accounts.map { it.id }.toSet()
    var rescoped: Set<ListingKey> = emptySet()
    var changedScope = false
    _state.update { state ->
        val listed = if (spaces.spaces.isEmpty()) accounts else spaces.accountIds.mapNotNull { id -> accounts.firstOrNull { it.id == id } }
        val listedIds = listed.map { it.id }
        val shown = state.accountId?.takeIf { it in listedIds }
            ?: spaces.defaultAccount?.takeIf { it in listedIds }
            ?: listed.firstOrNull { it.isDefault }?.id
            ?: listed.firstOrNull()?.id
        // Another Space, or other accounts in it: every account's lists are another's now.
        // Without Spaces (before or after), nothing is scoped and they stay as they were; an
        // account put in another place among them changes nothing either.
        val spacesOn = spaces.spaces.isNotEmpty() || state.spaces.isNotEmpty()
        val scopeChanged = spacesOn && (state.activeSpace != spaces.active || state.spaceAccountIds.toSet() != listedIds.toSet())
        changedScope = scopeChanged
        rescoped = if (scopeChanged) state.listings.keys.filter { it.isEveryAccount }.toSet() else emptySet()
        state.copy(
            allAccounts = all,
            accountId = shown,
            split = if (shown == state.accountId) state.split else null,
            spaces = spaces.spaces,
            activeSpace = spaces.active,
            spaceAccountIds = listedIds,
            spaceDefaultAccount = spaces.defaultAccount,
            // All inboxes needs two accounts in the Space shown.
            showsEveryAccount = state.showsEveryAccount && (!spacesOn || listed.size > 1),
            listings = state.listings.filterKeys { (it.isEveryAccount && it !in rescoped) || it.accountId in ids },
            signedOut = state.signedOut intersect known,
            appPasswords = appPasswords,
            // An account that is gone takes its filters with it, and the one being written.
            filters = state.filters.filterKeys { it in known },
            filterForm = state.filterForm?.takeIf { it.accountId in ids },
        )
    }
    // Every-account loads still on their way were another Space's: they keep nothing.
    if (changedScope) spaceGeneration++
    if (rescoped.isNotEmpty()) everyListingsRescoped(rescoped)
    loadFocusedInbox()
    for (account in accounts) {
        loadMailboxes(account.id)
        loadCategories(account.id)
        loadCachedCounts(account.id)
    }
}

/** Shows another account's inbox (its whole Inbox): from the device at once, then up to date. */
fun AppModel.selectAccount(accountId: String) {
    val state = _state.value
    if (accountId == state.accountId || state.accounts.none { it.id == accountId }) return
    _state.update { it.copy(accountId = accountId, split = null) }
    showInbox()
}

/**
 * The Inbox lists every account's inbox ([merges]), or the account shown. The phone's
 * layout merges it, as the iPhone's does; the account menu picks one.
 */
fun AppModel.setInboxMergesAccounts(merges: Boolean) {
    val before = _state.value.inboxMergesAccounts
    _state.update { it.copy(inboxMergesAccounts = merges) }
    if (merges != before && _state.value.phase == Phase.SignedIn) showInbox()
}

/**
 * The phone's sidebar is in use: the Inbox lists what is picked in it, All inboxes or an account,
 * as it was left. The first time, with several accounts, that is All inboxes, as the tabs' Inbox
 * lists them.
 */
fun AppModel.openPhoneSidebar() {
    val state = _state.value
    if (!device.settings.hasOpenedSidebar && state.spaceAccounts.size > 1) {
        device.settings.hasOpenedSidebar = true
        setShowsEveryAccount(true)
    }
    setInboxMergesAccounts(_state.value.showsEveryAccount)
}

/** All inboxes (null) or an account picked in the slim sidebar: its inbox, and its mailboxes in the sidebar beside it. */
fun AppModel.pickInSidebar(accountId: String?) {
    setShowsEveryAccount(accountId == null)
    showInboxOf(accountId)
}

/**
 * Settings, Composing, Send new messages from: the account a new message is from where no
 * single account is shown, as on the Mac.
 */
fun AppModel.sendNewMessagesFrom(id: String) {
    work.launch {
        engine(id, report = true) { it.setDefaultAccount(id) }
        reloadAccounts()
    }
}

/**
 * Removes an account from this device: its sign-in, its stored mail and signatures. Nothing
 * changes on the server. Back to Welcome after the last one.
 */
fun AppModel.removeAccount(id: String) {
    work.launch { removeAccountNow(id) }
}

internal suspend fun AppModel.removeAccountNow(id: String) {
    stopPushBeforeRemoving(id)
    engine(id, report = true) { it.removeAccount(id) } ?: return
    forgetPush(id)
    // Its drafts saved here are gone with it.
    savedDrafts.keys.removeAll { it.accountId == id }
    photosAsked -= id
    filtersSwept -= id
    putAwayAccount(id)
    device.settings.setAttachesOwnKey(id, false)
    setLoadsImages(id, false)
    _state.update { state ->
        state.copy(
            accountKeys = state.accountKeys - id,
            categories = state.categories - id,
            keysRefused = state.keysRefused - id,
            accountPictures = state.accountPictures.copy(
                photos = state.accountPictures.photos - id,
                chosen = state.accountPictures.chosen - id,
                notAllowed = state.accountPictures.notAllowed - id,
            ),
        )
    }
    // Its notification cursor and switch go too.
    upkeep.store.forget(id)
    forgetHeldSends(id)
    forgetHeldDrafts(id)
    forgetFirstSync(id)
    mailAlone -= id
    calendarsWithoutMail(id)
    reloadAccounts()
    if (_state.value.allAccounts.isEmpty()) {
        // The engine forgot the cards with the last account: the switch goes off too.
        systemContacts.reset()
        _state.update { it.copy(phase = Phase.Welcome) }
    } else {
        showInbox()
    }
}

/**
 * What the screens hold of an account goes (it was removed, or turned off): its lists, its rows
 * in every account's lists, its threads, counts and snoozes.
 */
internal fun AppModel.putAwayAccount(id: String) = _state.update { state ->
    state.copy(
        listings = state.listings.filterKeys { it.accountId != id }.mapValues { (key, listing) ->
            if (key.isEveryAccount) listing.copy(threads = listing.threads.filter { it.accountId != id }) else listing
        },
        mailboxes = state.mailboxes - id,
        sharedFolders = state.sharedFolders - id,
        unread = state.unread - id,
        totals = state.totals - id,
        snoozes = state.snoozes - id,
        scheduledSends = state.scheduledSends - id,
        scheduledDrafts = state.scheduledDrafts.filterKeys { it.accountId != id },
        opened = state.opened.filterKeys { it.accountId != id },
        search = state.search.copy(
            results = state.search.results.filter { it.accountId != id },
            nextPages = state.search.nextPages - id,
            failed = state.search.failed - id,
            account = state.search.account?.takeIf { it != id },
        ),
        lastShown = state.lastShown?.takeIf { it.accountId != id },
        selection = state.selection?.takeIf { it.key.accountId != id && !it.key.isEveryAccount },
        firstSyncing = state.firstSyncing - id,
    )
}.also {
    inboxParts.keys.removeAll { it.accountId == id }
    inboxParts.replaceAll { _, parts -> parts - id }
    inboxesBehind -= id
}

/** An account that signs in with an API token: a JMAP account on Fastmail's own server. */
val Account.isFastmail: Boolean get() = kind == AccountKind.JMAP && fastmail

// Signing in

/**
 * Signs in with Google or Microsoft on the provider's own page, and adds the account (or
 * signs [again] in again): asks the engine for the page, and hands it to the activity to
 * open in a Custom Tab. [finishSignIn] takes the page's answer, [signInPageClosed] the page
 * closed without one. A failure is in `alert`, and closing the page is not one. [fullAccess]
 * asks Google for full mail access too (deleting for good needs it). Microsoft is asked for
 * the account's calendars too, which come with its mail, unless [mailAlone].
 */
fun AppModel.signIn(provider: OAuthProvider, again: String? = null, fullAccess: Boolean = false, mailAlone: Boolean = false) {
    val host = host ?: return
    val redirect = host.oauth.redirect(provider)
    if (redirect == null) {
        _state.update { it.copy(alert = MailError.NotConfigured(provider)) }
        return
    }
    work.launch {
        pending?.let { old ->
            if (old.calendar != null) calendarSignInEnded()
            engine(null) { it.cancelSignIn(old.requestId) }
        }
        pending = null
        _state.update { it.copy(isSigningIn = true, offersMailAlone = false) }
        val withCalendars = provider == OAuthProvider.Microsoft && !mailAlone && (again == null || asksForCalendars(again))
        val request = engine(again, report = true) { engine ->
            when (provider) {
                OAuthProvider.Google -> engine.beginGoogleSignIn(redirect.uri, again, fullAccess)
                OAuthProvider.Microsoft ->
                    if (withCalendars) engine.beginMicrosoftSignInWithCalendars(redirect.uri, again, null)
                    else engine.beginMicrosoftSignIn(redirect.uri, again, null)
            }
        }
        if (request == null) {
            _state.update { it.copy(isSigningIn = false) }
            return@launch
        }
        pending = AppModel.PendingSignIn(provider, request.id, redirect.scheme, again, withCalendars = withCalendars)
        _pages.send(request.url)
    }
}

/**
 * Whether an account signing in to Microsoft again is asked for its calendars too: when those
 * here use its sign-in, unless it came back without it the last time.
 */
private fun AppModel.asksForCalendars(accountId: String): Boolean = accountId !in mailAlone && usesSignInOf(accountId)

/** Calendars here use the sign-in of a mail account: Microsoft's for both, or its password. */
private fun AppModel.usesSignInOf(accountId: String): Boolean = _state.value.calendar.sources.any {
    when (val from = it.origin) {
        is CalendarOrigin.Microsoft -> from.mailAccountId == accountId
        is CalendarOrigin.Account -> from.mailAccountId == accountId
        else -> false
    }
}

/** A mail account took a password: the calendars that use it sync, and Google's come with it the first time. */
private fun AppModel.calendarsWithPassword(accountId: String) {
    if (usesSignInOf(accountId)) work.launch { syncCalendars() }
    work.launch { bringMailCalendars() }
}

/** A sign-in that asked for the calendars too came to nothing: the mail alone, offered or the next time. */
private fun AppModel.notWithCalendars(waiting: AppModel.PendingSignIn) {
    if (!waiting.withCalendars) return
    if (waiting.accountId == null) _state.update { it.copy(offersMailAlone = true) } else mailAlone += waiting.accountId
}

/** The sign-in page is in front: the app coming back without an answer means it was closed. */
fun AppModel.signInPageOpened() {
    pending = pending?.copy(opened = true)
}

/**
 * The app is back in front. With a sign-in page out and no answer from it, the person
 * closed it: the sign-in is cancelled, which is no failure.
 */
fun AppModel.signInPageClosed() {
    val waiting = pending?.takeIf { it.opened } ?: return
    pending = null
    if (waiting.calendar != null) calendarSignInEnded()
    _state.update { it.copy(isSigningIn = false) }
    notWithCalendars(waiting)
    work.launch { engine(null) { it.cancelSignIn(waiting.requestId) } }
}

/** The sign-in page could not open (no browser): cancelled, and said so. */
fun AppModel.signInPageFailed() {
    val waiting = pending ?: return
    pending = null
    if (waiting.calendar != null) {
        calendarSignInEnded(Words.Resource(R.string.sign_in_page_failed))
    } else {
        _state.update { it.copy(isSigningIn = false, alert = MailError.Worded(R.string.sign_in_page_failed)) }
    }
    work.launch { engine(null) { it.cancelSignIn(waiting.requestId) } }
}

/**
 * The provider's page came back to the app ([callback], the redirect with its answer).
 * Taken only while a sign-in started here waits for that scheme, and only once. The
 * add-account sheet closes once the account is in.
 */
fun AppModel.finishSignIn(callback: String) {
    val waiting = pending ?: return
    if (!callback.startsWith(waiting.scheme + ":")) return
    pending = null
    if (waiting.calendar != null) {
        finishCalendarSignIn(waiting, callback)
        return
    }
    work.launch {
        _state.update { it.copy(isSigningIn = true) }
        val added = engine(waiting.accountId, report = true) { engine ->
            when (waiting.provider) {
                OAuthProvider.Google -> engine.finishGoogleSignIn(waiting.requestId, callback)
                OAuthProvider.Microsoft -> engine.finishMicrosoftSignIn(waiting.requestId, callback)
            }
        }
        _state.update { it.copy(isSigningIn = false) }
        if (added != null) {
            reached(added.id)
            // Signed in again from what a computer gave: the others are still listed there.
            if (waiting.accountId == null) _state.update { it.copy(addingAccount = null) }
            accountAdded(added)
            if (waiting.provider == OAuthProvider.Microsoft) {
                // Signed in again, and so are the calendars that use its sign-in.
                if (usesSignInOf(added.id)) work.launch { syncCalendars() }
                bringMailCalendars()
            }
        } else {
            notWithCalendars(waiting)
        }
    }
}

/**
 * The account menu's pick: every account's inbox (null, All inboxes) or one account's.
 */
fun AppModel.showInboxOf(accountId: String?) {
    val state = _state.value
    if (accountId != null && state.accounts.none { it.id == accountId }) return
    _state.update {
        if (accountId == null) {
            it.copy(inboxMergesAccounts = true)
        } else {
            it.copy(inboxMergesAccounts = false, accountId = accountId, split = if (accountId == it.accountId) it.split else null)
        }
    }
    showInbox()
}

// Another address

/** Finds an address's servers: the well-known providers, then autoconfig and MX records. Network. */
suspend fun AppModel.discoverServers(email: String): Discovery {
    val host = opened()
    val address = email.trim()
    return host.call { it.discoverServers(address) }
}

/** Adds an account with its own servers once both take the password. Network. */
suspend fun AppModel.addImapAccount(email: String, servers: MailServers, password: String) {
    val host = opened()
    val address = email.trim()
    val added = host.call { it.addImapAccount(address, servers, password) }
    _state.update { it.copy(isOffline = false) }
    accountAdded(added)
    calendarsWithPassword(added.id)
}

/**
 * Signs in again an account with its own servers: a new password, checked with both
 * servers. Null when it took; else what to tell the person (a refused password keeps the
 * old one). Network.
 */
suspend fun AppModel.updateImapPassword(accountId: String, password: String): PasswordRefusal? {
    val host = host ?: return PasswordRefusal(Words.Resource(R.string.still_opening))
    try {
        host.call { it.updateImapPassword(accountId, password) }
    } catch (error: MailError) {
        if (error == MailError.Offline) _state.update { it.copy(isOffline = true) }
        // Its servers' names are kept with the account, so no other name can be used here:
        // which names the certificate is for.
        if (error is MailError.CertificateName) return PasswordRefusal(MailError.certificateNames(error.host, error.names))
        return PasswordRefusal.of(error)
    }
    reached(accountId)
    refreshAll()
    calendarsWithPassword(accountId)
    return null
}

/**
 * Where an address's JMAP session is (Fastmail's, or the domain's own), null when it has none
 * or it could not be asked: then the address is added over IMAP. Network (none for
 * Fastmail's own domains).
 */
suspend fun AppModel.discoverJmap(email: String): JmapDiscovery? {
    val host = host ?: return null
    val address = email.trim()
    return try {
        host.call { it.discoverJmap(address) }
    } catch (_: MailError) {
        null
    }
}

/** Adds a JMAP account once its server takes the API token. Network. */
suspend fun AppModel.addJmapAccount(email: String, discovery: JmapDiscovery, token: String) {
    val host = opened()
    val address = email.trim()
    val trimmed = token.trim()
    val added = host.call { it.addJmapAccount(address, discovery.sessionUrl, trimmed) }
    _state.update { it.copy(isOffline = false) }
    accountAdded(added)
}

/**
 * Adds a JMAP account on a server other than Fastmail's with its password (or an API key,
 * where the server makes them). The password is kept as typed. Network.
 */
suspend fun AppModel.addJmapPasswordAccount(email: String, discovery: JmapDiscovery, password: String) {
    val host = opened()
    val address = email.trim()
    val added = host.call { it.addJmapPasswordAccount(address, discovery.sessionUrl, password, null) }
    _state.update { it.copy(isOffline = false) }
    accountAdded(added)
}

/**
 * Signs in again a JMAP account with a new API token (Fastmail's), or its password or an API
 * key (any other server's, kept as typed). Null when it took; else what to tell the person
 * (a refused one keeps the old one). Network.
 */
suspend fun AppModel.updateJmapToken(accountId: String, token: String): PasswordRefusal? {
    val host = host ?: return PasswordRefusal(Words.Resource(R.string.still_opening))
    val fastmail = _state.value.account(accountId)?.isFastmail ?: true
    val given = if (fastmail) token.trim() else token
    try {
        host.call { it.updateJmapToken(accountId, given) }
    } catch (error: MailError) {
        if (error == MailError.Offline) _state.update { it.copy(isOffline = true) }
        return if (fastmail) PasswordRefusal.token(error) else PasswordRefusal.of(error)
    }
    reached(accountId)
    refreshAll()
    return null
}

/** The engine, or the words for an app still opening it. */
private fun AppModel.opened(): EngineHost = host ?: throw MailError.Worded(R.string.still_opening)

/** A new account (or one signed in again): listed, shown, and brought up to date. */
private suspend fun AppModel.accountAdded(added: Account) {
    _state.update { it.copy(signedOut = it.signedOut - added.id) }
    reloadAccounts()
    _state.update { state ->
        state.copy(
            accountId = added.id,
            split = if (state.accountId == added.id) state.split else null,
            phase = Phase.SignedIn,
        )
    }
    showInbox()
    // Signed in again: its push is made anew, with what the new sign-in allows.
    work.launch { syncPush(reenabling = setOf(added.id)) }
}
