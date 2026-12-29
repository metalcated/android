package dev.metalcated.mirador.features.labels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.LabelRow
import dev.metalcated.mirador.design.NavTitle
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.labelTint
import dev.metalcated.mirador.features.mailboxes.MailboxRow
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.BulkAction
import dev.metalcated.mirador.model.LabelEdit
import dev.metalcated.mirador.model.LabelRequest
import dev.metalcated.mirador.model.displayName
import dev.metalcated.mirador.model.endSelecting
import dev.metalcated.mirador.model.hasLabels
import dev.metalcated.mirador.model.isInboxLike
import dev.metalcated.mirador.model.labelIds
import dev.metalcated.mirador.model.labelShown
import dev.metalcated.mirador.model.labels
import dev.metalcated.mirador.model.labelsFor
import dev.metalcated.mirador.model.moveToLabel
import dev.metalcated.mirador.model.restoringAction
import dev.metalcated.mirador.model.runBulk
import dev.metalcated.mirador.model.sharedGroup
import dev.metalcated.mirador.model.shownSubject
import dev.metalcated.mirador.model.source
import dev.metalcated.mirador.model.toggleLabelOn
import kotlinx.coroutines.launch

/**
 * 15 · Labels (iOS: LabelsSheet): the account's labels with a check on the thread's, each
 * tapped on or off (`relabel`); or, to move it, the label it goes to (`moveToLabel`). New
 * label makes one and puts it on.
 *
 * The thread's More menu opens it with a [LabelRequest] (Label, or Move to) and puts it away
 * with [onDismiss]. Move to offers Inbox where the thread is not in one, when
 * [onMoveToInbox] is given (the thread's own action).
 *
 * For a selection ([LabelRequest.isMany]), the check is on the labels all of them have, and a
 * tap puts the label on all of them (or takes it off all) as one job (AppModelBulkActions);
 * Move to moves them all, and offers Inbox from Done, Spam and Trash (the way back the engine
 * has for many).
 *
 * A shared mailbox's thread has only that mailbox's folders to go in, and no new one: mail does
 * not move between it and the account's own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelsSheet(
    model: AppModel,
    state: AppState,
    request: LabelRequest,
    onDismiss: () -> Unit,
    onMoveToInbox: (() -> Unit)? = null,
) {
    val colors = MiradorTheme.colors
    val sheet = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    var labelEdit by remember { mutableStateOf<LabelEdit?>(null) }
    val key = request.thread
    val labels = state.labelsFor(key)
    val shared = state.sharedGroup(key)
    // The labels every thread asked about has.
    val applied = request.threads.drop(1).fold(state.labelIds(key)) { all, thread -> all intersect state.labelIds(thread) }
    val account = state.account(key.accountId)
    val hasLabels = account?.kind?.hasLabels ?: true
    val isMove = request.mode == LabelRequest.Mode.Move
    val source = state.source(key)
    // Move to offers the inbox where the thread is not in it (Done, Spam, Trash, a label); a
    // selection, from Done, Spam and Trash.
    val showsInbox = isMove && onMoveToInbox != null && !source.isInboxLike && (!request.isMany || source.restoringAction != null)
    fun runOnAll(action: BulkAction) {
        val threads = request.threads
        model.endSelecting()
        model.work.launch { model.runBulk(action, threads) }
    }
    val close: (() -> Unit) -> Unit = { then -> scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss(); then() } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            NavTitle(
                stringResource(if (isMove) R.string.move_to else R.string.labels_title),
                // The subject, or how many are picked.
                subtitle = if (request.isMany) {
                    pluralStringResource(R.plurals.conversations_count, request.threads.size, request.threads.size)
                } else {
                    state.thread(key)?.let { shownSubject(it.subject, stringResource(R.string.untitled)) }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 4.dp).align(Alignment.CenterHorizontally),
            )
            if (labels.isNotEmpty() || showsInbox) {
                GroupCard {
                    if (showsInbox) {
                        MailboxRow(
                            icon = MiradorIcon.Inbox,
                            title = stringResource(R.string.inbox),
                            onClick = {
                                close {
                                    val restoring = source.restoringAction
                                    when {
                                        !request.isMany -> onMoveToInbox()
                                        restoring != null -> runOnAll(BulkAction.Restore(restoring, source))
                                    }
                                }
                            },
                            divider = false,
                            iconColor = colors.accent,
                        )
                    }
                    for (label in labels) {
                        LabelRow(
                            state.labelShown(key.accountId, label.name),
                            onClick = {
                                when {
                                    isMove && request.isMany -> close { runOnAll(BulkAction.Move(label, leavesInbox = source.isInboxLike)) }
                                    isMove -> close { model.moveToLabel(key, label) }
                                    request.isMany -> {
                                        val on = label.id in applied
                                        close { runOnAll(if (on) BulkAction.Unlabel(label) else BulkAction.Label(label)) }
                                    }
                                    else -> model.toggleLabelOn(label, key)
                                }
                            },
                            tint = labelTint(label),
                            isChecked = !isMove && label.id in applied,
                            check = MiradorIcon.Done,
                            divider = showsInbox || label != labels.first(),
                        )
                    }
                }
            } else {
                Text(
                    stringResource(if (isMove) R.string.nowhere_to_move else R.string.no_labels_yet),
                    style = MiradorTextStyle.Subhead.style,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            if (shared == null) GroupCard {
                MailboxRow(
                    icon = MiradorIcon.Plus,
                    title = stringResource(if (hasLabels) R.string.new_label else R.string.new_folder),
                    // For a selection, it is made; a tap on it then puts it on them all.
                    onClick = { labelEdit = LabelEdit.New(key.accountId, thread = if (request.isMany) null else key) },
                    divider = false,
                    iconColor = colors.accent,
                    titleColor = colors.accent,
                )
            }
            if (shared == null) Text(
                stringResource(if (hasLabels) R.string.labels_belong_to else R.string.folders_belong_to, account?.displayName.orEmpty()),
                style = MiradorTextStyle.Footnote.style,
                color = colors.textTertiary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
    LabelEditing(model, state, labelEdit) { labelEdit = null }
}
