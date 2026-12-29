package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.core.CategoryStyle
import dev.metalcated.mirador.core.InboxCategory
import dev.metalcated.mirador.core.ThreadRow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Inbox categories (desktop's `accounts.rs`, `focus.rs` and `menus.rs`): how each account's inbox
// is divided (off, People, Notifications and Newsletters, or Focused and Other, which one switch
// sets for every account), which of it notifies, and the category a sender's mail always goes to. Nothing changes until the person
// chooses, and nothing is ever moved on Gmail until Sort on Gmail too is turned on.

/** How an account's inbox is divided, for its settings and a sender's "Always show in…". Memory only. */
suspend fun AppModel.loadCategories(accountId: String) {
    val read = engine(accountId) { it.inboxCategories(accountId) } ?: return
    _state.update { it.copy(categories = it.categories + (accountId to read)) }
}

/** Whether any inbox is Focused and Other. Memory only. */
suspend fun AppModel.loadFocusedInbox() {
    val on = engine(null) { it.focusedInbox() } ?: return
    _state.update { it.copy(focusedInbox = on) }
}

/**
 * Settings › Appearance › Focused inbox: every account's inbox in Focused and Other, one added
 * later too, or no longer. Each inbox is sorted as it is next listed. Disk, then network.
 */
suspend fun AppModel.setFocusedInbox(on: Boolean) {
    if (_state.value.focusedInbox == on) return
    _state.update { it.copy(focusedInbox = on) }
    if (engine(null, report = true) { it.setFocusedInbox(on) } == null) return loadFocusedInbox()
    dividedAgain(_state.value.accounts.map { it.id })
}

/**
 * One account's inbox in Focused and Other, or no longer: its own switch, under the one for
 * all of them. Disk, then network.
 */
suspend fun AppModel.setFocusedInbox(accountId: String, on: Boolean) {
    if (_state.value.isFocused(accountId) == on) return
    engine(accountId, report = true) { it.setAccountFocused(accountId, on) } ?: return
    loadFocusedInbox()
    dividedAgain(listOf(accountId))
}

/**
 * Settings › an account › Inbox categories: its inbox divided in [style], shown at once from
 * the mail on the phone and sorted as the inbox is next listed. Disk, then network.
 */
suspend fun AppModel.setCategoryStyle(accountId: String, style: CategoryStyle) {
    engine(accountId, report = true) { it.setCategoryStyle(accountId, style) } ?: return
    dividedAgain(listOf(accountId))
}

/** How these accounts' inboxes are divided is read again, all at once: the Inbox goes to what it lists now in one step. */
private suspend fun AppModel.dividedAgain(accounts: List<String>) {
    for (account in accounts) loadCategories(account)
    val boxes = accounts.mapNotNull { id -> engine(id) { it.mailboxes(id) }?.let { id to it } }.toMap()
    _state.update { it.copy(mailboxes = it.mailboxes + boxes) }
    sortedAgain(boxes.keys)
}

/**
 * Sort on Gmail too: from then on Mirador moves automated mail out of Primary in Gmail itself,
 * on every device. The screen asks first, saying so; off again, what was moved stays. Disk.
 */
suspend fun AppModel.setSortsOnGmail(accountId: String, on: Boolean) {
    if (_state.value.account(accountId)?.kind != AccountKind.GMAIL) return
    engine(accountId, report = true) { it.setSortOnGmail(accountId, on) } ?: return
    loadCategories(accountId)
    if (on) sortedAgain(setOf(accountId))
}

/** Notify only for important mail: People and Notifications, or Focused. The lists keep all of it. Disk. */
suspend fun AppModel.setImportantOnly(accountId: String, on: Boolean) {
    engine(accountId, report = true) { it.setImportantOnly(accountId, on) } ?: return
    loadCategories(accountId)
}

/** These accounts' inboxes are divided otherwise now: their categories' lists are made again, and the one shown is listed. */
internal suspend fun AppModel.sortedAgain(accounts: Set<String>) {
    _state.update { state ->
        val listings = state.listings.filterKeys { key ->
            InboxSplit.of(key.mailbox) == null || (key.accountId !in accounts && !key.isEveryAccount)
        }
        val left = state.copy(listings = listings)
        // The category shown may be gone: the whole inbox then, or Focused.
        left.copy(split = left.split?.takeIf { it in left.inboxSplits })
    }
    listShown(_state.value.inboxKey)
    loadInbox()
}

/** A sender whose mail can be put in a category for good ("Always show in…"), and what is chosen now. */
data class SenderSorting(
    val accountId: String,
    val name: String,
    val address: String,
    /** Null: Automatic, what their mail says. */
    val chosen: InboxCategory?,
    val choices: List<InboxCategory>,
    /** How the account's inbox is divided: it names the choices. */
    val style: CategoryStyle,
)

/**
 * Whether a thread's menu offers "Always show in…": only while Mirador sorts the account's
 * inbox (never a Gmail that is not sorted there), and for someone else's mail.
 */
fun AppState.sortsSender(key: ThreadKey): Boolean =
    categories[key.accountId]?.choices.orEmpty().isNotEmpty() && row(key)?.senderAddress?.let { !isOwnAddress(it) } != false

/**
 * Whether a thread's menu in [half] of an inbox offers the other one for its sender ("Always
 * show in Other"): where [sortsSender] does, and nobody else but the account wrote in it, or
 * it would stay for the others.
 */
fun AppState.movesSender(key: ThreadKey, half: InboxSplit): Boolean {
    if (categories[key.accountId]?.style != CategoryStyle.IMPORTANT_OTHER || !sortsSender(key)) return false
    if (half !in InboxSplit.halves) return false
    return row(key)?.let { othersIn(it).size == 1 } == true
}

/** "Always show in Focused" or "Always show in Other", from a list's menu: the sender's mail, that in the list too, goes there from now on. */
fun AppModel.alwaysShowIn(key: ThreadKey, half: InboxSplit) {
    work.launch {
        val sender = senderSorting(key) ?: return@launch
        val category = if (half == InboxSplit.OTHER) InboxCategory.FORUMS else InboxCategory.UPDATES
        if (category in sender.choices) chooseCategory(sender, category)
    }
}

/** The thread's sender and where their mail goes. Null when nobody else wrote it, or it cannot be asked. */
suspend fun AppModel.senderSorting(key: ThreadKey): SenderSorting? {
    val sorting = engine(key.accountId, report = true) { it.inboxCategories(key.accountId) } ?: return null
    if (sorting.choices.isEmpty()) return null
    val person = sender(key)?.takeIf { it.address.isNotEmpty() } ?: return null
    // Read as it is, null included: a failure is not Automatic.
    val chosen = engine(key.accountId, report = true) { listOf(it.senderCategory(key.accountId, person.address)) } ?: return null
    return SenderSorting(key.accountId, person.name.ifEmpty { person.address }, person.address, chosen.first(), sorting.choices, sorting.style)
}

/**
 * "Always show in…": the sender's mail goes to [category] from now on, or with null where it
 * says it belongs. The engine keeps the choice; on Gmail it also asks for their conversations
 * to be moved, and does not say when Gmail refused, so the toast only says what is known. Network.
 */
suspend fun AppModel.chooseCategory(sender: SenderSorting, category: InboxCategory?) {
    val account = sender.accountId
    engine(account, report = true) { it.chooseSenderCategory(account, sender.address, category) } ?: return
    // Their mail kept here moves at once, and the lists below are read from it.
    engine(account) { it.sortInboxAgain(account) }
    val onGmail = _state.value.account(account)?.kind == AccountKind.GMAIL
    show(Toast(Toast.What.SenderSorted(sender.name, category, onGmail, sender.style), durationMs = Toast.TELLING_MS))
    // The lists on screen are read again. Any other category's is as it is next shown, and not
    // left with mail that moved.
    val shown = listOfNotNull(_state.value.inboxKey, _state.value.lastShown).distinct().filter { it.mailbox.isInboxLike }
    val goesTo = if (sender.style == CategoryStyle.IMPORTANT_OTHER) category?.half else null
    _state.update { state ->
        val listings = state.listings.filterKeys { InboxSplit.of(it.mailbox) == null || it in shown }
        // Out of the half it leaves at once.
        state.copy(listings = listings.mapValues { (key, listing) ->
            if (goesTo == null || InboxSplit.half(key.mailbox) != goesTo.otherHalf) return@mapValues listing
            listing.copy(threads = listing.threads.filterNot { row ->
                (row.accountId ?: key.accountId) == account && state.othersIn(row) == setOf(sender.address.lowercase())
            })
        })
    }
    for (key in shown) refreshListing(key)
    refreshCounts(account)
}

/** Whether a sender put in this category is in Focused, where the inbox is Focused and Other. */
internal val InboxCategory.isFocused: Boolean
    get() = this == InboxCategory.PEOPLE || this == InboxCategory.UPDATES

/** The half of the inbox a sender's category puts their mail in. */
private val InboxCategory.half: InboxSplit
    get() = if (isFocused) InboxSplit.IMPORTANT else InboxSplit.OTHER

/** Who wrote in the thread besides the accounts' own addresses, as far as its row says. */
private fun AppState.othersIn(row: ThreadRow): Set<String> =
    (row.senders.map { it.address } + row.senderAddress.orEmpty()).map { it.lowercase() }.filter { it.isNotEmpty() && !isOwnAddress(it) }.toSet()

/** [setCategoryStyle], for a screen. */
fun AppModel.pickCategoryStyle(accountId: String, style: CategoryStyle) {
    work.launch { setCategoryStyle(accountId, style) }
}

/** [setSortsOnGmail], for a screen, once the person said yes to it. */
fun AppModel.sortOnGmail(accountId: String, on: Boolean) {
    work.launch { setSortsOnGmail(accountId, on) }
}

/** [setImportantOnly], for a screen. */
fun AppModel.notifyImportantOnly(accountId: String, on: Boolean) {
    work.launch { setImportantOnly(accountId, on) }
}

/** [chooseCategory], for a screen. */
fun AppModel.alwaysShowIn(sender: SenderSorting, category: InboxCategory?) {
    work.launch { chooseCategory(sender, category) }
}

/** [setFocusedInbox], for a screen. */
fun AppModel.pickFocusedInbox(on: Boolean) {
    work.launch { setFocusedInbox(on) }
}

/** [setFocusedInbox] of one account, for a screen. */
fun AppModel.pickFocusedInbox(accountId: String, on: Boolean) {
    work.launch { setFocusedInbox(accountId, on) }
}
