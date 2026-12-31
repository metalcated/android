package dev.metalcated.mirador.model

import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AskingComputer
import dev.metalcated.mirador.core.ForComputer
import dev.metalcated.mirador.core.PhoneSetupException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Setting a computer up from this phone (iOS: ComputerHandover.swift): the QR code Mirador shows
// on a computer without accounts (Add account › From another computer or phone) read with the
// camera, the number both screens show, and the accounts picked here sent to it over the local
// network. Nothing leaves this phone before `giveToComputer`. The hand-over is the model's, so
// turning the phone does not end it.

/** How far a hand-over is, step by step. */
sealed interface ComputerHandover {
    /** The camera looks for a code. */
    data object Looking : ComputerHandover
    data object Connecting : ComputerHandover

    /** The computer waits for the answer to its number, over what can go and what it has already. */
    data class Asking(
        val computer: AskingComputer,
        /** The mail accounts first. */
        val offered: List<ForComputer>,
        /** The ids switched on. [going] are those of them that go. */
        val picked: Set<String> = offered.filterNot { it.there }.map { it.id }.toSet(),
        /** The answer was yes: they are on their way. */
        val isSending: Boolean = false,
    ) : ComputerHandover {
        /** The mail account whose sign-in a calendar account uses goes too, or is there already. */
        fun canGo(item: ForComputer): Boolean {
            val account = item.withAccount ?: return true
            return account in picked || offered.any { it.id == account && it.there }
        }

        fun goes(item: ForComputer): Boolean = !item.there && item.id in picked && canGo(item)

        /** What goes, as it is switched on now. */
        val going: List<ForComputer> get() = offered.filter(::goes)

        /** The computer has all there is here. */
        val hasNothingNew: Boolean get() = offered.all { it.there }
    }

    /** They went. [hasThem]: the computer said that it has them. [signInAgain]: those Google asks to sign in to there. */
    data class Sent(val computer: AskingComputer, val hasThem: Boolean, val signInAgain: List<String> = emptyList()) : ComputerHandover

    /** What went wrong, and what helps. */
    data class Failed(val why: Words) : ComputerHandover
}

/** What to say when accounts were to go from here to a computer, and what helps. */
val PhoneSetupException.helpGiving: Words
    get() = Words.Resource(
        when (this) {
            is PhoneSetupException.NotACode -> R.string.handover_has_accounts
            is PhoneSetupException.Newer -> R.string.computer_newer
            is PhoneSetupException.NotFound -> R.string.handover_not_found
            is PhoneSetupException.Interrupted -> R.string.handover_interrupted
            is PhoneSetupException.Cancelled -> R.string.computer_cancelled
        },
    )

private fun AppModel.handoverIs(step: ComputerHandover) = _state.update { it.copy(computerHandover = step) }

private fun AppModel.handoverFailed(error: Throwable?) =
    handoverIs(ComputerHandover.Failed((error as? PhoneSetupException ?: PhoneSetupException.Interrupted()).helpGiving))

/**
 * A code the camera sees: connects to its computer, which knows this phone as [deviceName], and
 * shows the number until there is an answer. Every other code is passed over, and so is this one
 * once it was taken. The code of a computer that has accounts itself fails as `NotACode`.
 */
fun AppModel.sawComputerWithoutAccounts(text: String, deviceName: String) {
    val host = host ?: return
    if (_state.value.computerHandover != ComputerHandover.Looking || !host.functions.isPhoneSetupCode(text)) return
    val setup = host.functions.computerSetup()
    computerSetup = setup
    handoverIs(ComputerHandover.Connecting)
    work.launch {
        val met = host.call { runCatching { setup.connect(text, deviceName) } }
        // The page may be gone meanwhile: the computer was told so.
        if (setup !== computerSetup) return@launch
        val computer = met.getOrElse { error ->
            handoverFailed(error)
            return@launch
        }
        val offered = engine(null) { engine -> runCatching { engine.offeredToComputer(setup) }.getOrDefault(emptyList()) }.orEmpty()
        if (setup !== computerSetup) return@launch
        handoverIs(ComputerHandover.Asking(computer, offered))
        // Until there is an answer: a computer that is gone, or waited too long, asks no more.
        while (setup === computerSetup && (_state.value.computerHandover as? ComputerHandover.Asking)?.isSending == false) {
            if (!setup.isOpen()) {
                handoverFailed(null)
                return@launch
            }
            delay(1.seconds)
        }
    }
}

/** Switches [item] on or off, while the computer waits for the answer. */
fun AppModel.pickForComputer(item: ForComputer, isOn: Boolean) = _state.update { state ->
    val asking = state.computerHandover as? ComputerHandover.Asking
    if (asking == null || asking.isSending) state
    else state.copy(computerHandover = asking.copy(picked = if (isOn) asking.picked + item.id else asking.picked - item.id))
}

/** Both screens show the number: what is switched on goes, with its passwords and sign-ins. */
fun AppModel.giveToComputer() {
    val asking = _state.value.computerHandover as? ComputerHandover.Asking ?: return
    val setup = computerSetup ?: return
    val going = asking.going
    if (asking.isSending || going.isEmpty()) return
    handoverIs(asking.copy(isSending = true))
    work.launch {
        val given = engine(null) { engine -> runCatching { engine.giveToComputer(setup, going.map { it.id }) } }
        if (setup !== computerSetup) return@launch
        computerSetup = null
        setup.close()
        val hasThem = given?.getOrNull()
        if (hasThem == null) return@launch handoverFailed(given?.exceptionOrNull())
        handoverIs(ComputerHandover.Sent(asking.computer, hasThem, going.filter { it.signsInAgain }.map { it.name }))
    }
}

/**
 * Back to the camera, after something went wrong or as the page goes away. A computer still
 * waiting is told so.
 */
fun AppModel.stopComputerHandover() {
    val setup = computerSetup
    computerSetup = null
    if (setup != null) {
        setup.cancel()
        setup.close()
    }
    handoverIs(ComputerHandover.Looking)
}

/** Shows a step without a computer, for screenshots (debug builds, on the sample mail). */
internal fun AppModel.showComputerHandover(name: String?) {
    val computer = AskingComputer("Office PC", "482 913")
    val google = ForComputer("3", "ana@gmail.com", calendar = false, there = false, signsInAgain = true, withAccount = null)
    val offered = listOf(
        ForComputer("1", SampleData.work.email, calendar = false, there = false, signsInAgain = false, withAccount = null),
        ForComputer("2", SampleData.personal.email, calendar = false, there = true, signsInAgain = false, withAccount = null),
        google,
        ForComputer("4", "Family", calendar = true, there = false, signsInAgain = false, withAccount = null),
        ForComputer("5", "ana@gmail.com", calendar = true, there = false, signsInAgain = false, withAccount = "3"),
    )
    when (name) {
        "asking" -> handoverIs(ComputerHandover.Asking(computer, offered))
        "nothing-new" -> handoverIs(ComputerHandover.Asking(computer, offered.filter { it.there }))
        "sent" -> handoverIs(ComputerHandover.Sent(computer, hasThem = true, signInAgain = listOf(google.name)))
        "lost" -> handoverIs(ComputerHandover.Sent(computer, hasThem = false))
        "failed" -> handoverFailed(PhoneSetupException.NotFound())
    }
}
