package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.BackupReview
import dev.metalcated.mirador.core.FromComputer
import dev.metalcated.mirador.core.PhoneCalendar
import dev.metalcated.mirador.core.PhoneComputer
import dev.metalcated.mirador.core.PhoneSetup
import dev.metalcated.mirador.core.PhoneSetupException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Setting this phone up from a computer (iOS: ComputerScan.swift, AppModel+ComputerScan.swift):
// the QR code Mirador shows there (Settings › Accounts › Set up a phone or computer) read with the camera,
// what the computer gives over the local network once its user says yes, and its accounts added
// here: its settings go in as a backup's do, then its sign-ins. Nothing changes here before
// `addFromComputer`. The scan is the model's, so turning the phone does not end it. This phone
// stays paired with the computer, and gets what its user sends here later (`followComputers`).

/** How far a scan is, step by step. */
sealed interface ComputerScan {
    /** The camera looks for a code. */
    data object Looking : ComputerScan

    /** The computer is looked for and, once it asks its user, the [number] both screens show. */
    data class Asking(val number: String? = null) : ComputerScan

    /** What went wrong, and what helps. */
    data class Failed(val why: Words) : ComputerScan

    /** What it gave, before anything is added. */
    data class Review(val offer: ComputerOffer) : ComputerScan
    data class Adding(val offer: ComputerOffer) : ComputerScan
    data class Added(val accounts: ComputerAccounts) : ComputerScan
}

/** What a computer gave: its settings, what adding them does here, and who comes signed in. */
class ComputerOffer(
    val settings: PendingBackupImport,
    /** The addresses whose sign-ins came with them. */
    val signedIn: List<String>,
    /** Its calendar accounts and links. */
    val calendars: List<PhoneCalendar>,
    /** The computer this phone stays paired with once they are added; null when it does not pair (an older Mirador). */
    val computer: PhoneComputer? = null,
    /** There are accounts here already: only those that are not are added, and this phone's settings stay. */
    val isInUse: Boolean = false,
    /** What the computer knows this phone as. */
    val deviceName: String = "",
) {
    val review: BackupReview get() = settings.review

    /** All it had for this phone is here: there is only the pairing to keep. */
    val hasNothingNew: Boolean
        get() = isInUse && computer != null && calendars.isEmpty() &&
            review.accounts.isEmpty() && review.added.isEmpty() && review.missing.isEmpty()

    fun isSignedIn(email: String): Boolean = signedIn.any { it.equals(email, ignoreCase = true) }
}

/** What was added from a computer, and what still needs something. */
data class ComputerAccounts(
    /** The accounts that came or were signed in to, by id, as they are listed here. `AppState.signedOut` has those that need signing in to. */
    val accounts: List<String> = emptyList(),
    /** The mail accounts that came signed in. */
    val signedIn: List<String> = emptyList(),
    /** Accounts this build has no way to sign in to, by address. */
    val missing: List<String> = emptyList(),
    /** The calendar accounts that came, by source, and those of them to sign in to again. */
    val calendars: List<String> = emptyList(),
    val calendarsToSignIn: List<String> = emptyList(),
    /** Google accounts whose calendars can't come to this build, by address. */
    val calendarsLeftOut: List<String> = emptyList(),
    /** The computer this phone is paired with now. */
    val computer: PhoneComputer? = null,
    /** There were accounts here before. */
    val wasInUse: Boolean = false,
)

/** What to say of a scan that failed, and what helps. */
val PhoneSetupException.help: Words
    get() = Words.Resource(
        when (this) {
            is PhoneSetupException.NotACode -> R.string.computer_not_a_code
            is PhoneSetupException.Newer -> R.string.computer_newer
            is PhoneSetupException.NotFound -> R.string.computer_not_found
            is PhoneSetupException.Interrupted -> R.string.computer_interrupted
            is PhoneSetupException.Cancelled -> R.string.computer_cancelled
        },
    )

private fun AppModel.scanIs(step: ComputerScan) = _state.update { it.copy(computerScan = step) }

/**
 * A code the camera sees: fetches what its computer gives, which knows this phone as
 * [deviceName]. Every other code is passed over, and so is this one once it was taken.
 */
