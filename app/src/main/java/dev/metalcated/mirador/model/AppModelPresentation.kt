package dev.metalcated.mirador.model

import dev.metalcated.mirador.engine.MailError
import kotlinx.coroutines.flow.update

// What the root presents for the model: the add-account sheet and alerts
// (iOS: AppModel+Presentation.swift).

/**
 * Where adding an account starts: the providers (09 · Add account), another address
 * straight away (10 · IMAP setup, from Welcome), Gmail with an app password (Welcome's
 * Google button while Google's sign-in is closed to new accounts), or a computer's code to
 * scan (from Welcome).
 */
enum class AddAccountStart { Providers, OtherAddress, Gmail, Computer }

/** Opens the add-account sheet at [start]. */
fun AppModel.addAccount(start: AddAccountStart) = _state.update { it.copy(addingAccount = start, offersMailAlone = false) }

/** Closes the add-account sheet. */
fun AppModel.closeAddAccount() = _state.update { it.copy(addingAccount = null) }

/** Shows [error] in the alert, for something the person did that cannot be done. */
fun AppModel.showAlert(error: MailError) = _state.update { it.copy(alert = error) }

/** The alert was dismissed. */
fun AppModel.dismissAlert() = _state.update { it.copy(alert = null) }
