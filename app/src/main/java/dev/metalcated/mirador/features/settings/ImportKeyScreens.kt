package dev.metalcated.mirador.features.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.SecureWindow
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.KeyImporting
import dev.metalcated.mirador.model.Words
import dev.metalcated.mirador.model.importCertificate
import dev.metalcated.mirador.model.importKey
import dev.metalcated.mirador.model.importPublicKeys
import kotlinx.coroutines.launch

/** What is imported: the account's own secret key, its certificate, or other people's public keys. */
private enum class ImportKind(@param:StringRes val title: Int, @param:StringRes val footnote: Int, @param:StringRes val unreadable: Int) {
    Key(R.string.import_a_key, R.string.key_file_footnote, R.string.key_unreadable),
    Certificate(R.string.import_a_certificate, R.string.certificate_file_footnote, R.string.certificate_unreadable),
    PublicKeys(R.string.import_a_public_key, R.string.key_file_footnote, R.string.key_unreadable),
}

/** Import a key (20 · Security · Import key): the account's own secret key, its passphrase asked for once if it has one. */
@Composable
fun ImportKeyScreen(model: AppModel, accountId: String, onBack: () -> Unit) =
    ImportScreen(model, ImportKind.Key, onBack) { bytes, passphrase -> model.importKey(accountId, bytes, passphrase) }

/** Import a certificate (20 · Security · Import certificate): a .p12 or .pfx file and its password. */
@Composable
fun ImportCertificateScreen(model: AppModel, accountId: String, onBack: () -> Unit) =
    ImportScreen(model, ImportKind.Certificate, onBack) { bytes, password -> model.importCertificate(accountId, bytes, password) }

/** Import a public key: other people's, into the key book. */
@Composable
fun ImportPublicKeyScreen(model: AppModel, onBack: () -> Unit) =
    ImportScreen(model, ImportKind.PublicKeys, onBack) { bytes, _ -> model.importPublicKeys(bytes).first }

/**
 * A file picked with the system's picker (or a key pasted), then Import. What was picked and what
 * is typed stay in this screen's memory: not in its saved state, and gone when it closes.
 */
@Composable
private fun ImportScreen(model: AppModel, kind: ImportKind, onBack: () -> Unit, import: suspend (ByteArray, String) -> KeyImporting) {
    val colors = MiradorTheme.colors
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val field = remember { FocusRequester() }
    var picked by remember { mutableStateOf<PickedKeyFile?>(null) }
    var secret by remember { mutableStateOf("") }
    // A certificate's file always has a password; a key says so once it is tried.
    var asksSecret by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf<Words?>(null) }
    var isShown by remember { mutableStateOf(true) }
    SecureWindow()
    DisposableEffect(Unit) {
        onDispose {
            isShown = false
            picked?.wipe()
            picked = null
            secret = ""
        }
    }

    fun take(file: PickedKeyFile?, @StringRes missing: Int) {
        if (!isShown) {
            file?.wipe()
            return
        }
        if (file == null) {
            refused = Words.Resource(missing)
            return
        }
        picked?.wipe()
        picked = file
        secret = ""
        asksSecret = kind == ImportKind.Certificate
        refused = null
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { take(pickedKeyFile(context, uri), kind.unreadable) }
    }
    val submit: () -> Unit = submit@{
        val file = picked ?: return@submit
        if (isImporting) return@submit
        focus.clearFocus()
        isImporting = true
        refused = null
        // Its own copy: leaving the screen wipes what was picked, while this is still read.
        val bytes = file.bytes.copyOf()
        val typed = secret
        model.work.launch {
            val done = try {
                import(bytes, typed)
            } finally {
                bytes.fill(0)
            }
            isImporting = false
            if (!isShown) return@launch
            when (done) {
                KeyImporting.Added -> {
                    secret = ""
                    onBack()
                }
                KeyImporting.NeedsPassphrase -> asksSecret = true
                is KeyImporting.Refused -> {
                    secret = ""
                    refused = done.why
                }
            }
        }
    }
    LaunchedEffect(asksSecret) { if (asksSecret) field.requestFocus() }

    SettingsScreen(stringResource(kind.title), SheetLeading.Back, onBack) {
        GroupCard {
            if (kind != ImportKind.Certificate) {
                val pasted = stringResource(R.string.openpgp_key)
                ListRow(
                    stringResource(R.string.paste_from_clipboard), icon = MiradorIcon.Clipboard, divider = false, enabled = !isImporting,
                    onClick = { take(keyOnClipboard(context, pasted), R.string.no_key_on_clipboard) },
                )
            }
            ListRow(
                picked?.name ?: stringResource(R.string.choose_a_file),
                icon = MiradorIcon.File,
                divider = kind != ImportKind.Certificate,
                enabled = !isImporting,
                onClick = { opener.launch(arrayOf("*/*")) },
            ) {
                if (picked != null) Icon(MiradorIcon.Check, size = 18.dp, tint = colors.accent) else ListRowChevron()
            }
        }
        GroupFootnote(stringResource(kind.footnote))
        if (asksSecret) {
            GroupCard {
                SecretRow(
                    stringResource(if (kind == ImportKind.Certificate) R.string.imap_password else R.string.passphrase),
                    secret, { secret = it }, enabled = !isImporting, fieldModifier = Modifier.focusRequester(field), submit = submit,
                )
            }
            GroupFootnote(stringResource(if (kind == ImportKind.Certificate) R.string.certificate_password_footnote else R.string.passphrase_footnote))
        }
        refused?.let { RefusedText(it.text()) }
        PrimaryButton(
            stringResource(R.string.import_button), submit,
            // A key's passphrase, once it is known to need one. A certificate's password may be empty.
            enabled = picked != null && !isImporting && !(asksSecret && kind == ImportKind.Key && secret.isEmpty()),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
