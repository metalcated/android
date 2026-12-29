package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.DnsAddressException
import dev.metalcated.mirador.core.DnsServer
import dev.metalcated.mirador.core.DnsServerCheck
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URI

// Which server answers the lookups behind senders' pictures (iOS: AppModel+Dns.swift). A pick is
// in use at once, then asked whether it answers from here, because while it does not no new
// picture is found.

/** `Preferences.dnsServer` for one of the person's own. */
const val OWN_DNS = "custom"

/**
 * What Settings › Privacy & Security › Profile Pictures shows beyond the preferences: the server a
 * person is picking, and whether the one in use answers.
 */
data class DnsState(
    /** Custom was picked with no address saved yet: the server before is still asked. */
    val isChoosing: Boolean = false,
    /** Why the address typed was not saved. */
    val refusal: DnsAddressException? = null,
    /** The address asked whether it answers, and what came of it; null while it is being asked. */
    val asked: String? = null,
    val answer: DnsServerCheck? = null,
)

/** The public servers to list, before one of the person's own. */
internal val AppModel.dnsServers: List<DnsServer> get() = host?.functions?.dnsServers().orEmpty()

/** The id shown as picked. */
val AppState.dnsPicked: String get() = if (settings.dns.isChoosing) OWN_DNS else preferences?.dnsServer.orEmpty()

/** Where the server in use is asked. */
internal fun AppState.dnsAddress(servers: List<DnsServer>): String =
    if (preferences?.dnsServer == OWN_DNS) preferences.dnsCustom else servers.firstOrNull { it.id == preferences?.dnsServer }?.address.orEmpty()

/**
 * What the server in use is called: its name, or its host alone, as the rest of an address may be
 * someone's id there.
 */
internal fun AppState.dnsServerName(servers: List<DnsServer>): String {
    if (preferences?.dnsServer != OWN_DNS) return (servers.firstOrNull { it.id == preferences?.dnsServer } ?: servers.firstOrNull())?.name.orEmpty()
    val address = preferences.dnsCustom
    return runCatching { URI(address).host }.getOrNull() ?: address
}

/**
 * A server picked in the list. The person's own is asked at once when an address was saved before,
 * and otherwise once one is.
 */
fun AppModel.pickDnsServer(id: String) {
    val isChoosing = id == OWN_DNS && _state.value.preferences?.dnsCustom.isNullOrEmpty()
    updateDns { it.copy(isChoosing = isChoosing, refusal = null) }
    if (isChoosing) return
    work.launch {
        updatePreference { it.copy(dnsServer = id) }
        if (_state.value.preferences?.dnsServer == id) checkDnsServer()
    }
}

/** The address typed is asked from now on, or why it cannot be. */
fun AppModel.saveDnsAddress(typed: String) {
    val functions = host?.functions ?: return
    val address = try {
        functions.dnsServerAddress(typed)
    } catch (refusal: DnsAddressException) {
        updateDns { it.copy(refusal = refusal) }
        return
    }
    updateDns { it.copy(refusal = null) }
    work.launch {
        updatePreference { it.copy(dnsServer = OWN_DNS, dnsCustom = address) }
        // Not kept: the alert says why, and what was typed stays.
        val kept = _state.value.preferences
        if (kept?.dnsServer != OWN_DNS || kept.dnsCustom != address) return@launch
        updateDns { it.copy(isChoosing = false) }
        checkDnsServer()
    }
}

/** Something else is typed: why the last was refused is no longer so. */
fun AppModel.dnsAddressChanged() {
    if (_state.value.settings.dns.refusal != null) updateDns { it.copy(refusal = null) }
}

/** The page closed: the next time, it says only what it asks then. */
fun AppModel.dnsSettingsClosed() = updateDns { DnsState() }

/** Asks the server now in use whether it answers. */
private suspend fun AppModel.checkDnsServer() {
    val functions = host?.functions ?: return
    val address = _state.value.dnsAddress(dnsServers)
    updateDns { it.copy(asked = address, answer = null) }
    val answer = engine(null) { functions.checkDnsServer(address) }
    // Another was picked meanwhile: its own answer is on the way.
    if (_state.value.settings.dns.asked != address) return
    updateDns { it.copy(asked = address.takeIf { answer != null }, answer = answer) }
    // Pictures the server before could not find are looked for again.
    if (answer == DnsServerCheck.ANSWERS) pictures.sourcesChanged(_state.value.settings.avatarSources)
}

private fun AppModel.updateDns(change: (DnsState) -> DnsState) =
    _state.update { it.copy(settings = it.settings.copy(dns = change(it.settings.dns))) }