fun AppModel.sawCode(text: String, deviceName: String) {
    val host = host ?: return
    if (_state.value.computerScan != ComputerScan.Looking || !host.functions.isPhoneSetupCode(text)) return
    if (host.functions.isComputerRequestCode(text)) return scanIs(ComputerScan.Failed(Words.Resource(R.string.computer_asks_for_accounts)))
    val setup = host.functions.phoneSetup()
    phoneSetup = setup
    scanIs(ComputerScan.Asking())
    work.launch {
        // It hears first what is here, to offer the rest.
        engine(null) { it.tellPhoneSetup(setup) }
        if (setup !== phoneSetup) return@launch
        val number = launch { showNumberOf(setup) }
        val received = host.call { runCatching { setup.receive(text, deviceName) } }
        number.cancel()
        if (setup !== phoneSetup) return@launch
        val settings = received.getOrElse { error ->
            scanIs(ComputerScan.Failed((error as? PhoneSetupException ?: PhoneSetupException.Interrupted()).help))
            return@launch
        }
        // Refused, the alert says why.
        val review = engine(null, report = true) { it.reviewComputerSettings(settings) }
        if (setup !== phoneSetup) return@launch
        if (review == null) {
            scanIs(ComputerScan.Failed(PhoneSetupException.Interrupted().help))
            return@launch
        }
        val offer = ComputerOffer(
            PendingBackupImport("", settings, review), setup.signedIn(), setup.calendars(),
            computer = setup.computer(), isInUse = _state.value.allAccounts.isNotEmpty(), deviceName = deviceName,
        )
        scanIs(ComputerScan.Review(offer))
        // Nothing to look at first: the computer's user chose Pair.
        if (offer.hasNothingNew) addFromComputer()
    }
}

/** The number, as soon as the computer asks its user: it stays up until there is an answer. */
private suspend fun AppModel.showNumberOf(setup: PhoneSetup) {
    while (setup === phoneSetup) {
        val shown = _state.value.computerScan as? ComputerScan.Asking ?: return
        val number = setup.number()
        if (number != null && number != shown.number) scanIs(ComputerScan.Asking(number))
        delay(200.milliseconds)
    }
}

/**
 * Adds the accounts the computer gave, then the sign-ins that came with them. With accounts here
 * already nothing else changes; without any, the computer's preferences come too, as a backup's
 * do. The review stays up when it could not be (the alert says why). Leaving the page does not
 * stop it half way.
 */
fun AppModel.addFromComputer() {
    val offer = (_state.value.computerScan as? ComputerScan.Review)?.offer ?: return
    val setup = phoneSetup ?: return
    scanIs(ComputerScan.Adding(offer))
    work.launch {
        val added = added(offer, setup)
        val isShown = setup === phoneSetup
        if (added != null || !isShown) setup.close()
        if (isShown) {
            if (added != null) phoneSetup = null
            scanIs(if (added != null) ComputerScan.Added(added) else ComputerScan.Review(offer))
        }
        if (added != null) {
            if (!added.wasInUse && _state.value.accountId != null) showInbox()
            openAccounts(added.accounts, added.signedIn, added.calendars)
            // The computer hears what is here now, and lists it: it listens a moment after it gave.
            if (added.computer != null) {
                upkeep.sleep(COMPUTER_LISTENS_MS)
                askComputers(offer.deviceName)
            }
        }
    }
}

