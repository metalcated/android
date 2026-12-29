package dev.metalcated.mirador.features.mailboxes

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.CategoryStyle
import dev.metalcated.mirador.core.InboxCategories
import dev.metalcated.mirador.core.InboxCategory
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.SplitCategory
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail
import dev.metalcated.mirador.model.FakeEngine.Companion.imap
import dev.metalcated.mirador.model.FakeEngine.Companion.row
import dev.metalcated.mirador.model.InboxSplit
import dev.metalcated.mirador.model.LabelRequest
import dev.metalcated.mirador.model.Listing
import dev.metalcated.mirador.model.ListingKey
import dev.metalcated.mirador.model.ThreadKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A row's long-press menu in the Inbox and each mailbox, as iOS's ThreadRowMenu has it. */
class ThreadRowMenuTest {
    private val state = AppState(allAccounts = listOf(gmail, imap))
    private val ran = mutableListOf<String>()
    private val actions = ThreadRowActions(
        answer = { answer, key -> ran += "$answer ${key.threadId}" },
        markRead = { ran += "read ${it.threadId}" },
        markUnread = { ran += "unread ${it.threadId}" },
        toggleStar = { ran += "star ${it.threadId}" },
        markDone = { ran += "done ${it.threadId}" },
        moveToInbox = { ran += "inbox ${it.threadId}" },
        label = { ran += "label ${it.mode}" },
        trash = { ran += "trash ${it.threadId}" },
        deleteForever = { ran += "delete ${it.threadId}" },
        reportSpam = { ran += "spam ${it.threadId}" },
        findRelated = { related, key, person -> ran += "related $related ${key.threadId} $person" },
        sortSender = { ran += "sort ${it.threadId}" },
        alwaysShowIn = { key, half -> ran += "always ${key.threadId} $half" },
        filterLike = { ran += "filter ${it.threadId}" },
        copyLink = { ran += "link ${it.threadId}" },
        openInGmail = { ran += it },
    )

    private val answers = listOf(R.string.reply, R.string.reply_all, R.string.forward, R.string.forward_as_attachment)

    private fun menu(mailbox: Mailbox, account: String = "g1", unread: Boolean = false, starred: Boolean = false) =
        rowMenuItems(state, row("t1", unread = unread).copy(starred = starred), ThreadKey(account, "t1"), mailbox, actions)

    @Test fun anInboxRowIsMarkedDoneAndReportedAsSpam() {
        val items = menu(Mailbox.Split(SplitCategory.PRIMARY), unread = true)
        assertEquals(
            listOf(
                R.string.reply, R.string.reply_all, R.string.forward, R.string.forward_as_attachment,
                R.string.mark_as_read, R.string.star, R.string.row_mark_done,
                R.string.row_move_to, R.string.row_label, R.string.filters_like_this,
                R.string.related_mail_from, R.string.related_all_mail_with, R.string.related_subject,
                R.string.copy_mirador_link, R.string.open_in_gmail,
                R.string.report_spam, R.string.move_to_trash,
            ),
            items.map { it.text },
        )
        // Each in the section its name is over, what takes mail away last and alone in rose.
        assertEquals(listOf(4, 3, 3, 3, 2, 2), RowSection.entries.map { section -> items.count { it.section == section } })
        assertEquals(items.map { it.group }.sorted(), items.map { it.group })
        assertEquals(items.takeLast(2), items.filter { it.destructive })
        // The buttons side by side have a picture each; what a section has besides is under them.
        assertTrue(items.filter { it.section == RowSection.Mark }.all { it.icon != null })
        assertEquals(listOf(R.string.forward_as_attachment), items.filter { it.section!!.isRow && it.icon == null }.map { it.text })
        items.first { it.text == R.string.report_spam }.run()
        items.first { it.text == R.string.row_move_to }.run()
        items.first { it.text == R.string.filters_like_this }.run()
        assertEquals(listOf("spam t1", "label ${LabelRequest.Mode.Move}", "filter t1"), ran)
    }

    @Test fun selectIsBesideTheMarks() {
        val items = rowMenuItems(state, row("t1"), ThreadKey("g1", "t1"), Mailbox.Inbox, actions) { ran += "select" }
        assertEquals(listOf(R.string.mark_as_unread, R.string.star, R.string.row_mark_done, R.string.select), items.filter { it.section == RowSection.Mark }.map { it.text })
        items.first { it.text == R.string.select }.run()
        assertEquals(listOf("select"), ran)
    }

