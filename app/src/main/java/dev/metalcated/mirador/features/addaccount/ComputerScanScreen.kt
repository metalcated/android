package dev.metalcated.mirador.features.addaccount

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.AppPasswordProvider
import dev.metalcated.mirador.core.CalendarOrigin
import dev.metalcated.mirador.core.PhoneComputer
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PillButton
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.SectionHeader
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.SheetNavBar
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.features.settings.ImapSignInAgain
import dev.metalcated.mirador.features.settings.listed
import dev.metalcated.mirador.features.settings.provider
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.ComputerAccounts
import dev.metalcated.mirador.model.ComputerOffer
import dev.metalcated.mirador.model.ComputerScan
import dev.metalcated.mirador.model.addFromComputer
import dev.metalcated.mirador.model.sawCode
import dev.metalcated.mirador.model.signIn
import dev.metalcated.mirador.model.stopComputerScan

/**
 * Scan code from computer (iOS: ComputerScanView): the camera looks for the code Mirador shows
 * on a computer, the number to compare there comes up, and what the computer gave is listed
 * before it is added and after, with what still needs signing in to. [onLeave] goes back to
 * where it was opened from, [onDone] once the accounts are here.
 */
@Composable
fun ComputerScanScreen(model: AppModel, state: AppState, leading: SheetLeading, onLeave: () -> Unit, onDone: () -> Unit) {
    val scan = state.computerScan
    val hasAccounts = scan is ComputerScan.Added
    /** The account whose password is asked for, over the list of what came. */
    var signingIn by rememberSaveable { mutableStateOf<String?>(null) }
    val asked = state.allAccounts.firstOrNull { it.id == signingIn }
    val isWaiting = signingIn in state.signedOut
    // The password took: back to the list, where it has its check.
    LaunchedEffect(signingIn, isWaiting) { if (!isWaiting) signingIn = null }

    // Turning the phone lays the page out again: only leaving it ends the scan.
    val activity = LocalActivity.current
    DisposableEffect(model) {
        onDispose { if (activity?.isChangingConfigurations != true) model.stopComputerScan() }
    }
    BackHandler(enabled = asked != null || hasAccounts) { if (asked != null) signingIn = null else onDone() }

    Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            asked != null -> SheetNavBar(stringResource(R.string.computer_sign_in), SheetLeading.Back, { signingIn = null })
            hasAccounts -> SheetNavBar(stringResource(R.string.computer_scan), SheetLeading.Close, onDone)
            else -> SheetNavBar(stringResource(R.string.computer_scan), leading, onLeave)
        }
        AnimatedContent(
            targetState = scan to asked,
            // The number coming up, or an account signed in, changes the page in place.
            contentKey = { (scan, asked) -> page(scan) to asked?.id },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "scan",
        ) { (scan, asked) ->
            when {
                scan == ComputerScan.Looking -> CodeScanner(stringResource(R.string.computer_how), model::sawCode)
                asked != null -> ScanPage { ImapSignInAgain(asked, model, wantsGoogle = state.appPasswords[asked.id] == AppPasswordProvider.GOOGLE) }
                scan is ComputerScan.Asking -> ScanPage { Asking(scan.number) }
                scan is ComputerScan.Failed -> ScanPage(button = { PrimaryButton(stringResource(R.string.computer_scan_again), model::stopComputerScan) }) {
                    Failed(scan.why.text())
                }
                scan is ComputerScan.Review -> ScanPage(button = { PrimaryButton(stringResource(R.string.computer_add), model::addFromComputer) }) { Review(scan.offer) }
                scan is ComputerScan.Adding -> ScanPage(button = { PrimaryButton(stringResource(R.string.computer_adding), {}, enabled = false) }) { Review(scan.offer) }
                scan is ComputerScan.Added -> ScanPage(button = { PrimaryButton(stringResource(R.string.done), onDone) }) {
                    Result(scan.accounts, state) { account ->
                        val provider = account.provider
                        if (provider == null) signingIn = account.id else model.signIn(provider, again = account.id)
                    }
                }
            }
        }
    }
}

/** Which page a step is on: the review stays where it is while it is added. */
private fun page(scan: ComputerScan): Int = when (scan) {
    ComputerScan.Looking -> 0
    is ComputerScan.Asking -> 1
    is ComputerScan.Failed -> 2
    is ComputerScan.Review, is ComputerScan.Adding -> 3
    is ComputerScan.Added -> 4
}

// The computer

