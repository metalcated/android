package dev.metalcated.mirador.features.settings

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.design.FieldRow
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.NoticeLink
import dev.metalcated.mirador.design.NoticeRow
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.SectionHeader
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.features.addaccount.EyeButton
import dev.metalcated.mirador.features.addaccount.appPasswordLink
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.ImapSetup
import dev.metalcated.mirador.model.PasswordRefusal
import dev.metalcated.mirador.model.isFastmail
import dev.metalcated.mirador.model.updateImapPassword
import dev.metalcated.mirador.model.updateJmapToken
import kotlinx.coroutines.launch

/**
 * Settings, Account's Sign in again for an account with its own servers whose password
 * stopped working: a new password, checked with both servers (`updateImapPassword`), as
 * 10 · IMAP setup asks for it. A Fastmail account whose API token was revoked or expired takes
 * a new token instead, and another JMAP account its password or an API key (`updateJmapToken`
 * for both). A Google account, whose own sign-in this phone does not have ([wantsGoogle]), takes
 * an app password. A refused password or token keeps the old one and says so here.
 */
@Composable
fun ImapSignInAgain(account: Account, model: AppModel, wantsGoogle: Boolean, modifier: Modifier = Modifier) {
    val colors = MiradorTheme.colors
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val field = remember { FocusRequester() }
    var password by remember { mutableStateOf("") }
    var showsPassword by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<PasswordRefusal?>(null) }
    // A Fastmail account signs in with an API token, not a password.
    val isToken = account.isFastmail

    val submit: () -> Unit = submit@{
        if (password.isEmpty() || isChecking) return@submit
        focus.clearFocus()
        isChecking = true
        scope.launch {
            val refused = if (account.kind == AccountKind.JMAP) {
                model.updateJmapToken(account.id, password)
            } else {
                model.updateImapPassword(account.id, password)
            }
            refusal = refused
            isChecking = false
            if (refused == null) {
                password = ""
                return@launch
            }
            // TalkBack reads the refusal instead, which moving the focus would cut off.
            val talkBack = context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
            if (!talkBack) field.requestFocus()
        }
    }

    Column(modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.sign_in_again), Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp, bottom = 8.dp))
        GroupCard(Modifier.alpha(if (isChecking) 0.5f else 1f)) {
            FieldRow(
                label = stringResource(
                    when {
                        isToken -> R.string.imap_api_token
                        wantsGoogle -> R.string.imap_app_password
                        else -> R.string.imap_password
                    },
                ),
                value = password,
                onValueChange = { password = it },
                divider = false,
                enabled = !isChecking,
                placeholder = stringResource(R.string.imap_required),
                fieldModifier = Modifier
                    .focusRequester(field)
                    .then(if (isToken) Modifier else Modifier.semantics { contentType = ContentType.Password }),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = if (showsPassword) KeyboardType.Text else KeyboardType.Password,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                visualTransformation = if (showsPassword) VisualTransformation.None else PasswordVisualTransformation(),
                accessory = { EyeButton(isToken, showsPassword) { showsPassword = !showsPassword } },
            )
        }
        Column(Modifier.padding(top = 8.dp)) {
            val refused = refusal
            when {
                refused != null -> GroupCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    NoticeRow(MiradorIcon.Alert, colors.accentAmber, refused.message.text(), link = refused.appPasswordLink())
                }
                isToken -> {
                    GroupCard {
                        NoticeRow(
                            icon = MiradorIcon.Key,
                            iconColor = colors.accent,
                            text = stringResource(R.string.sign_in_again_token),
                            textColor = colors.textSecondary,
                            link = NoticeLink(
                                stringResource(R.string.imap_make_token),
                                stringResource(R.string.imap_make_token_label),
                                ImapSetup.FASTMAIL_TOKENS,
                            ),
                        )
                    }
                    GroupFootnote(stringResource(R.string.imap_token_footnote), Modifier.padding(top = 8.dp))
                }
                wantsGoogle -> {
                    val make = stringResource(R.string.imap_make_app_password)
                    GroupCard {
                        NoticeRow(
                            icon = MiradorIcon.Key,
                            iconColor = colors.accent,
                            text = stringResource(R.string.sign_in_again_google),
                            textColor = colors.textSecondary,
                            link = NoticeLink(make, make, ImapSetup.GOOGLE_APP_PASSWORDS),
                        )
                    }
                    GroupFootnote(stringResource(R.string.sign_in_again_google_footnote), Modifier.padding(top = 8.dp))
                }
                account.kind == AccountKind.JMAP -> GroupFootnote(stringResource(R.string.sign_in_again_jmap_footnote))
                else -> GroupFootnote(stringResource(R.string.sign_in_again_footnote))
            }
        }
        PrimaryButton(
            stringResource(if (isChecking) R.string.imap_checking else R.string.imap_sign_in),
            onClick = submit,
            enabled = !isChecking && password.isNotEmpty(),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
