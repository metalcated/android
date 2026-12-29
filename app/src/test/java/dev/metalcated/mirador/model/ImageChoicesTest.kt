package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.Authenticity
import dev.metalcated.mirador.core.BackupReview
import dev.metalcated.mirador.core.EncryptionState
import dev.metalcated.mirador.core.MailMessage
import dev.metalcated.mirador.core.MessageBin
import dev.metalcated.mirador.core.MessageSecurity
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.SecurityScheme
import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.OAuthConfig
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail
import dev.metalcated.mirador.model.FakeEngine.Companion.imap
import dev.metalcated.mirador.model.FakeEngine.Companion.message
import java.io.ByteArrayInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Remote images are held back unless asked for (iOS: ImageChoicesTests): the engine starts with
 * Load remote images on, which counts only once someone turned it on here, and each account has
 * a switch of its own. Both are in the backup.
 */
class ImageChoicesTest {
    /** An engine as one is before anyone chose: its Load remote images is on. */
    private fun engine(vararg accounts: Account = arrayOf(gmail, imap)): LookEngine = LookEngine.of(*accounts).apply {
        base.prefs = standardPreferences.copy(loadImages = true)
        backupReview = BackupReview(listOf(gmail.email, imap.email), emptyList(), emptyList())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun started(engine: LookEngine, scope: TestScope, settings: DeviceSettings = DeviceSettings()): AppModel {
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = AreaEngine.functions) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            device = Device(settings, ContactSource.None, FakeImages()),
        )
        model.start()
        model.loadReadingOptions()
        return model
    }

    private fun pictured(authenticity: Authenticity = Authenticity.PASS, bin: MessageBin? = null, own: Boolean = false) =
        message("m", html = "<img src=https://a/x>", authenticity = authenticity).copy(bin = bin, ownCopy = own)

    private fun AppModel.loads(message: MailMessage, account: String): Boolean =
        state.value.loadsImages(message, ThreadKey(account, "t1"), functions)

    private suspend fun AppModel.import(json: String, engine: LookEngine, engineSays: Boolean) {
        // The engine takes the file's preferences: the fake is told what they are.
        engine.base.prefs = engine.base.prefs.copy(loadImages = engineSays)
        assertNotNull(importSettingsBackup(reviewSettingsBackup("Mirador Settings.json") { ByteArrayInputStream(json.encodeToByteArray()) }!!))
    }

    // Load remote images

    @Test fun imagesNobodyAskedForAreTurnedOffOnce() = runTest {
        val engine = engine()
        val app = started(engine, this)
        assertFalse(app.state.value.preferences!!.loadImages)
        assertFalse(app.state.value.readingOptions.loadImages)
        assertFalse(app.loads(pictured(), "g1"))
        // The engine's own settings too, for a backup made of them.
        assertFalse(engine.base.prefs.loadImages)
    }

    @Test fun settingsThatCouldNotBeReadLoadNothingAndAreLeftAlone() = runTest {
        // The engine then starts over: no accounts, and Load remote images on.
        val engine = engine(accounts = emptyArray())
        val app = started(engine, this)
        assertFalse(app.state.value.preferences!!.loadImages)
        assertFalse(app.state.value.readingOptions.loadImages)
        assertFalse("setPreferences" in engine.base.calls)
    }

    @Test fun turnedOnItStaysOnUntilTurnedOff() = runTest {
        val engine = engine()
        val settings = DeviceSettings()
        val app = started(engine, this, settings)
        app.updatePreference { it.copy(loadImages = true) }
        // An open conversation follows at once.
        assertTrue(app.loads(pictured(), "g1"))

        val next = started(engine, this, settings)
        assertTrue(next.state.value.preferences!!.loadImages)
        assertTrue(next.loads(pictured(), "g1"))
        next.updatePreference { it.copy(loadImages = false) }
        assertFalse(next.loads(pictured(), "g1"))

        // Off, an engine that starts over does not turn it on again.
        engine.base.prefs = engine.base.prefs.copy(loadImages = true)
        val last = started(engine, this, settings)
        assertFalse(last.state.value.preferences!!.loadImages)
        assertFalse(last.state.value.readingOptions.loadImages)
    }

    @Test fun turnedOnButRefusedItStaysOff() = runTest {
        val engine = engine()
        val settings = DeviceSettings()
        val app = started(engine, this, settings)
        engine.base.fail("setPreferences", MiradorException.Failed("Disk full"))
        app.updatePreference { it.copy(loadImages = true) }
        assertNotNull(app.state.value.alert)
        assertFalse(app.state.value.preferences!!.loadImages)
        assertFalse(settings.imagesAsked)
        assertFalse(app.loads(pictured(), "g1"))
    }

    // Always load images in

    @Test fun anAccountsOwnSwitchLoadsItsMailAlone() = runTest {
        val engine = engine()
        val settings = DeviceSettings()
        val app = started(engine, this, settings)
        app.setLoadsImages("g1", true)
        assertTrue(app.loads(pictured(), "g1"))
        assertTrue(app.loads(pictured(authenticity = Authenticity.FAIL), "g1"))
        assertTrue(app.loads(pictured(own = true), "g1"))
        assertFalse(app.loads(pictured(), "i1"))
        assertFalse(app.state.value.preferences!!.loadImages)

        // Kept for the next launch, and turned off again.
        val next = started(engine, this, settings)
        assertEquals(setOf("g1"), next.state.value.imagesIn)
        assertTrue(next.loads(pictured(), "g1"))
        next.setLoadsImages("g1", false)
        assertFalse(next.loads(pictured(), "g1"))
        assertFalse(settings.loadsImages("g1"))
    }

    @Test fun spamTrashAndSmimeWaitWhateverTheAccountsSwitchSays() = runTest {
        val app = started(engine(), this)
        app.setLoadsImages("g1", true)
        assertFalse(app.loads(pictured(bin = MessageBin.SPAM), "g1"))
        assertFalse(app.loads(pictured(bin = MessageBin.TRASH), "g1"))
        val smime = MessageSecurity(SecurityScheme.SMIME, null, EncryptionState.DECRYPTED, signerKeyChanged = false)
        assertFalse(app.loads(pictured().copy(security = smime), "g1"))
    }

    @Test fun removingAnAccountForgetsItsSwitch() = runTest {
        val settings = DeviceSettings()
        val app = started(engine(), this, settings)
        app.setLoadsImages("g1", true)
        app.setLoadsImages("i1", true)
        app.removeAccountNow("g1")
        assertEquals(setOf("i1"), app.state.value.imagesIn)
        assertFalse(settings.loadsImages("g1"))
        assertTrue(settings.loadsImages("i1"))
    }

    // Backup

    @Test fun theSwitchesGoOutByAddressAndComeBack() = runTest {
        val from = started(engine(), this)
        from.setLoadsImages("i1", true)
        val bytes = from.makeSettingsBackup()!!.bytes.decodeToString()
        val part = Json.parseToJsonElement(bytes).jsonObject["app"]!!.jsonObject["images"]
        // As the Mac and the iPhone write it: none may change it alone.
        assertEquals(Json.parseToJsonElement("""{"accounts":{"ana@gmail.com":false,"ana@example.org":true}}"""), part)

        val engine = engine()
        val to = started(engine, this)
        to.setLoadsImages("g1", true)
        to.import(bytes, engine, engineSays = false)
        assertEquals(setOf("i1"), to.state.value.imagesIn)
    }

    @Test fun aFileSetsOnlyTheAccountsItNames() = runTest {
        val engine = engine()
        val app = started(engine, this)
        app.setLoadsImages("i1", true)
        app.import(
            """{"app":{"images":{"accounts":{" ANA@gmail.com":true,"someone@example.com":true,"ana@example.org":"no"}}}}""",
            engine, engineSays = false,
        )
        assertEquals(setOf("g1", "i1"), app.state.value.imagesIn)
    }

    @Test fun aFileFromBeforeNeverTurnsImagesOn() = runTest {
        val engine = engine()
        val settings = DeviceSettings()
        val app = started(engine, this, settings)
        val old = """{"preferences":{"load_images":true}}"""
        app.import(old, engine, engineSays = true)
        assertFalse(app.state.value.preferences!!.loadImages)
        assertFalse(app.state.value.readingOptions.loadImages)
        assertFalse(engine.base.prefs.loadImages)

        // On here already, it stays on; a file that says off turns it off.
        app.updatePreference { it.copy(loadImages = true) }
        app.import(old, engine, engineSays = true)
        assertTrue(app.state.value.preferences!!.loadImages)
        app.import("""{"preferences":{"load_images":false}}""", engine, engineSays = false)
        assertFalse(app.state.value.preferences!!.loadImages)
        assertFalse(settings.imagesAsked)
    }

    @Test fun aFileFromSinceTurnsImagesOnWhenItSaysSo() = runTest {
        val engine = engine()
        val settings = DeviceSettings()
        val app = started(engine, this, settings)
        app.import("""{"preferences":{"load_images":true},"app":{"images":{"accounts":{}}}}""", engine, engineSays = true)
        assertTrue(app.state.value.preferences!!.loadImages)
        assertTrue(app.state.value.readingOptions.loadImages)
        assertTrue(settings.imagesAsked)
    }
}
