package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.core.AppPasswordProvider
import dev.metalcated.mirador.core.BackupReview
import dev.metalcated.mirador.core.FromComputer
import dev.metalcated.mirador.core.Mailbox
import dev.metalcated.mirador.core.MiradorException
import dev.metalcated.mirador.core.NoHandle
import dev.metalcated.mirador.core.PhoneCalendar
import dev.metalcated.mirador.core.PhoneComputer
import dev.metalcated.mirador.core.PhoneSetup
import dev.metalcated.mirador.core.PhoneSetupException
import dev.metalcated.mirador.core.PhoneSignIns
import dev.metalcated.mirador.core.ThreadPage
import dev.metalcated.mirador.engine.EngineFunctions
import dev.metalcated.mirador.engine.EngineHost
import dev.metalcated.mirador.engine.MailEngine
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.engine.OAuthConfig
import dev.metalcated.mirador.model.Fixture.gmail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

private val mac = PhoneComputer("mac", "Ana’s Mac")

/** A computer that shows a code: it asks its user, with a number, then gives [answer] and pairs with [pairsWith]. */
private class FakeComputer(
    var answer: Result<ByteArray>,
    private val gives: List<PhoneCalendar> = listOf(PhoneCalendar("Family", signedIn = true), PhoneCalendar("ben@gmail.com", signedIn = false)),
    private val pairsWith: PhoneComputer? = mac,
) : PhoneSetup(NoHandle) {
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
    override fun calendars() = gives
    override fun computer() = pairsWith
    override fun cancel() {
        isCancelled = true
    }
}

/** An engine the settings of a computer go into: its accounts come with servers of their own, signed out. */
private class ComputerEngine(val base: FakeEngine, private val look: LookEngine) : MailEngine by look {
    val calls = mutableListOf<String>()
    var imported: ByteArray? = null
    var review = BackupReview(emptyList(), listOf("ana@example.org", "ben@gmail.com"), listOf("old@outlook.com"))
    var refusal: MiradorException? = null
    var kept = PhoneSignIns(listOf("added-ana@example.org"), listOf("c1"), emptyList(), listOf("ben@gmail.com"))

    /** The computers it is paired with, and what they give the next time they are asked. */
    var computers = emptyList<PhoneComputer>()
    var given = emptyList<FromComputer>()

    private fun add(emails: List<String>) {
        base.accountList = base.accountList + emails.map { Account("added-$it", it, AccountKind.IMAP, false, emptyList()) }
    }

    override fun tellPhoneSetup(setup: PhoneSetup) {
        calls += "tell"
    }

    override fun reviewComputerSettings(bytes: ByteArray) = review

    override fun importComputerSettings(bytes: ByteArray): BackupReview {
        calls += "import"
        refusal?.let { throw it }
        imported = bytes
        add(review.added)
        base.appPasswords = mapOf("added-ben@gmail.com" to AppPasswordProvider.GOOGLE)
        return review
    }

    override fun keepPhoneSignIns(setup: PhoneSetup): PhoneSignIns {
        calls += "keep"
        computers = (computers + listOfNotNull(setup.computer())).distinct()
        return kept
    }

    override fun pairedComputers() = computers

    override fun newFromComputers(deviceName: String): List<FromComputer> {
        calls += "ask as $deviceName"
        return given.also {
            given = emptyList()
            add(it.flatMap { from -> from.added })
        }
    }

    override fun forgetComputer(id: String) {
        calls += "forget $id"
        computers = computers.filter { it.id != id }
    }

    /** Google's server takes no sign-in it was not given. */
    override fun refreshMailbox(accountId: String, mailbox: Mailbox): ThreadPage {
        if (accountId in base.appPasswords && base.password == null) throw MiradorException.SignedOut(accountId)
        return look.refreshMailbox(accountId, mailbox)
    }
}

