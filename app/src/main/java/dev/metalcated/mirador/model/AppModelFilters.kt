package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.FilterProblem
import dev.metalcated.mirador.core.MailFilter
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.RuleOffer
import dev.metalcated.mirador.core.ThreadRow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

// Mail filters, as the Mac's (iOS: AppModel+Filters.swift): the engine keeps each account's and
// does them to new mail in `checkForChanges`. Here: the list and its pages, a filter done to
// the mail already there, and what came while the app was closed, once a run.

/** The wait after a change before the search is counted again, in ms. */
private const val COUNT_WAIT_MS = 400L

/** How long Undo stays after a filter is deleted, in ms. */
private const val UNDO_MS = 6_000L

/** The rows the page of caught mail shows, at most. */
private val CAUGHT_ROWS = 50u

// The list

/** Every account's filters. Disk. */
internal suspend fun AppModel.loadFilters() {
    for (account in _state.value.accounts) filterTurn.withLock { readFilters(account.id) }
}

fun AppModel.showFilters() {
    work.launch { loadFilters() }
}

/** An account's filters as the engine has them; within a [AppModel.filterTurn]. */
private suspend fun AppModel.readFilters(accountId: String) {
    val list = engine(accountId) { it.filters(accountId) } ?: return
    setFilters(accountId, list)
}

private fun AppModel.setFilters(accountId: String, list: List<MailFilter>) =
    _state.update { state -> if (state.account(accountId) == null) state else state.copy(filters = state.filters + (accountId to list)) }

/** How many filters the accounts have together. */
val AppState.filterCount: Int get() = accounts.sumOf { filters[it.id]?.size ?: 0 }

/** Whether a filter puts mail in a label or folder that is gone; never said while the account's are not known. */
fun AppState.isPlaceGone(filter: MailFilter, accountId: String): Boolean {
    val known = labels(accountId).map { it.id }.toSet()
    return known.isNotEmpty() && (filter.labelIds + listOfNotNull(filter.moveTo)).any { it !in known }
}

/** Deletes a filter: out of the list at once, with Undo, which saves it again and puts it back in its place. */
fun AppModel.deleteFilter(accountId: String, filterId: String) {
    val list = _state.value.filters[accountId].orEmpty()
    val at = list.indexOfFirst { it.id == filterId }
    if (at < 0) return
    val filter = list[at]
    setFilters(accountId, list - filter)
    _state.value.filterForm?.takeIf { it.filter?.id == filterId }?.let(::closeFilterForm)
    val deletion = work.async(start = CoroutineStart.LAZY) {
        filterTurn.withLock {
            val done = engine(accountId, report = true) { it.deleteFilter(accountId, filterId) } != null
            // Refused: it is back, and the alert says why.
            readFilters(accountId)
            done
        }
    }
    val toast = Toast(Toast.What.FilterDeleted, durationMs = UNDO_MS)
    show(toast) { if (deletion.await()) putFilterBack(filter, accountId, at) }
    work.launch { if (!deletion.await() && _state.value.toast?.id == toast.id) dismissToast() }
}

private suspend fun AppModel.putFilterBack(filter: MailFilter, accountId: String, at: Int) {
    if (_state.value.account(accountId) == null) return
    val saved = filterTurn.withLock {
        val saved = engine(accountId) { it.saveFilter(accountId, filter.copy(id = "")) }
        if (saved != null) engine(accountId) { it.moveFilter(accountId, saved.id, at.toUInt()) }
        readFilters(accountId)
        saved
    }
    if (saved == null) show(Toast(Toast.What.FilterNotSaved, durationMs = Toast.TELLING_MS))
}

// The page

/** Settings › Filters › New filter, for [accountId]. */
fun AppModel.newFilter(accountId: String) = openFilter(accountId) { hasLabels, changed -> FilterForm(accountId, hasLabels, changed = changed) }

fun AppModel.editFilter(accountId: String, filterId: String) {
    val filter = _state.value.filters[accountId]?.firstOrNull { it.id == filterId } ?: return
    openFilter(accountId) { hasLabels, changed -> FilterForm(accountId, hasLabels, filter, changed = changed) }
}

/**
 * "Filter messages like this", from a conversation or its row: a new filter for its latest
 * message's sender, with what else the engine offers for mail like it. Network, when only the
 * user's own message is known of it.
 */
fun AppModel.newFilterLike(key: ThreadKey) {
    val known = _state.value.filterSource(key)
    if (known != null) return openFilterLike(known, key)
    val row = _state.value.thread(key) ?: return
    work.launch {
        val offered = engine(key.accountId, report = true) { it.suggestConditions(key.accountId, key.threadId) } ?: return@launch
        val sender = offered.firstOrNull { it.offer == RuleOffer.SENDER }?.condition?.values?.firstOrNull()
        if (sender == null) newFilter(key.accountId) else openFilterLike(FilterSource(sender, row.subject, key.threadId), key)
    }
}

