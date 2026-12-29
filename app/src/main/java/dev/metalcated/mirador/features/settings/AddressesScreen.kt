package dev.metalcated.mirador.features.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.core.Alias
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.ListRowValue
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.SwipeAction
import dev.metalcated.mirador.design.SwipeActionsRow
import dev.metalcated.mirador.design.SwipeRole
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.addresses
import dev.metalcated.mirador.model.isFastmail
import dev.metalcated.mirador.model.isListed
import dev.metalcated.mirador.model.ownerName
import dev.metalcated.mirador.model.refreshListedAliases
import dev.metalcated.mirador.model.removeAlias
import kotlinx.coroutines.launch

/**
 * 08 · Settings · Addresses (iOS: AddressesView): the addresses an account sends from, its own
 * first ("Main"), then its aliases. A Gmail account lists Gmail's "Send mail as" ones, changed in
 * Gmail; any other account can have addresses typed in here (New address), removed with a swipe
 * (or TalkBack's action). Each opens its own page ([AddressScreen]): how it is sent and its
 * signature. Always Bcc opens from here too ([AlwaysBccScreen]).
 */
@Composable
fun AddressesScreen(model: AppModel, state: AppState, accountId: String, isStart: Boolean, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val account = state.account(accountId) ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    /** The row swiped open, by address. */
    val openRow = remember { mutableStateOf<String?>(null) }
    LaunchedEffect(accountId) {
        if (account.kind == AccountKind.GMAIL || account.kind == AccountKind.JMAP) model.refreshListedAliases()
    }
    SettingsScreen(stringResource(R.string.addresses), if (isStart) SheetLeading.Close else SheetLeading.Back, onBack) {
        SettingsHeader(stringResource(R.string.send_from_header))
        GroupCard {
            AddressRow(
                address = account.email,
                detail = if (account.replyTo.isEmpty()) account.ownerName else stringResource(R.string.replies_go_to_address, account.replyTo),
                value = stringResource(R.string.main_address),
                divider = false,
            ) { open(SettingsPage.Address(accountId, account.email)) }
            for (alias in account.aliases) {
                val row = @Composable {
                    AddressRow(
                        address = alias.address,
                        detail = if (alias.unaligned) stringResource(R.string.may_be_spam) else alias.name.ifEmpty { null },
                        detailColor = if (alias.unaligned) MiradorTheme.colors.accentAmber else MiradorTheme.colors.textTertiary,
                        value = source(alias, account),
                    ) { open(SettingsPage.Address(accountId, alias.address)) }
                }
                if (alias.isListed) {
                    row()
                } else {
                    val remove = SwipeAction(
                        id = "remove", icon = MiradorIcon.Trash, title = stringResource(R.string.remove),
                        accessibilityName = stringResource(R.string.remove_address), role = SwipeRole.Destructive,
                    ) { scope.launch { model.removeAlias(alias.address, accountId) } }
                    SwipeActionsRow(id = alias.address, openRow = openRow, trailing = listOf(remove), fullSwipeTrailing = true) {
                        // Opaque over the buttons as it slides: the card's own fill on the sheet's.
                        Column(Modifier.background(MiradorTheme.colors.surfaceRaised).background(MiradorTheme.colors.surfaceHover)) { row() }
                    }
                }
            }
            if (account.kind == AccountKind.GMAIL) {
                ListRow(stringResource(R.string.open_gmail_settings), icon = MiradorIcon.Settings, titleColor = MiradorTheme.colors.accent, onClick = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(gmailSendAs(account))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) {
                    }
                })
            } else {
                ListRow(stringResource(R.string.new_address), icon = MiradorIcon.Plus, titleColor = MiradorTheme.colors.accent, onClick = {
                    open(SettingsPage.NewAddress(accountId))
                })
            }
        }
        GroupFootnote(
            stringResource(
                when (account.kind) {
                    AccountKind.GMAIL -> R.string.addresses_gmail_footnote
                    AccountKind.JMAP -> R.string.addresses_jmap_footnote
                    AccountKind.MICROSOFT, AccountKind.IMAP -> R.string.addresses_footnote
                },
            ),
        )
        GroupCard { AlwaysBccRow(account, open) }
    }
}

/** Where a listed alias comes from, on its row: the server Gmail sends it through, or Gmail itself. */
@Composable
private fun source(alias: Alias, account: Account): String? = when {
    alias.relay.isNotEmpty() -> stringResource(R.string.via_relay, alias.relay)
    alias.fromGmail -> stringResource(R.string.from_gmail)
    alias.fromServer -> stringResource(if (account.isFastmail) R.string.from_fastmail else R.string.from_server)
    else -> null
}

/** Gmail's Accounts settings, where Send mail as is, for this account. */
fun gmailSendAs(account: Account): String = "https://mail.google.com/mail/u/${Uri.encode(account.email)}/#settings/accounts"

/**
 * An address the account sends from (the kit's Account Row without a picture): the address, a
 * line under it (its name, where replies go, or a warning), what it is on the right, and the
 * chevron that opens it.
 */
@Composable
private fun AddressRow(
    address: String,
    detail: String?,
    value: String?,
    divider: Boolean = true,
    detailColor: Color = MiradorTheme.colors.textTertiary,
    onClick: () -> Unit,
) {
    val colors = MiradorTheme.colors
    Column {
        if (divider) RowDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) {}
                .heightIn(min = 63.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(address, style = MiradorTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                if (detail != null) Text(detail, style = MiradorTextStyle.Footnote.style, color = detailColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (value != null) ListRowValue(value)
            ListRowChevron()
        }
    }
}
