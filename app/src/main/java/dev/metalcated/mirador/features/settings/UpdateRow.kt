package dev.metalcated.mirador.features.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.metalcated.mirador.R
import dev.metalcated.mirador.app.openUpdatePage
import dev.metalcated.mirador.app.updateText
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.updates.NewVersion
import dev.metalcated.mirador.updates.UpdateCheck
import dev.metalcated.mirador.updates.UpdateState
import kotlinx.coroutines.launch

/** The newer version that is there to take, if one is, and what opens its page. */
@Composable
fun updateFound(): Pair<NewVersion, () -> Unit>? {
    val context = LocalContext.current
    val updates = remember(context) { UpdateCheck.of(context) }
    val state by updates.state.collectAsStateWithLifecycle()
    return state.found?.let { it to { openUpdatePage(context, updates.source.page) } }
}

/**
 * About's Check for updates, as in the Mac's Settings › About: looks now, and says under it
 * what it found. With a newer version there, it is Update, which opens that version's page.
 */
@Composable
fun UpdateRow() {
    val context = LocalContext.current
    val updates = remember(context) { UpdateCheck.of(context) }
    val state by updates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val found = state.found
    Column {
        GroupCard {
            if (found != null) {
                ListRow(
                    stringResource(R.string.update_action),
                    icon = MiradorIcon.Download,
                    titleColor = MiradorTheme.colors.accent,
                    divider = false,
                    onClick = { openUpdatePage(context, updates.source.page) },
                ) { ListRowChevron() }
            } else {
                ListRow(
                    stringResource(R.string.update_check),
                    icon = MiradorIcon.Reload,
                    divider = false,
                    onClick = { scope.launch { updates.check() } },
                )
            }
        }
        val said = when {
            state.isChecking -> stringResource(R.string.update_checking)
            found != null -> updateText(found)
            state.last == UpdateState.Outcome.Current -> stringResource(R.string.update_current)
            state.last == UpdateState.Outcome.Failed -> stringResource(R.string.update_failed)
            else -> null
        }
        if (said != null) GroupFootnote(said, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}
