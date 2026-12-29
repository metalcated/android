package dev.metalcated.mirador.features.spaces

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme

/**
 * Delete “Work”? (18 · Spaces · Delete), as the Mac asks it: its accounts move to [first], the
 * first Space left, and no mail is deleted. Android's own alert.
 */
@Composable
fun SpaceDeleteDialog(name: String, first: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(stringResource(R.string.spaces_delete_title, name), style = MiradorTextStyle.Headline.style) },
        text = { Text(stringResource(R.string.spaces_delete_detail, first), style = MiradorTextStyle.Subhead.style) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.spaces_delete_confirm), style = MiradorTextStyle.BodyMedium.style, color = colors.accentRose)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), style = MiradorTextStyle.Body.style, color = colors.accent)
            }
        },
    )
}
