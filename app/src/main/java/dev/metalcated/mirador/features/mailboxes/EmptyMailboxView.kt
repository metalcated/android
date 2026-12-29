package dev.metalcated.mirador.features.mailboxes

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PillButton
import kotlinx.coroutines.launch

/**
 * An empty mailbox, in the Mac's words: what will show up here, or how to put something
 * here (Snoozed, Reminders). Read as one element.
 */
@Composable
fun EmptyMailboxView(mailbox: Mailbox, name: String, modifier: Modifier = Modifier) = EmptyMailboxView(
    name,
    when (mailbox) {
        Mailbox.Snoozed -> R.string.empty_snoozed
        Mailbox.Reminders -> R.string.empty_reminders
        else -> R.string.empty_mailbox
    },
    modifier,
)

/** An empty list by its [name], and what will show up here ([hint]). */
@Composable
fun EmptyMailboxView(name: String, @StringRes hint: Int, modifier: Modifier = Modifier) {
    val colors = MiradorTheme.colors
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.nothing_in, name), style = MiradorTextStyle.Headline.style, color = colors.textPrimary, textAlign = TextAlign.Center)
        Text(stringResource(hint), style = MiradorTextStyle.Subhead.style, color = colors.textTertiary, textAlign = TextAlign.Center)
    }
}

/**
 * A list of messages, one a row, that could not be fetched: they are not kept on the phone, so
 * it says so, with Try again, rather than wait for them.
 */
@Composable
fun MessagesUnavailable(onRefresh: suspend () -> Int?, modifier: Modifier = Modifier) {
    val colors = MiradorTheme.colors
    val scope = rememberCoroutineScope()
    Column(
        modifier.fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 160.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.messages_unavailable), style = MiradorTextStyle.Subhead.style, color = colors.textSecondary, textAlign = TextAlign.Center)
        PillButton(stringResource(R.string.try_again), accent = true) { scope.launch { onRefresh() } }
    }
}
