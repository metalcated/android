package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.background.MailNotification
import dev.metalcated.mirador.background.NoteText
import dev.metalcated.mirador.background.NotificationId
import dev.metalcated.mirador.core.Alias
import dev.metalcated.mirador.core.DraftMessage
import dev.metalcated.mirador.core.MessageProtection
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.Person
import dev.metalcated.mirador.core.ProtectionProblem
import dev.metalcated.mirador.core.ScheduledSend
import dev.metalcated.mirador.core.SecurityScheme
import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.engine.NetworkPath
import dev.metalcated.mirador.engine.OAuthConfig
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Send later that cannot be protected when it is due: said once, shown nowhere outside the app, and never sent with less. */
@OptIn(ExperimentalCoroutinesApi::class)
class HeldSendsTest {
    private val now = 1_800_000_000_000
    private val secret = "Merger on Friday"
    private val ana = "ana@example.com"
    private val encrypted = MessageProtection(sign = false, encrypt = true, scheme = SecurityScheme.OPEN_PGP)
    private val missing = ProtectionProblem.MissingKeys(SecurityScheme.OPEN_PGP, listOf(ana))
    private val notifier = FakeNotifier().apply { status = dev.metalcated.mirador.background.NotificationPermission.Allowed }
    private val note = NotificationId.heldSend("g1", "d1")

    private fun engine(protection: MessageProtection? = encrypted, atMs: Long = now - 1_000): ComposeEngine {
        val base = FakeEngine(listOf(gmail))
        base.problem = { if (it.protection?.encrypt == true) missing else null }
        return ComposeEngine(base) { now }.apply {
            scheduled += ScheduledSend("d1", atMs, secret)
            draft = DraftMessage("d1", "t1", ana, "", "", secret, "Body", null, "<div>Body</div>", emptyList(), null, null, protection)
        }
    }

