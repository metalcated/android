package dev.metalcated.mirador.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.ListRowValue
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.addAlwaysBcc
import dev.metalcated.mirador.model.removeAlwaysBcc

/** The row that opens Always Bcc: how many addresses get a copy of what the account sends (iOS: AlwaysBccRow). */
@Composable
internal fun AlwaysBccRow(account: Account, open: (SettingsPage) -> Unit) {
    val count = account.alwaysBcc.size
    ListRow(stringResource(R.string.always_bcc), icon = MiradorIcon.Mail, divider = false, onClick = { open(SettingsPage.AlwaysBcc(account.id)) }) {
        ListRowValue(if (count == 0) stringResource(R.string.setting_off) else pluralStringResource(R.plurals.address_count, count, count))
        ListRowChevron()
    }
}

/**
 * Settings › an account › Always Bcc (iOS: AlwaysBccView): the addresses that get a copy of
 * everything the account sends. Composing shows them in Bcc, where one can be removed for that
 * message.
 */
@Composable
fun AlwaysBccScreen(model: AppModel, state: AppState, accountId: String, onBack: () -> Unit) {
    val account = state.account(accountId) ?: return
    SettingsScreen(stringResource(R.string.always_bcc), SheetLeading.Back, onBack) {
        AddressListEditor(
            addresses = account.alwaysBcc,
            placeholder = stringResource(R.string.always_bcc_placeholder),
            footnote = stringResource(R.string.always_bcc_footnote),
            removeName = stringResource(R.string.remove_address),
            add = { model.addAlwaysBcc(it, accountId) },
            remove = { model.removeAlwaysBcc(it, accountId) },
        )
    }
}
