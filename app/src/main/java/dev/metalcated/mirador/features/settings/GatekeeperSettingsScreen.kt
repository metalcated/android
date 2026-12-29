package dev.metalcated.mirador.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.ToggleRow
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.displayName
import dev.metalcated.mirador.model.setGatekeeper
import dev.metalcated.mirador.model.showGatekeeperSettings

/**
 * Settings › Privacy & Security › Gatekeeper (iOS: GatekeeperSettingsView): a switch for each
 * account, off until turned on, what it does, and that every device has its own.
 */
@Composable
fun GatekeeperSettingsScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    LaunchedEffect(Unit) { model.showGatekeeperSettings() }
    SettingsScreen(stringResource(R.string.gatekeeper), SheetLeading.Back, onBack) {
        GroupCard {
            state.accounts.forEachIndexed { index, account ->
                ToggleRow(
                    account.displayName, state.gatekeeperOn[account.id] == true,
                    { on -> model.setGatekeeper(on, account.id) },
                    icon = MiradorIcon.Mail, divider = index > 0, enabled = account.id in state.gatekeeperOn,
                )
            }
        }
        GroupFootnote(stringResource(R.string.gatekeeper_what))
        GroupFootnote(stringResource(R.string.gatekeeper_each_device))
    }
}
