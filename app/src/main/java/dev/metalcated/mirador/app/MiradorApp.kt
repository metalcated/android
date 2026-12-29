package dev.metalcated.mirador.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.metalcated.mirador.R
import dev.metalcated.mirador.app.regular.ComposeSheet
import dev.metalcated.mirador.core.SnoozedThread
import dev.metalcated.mirador.design.LocalAccountPhotos
import dev.metalcated.mirador.design.LocalAccountStripes
import dev.metalcated.mirador.design.LocalAvatarColors
import dev.metalcated.mirador.design.LocalOwnAddresses
import dev.metalcated.mirador.design.LocalSenderPictures
import dev.metalcated.mirador.design.LocalSubjectOwnLine
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.engineColor
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.engine.OAuthProvider
import dev.metalcated.mirador.features.addaccount.AddAccountSheet
import dev.metalcated.mirador.features.addaccount.deviceName
import dev.metalcated.mirador.features.calendar.CalendarSheets
import dev.metalcated.mirador.features.compose.ComposeScreen
import dev.metalcated.mirador.features.notifications.NotificationAskSheet
import dev.metalcated.mirador.features.filters.FilterSheet
import dev.metalcated.mirador.features.settings.SettingsSheet
import dev.metalcated.mirador.features.welcome.WelcomeScreen
import dev.metalcated.mirador.model.AddAccountStart
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.HeldSend
import dev.metalcated.mirador.model.Phase
import dev.metalcated.mirador.model.accountStripes
import dev.metalcated.mirador.model.addAccount
import dev.metalcated.mirador.model.closeAddAccount
import dev.metalcated.mirador.model.dismissAlert
import dev.metalcated.mirador.model.followComputers
import dev.metalcated.mirador.model.followNetwork
import dev.metalcated.mirador.model.keepCalendarCurrent
import dev.metalcated.mirador.model.keepSystemContactsCurrent
import dev.metalcated.mirador.model.learnContacts
import dev.metalcated.mirador.model.leaveHeldSend
import dev.metalcated.mirador.model.loadAccountPhotos
import dev.metalcated.mirador.model.notNowNotifications
import dev.metalcated.mirador.model.openHeldSend
import dev.metalcated.mirador.model.ownAddresses
import dev.metalcated.mirador.model.ownAddressesByAccount
import dev.metalcated.mirador.model.retryUnreadable
import dev.metalcated.mirador.model.saveHeldDrafts
import dev.metalcated.mirador.model.scheduleSnoozeReturns
import dev.metalcated.mirador.model.signIn
import dev.metalcated.mirador.model.stayCurrent
import dev.metalcated.mirador.model.stayOnTime
import dev.metalcated.mirador.model.turnOnNotifications
import kotlinx.coroutines.launch

/**
 * The root: Welcome until there is an account, then the tabs or the large screens' columns
 * ([AdaptiveRoot]) (iOS: RootView); the
 * add-account sheet, 16 · Ask and alerts over them, and the mail kept current while it is in front.
 */
