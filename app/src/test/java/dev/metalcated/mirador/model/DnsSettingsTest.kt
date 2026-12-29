package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.DnsAddressException
import dev.metalcated.mirador.core.DnsServerCheck
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.OAuthConfig
import dev.metalcated.mirador.model.FakeEngine.Companion.imap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings › Privacy & Security › Profile Pictures: which server answers the lookups (iOS: DnsSettingsTests). */
class DnsSettingsTest {
    private val functions = FakeFunctions()

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun TestScope.opened(engine: FakeEngine = FakeEngine(listOf(imap))): AppModel {
        engine.prefs = engine.prefs.copy(secureDns = true, dnsServer = "cloudflare", dnsCustom = "")
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = functions) },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )
        model.start()
        model.loadPreferences()
        return model
    }

    private val AppModel.dns get() = state.value.settings.dns
    private val AppModel.kept get() = state.value.preferences!!.let { it.dnsServer to it.dnsCustom }
    private val AppModel.serverName get() = state.value.dnsServerName(dnsServers)

    @Test fun lookingAtThePageAsksNothing() = runTest {
        val app = opened()
        assertEquals("cloudflare", app.state.value.dnsPicked)
        assertEquals("Cloudflare", app.serverName)
        assertEquals(emptyList<String>(), functions.dnsChecked)
        assertEquals(DnsState(), app.dns)
    }

    @Test fun aServerPickedIsKeptAndAskedOnce() = runTest {
        val engine = FakeEngine(listOf(imap))
        val app = opened(engine)
        app.pickDnsServer("quad9")
        assertEquals("quad9", engine.prefs.dnsServer)
        assertEquals("quad9", app.state.value.dnsPicked)
        assertEquals("Quad9", app.serverName)
        assertEquals(listOf("tls://dns.quad9.net"), functions.dnsChecked)
        assertEquals(DnsServerCheck.ANSWERS, app.dns.answer)
        // Closed and opened again, it says nothing it has not asked now.
        app.dnsSettingsClosed()
        assertEquals(DnsState(), app.dns)
    }

    @Test fun oneThatDoesNotAnswerStaysPicked() = runTest {
        val app = opened()
        functions.dnsCheck = DnsServerCheck.UNREACHABLE
        app.pickDnsServer("quad9")
        assertEquals(DnsServerCheck.UNREACHABLE, app.dns.answer)
        assertEquals("quad9", app.kept.first)
    }

    @Test fun onesOwnWithoutAnAddressKeepsTheOneBefore() = runTest {
        val app = opened()
        app.pickDnsServer("quad9")
        functions.dnsChecked.clear()
        app.pickDnsServer(OWN_DNS)
        assertTrue(app.dns.isChoosing)
        assertEquals(OWN_DNS, app.state.value.dnsPicked)
        assertEquals("Quad9", app.serverName)
        assertEquals("quad9" to "", app.kept)
        assertEquals(emptyList<String>(), functions.dnsChecked)
        // Another picked after all.
        app.pickDnsServer("google")
        assertFalse(app.dns.isChoosing)
        assertEquals("Google", app.serverName)
    }

    @Test fun anAddressSavedIsAskedFromThenOn() = runTest {
        val app = opened()
        app.pickDnsServer(OWN_DNS)
        app.saveDnsAddress("  dns.example.com/q ")
        assertEquals("custom" to "https://dns.example.com/q", app.kept)
        assertFalse(app.dns.isChoosing)
        assertEquals("dns.example.com", app.serverName)
        assertEquals(listOf("https://dns.example.com/q"), functions.dnsChecked)

        // Kept while another is picked, and asked at once when picked again.
        app.pickDnsServer("quad9")
        assertEquals("quad9" to "https://dns.example.com/q", app.kept)
        functions.dnsChecked.clear()
        app.pickDnsServer(OWN_DNS)
        assertFalse(app.dns.isChoosing)
        assertEquals("custom", app.kept.first)
        assertEquals(listOf("https://dns.example.com/q"), functions.dnsChecked)
    }

    @Test fun anAddressThatCannotBeUsedIsNotSaved() = runTest {
        val app = opened()
        app.pickDnsServer(OWN_DNS)
        for ((typed, why) in listOf(
            "" to DnsAddressException.Empty::class,
            "http://dns.example.com" to DnsAddressException.NotEncrypted::class,
            "quic://dns.example.com" to DnsAddressException.NotSupported::class,
            "https://" to DnsAddressException.Invalid::class,
        )) {
            app.saveDnsAddress(typed)
            assertEquals(why, app.dns.refusal!!::class)
            assertTrue(app.dns.isChoosing)
            assertEquals("cloudflare" to "", app.kept)
        }
        assertEquals(emptyList<String>(), functions.dnsChecked)
        assertNull(app.state.value.alert)
        // Typing again takes the refusal away.
        app.dnsAddressChanged()
        assertNull(app.dns.refusal)
    }

    @Test fun aChangeTheEngineRefusesIsPutBack() = runTest {
        val engine = FakeEngine(listOf(imap))
        val app = opened(engine)
        engine.fail("setPreferences", MiradorException.Offline())
        app.pickDnsServer("quad9")
        assertEquals("cloudflare" to "", app.kept)
        engine.fail("setPreferences", MiradorException.Offline())
        app.pickDnsServer(OWN_DNS)
        app.saveDnsAddress("https://dns.example.com")
        assertEquals("cloudflare" to "", app.kept)
        // Still choosing: what was typed is there to be saved again.
        assertTrue(app.dns.isChoosing)
        assertEquals(emptyList<String>(), functions.dnsChecked)
    }
}