    private fun TestScope.model(engine: ComposeEngine) = AppModel(
        open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, sleep = {}, functions = FakeFunctions()) },
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        upkeep = Upkeep(notifier, dev.metalcated.mirador.background.NotificationStore(), FakeScheduler(), now = { now }, sleep = { kotlinx.coroutines.delay(it) }, network = NetworkPath.Always),
    )

    private suspend fun TestScope.held(engine: ComposeEngine, inBackground: Boolean = false): AppModel {
        val model = model(engine)
        model.start()
        model.catchUpOutbox(inBackground)
        return model
    }

    @Test fun whichMessageAndWhyIsSaidInTheApp() = runTest {
        val engine = engine()
        val model = held(engine)
        val held = model.state.value.heldSends.single()
        assertEquals(secret, held.subject)
        assertEquals(MailError.Protection(missing).words, held.why)
        assertTrue("in front, the app says it itself", notifier.shown.isEmpty())
        // Still waiting, as it asked to go.
        assertEquals("d1", engine.scheduled.single().draftId)
        assertTrue(engine.queued.isEmpty())
    }

    @Test fun theNotificationSaysNothingOfTheMessage() = runTest {
        val model = held(engine(), inBackground = true)
        val shown = notifier.shown.single()
        assertEquals(MailNotification.heldSend("g1", "d1", sound = shown.sound), shown)
        assertEquals(NoteText.HeldSend, shown.title)
        assertEquals(NoteText.HeldSendWhy, shown.body)
        for (leak in listOf(secret, ana, "Body")) assertFalse(leak, leak in shown.toString())
        assertNull(shown.thread)
        // Once, however often it is tried again.
        model.catchUpOutbox(inBackground = true)
        assertEquals(1, notifier.shown.size)
        assertFalse(model.upkeep.store.notifiedHeldSends.any { secret in it })
    }

    @Test fun notNowIsNotAskedAgainUntilItsTimeChanges() = runTest {
        val engine = engine()
        val model = held(engine)
        model.leaveHeldSend(model.state.value.heldSends.single())
        model.catchUpOutbox()
        assertTrue(model.state.value.heldSends.isEmpty())
        engine.scheduled[0] = ScheduledSend("d1", now - 500, secret)
        model.catchUpOutbox()
        assertEquals(1, model.state.value.heldSends.size)
    }

    @Test fun openTakesItOffSendLaterFirstAndSaysWhatIsMissing() = runTest {
        val engine = engine()
        val model = held(engine)
        engine.base.calls.clear()
        model.openHeldSend(model.state.value.heldSends.single())
        advanceUntilIdle()
        val composer = model.state.value.composer!!
        assertTrue(engine.scheduled.isEmpty())
        assertEquals(encrypted, composer.protection)
        assertEquals(missing, composer.block?.problem)
        assertTrue(model.state.value.heldSends.isEmpty())
        model.send(composer)
        advanceUntilIdle()
        assertTrue("never with less", engine.queued.isEmpty())
    }

    // The From it is sent from

    @Test fun aMessageFromAnAliasIsCheckedForThatAlias() = runTest {
        val alias = Alias("sales@example.com", "Ana, Sales", false)
        // Another case is the same alias; one not known here goes as the draft has it.
        for ((saved, asked) in listOf(
            Person("Sales", "Sales@example.com") to Person("Ana, Sales", "sales@example.com"),
            Person("Old", "old@example.com") to Person("Old", "old@example.com"),
        )) {
            val engine = engine()
            engine.base.accountList = listOf(gmail.copy(aliases = listOf(alias)))
            engine.draft = engine.draft!!.copy(from = saved)
            val froms = mutableListOf<Person?>()
            // The account's key is for its own address only.
            engine.base.problem = { message ->
                froms += message.from
                message.from?.let { ProtectionProblem.NotForAddress(SecurityScheme.OPEN_PGP, it.address) }
            }
            val held = held(engine).state.value.heldSends.single()
            assertEquals(listOf<Person?>(asked), froms)
            assertEquals(ProtectionProblem.NotForAddress(SecurityScheme.OPEN_PGP, asked.address), held.problem)
        }
    }

    @Test fun aMessageFromTheAccountItselfIsCheckedAsItsOwn() = runTest {
        for (from in listOf(null, Person("Ana", gmail.email.uppercase()))) {
            val engine = engine()
            engine.draft = engine.draft!!.copy(from = from)
            val froms = mutableListOf<Person?>()
            engine.base.problem = { froms += it.from; missing }
            held(engine)
            assertEquals(listOf<Person?>(null), froms)
        }
    }

    // Sent or opened, never both, whichever model sends

    /**
     * Runs [work] as far as it goes while an engine call is out: on a thread of its own, as
     * coroutines started from inside the call would wait for it to end by themselves.
     */
    private fun meanwhile(work: () -> Unit) {
        val thread = Thread(work).apply { start() }
        thread.join(10_000)
        assertFalse("it waits without blocking", thread.isAlive)
    }

    @Test fun openWhileItIsBeingSentWaitsAndDoesNotOpenIt() = runTest {
        val engine = engine()
        val model = held(engine)
        val background = model(engine).also { it.start() }
        val held = model.state.value.heldSends.single()
        // A key was just added: the background's catch-up sends it, and Open is tapped meanwhile.
        engine.sendsDue = true
        engine.base.calls.clear()
        engine.whileSendingDue = { meanwhile { model.openHeldSend(held) } }
        background.catchUpOutbox(inBackground = true)
        advanceUntilIdle()
        assertEquals(listOf("d1"), engine.sentDue)
        assertNull(model.state.value.composer)
        assertTrue(model.state.value.heldSends.isEmpty())
        assertTrue(model.state.value.scheduledSends["g1"].orEmpty().isEmpty())
        assertFalse("cancelScheduled d1" in engine.base.calls)
        assertNull(model.state.value.alert)
    }

    @Test fun aCatchUpWhileItIsBeingOpenedDoesNotSendIt() = runTest {
        val engine = engine()
        val model = held(engine)
        val background = model(engine).also { it.start() }
        engine.sendsDue = true
        engine.whileReadingDraft = { meanwhile { background.work.launch { background.catchUpOutbox(inBackground = true) } } }
        engine.base.calls.clear()
        model.openHeldSend(model.state.value.heldSends.single())
        advanceUntilIdle()
        assertNotNull(model.state.value.composer)
        assertTrue(engine.sentDue.isEmpty())
        val order = engine.base.calls.filter { it == "cancelScheduled d1" || it == "sendDue g1" }
        assertEquals(listOf("cancelScheduled d1", "sendDue g1"), order)
    }

    @Test fun openThatFailsLeavesItScheduledAndSaid() = runTest {
        for (failing in listOf("draft", "cancelScheduled")) {
            val engine = engine()
            val model = held(engine)
            engine.fail(failing, MiradorException.Offline())
            model.openHeldSend(model.state.value.heldSends.single())
            advanceUntilIdle()
            assertNull(failing, model.state.value.composer)
            assertEquals(failing, 1, model.state.value.heldSends.size)
            assertEquals(failing, 1, engine.scheduled.size)
        }
    }

    @Test fun itsNotificationOpensToItAndGoesOnceAnswered() = runTest {
        val model = held(engine(), inBackground = true)
        model.leaveHeldSend(model.state.value.heldSends.single())
        assertFalse(note in notifier.delivered)
        // Tapped after all: it is said again.
        model.openNotification(note, "")
        advanceUntilIdle()
        assertEquals("d1", model.state.value.heldSends.single().draftId)
        assertNull(model.state.value.notifications.notifiedThread)
    }

    @Test fun sentAfterAllItIsForgottenEverywhere() = runTest {
        val engine = engine()
        val model = held(engine, inBackground = true)
        engine.scheduled.clear()
        model.catchUpOutbox()
        assertTrue(model.state.value.heldSends.isEmpty())
        assertFalse(note in notifier.delivered)
        assertTrue(model.upkeep.store.notifiedHeldSends.isEmpty())
    }

    @Test fun aDraftThisPhoneCannotReadIsSaidAndNotOpened() = runTest {
        val engine = engine()
        engine.fail("draft", MiradorException.Failed("That draft could not be read."))
        val held = held(engine).state.value.heldSends.single()
        assertNull(held.problem)
        assertEquals(Words.Resource(R.string.held_send_unreadable), held.why)
    }

    @Test fun offlineOrAProtectedMessageThatCanGoIsNotHeld() = runTest {
        val offline = engine().apply { fail("draft", MiradorException.Offline()) }
        assertTrue(held(offline).state.value.heldSends.isEmpty())
        val able = engine().apply { base.problem = { null } }
        assertTrue(held(able).state.value.heldSends.isEmpty())
        assertTrue(held(engine(protection = null)).state.value.heldSends.isEmpty())
        val ahead = held(engine(atMs = now + 60_000))
        assertTrue(ahead.state.value.heldSends.isEmpty())
    }

    @Test fun anAccountTurnedOffTakesItsOwnAway() = runTest {
        val model = held(engine(), inBackground = true)
        assertNotNull(model.state.value.heldSends.firstOrNull())
        model.forgetHeldSends("g1")
        assertTrue(model.state.value.heldSends.isEmpty())
        assertFalse(note in notifier.delivered)
    }

    @Test fun aHeldSendsIdIsNoThreads() {
        assertNull(NotificationId.parse(note))
        assertEquals("g1", NotificationId.heldSendAccount(note))
        for (other in listOf("send:", "send:g1", "send:g1:", "acct:g1:t1", "")) assertNull(other, NotificationId.heldSendAccount(other))
    }
}