@Composable
fun MiradorApp(model: AppModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val window = rememberWindowShape()
    // Settings › Appearance › Account colors: each account's colour for its rows in lists of
    // several accounts; none while it is off.
    val stripes = remember(state.accountColors, state.accounts) {
        if (!state.accountColors) {
            emptyMap()
        } else {
            accountStripes(state.accounts)
                .mapNotNull { (id, hex) -> engineColor(hex)?.let { id to it } }
                .toMap()
        }
    }

    CompositionLocalProvider(
        LocalSenderPictures provides model.pictures,
        LocalAvatarColors provides model.avatarColors,
        LocalAccountPhotos provides state.accountPictures.photos,
        LocalSubjectOwnLine provides (state.preferences?.subjectOwnLine ?: true),
        LocalAccountStripes provides stripes,
        LocalOwnAddresses provides remember(state.allAccounts) { state.ownAddressesByAccount },
    ) {
        Box(Modifier.fillMaxSize().background(MiradorTheme.colors.bgList)) {
            when (state.phase) {
                // The launch: the list's background alone, as iOS's.
                Phase.Starting -> Unit
                Phase.Welcome -> WelcomeScreen(
                    isSigningIn = state.isSigningIn,
                    onSignIn = { model.signIn(it) },
                    onOtherAddress = { model.addAccount(AddAccountStart.OtherAddress) },
                    onGmail = { model.addAccount(AddAccountStart.Gmail) },
                    onComputer = { model.addAccount(AddAccountStart.Computer) },
                    onMailAlone = if (state.offersMailAlone) ({ model.signIn(OAuthProvider.Microsoft, mailAlone = true) }) else null,
                    window = window,
                )
                // The tabs, or the foldable's and the tablet's columns, by the window's width.
                Phase.SignedIn -> AdaptiveRoot(model, state, window)
            }
        }
        // 04 · Compose, over the tabs as iOS's sheet: up from the bottom, and back down; on a
        // tablet, its centred page (ComposeSheetSizing).
        AnimatedContent(
            targetState = state.composer.takeIf { state.phase == Phase.SignedIn },
            contentKey = { it?.id },
            transitionSpec = { slideInVertically(tween(350)) { it } togetherWith slideOutVertically(tween(300)) { it } },
            label = "composer",
        ) { composer ->
            if (composer == null) return@AnimatedContent
            if (window.layout == AppLayout.Regular) {
                ComposeSheet(window.width, window.height) { ComposeScreen(model, state, composer) }
            } else {
                ComposeScreen(model, state, composer)
            }
        }
        FilterSheet(model, state, centred = window.layout == AppLayout.Regular, width = window.width, height = window.height)
        CalendarSheets(model, state, centred = window.layout == AppLayout.Regular, width = window.width, height = window.height)
        if (state.showsSettings) SettingsSheet(model, state, centred = window.layout == AppLayout.Regular, width = window.width, height = window.height)
    }
    state.addingAccount?.let { start -> AddAccount(model, state, start) }
    if (state.notifications.isAsking) {
        NotificationAskSheet(
            onTurnOn = { model.turnOnNotifications() },
            onNotNow = { model.notNowNotifications() },
            forEvents = state.notifications.asksForEvents,
            centred = window.layout == AppLayout.Regular,
        )
    }
    state.alert?.let { error -> Alert(error) { model.dismissAlert() } }
    // Never over what is being written, which Open would put away.
    if (state.alert == null && state.composer == null) state.heldSends.firstOrNull()?.let { HeldSendDialog(it, model) }
    StayCurrent(model, state.phase, state.accountId, state.snoozes)
    KeepPictures(model, state)
    FollowNetwork(model, state)
}

/**
 * Whether the device has a network, followed while the app is started (`followNetwork`), and
 * threads that could not be loaded read again once the connection or the network is back
 * (iOS: RootView's Reading).
 */
@Composable
private fun FollowNetwork(model: AppModel, state: AppState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.followNetwork() }
    }
    LaunchedEffect(state.isOffline) {
        if (state.isOffline) return@LaunchedEffect
        model.saveHeldDrafts()
        model.retryUnreadable()
    }
    LaunchedEffect(state.hasNetwork) {
        if (state.hasNetwork) model.retryUnreadable()
    }
}

/**
 * The accounts' pictures (as kept at once, then the provider asked once a run, when the
 * accounts change), senders' pictures that could not be asked for asked again once the app is
 * back in front or online, and the phone's contacts kept current while the app is in front
 * (never asking for access; nothing while Contacts is off).
 */
@Composable
private fun KeepPictures(model: AppModel, state: AppState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val signedIn = state.phase == Phase.SignedIn
    LaunchedEffect(signedIn, state.accounts.map { it.id }) {
        if (signedIn) model.loadAccountPhotos()
    }
    LaunchedEffect(state.isOffline) {
        if (!state.isOffline) model.pictures.retry()
    }
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.pictures.retry() }
    }
    LaunchedEffect(signedIn, state.ownAddresses, state.contacts.isOn) {
        if (!signedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.keepSystemContactsCurrent() }
    }
}

