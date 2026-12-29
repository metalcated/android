package dev.metalcated.mirador.engine

import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.model.SampleEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration

class EngineHostTest {
    private val waited = mutableListOf<Duration>()
    private val host = EngineHost(SampleEngine(), OAuthConfig.make("", "", "x"), Dispatchers.Unconfined) { waited += it }

    @Test fun triesABusyCallAgain() = runTest {
        var tries = 0
        val answer = host.call { if (++tries < 3) throw MiradorException.Busy() else "done" }
        assertEquals("done", answer)
        assertEquals(EngineHost.busyWaits.take(2), waited)
    }

    @Test fun givesUpAfterTheLastWait() = runTest {
        try {
            host.call<Unit> { throw MiradorException.Busy() }
            fail("expected Busy")
        } catch (error: MailError) {
            assertEquals(MailError.Busy, error)
        }
        assertEquals(EngineHost.busyWaits, waited)
    }

    @Test fun mapsOtherErrorsAtOnce() = runTest {
        try {
            host.call<Unit> { throw MiradorException.Offline() }
            fail("expected Offline")
        } catch (error: MailError) {
            assertEquals(MailError.Offline, error)
        }
        assertEquals(emptyList<Duration>(), waited)
    }
}