/** Adds the accounts, then keeps the sign-ins. Null when they were refused. */
private suspend fun AppModel.added(offer: ComputerOffer, setup: PhoneSetup): ComputerAccounts? {
    val bytes = offer.settings.bytes
    val done = if (_state.value.allAccounts.isEmpty()) {
        importSettings(bytes) { it.importComputerSettings(bytes) }
    } else {
        engine(null, report = true) { it.importComputerSettings(bytes) }?.also { accountsCame(it.added) }
    } ?: return null
    val computer = setup.computer()
    val kept = engine(null, report = true) { it.keepPhoneSignIns(setup) }
    _state.update { state ->
        state.copy(
            signedOut = state.signedOut - kept?.accounts.orEmpty().toSet(),
            phase = if (state.accounts.isEmpty()) state.phase else Phase.SignedIn,
        )
    }
    loadComputers()
    val came = done.added.map { it.lowercase() }.toSet()
    val signedIn = kept?.accounts.orEmpty()
    return ComputerAccounts(
        accounts = _state.value.allAccounts.filter { it.email.lowercase() in came || it.id in signedIn }.map { it.id },
        signedIn = signedIn,
        missing = done.missing,
        calendars = kept?.calendars.orEmpty(),
        calendarsToSignIn = kept?.calendarsToSignIn.orEmpty(),
        calendarsLeftOut = kept?.calendarsLeftOut.orEmpty(),
        computer = computer,
        wasInUse = offer.isInUse,
    )
}

/** The accounts [added] are here now, and nothing else changed: listed, waiting for their sign-ins. */
private suspend fun AppModel.accountsCame(added: List<String>) {
    if (added.isEmpty()) return
    reloadAccounts()
    waitForSignIns(added)
}

/** [accounts] and [calendars] that came from a computer, up to date for the first time. */
private suspend fun AppModel.openAccounts(accounts: List<String>, signedIn: List<String>, calendars: List<String>) {
    readCalendar()
    if (accounts.isNotEmpty()) refreshAll()
    // New sign-ins: their push is made with what they allow.
    if (signedIn.isNotEmpty()) syncPush(reenabling = signedIn.toSet())
    bringMailCalendars()
    if (calendars.isNotEmpty()) syncCalendars()
}

// The computers this phone is paired with

/** How long after one look the paired computers are asked again, while the app is in front. */
internal const val COMPUTER_WAIT_MS = 60_000L

/** How long a computer that just gave its accounts takes to listen for this phone again. */
internal const val COMPUTER_LISTENS_MS = 2_000L

/** The computers this phone is paired with, as the engine has them. */
suspend fun AppModel.loadComputers() {
    val computers = engine(null) { it.pairedComputers() } ?: return
    _state.update { it.copy(pairedComputers = computers) }
}

/**
 * Asks the paired computers at once and then every minute, until cancelled: the root runs it
 * while the app is started. A computer sends only what its user picked there for this phone,
 * which it knows as [deviceName].
 */
suspend fun AppModel.followComputers(deviceName: String) {
    if (_state.value.phase != Phase.SignedIn) return
    loadComputers()
    while (currentCoroutineContext().isActive) {
        if (_state.value.pairedComputers.isNotEmpty() && _state.value.hasNetwork) {
            val news = askComputers(deviceName)
            if (news.isNotEmpty()) tellWhenSeen(news)
        }
        upkeep.sleep(COMPUTER_WAIT_MS)
    }
}

/** The toast is behind Settings and every other sheet, so what came is told once none is up. */
private fun AppModel.tellWhenSeen(news: List<Words>) {
    work.launch {
        val state = _state.first { it.phase != Phase.SignedIn || it.mailIsInFront(isSearching = false) }
        if (state.phase == Phase.SignedIn) show(Toast(Toast.What.CameFromComputer(news), durationMs = Toast.TELLING_MS))
    }
}

/**
 * Asks the paired computers for what was picked for this phone since, which comes signed in
 * where it can. What came, in sentences; none for nothing, the usual answer.
 */
suspend fun AppModel.askComputers(deviceName: String): List<Words> {
    if (_state.value.isAskingComputers) return emptyList()
    _state.update { it.copy(isAskingComputers = true) }
    try {
        val given = engine(null) { it.newFromComputers(deviceName) }.orEmpty()
        if (given.isEmpty()) return emptyList()
        val added = given.flatMap { it.added }
        accountsCame(added)
        val signedIn = given.flatMap { it.signIns.accounts }
        _state.update { it.copy(signedOut = it.signedOut - signedIn.toSet()) }
        // One of them may have another name or place by now.
        loadComputers()
        val came = added.map { it.lowercase() }.toSet()
        openAccounts(
            _state.value.allAccounts.filter { it.email.lowercase() in came }.map { it.id },
            signedIn, given.flatMap { it.signIns.calendars },
        )
        return given.flatMap { told(it) }
    } finally {
        _state.update { it.copy(isAskingComputers = false) }
    }
}

