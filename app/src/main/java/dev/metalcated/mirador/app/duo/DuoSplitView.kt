package dev.metalcated.mirador.app.duo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.app.AppTab
import dev.metalcated.mirador.app.FirstSyncHost
import dev.metalcated.mirador.app.ToastHost
import dev.metalcated.mirador.app.UpdateHost
import dev.metalcated.mirador.app.WindowShape
import dev.metalcated.mirador.app.keyboard.LocalMailKeys
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.ThreadRow
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.LocalRowsAreNarrow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.TabBar
import dev.metalcated.mirador.design.TabBarItem
import dev.metalcated.mirador.design.TabBarMeasures
import dev.metalcated.mirador.features.calendar.CalendarScreen
import dev.metalcated.mirador.features.gatekeeper.GatekeeperScreen
import dev.metalcated.mirador.features.inbox.InboxScreen
import dev.metalcated.mirador.features.inbox.LocalListInset
import dev.metalcated.mirador.features.inbox.LocalThreadSelection
import dev.metalcated.mirador.features.inbox.ThreadSelection
import dev.metalcated.mirador.features.inbox.ThreadSwipes
import dev.metalcated.mirador.features.inbox.threadSwipes
import dev.metalcated.mirador.features.inboxzero.InboxZeroLayout
import dev.metalcated.mirador.features.inboxzero.InboxZeroView
import dev.metalcated.mirador.features.labels.LabelEditing
import dev.metalcated.mirador.features.mailboxes.EmptyBinDialogs
import dev.metalcated.mirador.features.mailboxes.MailboxListScreen
import dev.metalcated.mirador.features.mailboxes.MailboxesActions
import dev.metalcated.mirador.features.mailboxes.MailboxesScreen
import dev.metalcated.mirador.features.scheduled.ScheduledScreen
import dev.metalcated.mirador.features.search.SearchScreen
import dev.metalcated.mirador.features.selection.SelectionActionBar
import dev.metalcated.mirador.features.selection.SelectionActionBarHeight
import dev.metalcated.mirador.features.spaces.SpaceSwitcherHost
import dev.metalcated.mirador.features.templates.TemplatesScreen
import dev.metalcated.mirador.features.thread.LocalThreadLayout
import dev.metalcated.mirador.features.thread.ThreadLayout
import dev.metalcated.mirador.features.thread.ThreadScreen
import dev.metalcated.mirador.model.AddAccountStart
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.ListChoice
import dev.metalcated.mirador.model.ListingKey
import dev.metalcated.mirador.model.ThreadKey
import dev.metalcated.mirador.model.addAccount
import dev.metalcated.mirador.model.answerSender
import dev.metalcated.mirador.model.cancelToast
import dev.metalcated.mirador.model.endRelatedSearch
import dev.metalcated.mirador.model.isSelecting
import dev.metalcated.mirador.model.listShown
import dev.metalcated.mirador.model.loadMoreInbox
import dev.metalcated.mirador.model.loadMoreMailbox
import dev.metalcated.mirador.model.markAllRead
import dev.metalcated.mirador.model.moveListedAccount
import dev.metalcated.mirador.model.notifiedThreadShown
import dev.metalcated.mirador.model.openDraft
import dev.metalcated.mirador.model.openSettings
import dev.metalcated.mirador.model.refreshCountingNew
import dev.metalcated.mirador.model.refreshInboxCountingNew
import dev.metalcated.mirador.model.refreshMailboxesShown
import dev.metalcated.mirador.model.selectAccount
import dev.metalcated.mirador.model.selectSplit
import dev.metalcated.mirador.model.setAccountSpace
import dev.metalcated.mirador.model.setAppearance
import dev.metalcated.mirador.model.setInboxFilter
import dev.metalcated.mirador.model.setInboxMergesAccounts
import dev.metalcated.mirador.model.setShowsEveryAccount
import dev.metalcated.mirador.model.showEveryAccountsMailboxes
import dev.metalcated.mirador.model.showInboxOf
import dev.metalcated.mirador.model.showListing
import dev.metalcated.mirador.model.showMailboxes
import dev.metalcated.mirador.model.showToday
import dev.metalcated.mirador.model.shownSpace
import dev.metalcated.mirador.model.shownSplit
import dev.metalcated.mirador.model.startCompose
import dev.metalcated.mirador.model.startEvent
import dev.metalcated.mirador.model.switchSpaceBy
import dev.metalcated.mirador.model.undoToast
import dev.metalcated.mirador.model.waiting

