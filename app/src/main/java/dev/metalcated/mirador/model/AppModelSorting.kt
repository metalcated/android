package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.CategoryStyle
import dev.metalcated.mirador.core.ChosenSender
import dev.metalcated.mirador.core.InboxCategory
import dev.metalcated.mirador.core.InboxSorting
import dev.metalcated.mirador.core.SortedKind
import dev.metalcated.mirador.core.SortingStrength
import dev.metalcated.mirador.engine.MailEngine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Settings › Appearance › Focused inbox (iOS: AppModel+Sorting): how strict Focused is, what
// goes to Other, and the senders put in one of the two for good. The same for every account
// that is Focused and Other, but Gmail's, where Gmail's own categories decide.

/** What the page shows. Opens the accounts for their senders; no network. */
suspend fun AppModel.loadInboxSorting() {
    val sorting = engine(null) { it.inboxSorting() } ?: return
    _state.update { it.copy(inboxSorting = sorting) }
    loadChosenSenders()
}

suspend fun AppModel.loadChosenSenders() {
    val senders = engine(null) { it.chosenSenders() } ?: return
    _state.update { it.copy(chosenSenders = senders) }
}

/** Whether the account's inbox is Focused and Other. */
fun AppState.isFocused(accountId: String): Boolean = categories[accountId]?.style == CategoryStyle.IMPORTANT_OTHER

/** The accounts whose inbox is Focused and Other. */
val AppState.focusedAccounts: List<Account> get() = accounts.filter { isFocused(it.id) }

/** How strict Focused is. The kinds of mail the person did not set follow it. Disk, then network. */
suspend fun AppModel.setSortingStrength(strength: SortingStrength) {
    if (_state.value.inboxSorting?.strength == strength) return
    _state.update { it.copy(inboxSorting = it.inboxSorting?.copy(strength = strength)) }
    changeSorting { it.setSortingStrength(strength) }
}

/** Whether a kind of mail goes to Other, or stays in Focused. Disk, then network. */
suspend fun AppModel.setGoesToOther(kind: SortedKind, on: Boolean) {
    if (_state.value.inboxSorting?.takes(kind) == on) return
    _state.update { it.copy(inboxSorting = it.inboxSorting?.with(kind, on)) }
    changeSorting { it.setGoesToOther(kind, on) }
}

/** Shown at once by the caller, kept by the engine, and as it was when that failed. */
private suspend fun AppModel.changeSorting(change: (MailEngine) -> InboxSorting) {
    if (engine(null, report = true) { change(it) } == null) return loadInboxSorting()
    // As it is now: another change may have been made meanwhile.
    engine(null) { it.inboxSorting() }?.let { sorting -> _state.update { it.copy(inboxSorting = sorting) } }
    sortKeptAgain(_state.value.focusedAccounts.map { it.id }.toSet())
}

/**
 * A sender's mail always in Other or always in Focused, or sorted like any other's again
 * (null). Disk, then network.
 */
suspend fun AppModel.keepSender(sender: ChosenSender, inOther: Boolean?) {
    if (sender.inOther == inOther) return
    val category = inOther?.let { if (it) InboxCategory.FORUMS else InboxCategory.UPDATES }
    engine(sender.accountId, report = true) { it.chooseSenderCategory(sender.accountId, sender.address, category) } ?: return
    loadChosenSenders()
    sortKeptAgain(setOf(sender.accountId))
}

/** Sorts what is kept of these accounts' inboxes again, shows it at once, and then brings it up to date. Disk, then network. */
private suspend fun AppModel.sortKeptAgain(sorted: Set<String>) {
    val sorting = ++sortings
    for (account in sorted) engine(account) { it.sortInboxAgain(account) }
    // Of changes made quickly one after the other, the lists wait for the last.
    if (sorting != sortings) return
    sortedAgain(sorted)
    for (account in sorted) refreshCounts(account)
}

/** Whether this kind of mail goes to Other now. */
fun InboxSorting.takes(kind: SortedKind): Boolean = when (kind) {
    SortedKind.NEWSLETTERS -> newsletters
    SortedKind.PROMOTIONS -> promotions
    SortedKind.LISTS -> lists
    SortedKind.RECEIPTS -> receipts
}

private fun InboxSorting.with(kind: SortedKind, on: Boolean): InboxSorting = when (kind) {
    SortedKind.NEWSLETTERS -> copy(newsletters = on)
    SortedKind.PROMOTIONS -> copy(promotions = on)
    SortedKind.LISTS -> copy(lists = on)
    SortedKind.RECEIPTS -> copy(receipts = on)
}

/** Their name, or else their address. */
val ChosenSender.shownName: String get() = name.ifEmpty { address }

/** [setSortingStrength], for a screen. */
fun AppModel.pickSortingStrength(strength: SortingStrength) {
    work.launch { setSortingStrength(strength) }
}

/** [setGoesToOther], for a screen. */
fun AppModel.pickGoesToOther(kind: SortedKind, on: Boolean) {
    work.launch { setGoesToOther(kind, on) }
}

/** [keepSender], for a screen. */
fun AppModel.pickSender(sender: ChosenSender, inOther: Boolean?) {
    work.launch { keepSender(sender, inOther) }
}