/**
 * While the app is in front: everything brought up to date and kept so (`stayCurrent`,
 * started over when another account is shown), snoozes, the outbox and send later on time
 * (`stayOnTime`), the calendars synced and their reminders set (`keepCalendarCurrent`), the
 * computers this phone is paired with asked for accounts (`followComputers`), the
 * snoozes' returns scheduled again whenever the snoozes change, and
 * address suggestions learnt from mail a page at a time (`learnContacts`). All end when the app
 * leaves the front.
 */
@Composable
private fun StayCurrent(model: AppModel, phase: Phase, accountId: String?, snoozes: Map<String, List<SnoozedThread>>) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(phase, accountId) {
        if (phase != Phase.SignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.stayCurrent() }
    }
    LaunchedEffect(phase) {
        if (phase != Phase.SignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.stayOnTime() }
    }
    LaunchedEffect(phase) {
        if (phase != Phase.SignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.keepCalendarCurrent() }
    }
    // An account sent to this phone from a paired computer comes while the app is in front.
    val context = LocalContext.current
    LaunchedEffect(phase) {
        if (phase != Phase.SignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.followComputers(deviceName(context)) }
    }
    // Snoozed, unsnoozed or answered: the returns waiting for their time follow.
    LaunchedEffect(phase, snoozes) {
        if (phase == Phase.SignedIn) model.scheduleSnoozeReturns()
    }
    LaunchedEffect(phase) {
        if (phase != Phase.SignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.learnContacts() }
    }
}

/**
 * The add-account sheet: Material's, full height, as the iOS app's large sheet. Its own Close and
 * the system's Back leave it: what is typed is not lost to a tap beside it or a pull.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAccount(model: AppModel, state: AppState, start: AddAccountStart) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheet.hide() }.invokeOnCompletion { model.closeAddAccount() }
    }
    ModalBottomSheet(
        onDismissRequest = { model.closeAddAccount() },
        sheetState = sheet,
        sheetGesturesEnabled = false,
        containerColor = MiradorTheme.colors.surfaceRaised,
        contentColor = MiradorTheme.colors.textPrimary,
        dragHandle = null,
        properties = ModalBottomSheetProperties(shouldDismissOnClickOutside = false),
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) { AddAccountSheet(model, state, start, close) }
    }
}

/**
 * A Send later message that was due and stayed here, as it cannot be protected as it asks: which,
 * why, and Open (when this phone can read its draft). Kept out of screenshots and Recents, as
 * its subject may be one that was to be encrypted.
 */
@Composable
private fun HeldSendDialog(held: HeldSend, model: AppModel) {
    val colors = MiradorTheme.colors
    val subject = held.subject.trim()
    val named = if (subject.isEmpty()) stringResource(R.string.a_message) else stringResource(R.string.quoted_subject, subject)
    AlertDialog(
        onDismissRequest = { model.leaveHeldSend(held) },
        confirmButton = {
            if (held.problem != null) {
                TextButton({ model.openHeldSend(held) }) { Text(stringResource(R.string.open), style = MiradorTextStyle.BodyMedium.style, color = colors.accent) }
            }
        },
        dismissButton = {
            TextButton({ model.leaveHeldSend(held) }) {
                Text(stringResource(if (held.problem != null) R.string.not_now else R.string.ok), style = MiradorTextStyle.BodyMedium.style, color = colors.accent)
            }
        },
        title = { Text(stringResource(R.string.was_not_sent, named), style = MiradorTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(held.why.text() + " " + stringResource(R.string.it_is_in_drafts), style = MiradorTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    )
}

/** What the person did that failed: the error's title and words, and OK. */
@Composable
private fun Alert(error: MailError, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onDismiss) { Text(stringResource(R.string.ok), style = MiradorTextStyle.BodyMedium.style, color = colors.accent) }
        },
        title = { Text(stringResource(error.title), style = MiradorTextStyle.Headline.style, color = colors.textPrimary) },
        text = { Text(error.words.text(), style = MiradorTextStyle.Subhead.style, color = colors.textSecondary) },
        containerColor = colors.surfaceRaised,
    )
}