/**
 * A foldable's open screen, and any window from 600 to 900 dp wide (iOS: DuoSplitView, the
 * iPhone Duo's Open landscape and Open portrait): the list and the thread side by side.
 *
 * - Landscape (the book posture, the hinge upright): the list fills the half left of the
 *   hinge, with the tab bar and Compose under it; the thread fills the right half.
 * - Portrait (tabletop, the hinge across): the list is 300 dp wide beside the thread, the tab
 *   bar under the list and the thread's actions under the thread, level with it.
 *
 * The Sidebar button over the thread hides the list (and the tab bar with it) for the thread
 * alone, its text in a 560 dp column centred on the screen. On Mailboxes, the thread's side
 * lists the account's inbox, or the mailbox chosen, whose threads open over it. The calendar has
 * the whole screen, with the tab bar where it is on the others.
 */
@Composable
fun DuoSplitView(model: AppModel, state: AppState, window: WindowShape) {
    val colors = MiradorTheme.colors
    val posture = window.posture ?: DuoPosture.Portrait
    val listWidth = posture.listWidth(window.width, window.hinge).dp
    val threadStart = if (posture == DuoPosture.Landscape) posture.threadStart(window.width, window.hinge).dp else listWidth + 1.dp
    var tab by rememberSaveable { mutableStateOf(AppTab.Inbox) }
    // The thread open beside the list.
    var selection by remember { mutableStateOf<ThreadKey?>(null) }
    // The list is on screen; the Sidebar button hides it.
    var showsList by rememberSaveable { mutableStateOf(true) }
    // On Mailboxes, the mailbox listed beside them (the account's Inbox until one is chosen;
    // All inboxes when it was picked last run), and a thread opened over it.
    var mailbox by remember { mutableStateOf<ListingKey?>(if (state.showsEveryAccount) ListingKey.allInboxes else null) }
    // Scheduled listed there instead.
    var scheduled by remember { mutableStateOf<ListChoice.Scheduled?>(null) }
    // The templates listed there instead.
    var templates by rememberSaveable { mutableStateOf(false) }
    var pushed by remember { mutableStateOf<ThreadKey?>(null) }
    // Gatekeeper's list in the Inbox's place, of an account or of every one.
    var gatekeeper by remember { mutableStateOf<ListChoice.Gatekeeper?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var searchThread by remember { mutableStateOf<ThreadKey?>(null) }
    val swipes = threadSwipes(model, state)
    val keys = LocalMailKeys.current

    // The Inbox is every account's, as on the phone; its menu picks one.
    LaunchedEffect(Unit) { model.setInboxMergesAccounts(true) }
    // A Space opened: nothing of the last one's stays beside the list.
    LaunchedEffect(state.spaceLandings) {
        if (state.spaceLandings == 0) return@LaunchedEffect
        mailbox = if (state.showsEveryAccount) ListingKey.allInboxes else null
        scheduled = null
        templates = false
        selection = null
        pushed = null
        gatekeeper = null
    }
    // A tapped notification's thread opens beside the Inbox.
    LaunchedEffect(state.notifications.notifiedThread) {
        val notified = state.notifications.notifiedThread ?: return@LaunchedEffect
        tab = AppTab.Inbox
        gatekeeper = null
        selection = notified
        model.notifiedThreadShown()
    }
    // Something asked for the calendar: a tapped reminder, an event of an invitation.
    var openingsSeen by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(state.calendar.openings) {
        val isNew = state.calendar.openings != 0 && state.calendar.openings != openingsSeen
        openingsSeen = state.calendar.openings
        if (!isNew) return@LaunchedEffect
        tab = AppTab.Calendar
        showsList = true
        searching = false
    }
    SideEffect {
        keys?.search = { searching = true }
        keys?.isSearching = searching
        keys?.showsCalendar = tab == AppTab.Calendar
    }
    DisposableEffect(keys) { onDispose { keys?.search = null } }
    // Find related: Search opens with its search, over the thread it came from.
    LaunchedEffect(state.search.request) {
        if (state.search.request == null) return@LaunchedEffect
        searchThread = null
        searching = true
    }
    // Search closed: a Find related search's account gives way to the one shown.
    LaunchedEffect(searching) { if (!searching) model.endRelatedSearch() }
    BackHandler(searching) { if (searchThread != null) searchThread = null else searching = false }
    BackHandler(!searching && pushed != null) { pushed = null }
    BackHandler(!searching && pushed == null && mailbox != null && tab == AppTab.Mailboxes) { mailbox = null }
    BackHandler(!searching && scheduled != null && tab == AppTab.Mailboxes) { scheduled = null }
    BackHandler(!searching && templates && tab == AppTab.Mailboxes) { templates = false }
    BackHandler(!searching && gatekeeper != null && tab == AppTab.Inbox) { gatekeeper = null }
    BackHandler(!searching && !showsList) { showsList = true }
    val openGatekeeper: (String?) -> Unit = {
        tab = AppTab.Inbox
        gatekeeper = ListChoice.Gatekeeper(it)
        selection = null
        showsList = true
    }
    // The answer about the sender of a mail opened from there.
    val answer: ((Boolean) -> Unit)? = gatekeeper?.let { shown ->
        { accept ->
            selection?.let { model.answerSender(it, accept) }
            selection = null
            showsList = true
            if (model.state.value.waiting(shown.accountId).isEmpty()) gatekeeper = null
        }
    }

    // 07 · Inbox zero: the Inbox is empty, and listed; one sky behind both sides.
    val isInboxZero = tab == AppTab.Inbox && gatekeeper == null && state.inboxListing?.threads.isNullOrEmpty() && state.inboxListing?.isListed == true
    val sidebarButton = @Composable {
        GlassIconButton(MiradorIcon.Sidebar, stringResource(if (showsList) R.string.hide_list else R.string.show_list), { showsList = !showsList })
    }
    val bottomInset = TabBarMeasures.height + TabBarMeasures.bottomGap + 16.dp
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(colors.bgList)) {
        if (isInboxZero) {
            InboxZeroView(state.zeroLook, layout = if (posture == DuoPosture.Landscape) InboxZeroLayout.DuoLandscape(listWidth.value) else InboxZeroLayout.DuoPortrait)
        }
        if (tab == AppTab.Calendar) {
            // Its months and weeks need the width: both sides are the calendar's.
            CalendarScreen(model, state, bottomInset + navigationBar, isWide = true, hasNewEvent = false)
            Box(Modifier.width(listWidth).fillMaxHeight()) {
                Toasts(model, state, Modifier.align(Alignment.BottomCenter), above = TabBarMeasures.height + TabBarMeasures.bottomGap + 12.dp)
                Tabs(model, tab, Modifier.align(Alignment.BottomCenter)) { tab = it }
            }
        } else if (!showsList) {
            // The thread alone: its text in a 560 dp column centred on the screen.
            CompositionLocalProvider(LocalThreadLayout provides ThreadLayout(maxWidth = ReadingWidth + 40.dp)) {
                Detail(model, state, tab, selection, mailbox, scheduled, templates, pushed, swipes, sidebarButton, isInboxZero,
                    onSelect = { selection = it }, onPush = { pushed = it }, onMailbox = { mailbox = it }, onScheduledClosed = { scheduled = null }, onTemplatesClosed = { templates = false }, onGatekeeper = openGatekeeper, onAnswer = answer)
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(listWidth).fillMaxHeight()) {
                    ListSide(model, state, tab, selection, swipes, bottomInset, isInboxZero, isNarrow = posture == DuoPosture.Portrait,
                        onSelect = { selection = it },
                        onMailbox = { key ->
                            mailbox = key
                            scheduled = null
                            templates = false
                            pushed = null
                        },
                        onScheduled = {
                            scheduled = ListChoice.Scheduled(it)
                            templates = false
                            pushed = null
                        },
                        onTemplates = {
                            templates = true
                            scheduled = null
                            pushed = null
                        },
                        onSearch = { searching = true },
                        gatekeeper = gatekeeper,
                        onGatekeeper = openGatekeeper,
                        onGatekeeperClosed = { gatekeeper = null },
                    )
                    Toasts(model, state, Modifier.align(Alignment.BottomCenter), above = TabBarMeasures.height + TabBarMeasures.bottomGap + 12.dp)
                    // Selecting in the Inbox: the selection's actions take the tab bar's place.
                    val selectingInbox = tab == AppTab.Inbox && state.isSelecting(state.inboxKey)
                    SlidingBar(!selectingInbox, Modifier.align(Alignment.BottomCenter)) {
                        Tabs(model, tab) { tab = it }
                    }
                    SlidingBar(selectingInbox, Modifier.align(Alignment.BottomCenter)) {
                        SelectionActionBar(
                            state = state,
                            selecting = swipes.selecting,
                            isCompact = posture == DuoPosture.Portrait,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(start = 8.dp, end = 8.dp, bottom = TabBarMeasures.bottomGap + (TabBarMeasures.height - SelectionActionBarHeight) / 2),
                        )
                    }
                }
                // The line between the list and the thread (Figma: Divider, border/subtle),
                // as wide as the hinge; none across Inbox zero's sky.
                Box(Modifier.width(threadStart - listWidth).fillMaxHeight().background(if (isInboxZero) Color.Transparent else colors.borderSubtle))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Detail(model, state, tab, selection, mailbox, scheduled, templates, pushed, swipes, sidebarButton, isInboxZero,
                        onSelect = { selection = it }, onPush = { pushed = it }, onMailbox = { mailbox = it }, onScheduledClosed = { scheduled = null }, onTemplatesClosed = { templates = false }, onGatekeeper = openGatekeeper, onAnswer = answer)
                    // Selecting in the list on this side (Mailboxes): its actions over the list's foot.
                    val detailList = if (tab == AppTab.Mailboxes && pushed == null && scheduled == null && !templates) mailbox ?: state.inboxKey else null
                    SlidingBar(state.isSelecting(detailList), Modifier.align(Alignment.BottomCenter)) {
                        SelectionActionBar(state, swipes.selecting, Modifier.navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = 8.dp))
                    }
                }
            }
        }

        // Search over the whole screen, a found thread over it.
        AnimatedVisibility(searching, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(colors.bgList)) {
                SearchScreen(model, state, everyAccount = if (tab == AppTab.Inbox) state.isInboxMerged else state.showsEveryAccount, onOpen = { searchThread = it }, onBack = { searching = false })
                searchThread?.let { found -> ThreadScreen(model, state, found) { searchThread = null } }
            }
        }
    }
}

