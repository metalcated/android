package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.MailboxSection
import dev.metalcated.mirador.core.SplitCategory

/**
 * A category an inbox is divided in, in the order they are shown: People, Notifications and
 * Newsletters (Gmail's own three), or Focused and Other,
 * as the account's style has it (`CategoryStyle`). [labelIds] are the labels whose unread
 * counts together are the category's, and [saved] names it where the place is kept.
 */
enum class InboxSplit(val mailbox: Mailbox, val saved: String, val labelIds: List<String>) {
    /** Focused, the engine's `Priority`: people and one-off system mail. Never Gmail's `Important`. */
    IMPORTANT(Mailbox.Priority, "priority", listOf("CATEGORY_PERSONAL", "CATEGORY_UPDATES")),
    PRIMARY(Mailbox.Split(SplitCategory.PRIMARY), "CATEGORY_PERSONAL", listOf("CATEGORY_PERSONAL")),
    /** Forums' and Social's mail too: the engine lists it here. */
    UPDATES(Mailbox.Split(SplitCategory.UPDATES), "CATEGORY_UPDATES", listOf("CATEGORY_UPDATES", "CATEGORY_FORUMS", "CATEGORY_SOCIAL")),
    PROMOTIONS(Mailbox.Split(SplitCategory.PROMOTIONS), "CATEGORY_PROMOTIONS", listOf("CATEGORY_PROMOTIONS")),
    OTHER(Mailbox.Other, "other", listOf("CATEGORY_FORUMS", "CATEGORY_PROMOTIONS", "CATEGORY_SOCIAL")),
    ;

    companion object {
        /** People, Notifications and Newsletters: Gmail's own categories, and any account's in that style. */
        val gmail = listOf(PRIMARY, UPDATES, PROMOTIONS)

        /** Focused and Other: the two halves of an inbox. */
        val halves = listOf(IMPORTANT, OTHER)

        /** The category [mailbox] lists; null for any other mailbox. Social's mail is in Updates. */
        fun of(mailbox: Mailbox): InboxSplit? = when (mailbox) {
            Mailbox.Split(SplitCategory.SOCIAL) -> UPDATES
            else -> entries.firstOrNull { it.mailbox == mailbox }
        }

        /** The category a kept place names; null for one that is no longer one: the whole inbox. */
        fun saved(name: String): InboxSplit? = entries.firstOrNull { it.saved == name }
    }
}

/** The inbox, or one of its categories. */
fun inboxMailbox(split: InboxSplit?): Mailbox = split?.mailbox ?: Mailbox.Inbox

/** The categories an account's inbox is divided in, as the engine lists them. */
fun AppState.splits(accountId: String): List<InboxSplit> {
    val listed = mailboxes[accountId].orEmpty().filter { it.section == MailboxSection.SPLIT }.mapNotNull { InboxSplit.of(it.mailbox) }
    return InboxSplit.entries.filter { it in listed }
}

/** The categories the Inbox shown offers: the account's, or for every account's together, any of theirs. */
val AppState.inboxSplits: List<InboxSplit>
    get() {
        val shown = if (isInboxMerged) spaceAccounts.map { it.id } else listOfNotNull(accountId)
        val any = shown.flatMap(::splits).toSet()
        return InboxSplit.entries.filter { it in any }
    }

/**
 * Whether the inbox shown is Focused and Other alone (the Mac's tabs): its account's, or for
 * every account's together, all of theirs. It has no list of the whole inbox then. One account
 * divided otherwise, or not at all, and the chips are the whole inbox and what any of them has.
 */
val AppState.isInboxHalved: Boolean
    get() {
        val shown = if (isInboxMerged) spaceAccounts.map { it.id } else listOfNotNull(accountId)
        // An account just added has its mailboxes read in a moment.
        val read = shown.filter { it in mailboxes }
        return read.isNotEmpty() && read.all { splits(it) == InboxSplit.halves }
    }

/** The category shown, while the inbox shown still has it: Focused where there is no whole inbox to show; null: that. */
val AppState.shownSplit: InboxSplit?
    get() = split?.takeIf { it in inboxSplits } ?: InboxSplit.IMPORTANT.takeIf { isInboxHalved }

/** The half of the inbox [mailbox] lists, where a sender's mail can go to the other one; null anywhere else. */
fun InboxSplit.Companion.half(mailbox: Mailbox): InboxSplit? = of(mailbox)?.takeIf { it in halves }

/**
 * Whether this half of an inbox has a conversation with these [labels], as the engine divides it
 * (`View::holds`): Other, what a category put there, and Focused all the rest of the inbox, in no
 * category yet or in several. False for a category that is no half.
 */
fun InboxSplit.holdsHalf(labels: List<String>): Boolean {
    // A shared mailbox's is in its own folders alone.
    if (this !in InboxSplit.halves || "INBOX" !in labels || "SHARED" in labels) return false
    val isOther = labels.any { it.startsWith("CATEGORY_") } && "CATEGORY_PERSONAL" !in labels && "CATEGORY_UPDATES" !in labels
    return isOther == (this == InboxSplit.OTHER)
}

/** The other half: Other for Focused. */
val InboxSplit.otherHalf: InboxSplit get() = if (this == InboxSplit.IMPORTANT) InboxSplit.OTHER else InboxSplit.IMPORTANT
