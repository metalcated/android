package dev.metalcated.mirador.features.scheduled

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Authenticity
import dev.metalcated.mirador.core.ThreadRow
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.LoadingRows
import dev.metalcated.mirador.design.LocalAccountStripes
import dev.metalcated.mirador.features.inbox.LocalListInset
import dev.metalcated.mirador.design.NavTitle
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PullToCheckBox
import dev.metalcated.mirador.design.ThreadRowView
import dev.metalcated.mirador.features.compose.SendLaterSheet
import dev.metalcated.mirador.features.inbox.ChromeRow
import dev.metalcated.mirador.features.inbox.SectionHeaderRow
import dev.metalcated.mirador.features.inbox.rowActions
import dev.metalcated.mirador.features.inbox.text
import dev.metalcated.mirador.features.mailboxes.EmptyMailboxView
import dev.metalcated.mirador.features.mailboxes.RowMenuItem
import dev.metalcated.mirador.features.mailboxes.ThreadRowMenu
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.MailDate
import dev.metalcated.mirador.model.ScheduledDraft
import dev.metalcated.mirador.model.ScheduledItem
import dev.metalcated.mirador.model.ThreadGroup
import dev.metalcated.mirador.model.cancelScheduled
import dev.metalcated.mirador.model.changeScheduled
import dev.metalcated.mirador.model.functions
import dev.metalcated.mirador.model.key
import dev.metalcated.mirador.model.openScheduledDraft
import dev.metalcated.mirador.model.readScheduled
import dev.metalcated.mirador.model.scheduled
import dev.metalcated.mirador.model.sendLaterTimes
import dev.metalcated.mirador.model.sendScheduledNow
import dev.metalcated.mirador.model.showScheduled
import kotlinx.coroutines.launch

/**
 * Scheduled: what waits for its time in an account, or in every one of the Space ([accountId]
 * null), soonest first under the day it goes. A tap opens the message in Compose; held, a row
 * has Send now, Change time and Cancel schedule, which TalkBack has too. No swipes, as on the
 * Mac. In a column beside the thread (tablet), [bar] takes the top bar's place. With a phone's
 * sidebar, [sidebarButton] takes Back's place (and draws nothing where the slim sidebar has it).
 */