/** The tab bar under the list, Compose beside it: a new event on the calendar, whose tab tapped again goes back to today. */
@Composable
private fun Tabs(model: AppModel, tab: AppTab, modifier: Modifier = Modifier, onSelect: (AppTab) -> Unit) {
    val isCalendar = tab == AppTab.Calendar
    TabBar(
        items = AppTab.entries.map { TabBarItem(it.icon, stringResource(it.title)) },
        selected = tab.ordinal,
        onSelect = { index ->
            val chosen = AppTab.entries[index]
            if (isCalendar && chosen == tab) model.showToday() else onSelect(chosen)
        },
        composeLabel = stringResource(if (isCalendar) R.string.calendar_new_event else R.string.compose),
        onCompose = { if (isCalendar) model.startEvent() else model.startCompose() },
        modifier = modifier.navigationBarsPadding().padding(bottom = TabBarMeasures.bottomGap),
        composeIcon = if (isCalendar) MiradorIcon.Plus else MiradorIcon.Compose,
    )
}

/** The list's side of a tab: the Inbox, its rows picking the thread beside it, or Mailboxes. */
@Composable
private fun ListSide(
    model: AppModel,
    state: AppState,
    tab: AppTab,
    selection: ThreadKey?,
    swipes: ThreadSwipes,
    bottomInset: Dp,
    isInboxZero: Boolean,
    isNarrow: Boolean,
    onSelect: (ThreadKey) -> Unit,
    onMailbox: (ListingKey) -> Unit,
    onScheduled: (accountId: String?) -> Unit,
    onTemplates: () -> Unit,
    onSearch: () -> Unit,
    gatekeeper: ListChoice.Gatekeeper?,
    onGatekeeper: (accountId: String?) -> Unit,
    onGatekeeperClosed: () -> Unit,
) {
    if (tab == AppTab.Inbox && gatekeeper != null) {
        GatekeeperScreen(model, state, gatekeeper.accountId, bottomInset, onOpen = onSelect, onBack = onGatekeeperClosed, selection = selection)
        return
    }
    when (tab) {
        // Narrower than a phone (portrait's 300 dp): the title leads the bar, and rows leave their pill out.
        AppTab.Inbox -> CompositionLocalProvider(
            LocalThreadSelection provides ThreadSelection(selection),
            LocalListInset provides 8.dp,
            LocalRowsAreNarrow provides isNarrow,
        ) {
            InboxScreen(
                state = state,
                bottomInset = bottomInset,
                reselections = 0,
                onShowInbox = { model.showInboxOf(it) },
                onSearch = onSearch,
                onFilter = { model.setInboxFilter(it) },
                onSplit = { model.selectSplit(it) },
                onRefresh = { model.refreshInboxCountingNew() },
                onLoadMore = { model.loadMoreInbox() },
                onOpen = { row -> onSelect(ThreadKey(row.accountOf(state.inboxKey?.accountId), row.id)) },
                onMarkAllRead = { model.markAllRead(ListChoice.Inbox) },
                onAddAccount = { model.addAccount(AddAccountStart.Providers) },
                onSettings = { model.openSettings() },
                swipes = swipes,
                // Only the title over the sky once the whole Inbox is empty (07 · Inbox zero · Open).
                showsInboxZero = false,
                // Focused empty has Other a tap away.
                showsChips = !isInboxZero || state.shownSplit != null,
                titleLeads = isNarrow,
                onGatekeeper = onGatekeeper,
            )
        }
        // A mailbox opens beside them, not over them.
        AppTab.Mailboxes -> MailboxesScreen(
            state = state,
            bottomInset = bottomInset,
            reselections = 0,
            actions = MailboxesActions(
                showMailboxes = { every ->
                    if (every) model.showEveryAccountsMailboxes() else state.accountId?.let { model.showMailboxes(it) }
                },
                refresh = { every -> model.refreshMailboxesShown(every) },
                selectEveryAccount = { model.setShowsEveryAccount(true) },
                selectAccount = { id ->
                    model.setShowsEveryAccount(false)
                    model.selectAccount(id)
                },
                open = onMailbox,
                openScheduled = onScheduled,
                openTemplates = onTemplates,
                moveAccount = { from, to -> model.moveListedAccount(from, to) },
                setAppearance = { model.setAppearance(it) },
                addAccount = { model.addAccount(AddAccountStart.Providers) },
                settings = { model.openSettings() },
                editLabels = { edit, done -> LabelEditing(model, state, edit, done) },
                spaceSwitcher = { modifier -> SpaceSwitcherHost(model, state, modifier) },
                switchSpaceBy = { model.switchSpaceBy(it) },
                moveHere = { id -> state.shownSpace?.let { model.setAccountSpace(id, it.id) } },
            ),
        )
        // On both sides at once.
        AppTab.Calendar -> Unit
    }
}

