package dev.metalcated.mirador.features.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.BuildConfig
import dev.metalcated.mirador.R
import dev.metalcated.mirador.app.updateText
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.design.AccountAvatar
import dev.metalcated.mirador.design.AccountColorDot
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.ListRowValue
import dev.metalcated.mirador.design.MenuRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.ToggleRow
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.CheckInterval
import dev.metalcated.mirador.model.SwipeChoice
import dev.metalcated.mirador.model.Swipes
import dev.metalcated.mirador.model.UndoSendDelay
import dev.metalcated.mirador.model.displayName
import dev.metalcated.mirador.model.filterCount
import dev.metalcated.mirador.model.standardPreferences

/** Where Settings' first page goes, and what it changes. */
class SettingsActions(
    val close: () -> Unit,
    val open: (SettingsPage) -> Unit,
    val addAccount: () -> Unit,
    val sendFrom: (String) -> Unit,
    val setPreference: (change: (dev.metalcated.mirador.core.Preferences) -> dev.metalcated.mirador.core.Preferences) -> Unit,
    /** Settings › Swipe Actions, kept on this phone. */
    val setSwipes: (Swipes) -> Unit,
)

/**
 * 08 · Settings (iOS: SettingsView): the accounts, how mail is checked, notifications and
 * blocked senders, composing (the account new messages come from, undo send, quoting), the
 * swipe actions, the settings backup ([backup], as on the Mac), appearance, privacy and
 * security, and About.
 */
@Composable
fun SettingsView(state: AppState, actions: SettingsActions, backup: @Composable ColumnScope.() -> Unit = {}) {
    val preferences = state.preferences ?: standardPreferences
    val choosesFrom = state.accounts.size > 1
    val slot = if (choosesFrom) 28.dp else null
    val scroll = rememberScrollState()
    // Debug builds can start at the end, for screenshots of Backup (`--es settingsAt bottom`).
    LaunchedEffect(scroll.maxValue) { if (SettingsPage.startsAtBottom && scroll.maxValue > 0) scroll.scrollTo(scroll.maxValue) }
    SettingsScreen(stringResource(R.string.settings), SheetLeading.Close, actions.close, scroll) {
        // A newer version, for as long as it is there to take.
        updateFound()?.let { (version, open) ->
            GroupCard {
                ListRow(updateText(version), icon = MiradorIcon.Download, titleColor = MiradorTheme.colors.accent, divider = false, onClick = open) {
                    ListRowChevron()
                }
            }
        }
        SettingsHeader(stringResource(R.string.accounts_header))
        GroupCard {
            state.allAccounts.forEachIndexed { index, account ->
                SettingsAccountRow(account, signedOut = account.id in state.signedOut, divider = index > 0) { actions.open(SettingsPage.Account(account.id)) }
            }
            ListRow(
                stringResource(R.string.add_account),
                icon = MiradorIcon.Plus,
                titleColor = MiradorTheme.colors.accent,
                divider = state.allAccounts.isNotEmpty(),
                iconSlot = 28.dp,
                onClick = actions.addAccount,
            )
        }
        // Settings › Spaces, with how many there are.
        GroupCard {
            ListRow(stringResource(R.string.settings_tab_spaces), icon = MiradorIcon.Layers, divider = false, onClick = { actions.open(SettingsPage.Spaces) }) {
                if (state.spaces.isNotEmpty()) ListRowValue("%,d".format(state.spaces.size))
                ListRowChevron()
            }
            // Settings › Paired computers, once a computer's code was scanned.
            if (state.pairedComputers.isNotEmpty()) {
                ListRow(stringResource(R.string.computers), icon = MiradorIcon.Qr, onClick = { actions.open(SettingsPage.Computers) }) {
                    ListRowValue("%,d".format(state.pairedComputers.size))
                    ListRowChevron()
                }
            }
            // Settings › Set up a computer, with accounts to send there.
            if (state.allAccounts.isNotEmpty()) {
                ListRow(stringResource(R.string.handover), icon = MiradorIcon.Qr, onClick = { actions.open(SettingsPage.GiveToComputer) }) {
                    ListRowChevron()
                }
            }
        }

        SettingsHeader(stringResource(R.string.settings_mail_header))
        GroupCard {
            MenuRow(
                stringResource(R.string.check_for_mail),
                selection = CheckInterval.of(preferences.checkEverySeconds),
                options = CheckInterval.entries.map { it to stringResource(it.label) },
                onSelect = { choice -> actions.setPreference { it.copy(checkEverySeconds = choice.seconds) } },
                icon = MiradorIcon.Reload,
                divider = false,
            )
            ListRow(stringResource(R.string.notifications), icon = MiradorIcon.Bell, onClick = { actions.open(SettingsPage.Notifications) }) {
                ListRowValue(stringResource(if (preferences.notifications) R.string.setting_on else R.string.setting_off))
                ListRowChevron()
            }
            ListRow(stringResource(R.string.filters_title), icon = MiradorIcon.Sort, onClick = { actions.open(SettingsPage.Filters) }) {
                if (state.filterCount > 0) ListRowValue("%,d".format(state.filterCount))
                ListRowChevron()
            }
            val blocked = state.accounts.sumOf { state.blockedSenders[it.id]?.size ?: 0 }
            ListRow(stringResource(R.string.blocked_senders), icon = MiradorIcon.Ban, onClick = { actions.open(SettingsPage.BlockedSenders) }) {
                if (blocked > 0) ListRowValue("%,d".format(blocked))
                ListRowChevron()
            }
            // People's OpenPGP keys.
            ListRow(stringResource(R.string.keys), icon = MiradorIcon.Key, onClick = { actions.open(SettingsPage.Keys) }) {
                val keys = state.keyBook.orEmpty().size
                if (keys > 0) ListRowValue("%,d".format(keys))
                ListRowChevron()
            }
        }
        GroupFootnote(stringResource(R.string.check_for_mail_footnote))

        // Composing, as on the Mac.
        SettingsHeader(stringResource(R.string.composing_header))
        GroupCard {
            if (choosesFrom) SendFromRow(state.accounts, actions.sendFrom)
            MenuRow(
                stringResource(R.string.undo_send),
                selection = UndoSendDelay.of(preferences.undoSendSeconds),
                options = UndoSendDelay.entries.map { it to stringResource(it.label) },
                onSelect = { choice -> actions.setPreference { it.copy(undoSendSeconds = choice.seconds) } },
                icon = MiradorIcon.Undo,
                divider = choosesFrom,
                iconSlot = slot,
            )
            ToggleRow(
                stringResource(R.string.quote_in_replies), preferences.quoteReplies,
                { on -> actions.setPreference { it.copy(quoteReplies = on) } },
                icon = MiradorIcon.Quote, iconSlot = slot,
            )
            ToggleRow(
                stringResource(R.string.done_after_answer), preferences.doneAfterAnswer,
                { on -> actions.setPreference { it.copy(doneAfterAnswer = on) } },
                icon = MiradorIcon.Check, iconSlot = slot,
            )
        }
        if (choosesFrom) GroupFootnote(stringResource(R.string.send_from_footnote))

        // Swipe Actions, as on the Mac: what a swipe across a conversation's row does.
        SettingsHeader(stringResource(R.string.swipe_actions_header))
        GroupCard {
            val swipes = state.swipes
            val choices = SwipeChoice.entries.map { it to stringResource(it.label) }
            MenuRow(
                stringResource(R.string.swipe_right),
                selection = swipes.right,
                options = choices,
                onSelect = { actions.setSwipes(swipes.copy(right = it)) },
                icon = MiradorIcon.Next,
                divider = false,
            )
            MenuRow(
                stringResource(R.string.swipe_left),
                selection = swipes.left,
                options = choices,
                onSelect = { actions.setSwipes(swipes.copy(left = it)) },
                icon = MiradorIcon.Back,
            )
            MenuRow(
                stringResource(R.string.full_swipe_left),
                selection = swipes.leftFull,
                options = choices,
                onSelect = { actions.setSwipes(swipes.copy(leftFull = it)) },
                icon = MiradorIcon.Zap,
            )
        }
        GroupFootnote(stringResource(R.string.full_swipe_note))

        backup()

        SettingsHeader(stringResource(R.string.app_header))
        GroupCard {
            ListRow(stringResource(R.string.appearance), icon = MiradorIcon.Moon, divider = false, onClick = { actions.open(SettingsPage.Appearance) }) {
                ListRowValue(stringResource(state.appearance.label))
                ListRowChevron()
            }
            ListRow(stringResource(R.string.privacy_and_security), icon = MiradorIcon.Lock, onClick = { actions.open(SettingsPage.Privacy) }) {
                ListRowChevron()
            }
            ListRow(stringResource(R.string.about), icon = MiradorIcon.Info, onClick = { actions.open(SettingsPage.About) }) {
                ListRowValue(BuildConfig.VERSION_NAME)
                ListRowChevron()
            }
        }
        GroupFootnote(stringResource(R.string.settings_footnote))
    }
}