@Composable
private fun Asking(number: String?) {
    val colors = MiradorTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(top = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (number == null) {
            CircularProgressIndicator(Modifier.size(32.dp), color = colors.textSecondary, strokeWidth = 3.dp)
            Centred(stringResource(R.string.computer_connecting), colors.textSecondary)
        } else {
            CentredTitle(stringResource(R.string.computer_number_title))
            NumberToCompare(number)
            Centred(stringResource(R.string.computer_number_help), colors.textSecondary)
            CircularProgressIndicator(Modifier.padding(top = 8.dp).size(20.dp), color = colors.textSecondary, strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun Failed(why: String) {
    Column(
        Modifier.fillMaxWidth().padding(top = 88.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(MiradorIcon.WifiOff, size = 32.dp, tint = MiradorTheme.colors.accentAmber)
        CentredTitle(stringResource(R.string.computer_failed))
        Centred(why, MiradorTheme.colors.textSecondary)
    }
}

// What it gave

@Composable
private fun Header(title: String) = SectionHeader(title, Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp))

/** What the computer gave, before it is added. */
@Composable
private fun Review(offer: ComputerOffer) {
    val colors = MiradorTheme.colors
    val added = offer.review.added
    val here = offer.review.accounts
    if (added.isNotEmpty() || here.isNotEmpty()) {
        Header(stringResource(R.string.computer_accounts))
        GroupCard {
            added.forEachIndexed { index, email ->
                if (offer.isSignedIn(email)) {
                    ScannedRow(email, null, MiradorIcon.Check, colors.accentMint, divider = index > 0)
                } else {
                    ScannedRow(email, stringResource(R.string.computer_sign_in_after), MiradorIcon.Key, colors.accentAmber, divider = index > 0)
                }
            }
            // Only an older Mirador sends these.
            here.forEachIndexed { index, email ->
                ScannedRow(email, stringResource(R.string.computer_here), MiradorIcon.Check, colors.textTertiary, divider = index > 0 || added.isNotEmpty())
            }
        }
    }
    if (offer.calendars.isNotEmpty()) {
        Header(stringResource(R.string.computer_calendars))
        GroupCard {
            offer.calendars.forEachIndexed { index, calendar ->
                if (calendar.signedIn) {
                    ScannedRow(calendar.name, null, MiradorIcon.Calendar, colors.accent, divider = index > 0)
                } else {
                    ScannedRow(calendar.name, stringResource(R.string.computer_calendar_signed_out), MiradorIcon.Key, colors.accentAmber, divider = index > 0)
                }
            }
        }
    }
    // What it changes here besides.
    GroupFootnote(stringResource(if (offer.isInUse) R.string.computer_only_new else R.string.computer_preferences))
    if (offer.computer != null) GroupFootnote(stringResource(R.string.computer_will_pair, title(offer.computer)))
    if (offer.review.missing.isNotEmpty()) GroupFootnote(stringResource(R.string.computer_stays, listed(offer.review.missing)))
}

/** What was added: who is signed in, and what each of the others needs. */
@Composable
private fun Result(added: ComputerAccounts, state: AppState, signIn: (Account) -> Unit) {
    val colors = MiradorTheme.colors
    val accounts = state.allAccounts.filter { it.id in added.accounts }
    if (accounts.isNotEmpty()) {
        Header(stringResource(R.string.computer_accounts))
        GroupCard {
            accounts.forEachIndexed { index, account ->
                if (account.id !in state.signedOut || account.off) {
                    ScannedRow(account.email, stringResource(R.string.computer_signed_in), MiradorIcon.Check, colors.accentMint, divider = index > 0)
                } else {
                    ScannedRow(account.email, stringResource(needs(account, state)), MiradorIcon.Key, colors.accentAmber, divider = index > 0) {
                        PillButton(stringResource(R.string.computer_sign_in), accent = true, enabled = !state.isSigningIn) { signIn(account) }
                    }
                }
            }
        }
    }
    // Google's that could not come are here once its mail took an app password.
    val google = state.calendar.sources.filter { source ->
        (source.origin as? CalendarOrigin.Account)?.user.orEmpty().let { user -> added.calendarsLeftOut.any { it.equals(user, ignoreCase = true) } }
    }
    val calendars = state.calendar.sources.filter { it.id in added.calendars || it.id in added.calendarsToSignIn || it in google }
    val leftOut = added.calendarsLeftOut.filter { address -> google.none { (it.origin as CalendarOrigin.Account).user.equals(address, ignoreCase = true) } }
    if (calendars.isNotEmpty() || leftOut.isNotEmpty()) {
        Header(stringResource(R.string.computer_calendars))
        GroupCard {
            calendars.forEachIndexed { index, source ->
                if (source.id in added.calendarsToSignIn) {
                    ScannedRow(source.name, stringResource(R.string.computer_calendar_again), MiradorIcon.Key, colors.accentAmber, divider = index > 0)
                } else {
                    ScannedRow(source.name, null, MiradorIcon.Check, colors.accentMint, divider = index > 0)
                }
            }
            leftOut.forEachIndexed { index, address ->
                ScannedRow(address, stringResource(R.string.computer_needs_google), MiradorIcon.Key, colors.accentAmber, divider = index > 0 || calendars.isNotEmpty())
            }
        }
        // The ways there are.
        if (leftOut.isNotEmpty()) GroupFootnote(stringResource(R.string.computer_calendar_left_out))
    }
    if (added.missing.isNotEmpty()) GroupFootnote(stringResource(R.string.computer_stays, listed(added.missing)))
    val isEmpty = accounts.isEmpty() && added.missing.isEmpty() && added.calendars.isEmpty() && added.calendarsToSignIn.isEmpty()
    when {
        // There was only the pairing to keep.
        isEmpty && added.computer != null -> Paired(added.computer)
        isEmpty -> GroupFootnote(stringResource(if (added.wasInUse) R.string.computer_nothing_new else R.string.computer_nothing))
        added.computer != null -> GroupFootnote(stringResource(R.string.computer_paired_where, title(added.computer)))
    }
}

/** What a sentence calls a computer. */
@Composable
private fun title(computer: PhoneComputer): String = computer.name.ifEmpty { stringResource(R.string.computer_unnamed) }

@Composable
private fun Paired(computer: PhoneComputer) {
    Column(
        Modifier.fillMaxWidth().padding(top = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(MiradorIcon.Check, size = 32.dp, tint = MiradorTheme.colors.accentMint)
        CentredTitle(stringResource(R.string.computer_paired, title(computer)))
        Centred(stringResource(R.string.computer_paired_detail), MiradorTheme.colors.textSecondary)
    }
}

/** What an account that did not come signed in needs. */
private fun needs(account: Account, state: AppState): Int = when {
    state.appPasswords[account.id] == AppPasswordProvider.GOOGLE -> R.string.computer_needs_google
    account.id in state.appPasswords -> R.string.computer_needs_app_password
    account.provider == null -> R.string.computer_needs_password
    else -> R.string.computer_needs_page
}
