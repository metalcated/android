package dev.metalcated.mirador.features.mailboxes

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.ThreadRow
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SectionHeader
import dev.metalcated.mirador.model.Answer
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.InboxSplit
import dev.metalcated.mirador.model.LabelRequest
import dev.metalcated.mirador.model.RelatedMail
import dev.metalcated.mirador.model.ThreadKey
import dev.metalcated.mirador.model.canFilterLike
import dev.metalcated.mirador.model.gmailUrl
import dev.metalcated.mirador.model.half
import dev.metalcated.mirador.model.hasFilesToAnswer
import dev.metalcated.mirador.model.hasLabels
import dev.metalcated.mirador.model.isInboxLike
import dev.metalcated.mirador.model.isOwnAddress
import dev.metalcated.mirador.model.movesSender
import dev.metalcated.mirador.model.otherHalf
import dev.metalcated.mirador.model.relatedPerson
import dev.metalcated.mirador.model.replyAllReachesOthers
import dev.metalcated.mirador.model.restoringAction
import dev.metalcated.mirador.model.sortsSender

/**
 * What a row's long-press menu does in the Inbox and a mailbox's list (iOS: ThreadRowMenu),
 * the list's own: Delete forever asks first, Label… and Move to… open the Labels sheet, Find
 * related opens Search.
 */
class ThreadRowActions(
    /** Reply, Reply all, Forward, Forward as attachment and Reply with attachments. */
    val answer: (Answer, ThreadKey) -> Unit,
    val markRead: (ThreadKey) -> Unit,
    val markUnread: (ThreadKey) -> Unit,
    val toggleStar: (ThreadKey) -> Unit,
    val markDone: (ThreadKey) -> Unit,
    val moveToInbox: (ThreadKey) -> Unit,
    val label: (LabelRequest) -> Unit,
    val trash: (ThreadKey) -> Unit,
    val deleteForever: (ThreadKey) -> Unit,
    val reportSpam: (ThreadKey) -> Unit,
    /** Find related: [RelatedMail] of the thread, about the person given. */
    val findRelated: (RelatedMail, ThreadKey, String?) -> Unit,
    /** Copy Mirador link: to the thread's latest message. */
    val copyLink: (ThreadKey) -> Unit,
    /** Always show in…: the category the sender's mail goes to. */
    val sortSender: (ThreadKey) -> Unit,
    /** Always show in Focused, or in Other: the half of the inbox the sender's mail goes to. */
    val alwaysShowIn: (ThreadKey, InboxSplit) -> Unit,
    /** Filter messages like this: a new filter, made from the thread's latest message. */
    val filterLike: (ThreadKey) -> Unit,
    val openInGmail: (String) -> Unit,
)

/**
 * The parts of a row's menu, in order, each under its name (the Mac's `RowSection`): what takes
 * the mail away is last. [isRow]: its choices with a picture are buttons side by side, to save
 * room, and any others are under them.
 */
enum class RowSection(@param:StringRes val title: Int, val isRow: Boolean = false) {
    Respond(R.string.row_section_respond, isRow = true),
    Mark(R.string.row_section_mark, isRow = true),
    Organize(R.string.row_section_organize),
    Find(R.string.row_section_find),
    Link(R.string.row_section_link),
    Remove(R.string.row_section_remove),
}

/**
 * One choice of a row's menu: its words (with [arg] in them, when they take one), whether it
 * is destructive, and the group it is in (a line between groups), which is its [section]'s
 * where the menu has named ones.
 */
data class RowMenuItem(
    @param:StringRes val text: Int,
    val group: Int,
    val destructive: Boolean = false,
    val arg: String? = null,
    /** At its end, in the menus drawn with icons (Scheduled's); over its words, as a button of a section's row. */
    val icon: MiradorIcon? = null,
    val section: RowSection? = null,
    val run: () -> Unit,
) {
    /** Its words, as the menu and TalkBack say them. */
    @Composable
    fun words(): String = if (arg == null) stringResource(text) else stringResource(text, arg)
}

