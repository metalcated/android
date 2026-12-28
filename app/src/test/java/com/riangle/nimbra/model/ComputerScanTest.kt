package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AppPasswordProvider
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.Mailbox
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.NoHandle
import com.riangle.nimbra.core.PhoneCalendar
import com.riangle.nimbra.core.PhoneSetup
import com.riangle.nimbra.core.PhoneSetupException
import com.riangle.nimbra.core.PhoneSignIns
import com.riangle.nimbra.core.ThreadPage
import com.riangle.nimbra.engine.EngineFunctions
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.MailEngine
import com.riangle.nimbra.engine.MailError
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.Fixture.gmail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A computer that shows a code: it asks its user, with a number, then gives [answer]. */
private class FakeComputer(var answer: Result<ByteArray>) : PhoneSetup(NoHandle) {
    var code: String? = null
    var asker: String? = null
    var isCancelled = false
    private var isAsking = false

    /** What happens while its user is asked. */
    var whileAsking: () -> Unit = {}

    override fun receive(code: String, deviceName: String): ByteArray {
        this.code = code
        asker = deviceName
        isAsking = true
        whileAsking()
        isAsking = false
        return answer.getOrThrow()
    }

    override fun number(): String? = if (isAsking) "482 913" else null
    override fun signedIn() = listOf("ana@example.org")
    override fun calendars() = listOf(PhoneCalendar("Family", signedIn = true), PhoneCalendar("ben@gmail.com", signedIn = false))
    override fun cancel() {
        isCancelled = true
    }
}

/** An engine the settings of a computer go into: its accounts come with servers of their own, signed out. */
private class ComputerEngine(val base: FakeEngine, private val look: LookEngine) : MailEngine by look {
    val calls = mutableListOf<String>()
    var imported: ByteArray? = null
    var review = BackupReview(emptyList(), listOf("ana@example.org", "ben@gmail.com"), listOf("old@outlook.com"))
    var refusal: NimbraException? = null
    var kept = PhoneSignIns(listOf("added-ana@example.org"), listOf("c1"), emptyList(), listOf("ben@gmail.com"))

    override fun reviewSettingsBackup(bytes: ByteArray) = review

    override fun importSettingsBackup(bytes: ByteArray): BackupReview {
        calls += "import"
        refusal?.let { throw it }
        imported = bytes
        base.accountList = base.accountList + review.added.map { Account("added-$it", it, AccountKind.IMAP, false, emptyList()) }
        base.appPasswords = mapOf("added-ben@gmail.com" to AppPasswordProvider.GOOGLE)
        return review
    }

    override fun keepPhoneSignIns(setup: PhoneSetup): PhoneSignIns {
        calls += "keep"
        return kept
    }

    /** Google's server takes no sign-in it was not given. */
    override fun refreshMailbox(accountId: String, mailbox: Mailbox): ThreadPage {
        if (accountId in base.appPasswords && base.password == null) throw NimbraException.SignedOut(accountId)
        return look.refreshMailbox(accountId, mailbox)
    }
}

