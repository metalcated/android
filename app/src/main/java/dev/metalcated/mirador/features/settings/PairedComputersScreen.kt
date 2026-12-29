package dev.metalcated.mirador.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.PhoneComputer
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PillButton
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.features.addaccount.deviceName
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.Words
import dev.metalcated.mirador.model.askComputers
import dev.metalcated.mirador.model.forgetComputer
import dev.metalcated.mirador.model.loadComputers
import kotlinx.coroutines.launch

/**
 * Settings › Paired computers (iOS: PairedComputersView): the computers whose code this phone
 * scanned, which can send it accounts added there later. Check now asks them at once; Remove
 * ends the pairing.
 */
@Composable
fun PairedComputersScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var removing by remember { mutableStateOf<PhoneComputer?>(null) }
    /** How the last check went. */
    var outcome by remember { mutableStateOf<List<Words>>(emptyList()) }
    LaunchedEffect(Unit) { model.loadComputers() }
    SettingsScreen(stringResource(R.string.computers), SheetLeading.Back, onBack) {
        GroupCard {
            if (state.pairedComputers.isEmpty()) {
                ListRow(stringResource(R.string.computers_none), titleColor = MiradorTheme.colors.textTertiary, divider = false)
            }
            state.pairedComputers.forEachIndexed { index, computer -> ComputerRow(computer, divider = index > 0) { removing = computer } }
        }
        GroupFootnote(stringResource(if (state.pairedComputers.isEmpty()) R.string.computers_none_footnote else R.string.computers_footnote))
        if (state.pairedComputers.isNotEmpty()) {
            GroupCard {
                ListRow(
                    stringResource(if (state.isAskingComputers) R.string.computers_checking else R.string.computers_check),
                    icon = MiradorIcon.Reload,
                    divider = false,
                    enabled = !state.isAskingComputers,
                    onClick = {
                        outcome = emptyList()
                        scope.launch { outcome = model.askComputers(deviceName(context)).ifEmpty { listOf(Words.Resource(R.string.computers_nothing)) } }
                    },
                )
            }
            if (outcome.isNotEmpty()) GroupFootnote(outcome.map { it.text() }.joinToString(" "))
        }
    }
    removing?.let { computer ->
        RemoveDialog(name(computer), confirm = { model.forgetComputer(computer) }, dismiss = { removing = null })
    }
}

/** A computer on a row of its own. */
@Composable
private fun name(computer: PhoneComputer): String = computer.name.ifEmpty { stringResource(R.string.computers_name) }

@Composable
private fun ComputerRow(computer: PhoneComputer, divider: Boolean, remove: () -> Unit) {
    val name = name(computer)
    val label = stringResource(R.string.computers_remove_named, name)
    Column(Modifier.fillMaxWidth()) {
        if (divider) RowDivider()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MiradorIcon.Qr, tint = MiradorTheme.colors.accent)
            Text(
                name,
                style = MiradorTextStyle.Body.style,
                color = MiradorTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = Modifier.weight(1f),
            )
            PillButton(stringResource(R.string.computers_remove), accent = false, modifier = Modifier.semantics { contentDescription = label }, onClick = remove)
        }
    }
}

@Composable
private fun RemoveDialog(name: String, confirm: () -> Unit, dismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(stringResource(R.string.computers_remove_title, name), style = MiradorTextStyle.Headline.style) },
        text = { Text(stringResource(R.string.computers_remove_message), style = MiradorTextStyle.Subhead.style) },
        confirmButton = {
            TextButton(onClick = {
                dismiss()
                confirm()
            }) {
                Text(stringResource(R.string.computers_remove), style = MiradorTextStyle.BodyMedium.style, color = colors.accentRose)
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel), style = MiradorTextStyle.Body.style, color = colors.accent)
            }
        },
    )
}