/**
 * A row's menu in [mailbox], in the Mac's sections (desktop's `menus.rs`). Respond (not in
 * Drafts): Reply, Reply all where it reaches anyone else (or that is not known yet), Forward,
 * then Forward as attachment and, where there are files, Reply with attachments. Mark: as read or
 * unread, Star or Remove star, Mark done (an inbox), and where the list can select, Select,
 * picking the row ([select]). Organize: Move to inbox (Done, Spam, Trash), Move to…, Label…
 * (accounts with labels), Always show in… (where Mirador sorts the inbox; in Focused or Other, the
 * other one by name) and Filter messages like this. Find: mail from the other person, all mail with them, mail with the subject, each
 * one the thread has what it needs for. Link: Copy Mirador link, and Open in Gmail for a Gmail
 * account's thread. Remove, last: Report spam (not in Spam or Trash), then Move to trash
 * (Delete forever in Trash).
 */
fun rowMenuItems(
    state: AppState,
    row: ThreadRow,
    key: ThreadKey,
    mailbox: Mailbox,
    actions: ThreadRowActions,
    select: (() -> Unit)? = null,
): List<RowMenuItem> = buildList {
    fun item(section: RowSection, @StringRes text: Int, icon: MiradorIcon? = null, arg: String? = null, run: () -> Unit) =
        add(RowMenuItem(text, section.ordinal, destructive = section == RowSection.Remove, arg = arg, icon = icon, section = section, run = run))

    if (mailbox != Mailbox.Drafts) {
        fun answer(@StringRes text: Int, answer: Answer, icon: MiradorIcon? = null) = item(RowSection.Respond, text, icon) { actions.answer(answer, key) }
        answer(R.string.reply, Answer.Reply, MiradorIcon.Reply)
        if (state.replyAllReachesOthers(key) != false) answer(R.string.reply_all, Answer.ReplyAll, MiradorIcon.ReplyAll)
        answer(R.string.forward, Answer.Forward, MiradorIcon.Forward)
        answer(R.string.forward_as_attachment, Answer.ForwardAsAttachment)
        if (state.hasFilesToAnswer(key, row.hasAttachments)) answer(R.string.reply_with_attachments, Answer.ReplyWithAttachments)
    }
    if (row.unread) {
        item(RowSection.Mark, R.string.mark_as_read, MiradorIcon.MailOpen) { actions.markRead(key) }
    } else {
        item(RowSection.Mark, R.string.mark_as_unread, MiradorIcon.MailDot) { actions.markUnread(key) }
    }
    if (row.starred) {
        item(RowSection.Mark, R.string.remove_star, MiradorIcon.StarMinus) { actions.toggleStar(key) }
    } else {
        item(RowSection.Mark, R.string.star, MiradorIcon.Star) { actions.toggleStar(key) }
    }
    if (mailbox.isInboxLike) item(RowSection.Mark, R.string.row_mark_done, MiradorIcon.Done) { actions.markDone(key) }
    if (select != null) item(RowSection.Mark, R.string.select, MiradorIcon.Bullets, run = select)

    if (!mailbox.isInboxLike && mailbox.restoringAction != null) item(RowSection.Organize, R.string.row_move_to_inbox) { actions.moveToInbox(key) }
    item(RowSection.Organize, R.string.row_move_to) { actions.label(LabelRequest(key, LabelRequest.Mode.Move)) }
    // Where a label is a folder (IMAP, Microsoft), labelling moves the thread: Move to does it.
    if (state.account(key.accountId)?.kind?.hasLabels != false) {
        item(RowSection.Organize, R.string.row_label) { actions.label(LabelRequest(key, LabelRequest.Mode.Label)) }
    }
    val other = InboxSplit.half(mailbox)?.takeIf { state.movesSender(key, it) }?.otherHalf
    if (other != null) {
        val text = if (other == InboxSplit.OTHER) R.string.always_show_in_other else R.string.always_show_in_focused
        item(RowSection.Organize, text) { actions.alwaysShowIn(key, other) }
    } else if (state.sortsSender(key)) {
        item(RowSection.Organize, R.string.always_show_in) { actions.sortSender(key) }
    }
    if (state.canFilterLike(key, mailbox)) item(RowSection.Organize, R.string.filters_like_this) { actions.filterLike(key) }

    val person = state.relatedPerson(key) ?: RelatedMail.person(row.senderAddress, emptyList(), state::isOwnAddress)
    for (related in RelatedMail.entries) {
        if (related.query(person, row.subject) == null) continue
        val shown = person?.takeIf { related != RelatedMail.Subject }?.let(RelatedMail::shown)
        item(RowSection.Find, related.title, arg = shown) { actions.findRelated(related, key, person) }
    }

    item(RowSection.Link, R.string.copy_mirador_link) { actions.copyLink(key) }
    state.gmailUrl(key)?.let { url -> item(RowSection.Link, R.string.open_in_gmail) { actions.openInGmail(url) } }

    if (mailbox != Mailbox.Spam && mailbox != Mailbox.Trash) item(RowSection.Remove, R.string.report_spam) { actions.reportSpam(key) }
    if (mailbox == Mailbox.Trash) {
        item(RowSection.Remove, R.string.delete_forever) { actions.deleteForever(key) }
    } else {
        item(RowSection.Remove, R.string.move_to_trash) { actions.trash(key) }
    }
}

