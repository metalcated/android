package com.riangle.nimbra.features.settings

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
import com.riangle.nimbra.R
import com.riangle.nimbra.core.PhoneComputer
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PillButton
import com.riangle.nimbra.design.RowDivider
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.text
import com.riangle.nimbra.features.addaccount.deviceName
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Words
import com.riangle.nimbra.model.askComputers
import com.riangle.nimbra.model.forgetComputer
import com.riangle.nimbra.model.loadComputers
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
                ListRow(stringResource(R.string.computers_none), titleColor = NimbraTheme.colors.textTertiary, divider = false)
            }
            state.pairedComputers.forEachIndexed { index, computer -> ComputerRow(computer, divider = index > 0) { removing = computer } }
        }
        GroupFootnote(stringResource(if (state.pairedComputers.isEmpty()) R.string.computers_none_footnote else R.string.computers_footnote))
        if (state.pairedComputers.isNotEmpty()) {
            GroupCard {
                ListRow(
                    stringResource(if (state.isAskingComputers) R.string.computers_checking else R.string.computers_check),
                    icon = NimbraIcon.Reload,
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
            Icon(NimbraIcon.Qr, tint = NimbraTheme.colors.accent)
            Text(
                name,
                style = NimbraTextStyle.Body.style,
                color = NimbraTheme.colors.textPrimary,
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
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(stringResource(R.string.computers_remove_title, name), style = NimbraTextStyle.Headline.style) },
        text = { Text(stringResource(R.string.computers_remove_message), style = NimbraTextStyle.Subhead.style) },
        confirmButton = {
            TextButton(onClick = {
                dismiss()
                confirm()
            }) {
                Text(stringResource(R.string.computers_remove), style = NimbraTextStyle.BodyMedium.style, color = colors.accentRose)
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel), style = NimbraTextStyle.Body.style, color = colors.accent)
            }
        },
    )
}
