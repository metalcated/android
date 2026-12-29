package dev.metalcated.mirador.features.mailboxes

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.CategoryStyle
import dev.metalcated.mirador.core.InboxCategory
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.SenderSorting
import dev.metalcated.mirador.model.ThreadKey
import dev.metalcated.mirador.model.alwaysShowIn
import dev.metalcated.mirador.model.senderSorting

/** A category's name in "Always show in…", as the account's inbox is divided ([style]). */
@StringRes
fun InboxCategory.title(style: CategoryStyle?): Int = when (this) {
    InboxCategory.PEOPLE -> R.string.category_people
    InboxCategory.NEWSLETTERS -> R.string.category_newsletters
    InboxCategory.UPDATES -> if (style == CategoryStyle.IMPORTANT_OTHER) R.string.category_focused else R.string.category_notifications
    InboxCategory.FORUMS -> if (style == CategoryStyle.IMPORTANT_OTHER) R.string.category_other else R.string.category_notifications
}

/**
 * "Always show in…": where the sender of [key] has their mail shown from now on, Automatic
 * first, the one chosen now ticked. Shows once the sender is known.
 */
@Composable
fun SenderCategoryDialog(model: AppModel, key: ThreadKey, onDismiss: () -> Unit) {
    var sender by remember(key) { mutableStateOf<SenderSorting?>(null) }
    LaunchedEffect(key) { sender = model.senderSorting(key) ?: return@LaunchedEffect onDismiss() }
    val shown = sender ?: return
    val colors = MiradorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onDismiss) { Text(stringResource(R.string.cancel), style = MiradorTextStyle.BodyMedium.style, color = colors.accent) }
        },
        title = { Text(stringResource(R.string.always_show_in), style = MiradorTextStyle.Headline.style, color = colors.textPrimary) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                Text(shown.address, style = MiradorTextStyle.Subhead.style, color = colors.textSecondary)
                for (category in listOf<InboxCategory?>(null) + shown.choices) {
                    val selected = category == shown.chosen
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton) {
                            onDismiss()
                            if (!selected) model.alwaysShowIn(shown, category)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(category?.title(shown.style) ?: R.string.category_automatic),
                            style = MiradorTextStyle.Body.style, color = colors.textPrimary, modifier = Modifier.weight(1f),
                        )
                        if (selected) Icon(MiradorIcon.Check, size = 18.dp, tint = colors.accent)
                    }
                }
            }
        },
        containerColor = colors.surfaceRaised,
    )
}
