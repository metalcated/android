package com.riangle.nimbra.features.settings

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
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.ChosenSender
import com.riangle.nimbra.core.InboxSorting
import com.riangle.nimbra.core.SortedKind
import com.riangle.nimbra.core.SortingStrength
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.ListRowValue
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SegmentedControl
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.focusedAccounts
import com.riangle.nimbra.model.isFocused
import com.riangle.nimbra.model.loadChosenSenders
import com.riangle.nimbra.model.loadInboxSorting
import com.riangle.nimbra.model.pickFocusedInbox
import com.riangle.nimbra.model.pickGoesToOther
import com.riangle.nimbra.model.pickSender
import com.riangle.nimbra.model.pickSortingStrength
import com.riangle.nimbra.model.shownName
import com.riangle.nimbra.model.takes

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
                { model.pickFocusedInbox(it) }, icon = NimbraIcon.Inbox, divider = false,
            )
            if (state.focusedInbox && state.accounts.size > 1) {
                for (account in state.accounts) {
                    // Its full address without a nickname: two accounts can share a domain.
                    ToggleRow(
                        account.nickname.ifEmpty { account.email }, state.isFocused(account.id),
                        { model.pickFocusedInbox(account.id, it) }, icon = NimbraIcon.Mail,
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
            ListRow(stringResource(R.string.chosen_senders_none), titleColor = NimbraTheme.colors.textTertiary, divider = false)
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
    val colors = NimbraTheme.colors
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
                    Text(sender.shownName, style = NimbraTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    if (details.isNotEmpty()) {
                        Text(details, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    }
                }
                ListRowValue(stringResource(if (sender.inOther) R.string.category_other else R.string.category_focused))
                Icon(NimbraIcon.UpDown, size = 16.dp, tint = colors.textFaint)
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.surfaceRaised) {
                @Composable
                fun item(title: String, inOther: Boolean?, color: Color = colors.textPrimary) {
                    val chosen = inOther == sender.inOther
                    DropdownMenuItem(
                        text = { Text(title, style = NimbraTextStyle.Body.style, color = color) },
                        trailingIcon = if (chosen) {
                            { Icon(NimbraIcon.Check, size = 16.dp, tint = colors.accent) }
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

private val SortedKind.icon: NimbraIcon
    get() = when (this) {
        SortedKind.NEWSLETTERS -> NimbraIcon.News
        SortedKind.PROMOTIONS -> NimbraIcon.Tag
        SortedKind.LISTS -> NimbraIcon.Users
        SortedKind.RECEIPTS -> NimbraIcon.FileText
    }