/**
 * The kit's Account Row in Settings: the photo (28), name and address, its colour's dot (Off,
 * when it is turned off; Sign in too, while it is [signedOut]: its page has the way in), and the chevron.
 */
@Composable
private fun SettingsAccountRow(account: Account, signedOut: Boolean, divider: Boolean, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    Column {
        if (divider) RowDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountAvatar(account, size = 28.dp)
            Column(Modifier.weight(1f)) {
                Text(account.displayName, style = MiradorTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(account.email, style = MiradorTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (account.off) {
                ListRowValue(stringResource(R.string.setting_off))
            } else {
                AccountColorDot(account)
                if (signedOut) Text(stringResource(R.string.computer_sign_in), style = MiradorTextStyle.SubheadMedium.style, color = colors.accentAmber)
            }
            ListRowChevron()
        }
    }
}

/**
 * Settings › Composing › Send new messages from: the kit's Account Row with the account's face,
 * the title and its address, and the up-and-down mark; it opens a menu of the accounts, the
 * one picked checked. Shown only with more than one account, as on the Mac.
 */
@Composable
private fun SendFromRow(accounts: List<Account>, onPick: (String) -> Unit) {
    val colors = MiradorTheme.colors
    val current = accounts.firstOrNull { it.isDefault } ?: accounts.firstOrNull() ?: return
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.DropdownList) { open = true }
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountAvatar(current, size = 28.dp)
            Column(Modifier.weight(1f)) {
                // Wraps where a language says it at length, as the switches' titles do; the address keeps to one line.
                Text(stringResource(R.string.send_new_messages_from), style = MiradorTextStyle.Body.style, color = colors.textPrimary, maxLines = 2)
                Text(current.email, style = MiradorTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(MiradorIcon.UpDown, size = 16.dp, tint = colors.textFaint)
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
                for (account in accounts) {
                    val chosen = account.id == current.id
                    DropdownMenuItem(
                        text = { Text(account.email, style = MiradorTextStyle.Body.style, color = colors.textPrimary) },
                        trailingIcon = if (chosen) {
                            { Icon(MiradorIcon.Check, size = 16.dp, tint = colors.accent) }
                        } else {
                            null
                        },
                        onClick = {
                            open = false
                            if (!chosen) onPick(account.id)
                        },
                        modifier = Modifier.semantics { selected = chosen },
                    )
                }
            }
        }
    }
}
