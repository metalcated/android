package dev.metalcated.mirador.features.mailboxes

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.features.thread.FullAccessDialog
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.EmptyBinOutcome
import dev.metalcated.mirador.model.ListingKey
import dev.metalcated.mirador.model.binAccounts
import dev.metalcated.mirador.model.emptyBin
import dev.metalcated.mirador.model.grantFullAccessThenEmpty
import kotlinx.coroutines.launch

/**
 * Empty Trash or Empty Spam, at the top of the bin's list (iOS: EmptyBinButton): everything in
 * it is deleted from the server for good, every account's under its every-account list. Asked
 * first ([EmptyBinDialogs]).
 */
@Composable
fun EmptyBinButton(key: ListingKey, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MiradorTheme.colors
    GroupCard(modifier) {
        GroupRow(
            icon = MiradorIcon.Trash,
            iconColor = colors.accentRose,
            title = stringResource(if (key.mailbox == Mailbox.Spam) R.string.empty_spam else R.string.empty_trash),
            divider = false,
            onClick = onClick,
            titleColor = colors.accentRose,
        )
    }
}

/**
 * Empty Trash or Spam as the Mac asks it, while [key] is set: a destructive confirmation
 * first, then, when a Gmail account needs its full mail access, the ask for it (Google's
 * page), after which the bin is emptied. [done] closes the confirmation.
 */
@Composable
fun EmptyBinDialogs(model: AppModel, state: AppState, key: ListingKey?, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    // The bin waiting for an account's full mail access, and that account.
    var needsAccess by remember { mutableStateOf<Pair<ListingKey, String>?>(null) }
    fun empty(bin: ListingKey) {
        scope.launch {
            val outcome = model.emptyBin(bin)
            if (outcome is EmptyBinOutcome.NeedsFullAccess) needsAccess = bin to outcome.accountId
        }
    }
    if (key != null) {
        val colors = MiradorTheme.colors
        val spam = key.mailbox == Mailbox.Spam
        val accounts = state.binAccounts(key).size
        val message = when {
            spam && accounts > 1 -> pluralStringResource(R.plurals.empty_spam_message_all, accounts, accounts)
            spam -> stringResource(R.string.empty_spam_message)
            accounts > 1 -> pluralStringResource(R.plurals.empty_trash_message_all, accounts, accounts)
            else -> stringResource(R.string.empty_trash_message)
        }
        AlertDialog(
            onDismissRequest = done,
            containerColor = colors.surfaceRaised,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = {
                Text(stringResource(if (spam) R.string.empty_spam_question else R.string.empty_trash_question), style = MiradorTextStyle.Headline.style)
            },
            text = { Text(message, style = MiradorTextStyle.Subhead.style) },
            confirmButton = {
                TextButton(onClick = {
                    done()
                    empty(key)
                }) {
                    Text(
                        stringResource(if (spam) R.string.empty_spam else R.string.empty_trash),
                        style = MiradorTextStyle.BodyMedium.style,
                        color = colors.accentRose,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = done) {
                    Text(stringResource(R.string.cancel), style = MiradorTextStyle.Body.style, color = colors.accent)
                }
            },
        )
    }
    needsAccess?.let { (bin, account) ->
        FullAccessDialog(
            grant = { model.grantFullAccessThenEmpty(bin, account) { again -> needsAccess = bin to again } },
            dismiss = { needsAccess = null },
        )
    }
}
