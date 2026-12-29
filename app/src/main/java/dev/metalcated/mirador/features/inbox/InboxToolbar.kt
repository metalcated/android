package dev.metalcated.mirador.features.inbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.model.waitingCount
import dev.metalcated.mirador.design.AccountAvatar
import dev.metalcated.mirador.design.FloatingChrome
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.NavTitle
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.InboxFilter
import dev.metalcated.mirador.model.MailDate
import dev.metalcated.mirador.model.displayName

/**
 * The Inbox's top bar (02 · Inbox), as iOS's InboxToolbar: the account on the left (its
 * menu picks All inboxes or an account), "Inbox" over today's date in the middle (OFFLINE,
 * in amber, while offline), Search and More (All or Unread, Select, Mark all as read) on the
 * right. [onSelect] starts selecting in the list, where it can.
 *
 * With a phone's sidebar, which has the accounts, [sidebarButton] takes their menu's place (and
 * draws nothing where the slim sidebar has it), and the title says whose inbox this is.
 */
@Composable
fun InboxToolbar(
    state: AppState,
    onShowInbox: (accountId: String?) -> Unit,
    onSearch: () -> Unit,
    onFilter: (InboxFilter) -> Unit,
    onAddAccount: (() -> Unit)?,
    onSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
    titleLeads: Boolean = false,
    onMarkAllRead: (() -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
    sidebarButton: (@Composable () -> Unit)? = null,
) {
    val colors = MiradorTheme.colors
    ChromeRow(
        modifier = modifier,
        titleLeads = titleLeads || sidebarButton != null,
        leading = sidebarButton ?: { AccountMenu(state, onShowInbox, onAddAccount, onSettings) },
        title = {
            val connection = connectionOverline(state)
            val name = stringResource(if (sidebarButton != null && state.isInboxMerged) R.string.all_inboxes else R.string.inbox)
            // One of several accounts, by its name, as its other mailboxes have it.
            val account = state.account?.takeIf { sidebarButton != null && !state.isInboxMerged && state.spaceAccounts.size > 1 }
            NavTitle(
                name,
                subtitle = connection ?: account?.displayName ?: MailDate.today(),
                subtitleColor = if (connection != null) colors.accentAmber else colors.textTertiary,
                alignment = if (sidebarButton != null) Alignment.Start else Alignment.CenterHorizontally,
            )
        },
        trailing = {
            GlassIconButton(MiradorIcon.Search, stringResource(R.string.search), onSearch)
            MoreMenu(state.inboxFilter, onFilter, onMarkAllRead, onSelect)
        },
    )
}

/**
 * Under the Inbox's title while offline, or with messages waiting for the connection:
 * "OFFLINE · 2 WAITING" (in amber); null otherwise, when the date shows.
 */
@Composable
fun connectionOverline(state: AppState): String? {
    val waiting = state.waitingCount
    return when {
        !state.showsOffline && waiting == 0 -> null
        !state.showsOffline -> pluralStringResource(R.plurals.waiting_overline, waiting, waiting)
        waiting > 0 -> pluralStringResource(R.plurals.offline_waiting_overline, waiting, waiting)
        else -> stringResource(R.string.offline_overline)
    }
}

/**
 * A screen's row of glass at the top, at the Inbox's places: [leading] on the left, the
 * [title] centred between the sides, [trailing] on the right (two 44 dp items at most).
 * [titleLeads]: the title after [leading] instead, for a column narrower than a phone (a
 * foldable's list beside the thread; iOS: `inboxHeaderTitleLeads`).
 */
@Composable
fun ChromeRow(
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
    title: @Composable () -> Unit = {},
    trailing: @Composable () -> Unit = {},
    titleLeads: Boolean = false,
) {
    if (titleLeads) {
        Row(
            modifier.fillMaxWidth().height(FloatingChrome.itemSize).padding(horizontal = FloatingChrome.margin),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FloatingChrome.itemGap),
        ) {
            leading()
            Box(Modifier.weight(1f)) { title() }
            trailing()
        }
        return
    }
    Box(
        modifier.fillMaxWidth().height(FloatingChrome.itemSize).padding(horizontal = FloatingChrome.margin),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FloatingChrome.itemGap)) {
            leading()
            Spacer(Modifier.weight(1f))
            trailing()
        }
        Box(Modifier.padding(horizontal = FloatingChrome.itemSize * 2 + FloatingChrome.itemGap + FloatingChrome.titleGap)) {
            title()
        }
    }
}

