package dev.metalcated.mirador.features.selection

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.ThreadAction
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.model.BulkAction
import dev.metalcated.mirador.model.SnoozeTimeText
import dev.metalcated.mirador.model.Toast

// What the toast says of an action on many conversations (iOS: BulkWords.swift): while it runs
// ("Moving 600 to “Receipts”…"), then how it went ("600 moved to “Receipts”"), with what was
// refused or stopped, as the Mac's queue words them (Figma: Action queue · Toast).

/** The toast's words while [what]'s action goes out. */
@Composable
fun bulkRunning(what: Toast.What.BulkRunning): String {
    val count = what.count
    if (what.undoing) return pluralStringResource(R.plurals.bulk_undoing, count, count)
    return when (val action = what.action) {
        is BulkAction.Apply -> when (action.action) {
            ThreadAction.DONE -> pluralStringResource(R.plurals.bulk_marking_done, count, count)
            ThreadAction.TRASH -> pluralStringResource(R.plurals.bulk_moving_to_trash, count, count)
            ThreadAction.SPAM -> pluralStringResource(R.plurals.bulk_reporting_spam, count, count)
            ThreadAction.MARK_READ -> pluralStringResource(R.plurals.bulk_marking_read, count, count)
            ThreadAction.MARK_UNREAD -> pluralStringResource(R.plurals.bulk_marking_unread, count, count)
            ThreadAction.STAR -> pluralStringResource(R.plurals.bulk_starring, count, count)
            ThreadAction.UNSTAR -> pluralStringResource(R.plurals.bulk_unstarring, count, count)
            ThreadAction.UNTRASH -> pluralStringResource(R.plurals.bulk_restoring, count, count)
            else -> pluralStringResource(R.plurals.bulk_moving_to_inbox, count, count)
        }
        is BulkAction.Restore ->
            if (action.action == ThreadAction.UNTRASH) pluralStringResource(R.plurals.bulk_restoring, count, count)
            else pluralStringResource(R.plurals.bulk_moving_to_inbox, count, count)
        is BulkAction.Label -> pluralStringResource(R.plurals.bulk_labelling, count, count, action.label.name)
        is BulkAction.Unlabel -> pluralStringResource(R.plurals.bulk_unlabelling, count, count, action.label.name)
        is BulkAction.Move -> pluralStringResource(R.plurals.bulk_moving_to_label, count, count, action.label.name)
        is BulkAction.Unmove -> pluralStringResource(R.plurals.bulk_moving_to_label, count, count, action.label.name)
        is BulkAction.Snooze, BulkAction.Unsnooze -> pluralStringResource(R.plurals.bulk_snoozing, count, count)
    }
}

/** What [action] made of [count]. */
@Composable
private fun finished(action: BulkAction, count: Int): String = when (action) {
    is BulkAction.Apply -> when (action.action) {
        ThreadAction.DONE -> pluralStringResource(R.plurals.bulk_marked_done, count, count)
        ThreadAction.TRASH -> pluralStringResource(R.plurals.bulk_moved_to_trash, count, count)
        ThreadAction.SPAM -> pluralStringResource(R.plurals.bulk_reported_spam, count, count)
        ThreadAction.MARK_READ -> pluralStringResource(R.plurals.bulk_marked_read, count, count)
        ThreadAction.MARK_UNREAD -> pluralStringResource(R.plurals.bulk_marked_unread, count, count)
        ThreadAction.STAR -> pluralStringResource(R.plurals.bulk_starred, count, count)
        ThreadAction.UNSTAR -> pluralStringResource(R.plurals.bulk_unstarred, count, count)
        ThreadAction.UNTRASH -> pluralStringResource(R.plurals.bulk_restored, count, count)
        else -> pluralStringResource(R.plurals.bulk_moved_to_inbox, count, count)
    }
    is BulkAction.Restore ->
        if (action.action == ThreadAction.UNTRASH) pluralStringResource(R.plurals.bulk_restored, count, count)
        else pluralStringResource(R.plurals.bulk_moved_to_inbox, count, count)
    BulkAction.Unsnooze -> pluralStringResource(R.plurals.bulk_moved_to_inbox, count, count)
    is BulkAction.Label -> pluralStringResource(R.plurals.bulk_labelled, count, count, action.label.name)
    is BulkAction.Unlabel -> pluralStringResource(R.plurals.bulk_unlabelled, count, count, action.label.name)
    is BulkAction.Move -> pluralStringResource(R.plurals.bulk_moved_to_label, count, count, action.label.name)
    is BulkAction.Unmove -> pluralStringResource(R.plurals.bulk_moved_to_label, count, count, action.label.name)
    is BulkAction.Snooze -> pluralStringResource(
        if (action.onlyIfNoReply) R.plurals.bulk_reminders else R.plurals.bulk_snoozed,
        count,
        count,
        SnoozeTimeText.hint(action.untilMs),
    )
}

/**
 * How a job went: what was made, what Cancel stopped, and what the server refused (with the
 * first reason).
 */
@Composable
fun bulkSummary(what: Toast.What.BulkDone): String {
    val words = mutableListOf<String>()
    if (what.made > 0) {
        words += when {
            !what.undoing -> finished(what.action, what.made)
            what.whole -> stringResource(R.string.bulk_undone)
            else -> pluralStringResource(R.plurals.bulk_undone_count, what.made, what.made)
        }
    }
    if (what.stopped > 0) words += pluralStringResource(R.plurals.bulk_stopped, what.stopped, what.stopped)
    what.reason?.let { reason -> words += refused(what.failed, reason.text()) }
    return words.joinToString(". ")
}

/** Many deleted for good, and those refused. */
@Composable
fun deletedManyForever(what: Toast.What.DeletedManyForever): String {
    val words = mutableListOf<String>()
    if (what.deleted > 0) words += pluralStringResource(R.plurals.bulk_deleted_forever, what.deleted, what.deleted)
    what.reason?.let { reason -> words += refused(what.failed, reason.text()) }
    return words.joinToString(". ")
}

/** "3 couldn’t be changed: why", the reason without its full stop. */
@Composable
private fun refused(count: Int, reason: String): String =
    pluralStringResource(R.plurals.bulk_refused, count, count, reason.trim('.', ' '))

/** The glyph of the toast that says [action]. */
val BulkAction.icon: MiradorIcon
    get() = when (this) {
        is BulkAction.Apply -> when (action) {
            ThreadAction.MARK_READ -> MiradorIcon.MailOpen
            ThreadAction.MARK_UNREAD -> MiradorIcon.MailDot
            ThreadAction.STAR -> MiradorIcon.Star
            ThreadAction.UNSTAR -> MiradorIcon.StarMinus
            ThreadAction.TRASH -> MiradorIcon.Trash
            ThreadAction.SPAM -> MiradorIcon.Ban
            ThreadAction.MOVE_TO_INBOX, ThreadAction.UNTRASH, ThreadAction.NOT_SPAM -> MiradorIcon.Inbox
            ThreadAction.DONE -> MiradorIcon.Done
        }
        is BulkAction.Restore -> MiradorIcon.Inbox
        is BulkAction.Label, is BulkAction.Unlabel -> MiradorIcon.Tag
        is BulkAction.Move, is BulkAction.Unmove -> MiradorIcon.Folder
        is BulkAction.Snooze -> if (onlyIfNoReply) MiradorIcon.Bell else MiradorIcon.Clock
        BulkAction.Unsnooze -> MiradorIcon.Inbox
    }