@Composable
fun ScheduledScreen(
    model: AppModel,
    state: AppState,
    accountId: String?,
    bottomInset: Dp,
    onSearch: (() -> Unit)?,
    onBack: () -> Unit,
    bar: (@Composable () -> Unit)? = null,
    sidebarButton: (@Composable () -> Unit)? = null,
) {
    val items = state.scheduled(accountId)
    var isListed by remember(accountId) { mutableStateOf(false) }
    var changing by remember { mutableStateOf<ScheduledItem?>(null) }
    LaunchedEffect(accountId) {
        model.showScheduled(accountId)
        isListed = true
    }
    // Who each is to and how it starts, for the rows that have nothing of it yet.
    val unread = items.map { it.key }.filter { it !in state.scheduledDrafts }
    LaunchedEffect(unread) { if (unread.isNotEmpty()) model.work.launch { model.readScheduled(accountId) } }

    Column(Modifier.fillMaxSize().background(MiradorTheme.colors.bgList).statusBarsPadding()) {
        if (bar != null) {
            bar()
        } else {
            ChromeRow(
                modifier = Modifier.padding(top = 6.dp),
                titleLeads = sidebarButton != null,
                leading = sidebarButton ?: { GlassIconButton(MiradorIcon.Back, stringResource(R.string.back), onBack) },
                title = { NavTitle(stringResource(R.string.mailbox_scheduled)) },
                trailing = { if (onSearch != null) GlassIconButton(MiradorIcon.Search, stringResource(R.string.search), onSearch) },
            )
        }
        PullToCheckBox(
            onCheck = {
                model.showScheduled(accountId)
                model.readScheduled(accountId)
                null
            },
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset)) {
                if (items.isEmpty()) {
                    if (isListed) {
                        item(key = "empty") {
                            EmptyMailboxView(stringResource(R.string.mailbox_scheduled), R.string.empty_scheduled, Modifier.padding(top = 200.dp))
                        }
                    } else {
                        item(key = "loading") { LoadingRows(stringResource(R.string.loading_mail)) }
                    }
                }
                val byId = items.associateBy { it.key.accountId to it.key.draftId }
                val rows = items.map { it.row(state.scheduledDrafts[it.key]) }
                for (group in ThreadGroup.group(rows, ThreadGroup.Kind.Upcoming)) {
                    item(key = "header-${group.title}", contentType = "header") { SectionHeaderRow(group.title.text()) }
                    items(group.threads, key = { "${it.accountId}/${it.id}" }, contentType = { "row" }) { row ->
                        val item = byId.getValue(row.accountId.orEmpty() to row.id)
                        Box(Modifier.animateItem()) {
                            ScheduledRow(
                                row = row,
                                draft = state.scheduledDrafts[item.key],
                                isSending = item.key in state.sendingScheduled,
                                stripe = if (accountId == null) LocalAccountStripes.current[item.accountId] else null,
                                onOpen = { model.openScheduledDraft(item.accountId, item.send.draftId) },
                                menu = listOf(
                                    RowMenuItem(R.string.send_now, 0, icon = MiradorIcon.Send) {
                                        model.work.launch { model.sendScheduledNow(item.send, item.accountId) }
                                    },
                                    RowMenuItem(R.string.change_time, 1, icon = MiradorIcon.Clock) { changing = item },
                                    RowMenuItem(R.string.cancel_schedule, 2, icon = MiradorIcon.X) {
                                        model.work.launch { model.cancelScheduled(item.send, item.accountId) }
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
    changing?.let { item ->
        SendLaterSheet(
            subject = subject(item, state.scheduledDrafts[item.key]),
            functions = model.functions,
            times = remember(item) { model.sendLaterTimes },
            onDismiss = { changing = null },
            title = R.string.change_time,
        ) { at -> model.work.launch { model.changeScheduled(item.send, item.accountId, at) } }
    }
}

@Composable
private fun ScheduledRow(
    row: ThreadRow,
    draft: ScheduledDraft?,
    isSending: Boolean,
    stripe: Color?,
    onOpen: () -> Unit,
    menu: List<RowMenuItem>,
) {
    var isOpen by remember { mutableStateOf(false) }
    ThreadRowView(
        row = row,
        onClick = onOpen,
        time = if (isSending) stringResource(R.string.sending) else MailDate.wake(row.timestampMs),
        inset = LocalListInset.current,
        ownCopies = true,
        onLongClick = { isOpen = true },
        actions = rowActions(menu, emptyList()),
        stripe = stripe,
        title = when {
            draft == null -> stringResource(R.string.scheduled_to_unknown)
            draft.people.isEmpty() -> stringResource(R.string.scheduled_to_nobody)
            else -> stringResource(R.string.scheduled_to, draft.people.joinToString(", ") { it.name.ifBlank { it.address } })
        },
    )
    ThreadRowMenu(isOpen, { isOpen = false }, menu)
}

/** The draft's own subject, else the one it was scheduled with. */
private fun subject(item: ScheduledItem, draft: ScheduledDraft?): String = draft?.subject?.ifBlank { null } ?: item.send.subject

/** The message as a list's row: its first recipient's face, when it goes, and what its draft says. */
private fun ScheduledItem.row(draft: ScheduledDraft?): ThreadRow {
    val first = draft?.people?.firstOrNull()
    return ThreadRow(
        id = send.draftId, accountId = accountId, sender = first?.name.orEmpty(), senderAddress = first?.address,
        subject = subject(this, draft), snippet = draft?.snippet.orEmpty(), timestampMs = send.atMs, messageCount = 1u,
        unread = false, starred = false, labels = emptyList(), participants = "", loaded = true, brandDomain = null,
        authenticity = Authenticity.UNKNOWN, hasAttachments = false, recipients = listOfNotNull(first),
    )
}
