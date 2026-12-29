package dev.metalcated.mirador.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.loadPreferences
import dev.metalcated.mirador.model.removeImagesFrom

/**
 * 08 · Settings · Appearance · Always load images from (iOS: ImagesFromView): the senders and
 * domains whose remote images load although Load remote images is off, when their message
 * passed DMARC. Swiped away (or Remove, for TalkBack), one is no longer trusted. Added from a
 * message's Load images menu.
 */
@Composable
fun ImagesFromScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val colors = MiradorTheme.colors
    val entries = state.preferences?.imagesFrom.orEmpty()
    LaunchedEffect(Unit) { model.loadPreferences() }
    SettingsScreen(stringResource(R.string.always_load_images_from), SheetLeading.Back, onBack) {
        GroupCard {
            if (entries.isEmpty()) {
                Text(
                    stringResource(R.string.no_senders_yet),
                    style = MiradorTextStyle.Body.style,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                )
            }
            entries.forEachIndexed { index, entry ->
                key(entry) {
                    EntryRow(entry, divider = index > 0) { model.removeImagesFrom(listOf(entry)) }
                }
            }
        }
        GroupFootnote(stringResource(R.string.images_from_footnote), Modifier.padding(top = 6.dp))
    }
}

/** A sender's address, or a domain with what it covers; swiped from the end, it goes. */
@Composable
private fun EntryRow(entry: String, divider: Boolean, onRemove: () -> Unit) {
    val colors = MiradorTheme.colors
    val isDomain = '@' !in entry
    val remove = stringResource(R.string.remove)
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipe.currentValue) {
        if (swipe.currentValue == SwipeToDismissBoxValue.EndToStart) onRemove()
    }
    Column {
        if (divider) RowDivider()
        SwipeToDismissBox(
            state = swipe,
            enableDismissFromStartToEnd = false,
            backgroundContent = {
                Box(Modifier.fillMaxSize().background(colors.accentRose).padding(end = 20.dp), contentAlignment = Alignment.CenterEnd) {
                    Icon(MiradorIcon.Trash, tint = colors.onAccent)
                }
            },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceRaised)
                    .background(colors.surfaceHover)
                    .semantics(mergeDescendants = true) {
                        customActions = listOf(CustomAccessibilityAction(remove) { onRemove(); true })
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (isDomain) MiradorIcon.Users else MiradorIcon.User, tint = colors.accent)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entry, style = MiradorTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    if (isDomain) {
                        Text(stringResource(R.string.everyone_at_domain), style = MiradorTextStyle.Footnote.style, color = colors.textTertiary)
                    }
                }
            }
        }
    }
}