private fun AppModel.openFilterLike(source: FilterSource, key: ThreadKey) {
    openFilter(key.accountId) { hasLabels, changed -> FilterForm(key.accountId, hasLabels, source = source, changed = changed) }
    val form = _state.value.filterForm?.takeIf { it.source === source } ?: return
    work.launch { engine(key.accountId) { it.suggestConditions(key.accountId, source.rowId ?: key.threadId) }?.let(form::offer) }
}

/**
 * The mail a filter is made from: a conversation's latest message the user did not write, or
 * its row where it is not open. None in a shared mailbox, whose mail filters never see.
 */
fun AppState.filterSource(key: ThreadKey): FilterSource? {
    if (sharedGroup(key) != null) return null
    fun isOther(address: String) = address.contains('@') && !isOwnAddress(address)
    val thread = opened[key]
    if (thread != null && thread.messages.isNotEmpty()) {
        val from = thread.messages.lastOrNull { !it.ownCopy && isOther(it.from.address) }?.from ?: return null
        return FilterSource(from.address, thread.row.subject, key.threadId)
    }
    val row = thread(key) ?: return null
    return row.senderAddress?.takeIf(::isOther)?.let { FilterSource(it, row.subject, key.threadId) }
}

/** Whether a row of [mailbox] offers a filter for mail like it: not one with only the user's own words in it. */
fun AppState.canFilterLike(key: ThreadKey, mailbox: Mailbox): Boolean =
    sharedGroup(key) == null && mailbox != Mailbox.Drafts && (mailbox != Mailbox.Sent || filterSource(key) != null)

private fun AppModel.openFilter(accountId: String, make: (Boolean, (FilterForm) -> Unit) -> FilterForm) {
    val account = _state.value.account(accountId) ?: return
    val form = make(account.kind.hasLabels, ::countMatches)
    _state.update { it.copy(filterForm = form) }
    countMatches(form)
}

fun AppModel.closeFilterForm(form: FilterForm) {
    if (_state.value.filterForm !== form) return
    filterCounting?.cancel()
    _state.update { it.copy(filterForm = null) }
}

private fun AppModel.isOpen(form: FilterForm): Boolean = _state.value.filterForm === form

/** Counts what the form catches, once it has rested; what comes back for another state of it is dropped. Network. */
private fun AppModel.countMatches(form: FilterForm) {
    val match = form.match
    if (match == form.counted) return
    form.counted = match
    form.found = null
    form.fits = null
    filterCounting?.cancel()
    if (match.isEmpty) {
        form.count = FilterCount.Unknown
        return
    }
    form.count = FilterCount.Counting
    filterCounting = work.launch {
        filterSleep(COUNT_WAIT_MS)
        fun isStill() = isOpen(form) && form.counted == match
        // Asked with an action, to hear about what it matches alone.
        val filter = form.made(emptyList()).copy(markRead = true)
        val problem = problemOf(filter, form.accountId)
        if (!isStill()) return@launch
        form.badPattern = problem?.why as? FilterProblem.BadPattern
        if (problem == null || problem.why.isAboutMatch) {
            form.count = FilterCount.Unknown
            return@launch
        }
        form.source?.rowId?.let { row ->
            val fits = engine(form.accountId) { Fits(it.filterMatchesMessage(form.accountId, row, filter)) }?.yes
            if (!isStill()) return@launch
            form.fits = fits
        }
        val matches = engine(form.accountId) { it.filterMatches(form.accountId, filter, CAUGHT_ROWS) }
        if (!isStill()) return@launch
        form.found = matches?.rows
        form.count = if (matches == null) FilterCount.Unknown else FilterCount.Known(minOf(matches.count.toInt(), FilterCount.MOST), matches.all)
    }
}

/** Whether a filter matches one message: null inside when the engine cannot tell. */
private class Fits(val yes: Boolean?)

/** What the engine says of a filter: null inside when it can be saved. */
private class Judged(val why: FilterProblem?)

private suspend fun AppModel.problemOf(filter: MailFilter, accountId: String): Judged? =
    engine(accountId) { Judged(it.filterProblem(accountId, filter)) }

/** It is what the filter matches that cannot be used, not what it does. */
private val FilterProblem?.isAboutMatch: Boolean
    get() = when (this) {
        FilterProblem.NotASearch, FilterProblem.OnlyGmailKnows, FilterProblem.MatchesEverything, FilterProblem.TooLong, is FilterProblem.BadPattern -> true
        FilterProblem.NoAction, FilterProblem.TooMany, null -> false
    }