    @Test fun focusedAndOtherOfferTheOtherOneByName() {
        val halves = InboxCategories(CategoryStyle.IMPORTANT_OTHER, false, false, listOf(InboxCategory.UPDATES, InboxCategory.FORUMS))
        val key = ThreadKey("i1", "t1")
        val sorted = state.copy(
            categories = mapOf("i1" to halves),
            listings = InboxSplit.halves.associate { ListingKey("i1", it.mailbox) to Listing(listOf(row("t1"))) },
        )
        fun items(mailbox: Mailbox) = rowMenuItems(sorted, row("t1"), key, mailbox, actions)
        for ((mailbox, text) in listOf(Mailbox.Priority to R.string.always_show_in_other, Mailbox.Other to R.string.always_show_in_focused)) {
            val organize = items(mailbox).filter { it.section == RowSection.Organize }.map { it.text }
            assertEquals(listOf(R.string.row_move_to, text, R.string.filters_like_this), organize)
            items(mailbox).first { it.text == text }.run()
        }
        assertEquals(listOf("always t1 OTHER", "always t1 IMPORTANT"), ran)
        // The whole inbox does not say which half it is in: the choice asks.
        assertTrue(items(Mailbox.Inbox).any { it.text == R.string.always_show_in })
        // An inbox that is not sorted has neither.
        val plain = rowMenuItems(state, row("t1"), key, Mailbox.Inbox, actions).map { it.text }
        assertTrue(plain.none { it == R.string.always_show_in || it == R.string.always_show_in_other || it == R.string.always_show_in_focused })
    }

    @Test fun findRelatedIsAboutTheSenderAndTheSubject() {
        val items = menu(Mailbox.Inbox)
        // The person's address goes in the words; the subject's has none.
        assertEquals("mira@example.com", items.first { it.text == R.string.related_mail_from }.arg)
        assertEquals(null, items.first { it.text == R.string.related_subject }.arg)
        items.filter { it.section == RowSection.Find }.forEach { it.run() }
        assertEquals(
            listOf("related From t1 mira@example.com", "related With t1 mira@example.com", "related Subject t1 mira@example.com"),
            ran,
        )
        // The user's own mail with no one else on it: the subject alone.
        val own = rowMenuItems(
            AppState(allAccounts = listOf(gmail.copy(email = "mira@example.com"))),
            row("t1"), ThreadKey("g1", "t1"), Mailbox.Sent, actions,
        )
        assertEquals(listOf(R.string.related_subject), own.filter { it.section == RowSection.Find }.map { it.text })
    }

    @Test fun trashDeletesForeverAndMovesBackToTheInbox() {
        val items = menu(Mailbox.Trash, starred = true).map { it.text }
        assertEquals(
            listOf(
                R.string.reply, R.string.reply_all, R.string.forward, R.string.forward_as_attachment,
                R.string.mark_as_unread, R.string.remove_star,
                R.string.row_move_to_inbox, R.string.row_move_to, R.string.row_label, R.string.filters_like_this,
                R.string.related_mail_from, R.string.related_all_mail_with, R.string.related_subject,
                R.string.copy_mirador_link, R.string.open_in_gmail,
                R.string.delete_forever,
            ),
            items,
        )
    }

    @Test fun spamHasNoReportSpamAndFoldersHaveNoLabel() {
        val spam = menu(Mailbox.Spam, account = "i1").map { it.text }
        assertEquals(
            answers + listOf(R.string.mark_as_unread, R.string.star, R.string.row_move_to_inbox, R.string.row_move_to, R.string.filters_like_this, R.string.related_mail_from, R.string.related_all_mail_with, R.string.related_subject, R.string.copy_mirador_link, R.string.move_to_trash),
            spam,
        )
        // Sent: neither Mark done nor Move to inbox, nor a filter for the user's own mail.
        val sent = menu(Mailbox.Sent, account = "i1").map { it.text }
        assertEquals(answers + listOf(R.string.mark_as_unread, R.string.star, R.string.row_move_to, R.string.related_mail_from, R.string.related_all_mail_with, R.string.related_subject, R.string.copy_mirador_link, R.string.report_spam, R.string.move_to_trash), sent)
    }
}
