package dev.metalcated.mirador.features.settings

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
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.DnsAddressException
import dev.metalcated.mirador.core.DnsServer
import dev.metalcated.mirador.core.DnsServerCheck
import dev.metalcated.mirador.design.FieldRow
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.MenuRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.NoticeRow
import dev.metalcated.mirador.design.ToggleRow
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.OWN_DNS
import dev.metalcated.mirador.model.dnsAddress
import dev.metalcated.mirador.model.dnsAddressChanged
import dev.metalcated.mirador.model.dnsPicked
import dev.metalcated.mirador.model.dnsServerName
import dev.metalcated.mirador.model.dnsServers
import dev.metalcated.mirador.model.dnsSettingsClosed
import dev.metalcated.mirador.model.pickDnsServer
import dev.metalcated.mirador.model.saveDnsAddress
import dev.metalcated.mirador.model.setPreference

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
            icon = MiradorIcon.Lock, divider = false,
        )
        if (preferences.secureDns) {
            MenuRow(
                stringResource(R.string.dns_server), state.dnsPicked,
                servers.map { it.id to "${it.name} (${it.knownAs})" } + (OWN_DNS to stringResource(R.string.dns_custom)),
                { model.pickDnsServer(it) }, icon = MiradorIcon.Link,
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
    val colors = MiradorTheme.colors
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
                    stringResource(R.string.save), style = MiradorTextStyle.BodyMedium.style, color = colors.accent,
                    modifier = Modifier.clickable(role = Role.Button, onClick = save).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                )
            }
        } else {
            null
        },
    )
    dns.refusal?.let { NoticeRow(MiradorIcon.Alert, colors.accentRose, stringResource(it.words), divider = true) }
}

/** What is known of the server asked. */
@Composable
private fun Status(state: AppState, servers: List<DnsServer>) {
    val colors = MiradorTheme.colors
    val dns = state.settings.dns
    val name = state.dnsServerName(servers)
    if (dns.isChoosing) {
        NoticeRow(MiradorIcon.Info, colors.textTertiary, stringResource(R.string.dns_not_saved, name), divider = true)
        return
    }
    if (dns.asked == null) return
    val problem = when (dns.answer) {
        null -> {
            NoticeRow(MiradorIcon.Loader, colors.accent, stringResource(R.string.dns_asking, name), divider = true, spins = true)
            return
        }
        DnsServerCheck.ANSWERS -> {
            NoticeRow(MiradorIcon.Check, colors.accentMint, stringResource(R.string.dns_answers, name), divider = true)
            return
        }
        DnsServerCheck.UNREACHABLE -> R.string.dns_unreachable
        DnsServerCheck.BAD_CERTIFICATE -> R.string.dns_certificate
        DnsServerCheck.NOT_DNS ->
            if (state.dnsPicked == OWN_DNS && state.dnsAddress(servers).startsWith("https:")) R.string.dns_no_answer_https else R.string.dns_no_answer
    }
    NoticeRow(MiradorIcon.Alert, colors.accentAmber, stringResource(problem, name), divider = true)
}

private val DnsAddressException.words: Int
    get() = when (this) {
        is DnsAddressException.Empty -> R.string.dns_address_empty
        is DnsAddressException.NotEncrypted -> R.string.dns_address_plain
        is DnsAddressException.NotSupported -> R.string.dns_address_unsupported
        is DnsAddressException.Invalid -> R.string.dns_address_invalid
    }
