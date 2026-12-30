package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AskingComputer
import dev.metalcated.mirador.core.ComputerSetup
import dev.metalcated.mirador.core.ForComputer
import dev.metalcated.mirador.core.NoHandle
import dev.metalcated.mirador.core.PhoneSetupException
import dev.metalcated.mirador.engine.EngineFunctions
import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.MailEngine
import dev.metalcated.mirador.engine.OAuthConfig
import dev.metalcated.mirador.model.Fixture.gmail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val office = AskingComputer("Office PC", "482 913")

private fun item(id: String, calendar: Boolean = false, there: Boolean = false, again: Boolean = false, with: String? = null) =
    ForComputer(id, "$id@example.org", calendar, there, signsInAgain = again, withAccount = with)

/** A computer that shows a code and waits for accounts, until the test closes it. */
private class FakeAskingComputer(private val error: PhoneSetupException? = null) : ComputerSetup(NoHandle) {
    var code: String? = null
    var asker: String? = null
    var isWaiting = true
    var isCancelled = false

    /** What happens while it is connected to. */
    var whileConnecting: () -> Unit = {}

    override fun connect(code: String, deviceName: String): AskingComputer {
        this.code = code
        asker = deviceName
        whileConnecting()
        error?.let { throw it }
        return office
    }

    override fun isOpen() = isWaiting && !isCancelled
    override fun cancel() {
        isCancelled = true
    }
}

/** An engine that gives [offered], and hears [given] of it. */
private class GivingEngine(private val offered: List<ForComputer>, look: LookEngine) : MailEngine by look {
    val calls = mutableListOf<List<String>>()
    var given: () -> Boolean = { true }

    override fun offeredToComputer(setup: ComputerSetup) = offered

    override fun giveToComputer(setup: ComputerSetup, ids: List<String>): Boolean {
        calls += ids
        return given()
    }
}

