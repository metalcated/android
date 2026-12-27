package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.PhoneCalendar
import com.riangle.nimbra.core.PhoneSetup
import com.riangle.nimbra.core.PhoneSetupException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Setting this phone up from a computer (iOS: ComputerScan.swift, AppModel+ComputerScan.swift):
// the QR code Nimbra shows there (Settings › Accounts › Set up your phone) read with the camera,
// what the computer gives over the local network once its user says yes, and its accounts added
// here: its settings go in as a backup's do, then its sign-ins. Nothing changes here before
// `addFromComputer`. The scan is the model's, so turning the phone does not end it.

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
) {
    val review: BackupReview get() = settings.review

    fun isSignedIn(email: String): Boolean = signedIn.any { it.equals(email, ignoreCase = true) }
}

/** What was added from a computer, and what still needs something. */
data class ComputerAccounts(
    /** The accounts that came, by id, as they are listed here. `AppState.signedOut` has those that need signing in to. */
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
    val setup = host.functions.phoneSetup()
    phoneSetup = setup
    scanIs(ComputerScan.Asking())
    work.launch {
        val number = launch { showNumberOf(setup) }
        val received = host.call { runCatching { setup.receive(text, deviceName) } }
        number.cancel()
        if (setup !== phoneSetup) return@launch
        val settings = received.getOrElse { error ->
            scanIs(ComputerScan.Failed((error as? PhoneSetupException ?: PhoneSetupException.Interrupted()).help))
            return@launch
        }
        // Refused, the alert says why.
        val review = engine(null, report = true) { it.reviewSettingsBackup(settings) }
        if (setup !== phoneSetup) return@launch
        scanIs(
            if (review == null) {
                ComputerScan.Failed(PhoneSetupException.Interrupted().help)
            } else {
                ComputerScan.Review(ComputerOffer(PendingBackupImport("", settings, review), setup.signedIn(), setup.calendars()))
            },
        )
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
 * Adds what the computer gave: its settings as a backup's, then the sign-ins that came with
 * them. The review stays up when it could not be (the alert says why). Leaving the page does not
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
        if (added != null) bringUpToDate(added)
    }
}

/** Imports the settings, then keeps the sign-ins. Null when they were refused. */
private suspend fun AppModel.added(offer: ComputerOffer, setup: PhoneSetup): ComputerAccounts? {
    val done = importSettingsBackup(offer.settings) ?: return null
    val kept = engine(null, report = true) { it.keepPhoneSignIns(setup) }
    _state.update { state ->
        state.copy(
            signedOut = state.signedOut - kept?.accounts.orEmpty().toSet(),
            phase = if (state.accounts.isEmpty()) state.phase else Phase.SignedIn,
        )
    }
    val came = (done.accounts + done.added).map { it.lowercase() }.toSet()
    return ComputerAccounts(
        accounts = _state.value.allAccounts.filter { it.email.lowercase() in came }.map { it.id },
        signedIn = kept?.accounts.orEmpty(),
        missing = done.missing,
        calendars = kept?.calendars.orEmpty(),
        calendarsToSignIn = kept?.calendarsToSignIn.orEmpty(),
        calendarsLeftOut = kept?.calendarsLeftOut.orEmpty(),
    )
}

/** The mail and the calendars of what was added, while its page says so. */
private suspend fun AppModel.bringUpToDate(added: ComputerAccounts) {
    readCalendar()
    if (_state.value.accountId != null) showInbox()
    refreshAll()
    // New sign-ins: their push is made with what they allow.
    syncPush(reenabling = added.signedIn.toSet())
    bringMailCalendars()
    if (added.calendars.isNotEmpty()) syncCalendars()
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
    )
    when (name) {
        "number" -> scanIs(ComputerScan.Asking("482 913"))
        "failed" -> scanIs(ComputerScan.Failed(PhoneSetupException.NotFound().help))
        "review" -> scanIs(ComputerScan.Review(offer))
        "added" -> {
            _state.update { it.copy(signedOut = it.signedOut + SampleData.personal.id) }
            scanIs(
                ComputerScan.Added(
                    ComputerAccounts(
                        accounts = listOf(SampleData.work.id, SampleData.personal.id),
                        signedIn = listOf(SampleData.work.id),
                        calendarsLeftOut = listOf("ana@gmail.com"),
                    ),
                ),
            )
        }
    }
}
