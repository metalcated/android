package dev.metalcated.mirador.features.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AskingComputer
import dev.metalcated.mirador.core.ForComputer
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorSwitch
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.SheetNavBar
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.features.addaccount.Centred
import dev.metalcated.mirador.features.addaccount.CentredTitle
import dev.metalcated.mirador.features.addaccount.CodeScanner
import dev.metalcated.mirador.features.addaccount.NumberToCompare
import dev.metalcated.mirador.features.addaccount.ScanPage
import dev.metalcated.mirador.features.addaccount.ScannedRow
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.ComputerHandover
import dev.metalcated.mirador.model.giveToComputer
import dev.metalcated.mirador.model.pickForComputer
import dev.metalcated.mirador.model.sawComputerWithoutAccounts
import dev.metalcated.mirador.model.stopComputerHandover

/**
 * Settings › Set up a computer (iOS: ComputerHandoverView): the camera looks for the code Mirador
 * shows on a computer without accounts, the number to compare there comes up over what can go,
 * and Send hands it over. Nothing goes before that.
 */
@Composable
fun ComputerHandoverScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    // Turning the phone lays the page out again: only leaving it ends the hand-over.
    val activity = LocalActivity.current
    DisposableEffect(model) {
        onDispose { if (activity?.isChangingConfigurations != true) model.stopComputerHandover() }
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        SheetNavBar(stringResource(R.string.handover), SheetLeading.Back, onBack)
        AnimatedContent(
            targetState = state.computerHandover,
            // A switch, or sending, changes the page in place.
            contentKey = { it::class },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "handover",
        ) { step ->
            when (step) {
                ComputerHandover.Looking -> CodeScanner(stringResource(R.string.handover_how), model::sawComputerWithoutAccounts)
                ComputerHandover.Connecting -> ScanPage { Connecting() }
                is ComputerHandover.Asking -> ScanPage(button = { Answer(step, send = model::giveToComputer, leave = onBack) }) {
                    Review(step, model::pickForComputer)
                }
                is ComputerHandover.Sent -> ScanPage(button = { PrimaryButton(stringResource(R.string.done), onBack) }) { Sent(step) }
                is ComputerHandover.Failed -> ScanPage(button = { PrimaryButton(stringResource(R.string.computer_scan_again), model::stopComputerHandover) }) {
                    Message(MiradorIcon.WifiOff, MiradorTheme.colors.accentAmber, stringResource(R.string.handover_failed), step.why.text())
                }
            }
        }
    }
}

/** What a sentence calls the computer. */
@Composable
private fun title(computer: AskingComputer): String = computer.name.ifEmpty { stringResource(R.string.computer_unnamed) }

@Composable
private fun Connecting() {
    val color = MiradorTheme.colors.textSecondary
    Column(
        Modifier.fillMaxWidth().padding(top = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CircularProgressIndicator(Modifier.size(32.dp), color = color, strokeWidth = 3.dp)
        Centred(stringResource(R.string.computer_connecting), color)
    }
}

/** Send and its way out; or only the way out, when the computer has all there is. */
@Composable
private fun Answer(asking: ComputerHandover.Asking, send: () -> Unit, leave: () -> Unit) {
    if (asking.hasNothingNew) return PrimaryButton(stringResource(R.string.done), leave)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PrimaryButton(
            stringResource(if (asking.isSending) R.string.handover_sending else R.string.handover_send),
            send,
            enabled = !asking.isSending && asking.going.isNotEmpty(),
        )
        if (!asking.isSending) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = leave), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.handover_dont_send), style = MiradorTextStyle.Headline.style, color = MiradorTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
private fun Review(asking: ComputerHandover.Asking, pick: (ForComputer, Boolean) -> Unit) {
    val computer = title(asking.computer)
    // No number to compare: there is nothing to say yes to.
    if (asking.hasNothingNew) {
        return Message(
            MiradorIcon.Check, MiradorTheme.colors.accentMint,
            stringResource(R.string.handover_nothing_new, computer), stringResource(R.string.handover_nothing_new_detail),
        )
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CentredTitle(stringResource(R.string.handover_number_title, computer))
        NumberToCompare(asking.computer.number)
        Centred(stringResource(R.string.handover_number_help), MiradorTheme.colors.textSecondary)
    }
    val (calendars, mail) = asking.offered.partition { it.calendar }
    Rows(stringResource(R.string.computer_accounts), mail, asking, pick)
    Rows(stringResource(R.string.computer_calendars), calendars, asking, pick)
    GroupFootnote(stringResource(R.string.handover_private))
}

@Composable
private fun Rows(title: String, items: List<ForComputer>, asking: ComputerHandover.Asking, pick: (ForComputer, Boolean) -> Unit) {
    if (items.isEmpty()) return
    val colors = MiradorTheme.colors
    SettingsHeader(title)
    GroupCard {
        items.forEachIndexed { index, item ->
            if (item.there) {
                ScannedRow(item.name, stringResource(R.string.handover_there), MiradorIcon.Check, colors.textTertiary, divider = index > 0)
            } else {
                val canGo = asking.canGo(item)
                val goes = asking.goes(item)
                val enabled = canGo && !asking.isSending
                ScannedRow(
                    item.name,
                    when {
                        !canGo -> stringResource(R.string.handover_with_account)
                        item.signsInAgain -> stringResource(R.string.handover_signs_in_again)
                        else -> null
                    },
                    if (item.calendar) MiradorIcon.Calendar else MiradorIcon.Mail,
                    if (canGo) colors.accent else colors.textTertiary,
                    divider = index > 0,
                    modifier = Modifier.toggleable(goes, enabled = enabled, role = Role.Switch) { pick(item, it) },
                    isSwitch = true,
                ) { MiradorSwitch(goes, onCheckedChange = null, enabled = enabled) }
            }
        }
    }
}

@Composable
private fun Sent(sent: ComputerHandover.Sent) {
    val colors = MiradorTheme.colors
    val computer = title(sent.computer)
    if (sent.hasThem) {
        val again = if (sent.signInAgain.isEmpty()) null else stringResource(R.string.handover_sign_in_again, listed(sent.signInAgain))
        Message(MiradorIcon.Check, colors.accentMint, stringResource(R.string.handover_sent, computer), stringResource(R.string.handover_sent_detail), again)
    } else {
        Message(MiradorIcon.WifiOff, colors.accentAmber, stringResource(R.string.handover_lost, computer), stringResource(R.string.handover_lost_detail))
    }
}

@Composable
private fun Message(icon: MiradorIcon, tint: Color, title: String, detail: String, toDo: String? = null) {
    Column(
        Modifier.fillMaxWidth().padding(top = 88.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, size = 32.dp, tint = tint)
        CentredTitle(title)
        if (toDo != null) Centred(toDo, MiradorTheme.colors.textPrimary)
        Centred(detail, MiradorTheme.colors.textSecondary)
    }
}