/** The account's picture: its menu has All inboxes (with more than one account) and the accounts. */
@Composable
private fun AccountMenu(
    state: AppState,
    onShowInbox: (String?) -> Unit,
    onAddAccount: (() -> Unit)?,
    onSettings: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.accounts)
    Box {
        AccountGlyph(state, Modifier.clickable(role = Role.Button) { open = true }.semantics { contentDescription = label })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // The Space shown's accounts (every account without Spaces).
            if (state.spaceAccounts.size > 1) {
                CheckedItem(stringResource(R.string.all_inboxes), checked = state.isInboxMerged) {
                    open = false
                    onShowInbox(null)
                }
            }
            for (account in state.spaceAccounts) {
                CheckedItem(account.email, checked = !state.isInboxMerged && account.id == state.accountId) {
                    open = false
                    onShowInbox(account.id)
                }
            }
            AccountActions(onAddAccount, onSettings) { open = false }
        }
    }
}

/** Add account and Settings, under a line, where the app has them. */
@Composable
fun AccountActions(onAddAccount: (() -> Unit)?, onSettings: (() -> Unit)?, divider: Boolean = true, close: () -> Unit) {
    if (onAddAccount == null && onSettings == null) return
    if (divider) HorizontalDivider(color = MiradorTheme.colors.borderSubtle)
    onAddAccount?.let { add -> MenuText(stringResource(R.string.add_account)) { close(); add() } }
    onSettings?.let { settings -> MenuText(stringResource(R.string.settings)) { close(); settings() } }
}

/**
 * The account's picture, as large as the glass beside it; the initials keep the size they
 * have at 36 (Figma: 13.5).
 */
@Composable
fun AccountGlyph(state: AppState, modifier: Modifier = Modifier) {
    AccountAvatar(state.account, modifier.size(FloatingChrome.itemSize).clip(CircleShape), size = FloatingChrome.itemSize, initialsSize = 13.5f)
}

/** More: All or Unread, as the list's filter, then Select and Mark all as read. */
@Composable
private fun MoreMenu(filter: InboxFilter, onFilter: (InboxFilter) -> Unit, onMarkAllRead: (() -> Unit)?, onSelect: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlassIconButton(MiradorIcon.More, stringResource(R.string.more), onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.show),
                style = MiradorTextStyle.Footnote.style,
                color = MiradorTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
            for (choice in InboxFilter.entries) {
                CheckedItem(stringResource(choice.label()), checked = choice == filter) {
                    open = false
                    onFilter(choice)
                }
            }
            if (onSelect != null || onMarkAllRead != null) HorizontalDivider(color = MiradorTheme.colors.borderSubtle)
            if (onSelect != null) {
                MenuText(stringResource(R.string.select)) {
                    open = false
                    onSelect()
                }
            }
            if (onMarkAllRead != null) {
                MenuText(stringResource(R.string.mark_all_as_read)) {
                    open = false
                    onMarkAllRead()
                }
            }
        }
    }
}

private fun InboxFilter.label(): Int = when (this) {
    InboxFilter.All -> R.string.filter_all
    InboxFilter.Unread -> R.string.filter_unread
}

/** A menu's choice, checked when it is the one on (a state for TalkBack too). */
@Composable
fun CheckedItem(text: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = MiradorTextStyle.Body.style) },
        onClick = onClick,
        trailingIcon = if (checked) {
            { Icon(MiradorIcon.Check, size = 18.dp, tint = MiradorTheme.colors.accent) }
        } else {
            null
        },
        modifier = Modifier.semantics { selected = checked },
    )
}

@Composable
private fun MenuText(text: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text, style = MiradorTextStyle.Body.style) }, onClick = onClick)
}