/** Why [filter] cannot be saved; null when it can. */
private suspend fun AppModel.refusalOf(filter: MailFilter, accountId: String): FilterRefusal? {
    // The engine's word for a search that is too long is the one for no search at all.
    if (FilterSearch.isTooLong(filter.query)) return FilterRefusal.CannotUse
    val judged = problemOf(filter, accountId) ?: return FilterRefusal.NotSaved
    return when (judged.why) {
        FilterProblem.NotASearch, FilterProblem.MatchesEverything -> FilterRefusal.NeedsMatch
        FilterProblem.OnlyGmailKnows, FilterProblem.TooLong -> FilterRefusal.CannotUse
        is FilterProblem.BadPattern -> FilterRefusal.BadPattern
        FilterProblem.NoAction -> FilterRefusal.NeedsAction
        FilterProblem.TooMany -> FilterRefusal.TooMany
        null -> null
    }
}

/**
 * Create filter, or Save: refused with why, else saved and its page closed, and then done to the
 * mail already there when that is asked. A second tap while it is saved does nothing.
 */
fun AppModel.saveFilter(form: FilterForm) {
    if (form.isSaving || !isOpen(form)) return
    form.startSaving()
    work.launch {
        val accountId = form.accountId
        val filter = form.made(_state.value.labels(accountId))
        val refusal = refusalOf(filter, accountId)
        val saved = if (refusal != null) null else filterTurn.withLock {
            engine(accountId) { it.saveFilter(accountId, filter) }?.also { readFilters(accountId) }
        }
        form.isSaving = false
        if (saved == null) {
            if (refusal == FilterRefusal.BadPattern) form.badPattern = problemOf(filter, accountId)?.why as? FilterProblem.BadPattern
            form.refuse(refusal ?: FilterRefusal.NotSaved)
            return@launch
        }
        val applies = form.alsoExisting && form.count != FilterCount.Known(0)
        closeFilterForm(form)
        if (applies) applyFilter(saved, accountId, form.isNew) else show(Toast(Toast.What.FilterSaved(form.isNew)))
    }
}

/** Does a saved filter to the mail that matches it now, said in the toast from start to end. Network, long for a lot of mail. */
private suspend fun AppModel.applyFilter(filter: MailFilter, accountId: String, isNew: Boolean) {
    val working = Toast(Toast.What.FilterSaved(isNew, applying = true), durationMs = null)
    show(working)
    val done = engine(accountId) { it.applyFilter(accountId, filter) }?.toInt()
    if (_state.value.account(accountId) == null) {
        if (_state.value.toast?.id == working.id) dismissToast()
        return
    }
    if (done != null && done > 0) relistFiltered(accountId)
    show(
        when (done) {
            null -> Toast(Toast.What.FilterNotApplied, durationMs = Toast.TELLING_MS)
            // Nothing there matched: only saved.
            0 -> Toast(Toast.What.FilterSaved(isNew))
            else -> Toast(Toast.What.FilterDone(done), durationMs = Toast.TELLING_MS)
        },
    )
}

// The mail it catches

/** Opens the page of the mail the form catches now, one row a message, newest first: what was counted, else asked for. Network. */
fun AppModel.showCaught(form: FilterForm) {
    val match = form.match
    val count = form.count as? FilterCount.Known
    // Never the user's own, as the engine counts.
    fun caught(rows: List<ThreadRow>, count: Int, isAll: Boolean) =
        rows.filter { row -> row.labels.none { it == "SENT" || it == "DRAFT" } }.let { CaughtMail(it, hasMore = !isAll || count > it.size) }
    val found = form.found
    if (count != null && found != null && form.counted == match) {
        form.caught = caught(found, count.count, count.isAll)
        return
    }
    val listing = CaughtMail()
    form.caught = listing
    val filter = form.made(emptyList()).copy(markRead = true)
    work.launch {
        val matches = engine(form.accountId) { it.filterMatches(form.accountId, filter, CAUGHT_ROWS) }
        // Closed, or opened again, meanwhile.
        if (!isOpen(form) || form.caught !== listing) return@launch
        form.caught = if (matches == null) CaughtMail(emptyList(), failed = true) else caught(matches.rows, matches.count.toInt(), matches.all)
    }
}

fun closeCaught(form: FilterForm) {
    form.caught = null
}

// New mail

/**
 * Filters what came while the app was closed, once for each account a run (tried again when it
 * could not be), after the first list and never in its way. Network.
 */
internal fun AppModel.sweepFilters() {
    for (account in _state.value.accounts) {
        if (!filtersSwept.add(account.id)) continue
        work.launch {
            val changed = engine(account.id) { it.sweepFilters(account.id) }
            if (changed == null) filtersSwept -= account.id else if (changed > 0u) relistFiltered(account.id)
        }
    }
}

/** Filters changed mail of [accountId]: the lists shown that have it, its counts and the badge follow. Network. */
internal suspend fun AppModel.relistFiltered(accountId: String) {
    val state = _state.value
    val shown = listOfNotNull(state.inboxKey, state.lastShown).distinct().filter { it.isEveryAccount || it.accountId == accountId }
    for (key in shown) {
        // One under way may have started before the change.
        _state.first { it.listings[key]?.isRefreshing != true }
        refreshListing(key)
    }
    loadCachedCounts(accountId)
    updateBadge()
}