/**
 * Set up a computer: a code seen, the number shown, what is switched on sent, and every way it
 * comes to nothing, on the fake engine and a computer made here (iOS: ComputerHandoverTests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComputerHandoverTest {
    private val code = "mirador-setup:4:" + "A".repeat(43) + ":9:192.168.1.20"

    private fun engine(vararg offered: ForComputer) = GivingEngine(offered.toList(), LookEngine(AreaEngine(FakeEngine(listOf(gmail)))))

    /** A model over [engine] that meets [computers], one a scan. */
    private fun TestScope.model(engine: GivingEngine, vararg computers: FakeAskingComputer): AppModel {
        val next = computers.toMutableList()
        val functions = object : EngineFunctions by FakeFunctions() {
            override fun isPhoneSetupCode(text: String) = text.startsWith("mirador-setup:")
            override fun isComputerRequestCode(text: String) = text.startsWith("mirador-setup:4:")
            override fun computerSetup() = next.removeAt(0)
        }
        return AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = functions) },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        ).also { it.start() }
    }

    private val AppModel.step get() = state.value.computerHandover
    private val AppModel.asking get() = step as ComputerHandover.Asking

    @Test fun whatIsSwitchedOnGoesOnceTheNumberWasCompared() = runTest {
        val engine = engine(item("ana"), item("ben", again = true), item("here", there = true), item("family", calendar = true))
        val computer = FakeAskingComputer()
        val model = model(engine, computer)
        // Any other code is passed over.
        model.sawComputerWithoutAccounts("https://mirador.example", "Moto")
        assertEquals(ComputerHandover.Looking, model.step)

        computer.whileConnecting = { assertEquals(ComputerHandover.Connecting, model.step) }
        model.sawComputerWithoutAccounts(code, "Moto")
        assertEquals(code, computer.code)
        assertEquals("Moto", computer.asker)
        assertEquals(office, model.asking.computer)
        // All that is not there yet is switched on, and nothing went.
        assertEquals(listOf("ana", "ben", "family"), model.asking.going.map { it.id })
        assertFalse(model.asking.hasNothingNew)
        assertTrue(engine.calls.isEmpty())

        model.pickForComputer(model.asking.offered[0], false)
        engine.given = {
            // Nothing changes on its way.
            assertTrue(model.asking.isSending)
            model.pickForComputer(model.asking.offered[0], true)
            model.giveToComputer()
            true
        }
        model.giveToComputer()
        assertEquals(listOf(listOf("ben", "family")), engine.calls)
        assertEquals(ComputerHandover.Sent(office, hasThem = true, signInAgain = listOf("ben@example.org")), model.step)
        assertTrue(computer.uniffiIsDestroyed)
        assertFalse(computer.isCancelled)
        // The wait for an answer is over with it.
        advanceTimeBy(5_000)
        assertTrue(model.step is ComputerHandover.Sent)
        model.stopComputerHandover()
        assertEquals(ComputerHandover.Looking, model.step)
    }

    @Test fun aCalendarGoesOnlyWithTheMailAccountItSignsInWith() = runTest {
        val model = model(
            engine(
                item("ana"), item("here", there = true),
                item("ana-calendar", calendar = true, with = "ana"), item("here-calendar", calendar = true, with = "here"),
            ),
            FakeAskingComputer(),
        )
        model.sawComputerWithoutAccounts(code, "Moto")
        assertEquals(listOf("ana", "ana-calendar", "here-calendar"), model.asking.going.map { it.id })
        model.pickForComputer(model.asking.offered[0], false)
        assertFalse(model.asking.canGo(model.asking.offered[2]))
        assertEquals(listOf("here-calendar"), model.asking.going.map { it.id })
        // Switched on again, its calendar is as it was.
        model.pickForComputer(model.asking.offered[0], true)
        assertEquals(listOf("ana", "ana-calendar", "here-calendar"), model.asking.going.map { it.id })
        model.stopComputerHandover()
    }

    @Test fun withNothingSwitchedOnNothingIsSent() = runTest {
        val engine = engine(item("here", there = true))
        val computer = FakeAskingComputer()
        val model = model(engine, computer)
        model.sawComputerWithoutAccounts(code, "Moto")
        assertTrue(model.asking.hasNothingNew)
        model.giveToComputer()
        assertTrue(engine.calls.isEmpty())
        // Leaving the page tells the computer.
        model.stopComputerHandover()
        assertTrue(computer.isCancelled)
        assertTrue(computer.uniffiIsDestroyed)
        assertEquals(ComputerHandover.Looking, model.step)
    }

    @Test fun aComputerThatStopsWaitingAsksNoMoreAndTheNextCodeIsAnotherScan() = runTest {
        val first = FakeAskingComputer()
        val second = FakeAskingComputer()
        val model = model(engine(item("ana")), first, second)
        model.sawComputerWithoutAccounts(code, "Moto")
        advanceTimeBy(3_000)
        assertTrue(model.step is ComputerHandover.Asking)
        first.isWaiting = false
        advanceTimeBy(1_001)
        assertEquals(ComputerHandover.Failed(Words.Resource(R.string.handover_interrupted)), model.step)
        // A code still in view is not taken again until asked.
        model.sawComputerWithoutAccounts(code, "Moto")
        assertNull(second.code)
        model.stopComputerHandover()
        model.sawComputerWithoutAccounts(code, "Moto")
        assertTrue(model.step is ComputerHandover.Asking)
        model.stopComputerHandover()
    }

    @Test fun eachWayToFailSaysSo() = runTest {
        val words = mapOf(
            PhoneSetupException.NotACode() to R.string.handover_has_accounts,
            PhoneSetupException.Newer() to R.string.computer_newer,
            PhoneSetupException.NotFound() to R.string.handover_not_found,
            PhoneSetupException.Interrupted() to R.string.handover_interrupted,
        )
        for ((error, why) in words) {
            val model = model(engine(item("ana")), FakeAskingComputer(error))
            model.sawComputerWithoutAccounts(code, "Moto")
            assertEquals(ComputerHandover.Failed(Words.Resource(why)), model.step)
            assertNull(model.state.value.alert)
        }
    }

    @Test fun aLostConnectionWhileSendingIsTold() = runTest {
        val engine = engine(item("ana"))
        val model = model(engine, FakeAskingComputer(), FakeAskingComputer())
        // It went, and the computer said nothing back.
        engine.given = { false }
        model.sawComputerWithoutAccounts(code, "Moto")
        model.giveToComputer()
        assertEquals(ComputerHandover.Sent(office, hasThem = false), model.step)
        // It did not go.
        model.stopComputerHandover()
        engine.given = { throw PhoneSetupException.Interrupted() }
        model.sawComputerWithoutAccounts(code, "Moto")
        model.giveToComputer()
        assertEquals(ComputerHandover.Failed(Words.Resource(R.string.handover_interrupted)), model.step)
        assertNull(model.state.value.alert)
    }

    @Test fun aPageThatWentAwayMeanwhileShowsNothing() = runTest {
        val engine = engine(item("ana"))
        val computer = FakeAskingComputer()
        val model = model(engine, computer)
        computer.whileConnecting = { model.stopComputerHandover() }
        model.sawComputerWithoutAccounts(code, "Moto")
        assertTrue(computer.isCancelled)
        assertEquals(ComputerHandover.Looking, model.step)
        model.giveToComputer()
        assertTrue(engine.calls.isEmpty())
    }

    @Test fun theScanForAccountsSaysThatThisComputerAsksForSome() = runTest {
        val model = model(engine(item("ana")))
        model.sawCode(code, "Moto")
        assertEquals(ComputerScan.Failed(Words.Resource(R.string.computer_asks_for_accounts)), model.state.value.computerScan)
        model.stopComputerScan()
        assertEquals(ComputerScan.Looking, model.state.value.computerScan)
    }
}
