package dev.metalcated.mirador.model

import dev.metalcated.mirador.core.LinkedMessage
import dev.metalcated.mirador.core.MailThread
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.ThreadRow
import dev.metalcated.mirador.engine.MailEngine
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail
import dev.metalcated.mirador.model.FakeEngine.Companion.gmail2
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Links to an email (`mirador://message/…`): opened, never acted on, and copied. */
@OptIn(ExperimentalCoroutinesApi::class)
class LinksTest {
    private class Linked(val base: FakeEngine) : MailEngine by base {
        val found = mutableMapOf<String, LinkedMessage>()
        val asked = mutableListOf<String>()
        var failure: MiradorException? = null

        override fun findLinkedMessage(messageId: String): LinkedMessage? {
            asked += messageId
            failure?.let { throw it }
            return found[messageId]
        }

        override fun threadSummary(accountId: String, threadId: String): ThreadRow = FakeEngine.row(threadId).copy(subject = "Lunch")
    }

    private val link = "mirador://message/a@x.test"

    @Test fun aLinkOpensItsConversationAndChangesNothing() = runTest {
        val engine = Linked(FakeEngine(listOf(gmail, gmail2)))
        engine.found["<a@x.test>"] = LinkedMessage("g2", "t9")
        val model = FakeEngine.model(engine, this)
        // The tap that starts the app waits for it to be open.
        model.openMessageLink(link)
        assertTrue(engine.asked.isEmpty())
        model.start()
        advanceUntilIdle()
        val key = ThreadKey("g2", "t9")
        assertEquals(key, model.state.value.notifications.notifiedThread)
        assertEquals("Lunch", model.state.value.thread(key)?.subject)
        assertEquals("g2", model.state.value.thread(key)?.accountId)
        assertNull(model.state.value.toast)
        assertFalse(engine.base.calls.any { it.startsWith("act") || it.startsWith("apply") })
    }

    @Test fun aLinkNoAccountHasSaysSo() = runTest {
        val model = FakeEngine.model(Linked(FakeEngine(listOf(gmail))), this)
        model.start()
        model.openMessageLink(link)
        runCurrentAll()
        assertEquals(Toast.What.LinkNotFound, model.state.value.toast?.what)
        assertNull(model.state.value.notifications.notifiedThread)
    }

    @Test fun aNewerVersionsLinkIsNotLookedFor() = runTest {
        val engine = Linked(FakeEngine(listOf(gmail)))
        val model = FakeEngine.model(engine, this)
        model.start()
        model.openMessageLink("mirador://archive/a@x.test")
        runCurrentAll()
        assertEquals(Toast.What.LinkNotUnderstood, model.state.value.toast?.what)
        assertTrue(engine.asked.isEmpty())
    }

    @Test fun offlineIsNotTheSameAsNotFound() = runTest {
        val engine = Linked(FakeEngine(listOf(gmail)))
        val model = FakeEngine.model(engine, this)
        model.start()
        engine.failure = MiradorException.Offline()
        model.openMessageLink(link)
        runCurrentAll()
        assertEquals(MailError.Offline, model.state.value.alert)
        assertNull(model.state.value.toast)
    }

    @Test fun onlyMiradorsOwnSchemeIsItsLink() {
        assertTrue(isMiradorLink("mirador://message/a"))
        assertTrue(isMiradorLink("MIRADOR:anything"))
        for (other in listOf("https://mirador.example", "mirador", "mirador-sig:a", "mirador-image:https://x", "mailto:mirador:a")) {
            assertFalse(other, isMiradorLink(other))
        }
    }

    @Test fun theLinkCopiedIsTheLatestMessagesThatHasOne() = runTest {
        val base = FakeEngine(listOf(gmail))
        base.cached[ListingKey("g1", Mailbox.Inbox)] = listOf(FakeEngine.row("t1"))
        base.threads["t1"] = MailThread(
            "t1", listOf(FakeEngine.message("one@x.test"), FakeEngine.message("two@x.test"), FakeEngine.message("")),
        )
        val model = FakeEngine.model(base, this)
        model.start()
        assertEquals("mirador://message/two@x.test", model.messageLink(ThreadKey("g1", "t1")))
    }

    private fun kotlinx.coroutines.test.TestScope.runCurrentAll() = testScheduler.runCurrent()
}