/**
 * The thread's side: the thread open in the Inbox (or nothing yet), or on Mailboxes the
 * mailbox chosen (else the account's inbox), whose threads open over it.
 */
@Composable
private fun Detail(
    model: AppModel,
    state: AppState,
    tab: AppTab,
    selection: ThreadKey?,
    mailbox: ListingKey?,
    scheduled: ListChoice.Scheduled?,
    templates: Boolean,
    pushed: ThreadKey?,
    swipes: ThreadSwipes,
    sidebarButton: @Composable () -> Unit,
    isInboxZero: Boolean,
    onSelect: (ThreadKey?) -> Unit,
    onPush: (ThreadKey?) -> Unit,
    onMailbox: (ListingKey?) -> Unit,
    onScheduledClosed: () -> Unit,
    onTemplatesClosed: () -> Unit,
    onGatekeeper: (accountId: String?) -> Unit,
    onAnswer: ((accept: Boolean) -> Unit)?,
) {
    val colors = MiradorTheme.colors
    // The list in front: an opened thread's neighbours are read ahead from it first.
    val shown = if (tab == AppTab.Mailboxes) mailbox ?: state.inboxKey else state.inboxKey
    LaunchedEffect(shown) { model.listShown(shown) }
    when {
        tab == AppTab.Mailboxes && pushed != null -> key(pushed) {
            ThreadScreen(model, state, pushed) { onPush(null) }
        }
        tab == AppTab.Mailboxes && templates -> TemplatesScreen(model, state, bottomInset = 24.dp, onBack = onTemplatesClosed)
        tab == AppTab.Mailboxes && scheduled != null -> key(scheduled) {
            ScheduledScreen(model, state, scheduled.accountId, bottomInset = 24.dp, onSearch = null, onBack = onScheduledClosed)
        }
        tab == AppTab.Mailboxes && mailbox != null -> key(mailbox) {
            MailboxListScreen(
                state = state,
                key = mailbox,
                bottomInset = 24.dp,
                onShow = { model.showListing(mailbox) },
                onRefresh = { model.refreshCountingNew(mailbox) },
                onLoadMore = { model.loadMoreMailbox(mailbox) },
                onOpen = { row ->
                    val thread = ThreadKey(row.accountOf(mailbox.accountId), row.id)
                    if (mailbox.mailbox == Mailbox.Drafts) model.openDraft(thread) else onPush(thread)
                },
                onSearch = {},
                onBack = { onMailbox(null) },
                onMarkAllRead = { model.markAllRead(ListChoice.Listing(mailbox)) },
                editLabels = { edit, done -> LabelEditing(model, state, edit, done) },
                emptyBin = { emptying, done -> EmptyBinDialogs(model, state, emptying, done) },
                swipes = swipes,
                onGatekeeper = onGatekeeper,
            )
        }
        // 06 · Mailboxes · Open: the account's inbox beside them, its threads opening over it.
        tab == AppTab.Mailboxes -> InboxScreen(
            state = state,
            bottomInset = 24.dp,
            reselections = 0,
            onShowInbox = { model.showInboxOf(it) },
            onSearch = {},
            onFilter = { model.setInboxFilter(it) },
            onSplit = { model.selectSplit(it) },
            onRefresh = { model.refreshInboxCountingNew() },
            onLoadMore = { model.loadMoreInbox() },
            onOpen = { row -> onPush(ThreadKey(row.accountOf(state.inboxKey?.accountId), row.id)) },
            onMarkAllRead = { model.markAllRead(ListChoice.Inbox) },
            swipes = swipes,
            onGatekeeper = onGatekeeper,
        )
        selection != null -> key(selection) {
            ThreadScreen(
                model = model,
                state = state,
                key = selection,
                leading = sidebarButton,
                // Done, trashed or snoozed: the thread has left the inbox, and its side empties.
                onGone = { onSelect(null) },
                onAnswer = onAnswer,
                onBack = { onSelect(null) },
            )
        }
        // Nothing open: the list's background, or Inbox zero's sky behind it.
        else -> Box(Modifier.fillMaxSize().then(if (isInboxZero) Modifier else Modifier.background(colors.bgList)))
    }
}

