package dev.metalcated.mirador.app.regular

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.app.keyboard.MailKeys
import dev.metalcated.mirador.app.keyboard.ThreadKeys
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.design.AccountAvatar
import dev.metalcated.mirador.design.Brand
import dev.metalcated.mirador.design.FloatingChrome
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.LoadingThread
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.glass
import dev.metalcated.mirador.features.thread.LocalThreadLayout
import dev.metalcated.mirador.features.thread.ThreadColumnBar
import dev.metalcated.mirador.features.thread.ThreadLayout
import dev.metalcated.mirador.features.thread.ThreadScreen
import dev.metalcated.mirador.model.Answer
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.ListChoice
import dev.metalcated.mirador.model.ThreadKey
import dev.metalcated.mirador.model.canReportSpam
import dev.metalcated.mirador.model.canSnooze
import dev.metalcated.mirador.model.isLoading
import dev.metalcated.mirador.model.markDoneFromThread
import dev.metalcated.mirador.model.neighbours
import dev.metalcated.mirador.model.outsideInbox
import dev.metalcated.mirador.model.reportSpam
import dev.metalcated.mirador.model.startAnswer
import dev.metalcated.mirador.model.threadKeys
import dev.metalcated.mirador.model.trash
import kotlinx.coroutines.launch

/**
 * The thread column of the tablet's split view (iOS: ThreadColumn, 02 · Inbox, 03 · Thread):
 * the thread picked in the list, with the kit's iPad/Toolbar · Thread over it (Done, Snooze,
 * Reply and Forward; Star and More; the previous and next thread). Shown on its own
 * ([isFullScreen], 03 · Thread), it has Back to Inbox ([back]) and the quick reply at the
 * bottom. [hideColumns] hides the sidebar and the list (the list alone where the sidebar is
 * not beside it, [hidesSidebar]); null where the bar has no room for its button (portrait,
 * whose sidebar floats over the columns anyway).
 *
 * It hands the keyboard its thread ([keys]): Done, Snooze, Trash, the next thread, Back.
 */
@Composable
fun ThreadColumn(
    model: AppModel,
    state: AppState,
    list: ListChoice,
    selection: ThreadKey?,
    onSelect: (ThreadKey) -> Unit,
    isFullScreen: Boolean,
    hidesSidebar: Boolean,
    hideColumns: (() -> Unit)?,
    back: () -> Unit,
    keys: MailKeys?,
    /** Answers the sender of a mail picked in Gatekeeper's list; null in any other. */
    onAnswer: ((ThreadKey, accept: Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MiradorTheme.colors
    val scope = rememberCoroutineScope()
    val snoozing = remember { mutableStateOf(false) }
    val listed = state.threadKeys(list)
    val (previous, next) = selection?.let { neighbours(listed, it) } ?: (null to null)

    // The keyboard's Done, Snooze, Trash and the next thread; none while Snooze is up.
    SideEffect {
        keys?.thread = selection?.takeIf { !snoozing.value }?.let { shown ->
            ThreadKeys(
                key = shown,
                previous = previous?.let { { onSelect(it) } },
                next = next?.let { { onSelect(it) } },
                done = { scope.launch { model.markDoneFromThread(shown) } },
                snooze = { if (state.canSnooze(shown)) snoozing.value = true },
                // In Trash it would be for good: that asks first, from the thread's menu.
                trash = if (state.outsideInbox(shown) == Mailbox.Trash) null else ({ scope.launch { model.trash(shown) } }),
                back = if (isFullScreen) back else null,
                spam = if (state.canReportSpam(shown)) ({ scope.launch { model.reportSpam(shown) } }) else null,
            )
        }
    }
    DisposableEffect(keys) { onDispose { keys?.thread = null } }

    BoxWithConstraints(modifier.fillMaxSize().background(colors.bgList)) {
        // 48 dp either side, 36 in portrait's narrower column; at most 680 (720 over the whole
        // landscape screen), centred.
        val layout = ThreadLayout(
            margin = if (maxWidth < 650.dp) 36.dp else 48.dp,
            maxWidth = if (maxWidth >= 1300.dp) 720.dp else 680.dp,
            top = 34.dp,
            hasActionBar = false,
        )
        AnimatedContent(
            targetState = selection,
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
            contentKey = { it == null },
            label = "thread",
        ) { shown ->
            if (shown == null) {
                // While the list beside it first loads, a thread's shape; else nothing.
                if (state.isLoading(list)) {
                    LoadingThread(stringResource(R.string.loading_mail), Modifier.statusBarsPadding())
                }
                return@AnimatedContent
            }
            CompositionLocalProvider(LocalThreadLayout provides layout) {
                key(shown) {
                    ThreadScreen(
                        model = model,
                        state = state,
                        key = shown,
                        column = ThreadColumnBar(
                            leading = {
                                when {
                                    isFullScreen -> GlassIconButton(MiradorIcon.Back, stringResource(R.string.back_to_inbox), back)
                                    // On its own glass before Done: the sidebar and the list go, the thread stays.
                                    hideColumns != null -> GlassIconButton(
                                        MiradorIcon.Sidebar,
                                        stringResource(if (hidesSidebar) R.string.hide_sidebar_and_list else R.string.hide_list),
                                        hideColumns,
                                    )
                                }
                            },
                            trailing = { PreviousNext(previous, next, onSelect) },
                            bottom = if (isFullScreen) ({ QuickReply(model, state, shown) }) else null,
                        ),
                        snoozing = snoozing,
                        // Done, snoozed or trashed: the list moves the selection on.
                        onGone = {},
                        onAnswer = onAnswer?.let { answer -> { accept -> answer(shown, accept) } },
                        onBack = back,
                    )
                }
            }
        }
    }
}

/** The previous and next thread, on one glass; each off at the list's end. */
@Composable
private fun PreviousNext(previous: ThreadKey?, next: ThreadKey?, onSelect: (ThreadKey) -> Unit) {
    Row(Modifier.glass(CircleShape)) {
        for ((icon, label, target) in listOf(
            Triple(MiradorIcon.Up, R.string.previous_thread, previous),
            Triple(MiradorIcon.Down, R.string.next_thread, next),
        )) {
            val name = stringResource(label)
            Box(
                Modifier
                    .size(FloatingChrome.itemSize)
                    .clip(CircleShape)
                    .clickable(enabled = target != null, role = Role.Button) { target?.let(onSelect) }
                    .semantics { contentDescription = name }
                    .alpha(if (target != null) 1f else 0.4f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, size = FloatingChrome.glyphSize)
            }
        }
    }
}

/**
 * The quick reply under a thread shown on its own (03 · Thread): the account's avatar, "Reply
 * to" the sender, and Send in the brand's color. It opens the reply.
 */
@Composable
private fun QuickReply(model: AppModel, state: AppState, key: ThreadKey) {
    val colors = MiradorTheme.colors
    val reply = { model.startAnswer(Answer.Reply, key) }
    val label = stringResource(R.string.reply_to, state.thread(key)?.sender.orEmpty())
    Row(
        Modifier
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .padding(start = 48.dp, end = 48.dp, bottom = 20.dp)
            .glass(CircleShape)
            .clickable(role = Role.Button, onClick = reply)
            .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountAvatar(state.account(key.accountId), size = 36.dp, initialsSize = 13.5f)
        Text(label, style = MiradorTextStyle.Body.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Brand.button),
            contentAlignment = Alignment.Center,
        ) {
            Icon(MiradorIcon.Send, tint = colors.onAccent)
        }
    }
}