/** Ends the pairing with a computer. The accounts that came from it stay. */
fun AppModel.forgetComputer(computer: PhoneComputer) {
    work.launch {
        engine(null, report = true) { it.forgetComputer(computer.id) }
        loadComputers()
    }
}

/** What a computer gave, and what it still needs. */
private fun AppModel.told(given: FromComputer): List<Words> = buildList {
    val state = _state.value
    val signIns = given.signIns
    val calendars = state.calendar.sources.filter { it.id in signIns.calendars || it.id in signIns.calendarsToSignIn }
    val came = given.added + calendars.map { it.name }
    if (came.isNotEmpty()) {
        val name = given.computer.name
        add(
            if (name.isEmpty()) Words.Listing(R.string.computer_added_unnamed, emptyList(), came)
            else Words.Listing(R.string.computer_added_from, listOf(name), came),
        )
    }
    val waiting = state.allAccounts.filter { it.id in state.signedOut && it.email in given.added }.map { it.email }
    if (waiting.isNotEmpty()) add(Words.Listing(R.string.backup_sign_in_to, emptyList(), waiting))
    val calendarsWaiting = calendars.filter { it.id in signIns.calendarsToSignIn }.map { it.name }
    if (calendarsWaiting.isNotEmpty()) add(Words.Listing(R.string.computer_calendars_to_sign_in, emptyList(), calendarsWaiting))
    if (signIns.calendarsLeftOut.isNotEmpty()) add(Words.Listing(R.string.computer_google_calendars, emptyList(), signIns.calendarsLeftOut))
    if (given.missing.isNotEmpty()) add(Words.Listing(R.string.computer_stays, emptyList(), given.missing))
}

/**
 * Back to the camera, after something went wrong or as the page goes away. A computer still
 * asking is told so; what is being added goes on.
 */
fun AppModel.stopComputerScan() {
    val setup = phoneSetup
    phoneSetup = null
    if (setup != null) {
        setup.cancel()
        // What it holds of the computer goes at once, except while it is being added (`addFromComputer` closes it).
        if (_state.value.computerScan !is ComputerScan.Adding) setup.close()
    }
    scanIs(ComputerScan.Looking)
}

/** Shows a step without a computer, for screenshots (debug builds, on the sample mail). */
internal fun AppModel.showComputerScan(name: String?) {
    val offer = ComputerOffer(
        PendingBackupImport("", ByteArray(0), BackupReview(emptyList(), listOf(SampleData.work.email, SampleData.personal.email, "ana@gmail.com"), emptyList())),
        signedIn = listOf(SampleData.work.email, SampleData.personal.email),
        calendars = listOf(PhoneCalendar("Family", signedIn = true), PhoneCalendar("ana@gmail.com", signedIn = false)),
        computer = SampleEngine.computers.first(),
    )
    when (name) {
        "number" -> scanIs(ComputerScan.Asking("482 913"))
        "failed" -> scanIs(ComputerScan.Failed(PhoneSetupException.NotFound().help))
        "review" -> scanIs(ComputerScan.Review(offer))
        "new" -> scanIs(
            ComputerScan.Review(
                ComputerOffer(
                    PendingBackupImport("", ByteArray(0), BackupReview(emptyList(), listOf("team@example.com"), emptyList())),
                    signedIn = listOf("team@example.com"), calendars = emptyList(), computer = offer.computer, isInUse = true,
                ),
            ),
        )
        "paired" -> scanIs(ComputerScan.Added(ComputerAccounts(computer = offer.computer, wasInUse = true)))
        "added" -> {
            _state.update { it.copy(signedOut = it.signedOut + SampleData.personal.id) }
            scanIs(
                ComputerScan.Added(
                    ComputerAccounts(
                        accounts = listOf(SampleData.work.id, SampleData.personal.id),
                        signedIn = listOf(SampleData.work.id),
                        calendarsLeftOut = listOf("ana@gmail.com"),
                        computer = offer.computer,
                    ),
                ),
            )
        }
    }
}
