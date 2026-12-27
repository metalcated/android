package com.riangle.nimbra.features.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.DnsAddressException
import com.riangle.nimbra.core.DnsServer
import com.riangle.nimbra.core.DnsServerCheck
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.MenuRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.NoticeRow
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.OWN_DNS
import com.riangle.nimbra.model.dnsAddress
import com.riangle.nimbra.model.dnsAddressChanged
import com.riangle.nimbra.model.dnsPicked
import com.riangle.nimbra.model.dnsServerName
import com.riangle.nimbra.model.dnsServers
import com.riangle.nimbra.model.dnsSettingsClosed
import com.riangle.nimbra.model.pickDnsServer
import com.riangle.nimbra.model.saveDnsAddress
import com.riangle.nimbra.model.setPreference

/**
 * Settings › Privacy & Security › Profile Pictures (iOS: EncryptedDnsSettings), as on the Mac:
 * whether the lookups behind senders' pictures go to a server over an encrypted connection, and
 * which one: a public one, or the person's own at an address they type. What is known of the one in
 * use is under it.
 */
@Composable
internal fun EncryptedDnsSettings(model: AppModel, state: AppState) {
    val preferences = state.preferences ?: return
    val servers = remember(model) { model.dnsServers }
    val isOwn = state.dnsPicked == OWN_DNS
    DisposableEffect(model) { onDispose { model.dnsSettingsClosed() } }

    SettingsHeader(stringResource(R.string.dns_header))
    GroupCard {
        ToggleRow(
            stringResource(R.string.encrypted_dns), preferences.secureDns, { on -> model.setPreference { it.copy(secureDns = on) } },
            icon = NimbraIcon.Lock, divider = false,
        )
        if (preferences.secureDns) {
            MenuRow(
                stringResource(R.string.dns_server), state.dnsPicked,
                servers.map { it.id to "${it.name} (${it.knownAs})" } + (OWN_DNS to stringResource(R.string.dns_custom)),
                { model.pickDnsServer(it) }, icon = NimbraIcon.Link,
                value = servers.firstOrNull { it.id == state.dnsPicked }?.name,
            )
            if (isOwn) AddressRows(model, state)
            Status(state, servers)
        }
    }
    GroupFootnote(
        listOfNotNull(
            stringResource(R.string.encrypted_dns_detail),
            when {
                !preferences.secureDns -> null
                isOwn -> stringResource(R.string.dns_address_detail)
                else -> stringResource(R.string.dns_server_detail)
            },
        ).joinToString(" "),
    )
}

/** The address of the person's own server, saved once it is one, and why it is not. */
@Composable
private fun AddressRows(model: AppModel, state: AppState) {
    val colors = NimbraTheme.colors
    val dns = state.settings.dns
    val kept = state.preferences?.dnsCustom.orEmpty()
    var address by rememberSaveable(kept) { mutableStateOf(kept) }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    LaunchedEffect(dns.isChoosing) { if (dns.isChoosing) field.requestFocus() }
    val save: () -> Unit = {
        focus.clearFocus()
        model.saveDnsAddress(address)
    }
    FieldRow(
        stringResource(R.string.dns_address), address,
        {
            address = it
            model.dnsAddressChanged()
        },
        divider = true, stacked = true, fieldModifier = Modifier.focusRequester(field), placeholder = stringResource(R.string.dns_address_example),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { save() }),
        // There is something to save: another address than the one in use.
        accessory = if (dns.isChoosing || address != kept) {
            {
                Text(
                    stringResource(R.string.save), style = NimbraTextStyle.BodyMedium.style, color = colors.accent,
                    modifier = Modifier.clickable(role = Role.Button, onClick = save).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                )
            }
        } else {
            null
        },
    )
    dns.refusal?.let { NoticeRow(NimbraIcon.Alert, colors.accentRose, stringResource(it.words), divider = true) }
}

/** What is known of the server asked. */
@Composable
private fun Status(state: AppState, servers: List<DnsServer>) {
    val colors = NimbraTheme.colors
    val dns = state.settings.dns
    val name = state.dnsServerName(servers)
    if (dns.isChoosing) {
        NoticeRow(NimbraIcon.Info, colors.textTertiary, stringResource(R.string.dns_not_saved, name), divider = true)
        return
    }
    if (dns.asked == null) return
    val problem = when (dns.answer) {
        null -> {
            NoticeRow(NimbraIcon.Loader, colors.accent, stringResource(R.string.dns_asking, name), divider = true, spins = true)
            return
        }
        DnsServerCheck.ANSWERS -> {
            NoticeRow(NimbraIcon.Check, colors.accentMint, stringResource(R.string.dns_answers, name), divider = true)
            return
        }
        DnsServerCheck.UNREACHABLE -> R.string.dns_unreachable
        DnsServerCheck.BAD_CERTIFICATE -> R.string.dns_certificate
        DnsServerCheck.NOT_DNS ->
            if (state.dnsPicked == OWN_DNS && state.dnsAddress(servers).startsWith("https:")) R.string.dns_no_answer_https else R.string.dns_no_answer
    }
    NoticeRow(NimbraIcon.Alert, colors.accentAmber, stringResource(problem, name), divider = true)
}

private val DnsAddressException.words: Int
    get() = when (this) {
        is DnsAddressException.Empty -> R.string.dns_address_empty
        is DnsAddressException.NotEncrypted -> R.string.dns_address_plain
        is DnsAddressException.NotSupported -> R.string.dns_address_unsupported
        is DnsAddressException.Invalid -> R.string.dns_address_invalid
    }