/**
 * Scan code from computer: a code seen, the number shown, what came added, and what still needs
 * signing in to, on the fake engine and a computer made here (iOS: ComputerScanTests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComputerScanTest {
    private val code = "mirador-setup:2:" + "A".repeat(43) + ":9:127.0.0.1"
    private val settings = "settings".encodeToByteArray()

    private fun engine(vararg accounts: Account) = FakeEngine(accounts.toList()).let { ComputerEngine(it, LookEngine(AreaEngine(it))) }

    /** A model over [engine] that meets [computers], one a scan. */
    private fun TestScope.model(engine: ComputerEngine, vararg computers: FakeComputer): AppModel {
        val next = computers.toMutableList()
        val functions = object : EngineFunctions by FakeFunctions() {
            override fun isPhoneSetupCode(text: String) = text.startsWith("mirador-setup:")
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
        model.sawCode("https://mirador.example", "Moto")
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
        // The computer heard first what is here, and this phone will be paired with it.
        assertEquals(listOf("tell"), engine.calls)
        assertEquals(mac, offer.computer)
        assertFalse(offer.isInUse)

        model.addFromComputer()
        val added = (model.scan as ComputerScan.Added).accounts
        assertArrayEquals(settings, engine.imported)
        // At the end the computer hears what is here now, once it listens again.
        assertEquals(listOf("tell", "import", "keep"), engine.calls)
        advanceTimeBy(COMPUTER_LISTENS_MS + 1)
        assertEquals(listOf("tell", "import", "keep", "ask as Moto"), engine.calls)
        assertEquals(mac, added.computer)
        assertEquals(listOf(mac), model.state.value.pairedComputers)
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
        assertEquals(listOf("tell"), engine.calls)
        assertTrue(model.state.value.accounts.isEmpty())
    }

    @Test fun settingsThatAreRefusedKeepTheReviewUp() = runTest {
        val engine = engine()
        val computer = FakeComputer(Result.success(settings))
        val model = model(engine, computer)
        model.sawCode(code, "Moto")
        engine.refusal = MiradorException.Invalid("Not now.")
        model.addFromComputer()
        assertTrue(model.scan is ComputerScan.Review)
        assertEquals(MailError.Invalid("Not now."), model.state.value.alert)
        assertEquals(listOf("tell", "import"), engine.calls)
        // Tried again, it goes in.
        engine.refusal = null
        model.addFromComputer()
        assertEquals(listOf("tell", "import", "import", "keep"), engine.calls)
        assertTrue(model.scan is ComputerScan.Added)
    }

    @Test fun onlyWhatIsNewJoinsTheAccountsHere() = runTest {
        val engine = engine(gmail)
        engine.review = BackupReview(listOf(gmail.email), listOf("ana@example.org"), emptyList())
        val model = model(engine, FakeComputer(Result.success(settings)))
        val before = model.state.value
        model.sawCode(code, "Moto")
        assertTrue((model.scan as ComputerScan.Review).offer.isInUse)
        model.addFromComputer()
        val state = model.state.value
        // The one that was here is not among what came, and this phone keeps its own preferences.
        assertEquals(listOf("added-ana@example.org"), (model.scan as ComputerScan.Added).accounts.accounts)
        assertEquals(listOf(gmail.id, "added-ana@example.org"), state.allAccounts.map { it.id })
        assertEquals(before.accountId, state.accountId)
        assertEquals(before.preferences, state.preferences)
        assertEquals(emptySet<String>(), state.signedOut)
    }

    @Test fun withNothingNewTheScanOnlyPairs() = runTest {
        val engine = engine(gmail)
        engine.review = BackupReview(emptyList(), emptyList(), emptyList())
        engine.kept = nothing
        val model = model(engine, FakeComputer(Result.success(settings), gives = emptyList()))
        model.sawCode(code, "Moto")
        // No Add to tap: there is nothing to add.
        assertEquals(ComputerScan.Added(ComputerAccounts(computer = mac, wasInUse = true)), model.scan)
        assertEquals(listOf(mac), model.state.value.pairedComputers)
        assertEquals(1, model.state.value.accounts.size)
    }

    @Test fun anOlderComputerDoesNotPair() = runTest {
        val engine = engine(gmail)
        engine.review = BackupReview(listOf(gmail.email), emptyList(), emptyList())
        engine.kept = nothing
        val model = model(engine, FakeComputer(Result.success(settings), gives = emptyList(), pairsWith = null))
        model.sawCode(code, "Moto")
        assertTrue(model.scan is ComputerScan.Review)
        model.addFromComputer()
        assertEquals(ComputerScan.Added(ComputerAccounts(wasInUse = true)), model.scan)
        advanceTimeBy(COMPUTER_LISTENS_MS + 1)
        assertEquals(emptyList<PhoneComputer>(), model.state.value.pairedComputers)
        assertEquals(listOf("tell", "import", "keep"), engine.calls)
    }

    // What a paired computer sends later

    private val nothing = PhoneSignIns(emptyList(), emptyList(), emptyList(), emptyList())
    private val later = FromComputer(
        mac, added = listOf("ana@example.org", "ben@example.org"), missing = emptyList(),
        signIns = nothing.copy(accounts = listOf("added-ana@example.org")),
    )

    @Test fun anAccountSentLaterComesSignedInAndIsTold() = runTest {
        val engine = engine(gmail)
        engine.computers = listOf(mac)
        val model = model(engine)
        // Its server takes no sign-in it was not given.
        engine.base.appPasswords = mapOf("added-ben@example.org" to AppPasswordProvider.YAHOO)
        engine.given = listOf(later)
        val shown = model.state.value.accountId
        assertEquals(
            listOf(
                Words.Listing(R.string.computer_added_from, listOf("Ana’s Mac"), listOf("ana@example.org", "ben@example.org")),
                Words.Listing(R.string.backup_sign_in_to, emptyList(), listOf("ben@example.org")),
            ),
            model.askComputers("Moto"),
        )
        val state = model.state.value
        assertEquals(listOf(gmail.id, "added-ana@example.org", "added-ben@example.org"), state.allAccounts.map { it.id })
        assertEquals(setOf("added-ben@example.org"), state.signedOut)
        assertEquals(shown, state.accountId)
        // Nothing the next time, which is the usual answer.
        assertEquals(emptyList<Words>(), model.askComputers("Moto"))
        assertNull(model.state.value.alert)
        assertFalse(model.state.value.isAskingComputers)
    }

    @Test fun googlesCalendarsLeftThereAreToldApartFromAccountsThatStay() = runTest {
        val engine = engine(gmail)
        engine.computers = listOf(mac)
        val model = model(engine)
        engine.given = listOf(
            later.copy(added = emptyList(), missing = listOf("old@outlook.com"), signIns = nothing.copy(calendarsLeftOut = listOf("ben@gmail.com"))),
        )
        assertEquals(
            listOf(
                Words.Listing(R.string.computer_google_calendars, emptyList(), listOf("ben@gmail.com")),
                Words.Listing(R.string.computer_stays, emptyList(), listOf("old@outlook.com")),
            ),
            model.askComputers("Moto"),
        )
    }

    @Test fun theComputersAreAskedEveryMinuteInFrontAndOnlyWhenThereAreAny() = runTest {
        val engine = engine(gmail)
        val model = model(engine)
        val following = launch { model.followComputers("Moto") }
        advanceTimeBy(COMPUTER_WAIT_MS * 2 + 1)
        assertEquals(emptyList<String>(), engine.calls)

        engine.computers = listOf(mac)
        model.loadComputers()
        engine.given = listOf(later)
        advanceTimeBy(COMPUTER_WAIT_MS)
        assertEquals(listOf("ask as Moto"), engine.calls)
        assertTrue(model.state.value.toast?.what is Toast.What.CameFromComputer)
        advanceTimeBy(COMPUTER_WAIT_MS)
        assertEquals(2, engine.calls.size)
        following.cancel()
    }

    @Test fun whatAComputerSentIsToldOnceSettingsNoLongerCoversIt() = runTest {
        val engine = engine(gmail)
        engine.computers = listOf(mac)
        engine.given = listOf(later)
        val model = model(engine)
        model._state.update { it.copy(showsSettings = true) }
        val following = launch { model.followComputers("Moto") }
        advanceTimeBy(Toast.TELLING_MS * 2)
        assertEquals(3, model.state.value.allAccounts.size)
        assertNull(model.state.value.toast)
        model._state.update { it.copy(showsSettings = false) }
        advanceTimeBy(1)
        assertTrue(model.state.value.toast?.what is Toast.What.CameFromComputer)
        following.cancel()
    }

    @Test fun aRemovedComputerIsAskedNoMoreAndItsAccountsStay() = runTest {
        val engine = engine(gmail)
        engine.computers = listOf(mac)
        val model = model(engine)
        model.loadComputers()
        model.forgetComputer(mac)
        assertEquals(listOf("forget mac"), engine.calls)
        assertEquals(emptyList<PhoneComputer>(), model.state.value.pairedComputers)
        assertEquals(1, model.state.value.accounts.size)
    }
}