/**
 * Scan code from computer: a code seen, the number shown, what came added, and what still needs
 * signing in to, on the fake engine and a computer made here (iOS: ComputerScanTests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComputerScanTest {
    private val code = "nimbra-setup:2:" + "A".repeat(43) + ":9:127.0.0.1"
    private val settings = "settings".encodeToByteArray()

    private fun engine(vararg accounts: Account) = FakeEngine(accounts.toList()).let { ComputerEngine(it, LookEngine(AreaEngine(it))) }

    /** A model over [engine] that meets [computers], one a scan. */
    private fun TestScope.model(engine: ComputerEngine, vararg computers: FakeComputer): AppModel {
        val next = computers.toMutableList()
        val functions = object : EngineFunctions by FakeFunctions() {
            override fun isPhoneSetupCode(text: String) = text.startsWith("nimbra-setup:")
            override fun phoneSetup() = next.removeAt(0)
        }
        return AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = functions) },
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        ).also { it.start() }
    }

    private val AppModel.scan get() = state.value.computerScan

    @Test fun aScannedComputersAccountsAreReviewedThenAddedSignedIn() = runTest {
        val engine = engine()
        val computer = FakeComputer(Result.success(settings))
        val model = model(engine, computer)
        assertEquals(Phase.Welcome, model.state.value.phase)

        // Any other code is passed over.
        model.sawCode("https://nimbra.me", "Moto")
        assertEquals(ComputerScan.Looking, model.scan)

        var shown: ComputerScan? = null
        computer.whileAsking = {
            assertEquals(ComputerScan.Asking(null), model.scan)
            advanceTimeBy(250)
            shown = model.scan
        }
        model.sawCode(code, "Moto")
        assertEquals(ComputerScan.Asking("482 913"), shown)
        assertEquals(code, computer.code)
        assertEquals("Moto", computer.asker)
        val offer = (model.scan as ComputerScan.Review).offer
        assertTrue(offer.isSignedIn("Ana@Example.org"))
        assertFalse(offer.isSignedIn("ben@gmail.com"))
        assertEquals(listOf("Family" to true, "ben@gmail.com" to false), offer.calendars.map { it.name to it.signedIn })
        // Nothing is here before Add.
        assertTrue(model.state.value.accounts.isEmpty())
        assertEquals(emptyList<String>(), engine.calls)

        model.addFromComputer()
        val added = (model.scan as ComputerScan.Added).accounts
        assertArrayEquals(settings, engine.imported)
        assertEquals(listOf("import", "keep"), engine.calls)
        assertEquals(listOf("added-ana@example.org", "added-ben@gmail.com"), added.accounts)
        assertEquals(listOf("old@outlook.com"), added.missing)
        assertEquals(listOf("ben@gmail.com"), added.calendarsLeftOut)
        val state = model.state.value
        assertEquals(Phase.SignedIn, state.phase)
        // Google's account waits for its app password.
        assertEquals(setOf("added-ben@gmail.com"), state.signedOut)
        assertEquals(mapOf("added-ben@gmail.com" to AppPasswordProvider.GOOGLE), state.appPasswords)
        // What it held of the computer is gone.
        assertTrue(computer.uniffiIsDestroyed)

        // The app password signs it in, and its page still lists what came.
        assertNull(model.updateImapPassword("added-ben@gmail.com", "abcd efgh ijkl mnop"))
        assertEquals(emptySet<String>(), model.state.value.signedOut)
        assertEquals(ComputerScan.Added(added), model.scan)
    }

    @Test fun aComputerThatSaysNoLeavesNothingAndTheNextCodeIsAnotherScan() = runTest {
        val first = FakeComputer(Result.failure(PhoneSetupException.Interrupted()))
        val second = FakeComputer(Result.failure(PhoneSetupException.NotFound()))
        val model = model(engine(gmail), first, second)
        model.sawCode(code, "Moto")
        assertEquals(ComputerScan.Failed(Words.Resource(R.string.computer_interrupted)), model.scan)
        assertEquals(1, model.state.value.accounts.size)
        assertNull(model.state.value.alert)
        // A code still in view is not taken again until asked.
        model.sawCode(code, "Moto")
        assertNull(second.code)

        model.stopComputerScan()
        assertEquals(ComputerScan.Looking, model.scan)
        model.sawCode(code, "Moto")
        assertEquals(ComputerScan.Failed(Words.Resource(R.string.computer_not_found)), model.scan)
    }

    @Test fun leavingThePageTellsTheComputerAndTakesNothingAfter() = runTest {
        val engine = engine()
        val computer = FakeComputer(Result.success(settings))
        val model = model(engine, computer)
        computer.whileAsking = { model.stopComputerScan() }
        model.sawCode(code, "Moto")
        assertTrue(computer.isCancelled)
        assertTrue(computer.uniffiIsDestroyed)
        assertEquals(ComputerScan.Looking, model.scan)
        model.addFromComputer()
        assertEquals(emptyList<String>(), engine.calls)
        assertTrue(model.state.value.accounts.isEmpty())
    }

    @Test fun settingsThatAreRefusedKeepTheReviewUp() = runTest {
        val engine = engine()
        val computer = FakeComputer(Result.success(settings))
        val model = model(engine, computer)
        model.sawCode(code, "Moto")
        engine.refusal = NimbraException.Invalid("Not now.")
        model.addFromComputer()
        assertTrue(model.scan is ComputerScan.Review)
        assertEquals(MailError.Invalid("Not now."), model.state.value.alert)
        assertEquals(listOf("import"), engine.calls)
        // Tried again, it goes in.
        engine.refusal = null
        model.addFromComputer()
        assertEquals(listOf("import", "import", "keep"), engine.calls)
        assertTrue(model.scan is ComputerScan.Added)
    }

    @Test fun aComputersAccountsJoinTheOnesHere() = runTest {
        val engine = engine(gmail)
        engine.review = BackupReview(listOf(gmail.email), listOf("ana@example.org"), emptyList())
        val model = model(engine, FakeComputer(Result.success(settings)))
        val shown = model.state.value.accountId
        model.sawCode(code, "Moto")
        model.addFromComputer()
        val state = model.state.value
        assertEquals(listOf(gmail.id, "added-ana@example.org"), (model.scan as ComputerScan.Added).accounts.accounts)
        assertEquals(shown, state.accountId)
        assertEquals(emptySet<String>(), state.signedOut)
    }
}
