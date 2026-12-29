package dev.metalcated.mirador.features.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.core.ChosenSender
import dev.metalcated.mirador.core.InboxSorting
import dev.metalcated.mirador.core.SortedKind
import dev.metalcated.mirador.core.SortingStrength
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowValue
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.SegmentedControl
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.ToggleRow
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.displayName
import dev.metalcated.mirador.model.focusedAccounts
import dev.metalcated.mirador.model.isFocused
import dev.metalcated.mirador.model.loadChosenSenders
import dev.metalcated.mirador.model.loadInboxSorting
import dev.metalcated.mirador.model.pickFocusedInbox
import dev.metalcated.mirador.model.pickGoesToOther
import dev.metalcated.mirador.model.pickSender
import dev.metalcated.mirador.model.pickSortingStrength
import dev.metalcated.mirador.model.shownName
import dev.metalcated.mirador.model.takes

/**
 * 08 · Settings · Appearance · Focused inbox (iOS: FocusedInboxView): the one place for it, as
 * on the Mac. The switch for every account and each one's own, how strict Focused is, what
 * goes to Other, and the senders put in one of the two for good, to move or remove.
 */
@Composable
fun FocusedInboxScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val focused = state.focusedAccounts.map { it.id }
    // Senders are listed only of accounts that are Focused and Other.
    LaunchedEffect(focused) { if (state.inboxSorting == null) model.loadInboxSorting() else model.loadChosenSenders() }
    SettingsScreen(stringResource(R.string.focused_inbox), SheetLeading.Back, onBack) {
        GroupCard {
            ToggleRow(
                stringResource(R.string.focused_and_other_tabs), state.focusedInbox,
                { model.pickFocusedInbox(it) }, icon = MiradorIcon.Inbox, divider = false,
            )
            if (state.focusedInbox && state.accounts.size > 1) {
                for (account in state.accounts) {
                    // Its full address without a nickname: two accounts can share a domain.
                    ToggleRow(
                        account.nickname.ifEmpty { account.email }, state.isFocused(account.id),
                        { model.pickFocusedInbox(account.id, it) }, icon = MiradorIcon.Mail,
                    )
                }
            }
        }
        GroupFootnote(stringResource(R.string.focused_inbox_what))
        val sorting = state.inboxSorting
        if (state.focusedInbox && sorting != null) {
            Strength(model, sorting)
            Kinds(model, state, sorting)
            Senders(model, state)
        }
    }
}

@Composable
private fun Strength(model: AppModel, sorting: InboxSorting) {
    SettingsHeader(stringResource(R.string.focused_strength_header))
    SegmentedControl(
        options = SortingStrength.entries.map { it to stringResource(it.label) },
        selection = sorting.strength,
        onSelect = { model.pickSortingStrength(it) },
    )
    GroupFootnote(stringResource(sorting.strength.does))
}

@Composable
private fun Kinds(model: AppModel, state: AppState, sorting: InboxSorting) {
    SettingsHeader(stringResource(R.string.goes_to_other_header))
    GroupCard {
        SortedKind.entries.forEachIndexed { index, kind ->
            ToggleRow(stringResource(kind.label), sorting.takes(kind), { model.pickGoesToOther(kind, it) }, icon = kind.icon, divider = index > 0)
        }
    }
    GroupFootnote(stringResource(R.string.goes_to_other_footnote))
    if (state.focusedAccounts.any { it.kind == AccountKind.GMAIL }) GroupFootnote(stringResource(R.string.goes_to_other_gmail))
}

@Composable
private fun Senders(model: AppModel, state: AppState) {
    SettingsHeader(stringResource(R.string.chosen_senders_header))
    val senders = state.chosenSenders
    GroupCard {
        if (senders.isEmpty()) {
            ListRow(stringResource(R.string.chosen_senders_none), titleColor = MiradorTheme.colors.textTertiary, divider = false)
        }
        val several = state.focusedAccounts.size > 1
        senders.forEachIndexed { index, sender ->
            key(sender.accountId, sender.address) {
                ChosenSenderRow(sender, account = if (several) state.account(sender.accountId)?.displayName else null, divider = index > 0) {
                    model.pickSender(sender, it)
                }
            }
        }
    }
    GroupFootnote(stringResource(if (senders.isEmpty()) R.string.chosen_senders_add else R.string.chosen_senders_footnote))
}

/**
 * A sender and the tab their mail always shows in, which opens a menu: the other tab, or
 * sorted like any other again. [account]: the one it was chosen for, where there are several.
 */
@Composable
private fun ChosenSenderRow(sender: ChosenSender, account: String?, divider: Boolean, onKeep: (inOther: Boolean?) -> Unit) {
    val colors = MiradorTheme.colors
    var open by remember { mutableStateOf(false) }
    // Their address, when the row starts with a name, and the account.
    val details = listOfNotNull(sender.address.takeIf { sender.name.isNotEmpty() }, account).joinToString(" · ")
    Box {
        Column {
            if (divider) RowDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.DropdownList) { open = true }
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(sender.shownName, style = MiradorTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    if (details.isNotEmpty()) {
                        Text(details, style = MiradorTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    }
                }
                ListRowValue(stringResource(if (sender.inOther) R.string.category_other else R.string.category_focused))
                Icon(MiradorIcon.UpDown, size = 16.dp, tint = colors.textFaint)
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
                @Composable
                fun item(title: String, inOther: Boolean?, color: Color = colors.textPrimary) {
                    val chosen = inOther == sender.inOther
                    DropdownMenuItem(
                        text = { Text(title, style = MiradorTextStyle.Body.style, color = color) },
                        trailingIcon = if (chosen) {
                            { Icon(MiradorIcon.Check, size = 16.dp, tint = colors.accent) }
                        } else {
                            null
                        },
                        onClick = {
                            open = false
                            if (!chosen) onKeep(inOther)
                        },
                        modifier = Modifier.semantics { selected = chosen },
                    )
                }
                item(stringResource(R.string.always_in_focused), false)
                item(stringResource(R.string.always_in_other), true)
                item(stringResource(R.string.remove), null, colors.accentRose)
            }
        }
    }
}

private val SortedKind.icon: MiradorIcon
    get() = when (this) {
        SortedKind.NEWSLETTERS -> MiradorIcon.News
        SortedKind.PROMOTIONS -> MiradorIcon.Tag
        SortedKind.LISTS -> MiradorIcon.Users
        SortedKind.RECEIPTS -> MiradorIcon.FileText
    }