/** Notices (sending, undo, the first sync's card) [above] the foot of the list's side, over the tab bar. */
@Composable
private fun Toasts(model: AppModel, state: AppState, modifier: Modifier, above: Dp) {
    // The first sync's card in the toast's place.
    FirstSyncHost(state, modifier.navigationBarsPadding().padding(bottom = above))
    UpdateHost(state, modifier.navigationBarsPadding().padding(bottom = above))
    AnimatedContent(
        targetState = state.toast,
        modifier = modifier.navigationBarsPadding().padding(bottom = above),
        transitionSpec = { (slideInVertically { it } + fadeIn(tween(250))) togetherWith (slideOutVertically { it } + fadeOut(tween(200))) },
        contentKey = { it?.id },
        label = "toast",
    ) { toast ->
        if (toast != null) ToastHost(toast = toast, onUndo = { model.undoToast() }, onCancel = { model.cancelToast() })
    }
}

/** A bar at a side's foot that slides up into view and back down out of it (the tab bar, the selection's actions). */
@Composable
private fun SlidingBar(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically { it * 2 } + fadeIn(),
        exit = slideOutVertically { it * 2 } + fadeOut(),
    ) { content() }
}

/** The thread alone's text width (Figma: 03 · Thread · Open, Content 560). */
private val ReadingWidth = 560.dp

/** The account a listed row is in: its own in a merged list, else the listing's. */
private fun ThreadRow.accountOf(listing: String?): String = accountId ?: listing.orEmpty()
