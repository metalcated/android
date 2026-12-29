package dev.metalcated.mirador.features.mailboxes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.role
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.SharedRole
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.features.inbox.title
import dev.metalcated.mirador.model.InboxSplit
import dev.metalcated.mirador.model.SharedFolder

// How a mailbox reads in Mailboxes and at the top of its list (iOS: Mailbox+Display.swift):
// its name and kit icon, as the Mac's sidebar names and draws them.

/** The mailbox's name: its own, or for a label, [labelName]. */
@Composable
fun Mailbox.title(labelName: String? = null): String = when (this) {
    Mailbox.Inbox -> stringResource(R.string.inbox)
    is Mailbox.Split, Mailbox.Priority, Mailbox.Other -> stringResource(InboxSplit.of(this).title)
    Mailbox.Starred -> stringResource(R.string.mailbox_starred)
    Mailbox.Important -> stringResource(R.string.mailbox_important)
    Mailbox.Snoozed -> stringResource(R.string.mailbox_snoozed)
    Mailbox.Reminders -> stringResource(R.string.mailbox_reminders)
    Mailbox.Drafts -> stringResource(R.string.mailbox_drafts)
    Mailbox.Sent -> stringResource(R.string.mailbox_sent)
    Mailbox.Done -> stringResource(R.string.mailbox_done)
    Mailbox.AllMail -> stringResource(R.string.mailbox_all_mail)
    Mailbox.Spam -> stringResource(R.string.mailbox_spam)
    Mailbox.Trash -> stringResource(R.string.mailbox_trash)
    is Mailbox.Label -> labelName.orEmpty()
}

/** The kit's glyph for the mailbox. */
val Mailbox.icon: MiradorIcon
    get() = when (this) {
        Mailbox.Inbox -> MiradorIcon.Inbox
        is Mailbox.Split, Mailbox.Priority, Mailbox.Other -> InboxSplit.of(this).icon
        Mailbox.Starred -> MiradorIcon.Star
        Mailbox.Important -> MiradorIcon.Activity
        Mailbox.Snoozed -> MiradorIcon.Clock
        Mailbox.Reminders -> MiradorIcon.Bell
        Mailbox.Drafts -> MiradorIcon.Draft
        Mailbox.Sent -> MiradorIcon.Send
        Mailbox.Done -> MiradorIcon.Done
        Mailbox.AllMail -> MiradorIcon.Archive
        Mailbox.Spam -> MiradorIcon.Ban
        Mailbox.Trash -> MiradorIcon.Trash
        is Mailbox.Label -> MiradorIcon.Tag
    }

/** An inbox category's glyph, or the inbox's own (null). */
private val InboxSplit?.icon: MiradorIcon
    get() = when (this) {
        null -> MiradorIcon.Inbox
        InboxSplit.IMPORTANT -> MiradorIcon.Zap
        InboxSplit.PRIMARY -> MiradorIcon.Users
        InboxSplit.UPDATES -> MiradorIcon.Bell
        InboxSplit.PROMOTIONS -> MiradorIcon.Tag
        InboxSplit.OTHER -> MiradorIcon.Archive
    }

/** A shared mailbox's folder's icon: its job's, else a folder's. */
val SharedFolder.icon: MiradorIcon
    get() = when (role) {
        SharedRole.INBOX -> MiradorIcon.Inbox
        SharedRole.SENT -> Mailbox.Sent.icon
        SharedRole.DRAFTS -> Mailbox.Drafts.icon
        SharedRole.TRASH -> Mailbox.Trash.icon
        SharedRole.SPAM -> Mailbox.Spam.icon
        SharedRole.ARCHIVE -> MiradorIcon.Archive
        null -> MiradorIcon.Folder
    }