/** A Find related item's words: the person's address goes in the first two ([RowMenuItem.arg]). */
val RelatedMail.title: Int
    @StringRes get() = when (this) {
        RelatedMail.From -> R.string.related_mail_from
        RelatedMail.With -> R.string.related_all_mail_with
        RelatedMail.Subject -> R.string.related_subject
    }

/** The kit's glyphs the Mac gives them. */
val RelatedMail.icon: MiradorIcon
    get() = when (this) {
        RelatedMail.From -> MiradorIcon.Search
        RelatedMail.With -> MiradorIcon.Users
        RelatedMail.Subject -> MiradorIcon.File
    }

/**
 * A row's menu, opened by a long press: Android's own. Named sections have their name on the
 * line over them, and rows close enough together to see all of it at once; other groups have
 * a line between them.
 */
@Composable
fun ThreadRowMenu(expanded: Boolean, onDismiss: () -> Unit, items: List<RowMenuItem>) {
    val colors = MiradorTheme.colors
    val groups = remember(items) { items.groupBy { it.group }.values.toList() }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, containerColor = colors.surfaceRaised) {
        groups.forEachIndexed { index, group ->
            val section = group.first().section
            if (section != null) SectionLine(stringResource(section.title)) else if (index > 0) HorizontalDivider(color = colors.borderSubtle)
            fun run(item: RowMenuItem) {
                onDismiss()
                item.run()
            }
            when {
                section == null -> for (item in group) MenuItem(item) { run(item) }
                section.isRow -> {
                    val (buttons, rows) = group.partition { it.icon != null }
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 6.dp)) {
                        for (item in buttons) MenuButton(item, Modifier.weight(1f)) { run(item) }
                    }
                    for (item in rows) MenuRow(item) { run(item) }
                }
                else -> for (item in group) MenuRow(item) { run(item) }
            }
        }
    }
}

/** A section's name on the line that starts it, no taller than its letters. */
@Composable
private fun SectionLine(title: String) {
    val colors = MiradorTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, bottom = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionHeader(title, color = colors.textTertiary)
        HorizontalDivider(Modifier.weight(1f), color = colors.borderSubtle)
    }
}

@Composable
private fun MenuItem(item: RowMenuItem, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    DropdownMenuItem(
        text = {
            // Room above and below when it takes two lines (an address, or a language that says it at length).
            Text(
                item.words(),
                style = MiradorTextStyle.Body.style,
                color = if (item.destructive) colors.accentRose else colors.textPrimary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        },
        trailingIcon = item.icon?.let { icon -> { Icon(icon, size = 20.dp, tint = colors.textPrimary) } },
        onClick = onClick,
    )
}

/** A choice in a named section. */
@Composable
private fun MenuRow(item: RowMenuItem, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 300.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 42.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(item.words(), style = MiradorTextStyle.Body.style, color = if (item.destructive) colors.accentRose else colors.textPrimary)
    }
}

/** A choice in a section's row: its icon over its words. */
@Composable
private fun MenuButton(item: RowMenuItem, modifier: Modifier, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    Column(
        modifier
            .fillMaxHeight()
            .widthIn(min = 64.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item.icon?.let { Icon(it, size = 20.dp, tint = colors.textPrimary) }
        Text(
            item.words(), style = MiradorTextStyle.Caption.style, color = colors.textSecondary, textAlign = TextAlign.Center,
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Opens [url] (a thread in Gmail, `AppState.gmailUrl`, which only makes plain links) in the
 * browser. Nothing happens on a phone with none.
 */
fun openInBrowser(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(intent)
    } catch (none: ActivityNotFoundException) {
        // No browser on this phone: nothing to open it in.
    }
}
