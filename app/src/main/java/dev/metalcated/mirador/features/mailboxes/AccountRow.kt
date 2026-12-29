package dev.metalcated.mirador.features.mailboxes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.design.AccountAvatar
import dev.metalcated.mirador.design.AccountColorDot
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.selected
import dev.metalcated.mirador.design.tint
import dev.metalcated.mirador.model.displayName

/**
 * An account in Mailboxes (the kit's Account Row): its avatar, name and address, its colour's
 * dot, and its unread inbox threads. The account whose mailboxes are shown is selected, tinted
 * with its colour when it has one.
 */
@Composable
fun AccountRow(account: Account, unread: Int, isSelected: Boolean, onSelect: () -> Unit) {
    val colors = MiradorTheme.colors
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (isSelected) colors.selected(account.tint) else Color.Transparent)
                .clickable(role = Role.Button, onClick = onSelect)
                .semantics(mergeDescendants = true) { selected = isSelected }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountAvatar(account, size = 28.dp)
            AccountLines(account, Modifier.weight(1f))
            AccountColorDot(account, Modifier.padding(start = 8.dp))
            if (unread > 0) {
                Text("$unread", style = MiradorTextStyle.Subhead.style, color = colors.textTertiary, modifier = Modifier.padding(start = 8.dp))
            }
        }
        HorizontalDivider(color = colors.borderSubtle)
    }
}

/** An account's name over its address, one line each. */
@Composable
fun AccountLines(account: Account, modifier: Modifier = Modifier) {
    val colors = MiradorTheme.colors
    Column(modifier) {
        Text(account.displayName, style = MiradorTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(account.email, style = MiradorTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
