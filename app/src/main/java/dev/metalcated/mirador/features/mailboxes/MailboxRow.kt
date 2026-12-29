package dev.metalcated.mirador.features.mailboxes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme

/**
 * A mailbox in a Mailboxes card (the kit's List Row): its icon, its name and its count (zero
 * shows nothing); a hairline above every row but the first. [iconSlot] is the avatars' width
 * when the row sits among account rows (All inboxes), so the glyph shares their centre line.
 * Held, [onLongClick] (its menu).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MailboxRow(
    icon: MiradorIcon,
    title: String,
    onClick: () -> Unit,
    count: Int = 0,
    divider: Boolean = true,
    iconColor: Color = MiradorTheme.colors.textPrimary,
    titleColor: Color = MiradorTheme.colors.textPrimary,
    iconSlot: Dp? = null,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MiradorTheme.colors
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .background(if (isSelected) colors.surfaceSelected else Color.Transparent)
                .combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
                .semantics(mergeDescendants = true) { if (isSelected) selected = true }
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(if (iconSlot != null) Modifier.width(iconSlot) else Modifier, contentAlignment = Alignment.Center) {
                Icon(icon, tint = iconColor)
            }
            Text(title, style = MiradorTextStyle.Body.style, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (count > 0) {
                Text("$count", style = MiradorTextStyle.Subhead.style, color = colors.textTertiary, modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (divider) HorizontalDivider(color = colors.borderSubtle)
    }
}
