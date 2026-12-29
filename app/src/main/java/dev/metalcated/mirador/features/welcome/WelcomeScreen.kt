package dev.metalcated.mirador.features.welcome

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.app.AppLayout
import dev.metalcated.mirador.app.WindowShape
import dev.metalcated.mirador.app.duo.DuoPosture
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.MicrosoftLogo
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.ProviderButton
import dev.metalcated.mirador.engine.OAuthProvider
import dev.metalcated.mirador.features.addaccount.MailAloneOffer

/**
 * 01 · Welcome: connect the first account. Laid out for the [window] (iOS: WelcomeView): the
 * phone's (the words, then the sign-ins at the bottom); a tablet's, the words and the buttons
 * together a little below the middle; a foldable's open screen, the words on the left half and
 * the sign-ins on the right (book), or above and below the crease (tabletop).
 */
@Composable
fun WelcomeScreen(
    isSigningIn: Boolean,
    onSignIn: (OAuthProvider) -> Unit,
    onOtherAddress: () -> Unit,
    /** The Gmail form, with an app password: Google's button while its sign-in is closed to new accounts. */
    onGmail: () -> Unit,
    /** The accounts of Mirador on a computer, from the code it shows. */
    onComputer: () -> Unit,
    window: WindowShape? = null,
    /** Microsoft's sign-in once more, for the mail alone; null when it is not offered. */
    onMailAlone: (() -> Unit)? = null,
) {
    val colors = MiradorTheme.colors
    val isTablet = window != null && window.isTablet && window.layout != AppLayout.Compact
    val posture = window?.takeIf { !isTablet }?.posture
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.bgList)) {
        val width = maxWidth
        val height = maxHeight
        val buttons = @Composable { Buttons(isSigningIn, onSignIn, onOtherAddress, onGmail, onComputer, onMailAlone) }
        when {
            isTablet -> Column(
                Modifier.fillMaxSize().safeDrawingPadding().offset(y = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(72.dp, Alignment.CenterVertically),
            ) {
                Hero(subtitle = R.string.welcome_subtitle_tablet, subtitleWidth = 440.dp)
                Box(Modifier.width(ActionsWidth)) { buttons() }
            }
            // 01 · Welcome · Open landscape: the icon and the words on the left half, the
            // sign-ins on the right, each centred in its half, clear of the crease.
            posture == DuoPosture.Landscape -> Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(width / 2), contentAlignment = Alignment.Center) { Hero() }
                Box(Modifier.weight(1f).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.widthIn(max = ActionsWidth)) { buttons() }
                }
            }
            // 01 · Welcome · Open portrait: the icon and the words end 64 above the crease, the
            // sign-ins start 96 below it.
            posture == DuoPosture.Portrait -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(height / 2).padding(bottom = 64.dp), contentAlignment = Alignment.BottomCenter) { Hero() }
                Box(Modifier.widthIn(max = ActionsWidth).padding(top = 96.dp).padding(horizontal = 20.dp)) { buttons() }
            }
            else -> Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                Hero()
                Spacer(Modifier.weight(1f))
                Box(Modifier.widthIn(max = ActionsWidth).padding(bottom = 16.dp)) { buttons() }
            }
        }
    }
}

/** The kit's 354 dp buttons' width. */
private val ActionsWidth = 354.dp

/** The sign-ins: Google, Microsoft, another address, a computer's accounts, and the promise under them. */
@Composable
private fun Buttons(
    isSigningIn: Boolean,
    onSignIn: (OAuthProvider) -> Unit,
    onOtherAddress: () -> Unit,
    onGmail: () -> Unit,
    onComputer: () -> Unit,
    onMailAlone: (() -> Unit)?,
) {
    val colors = MiradorTheme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Until Google has reviewed Mirador, a new Gmail account comes in with an app password
        // (`OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW`).
        val google = { if (OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW) onSignIn(OAuthProvider.Google) else onGmail() }
        ProviderButton(stringResource(R.string.continue_with_google), google, enabled = !isSigningIn) {
            Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(20.dp))
        }
        ProviderButton(stringResource(R.string.continue_with_microsoft), { onSignIn(OAuthProvider.Microsoft) }, enabled = !isSigningIn) {
            MicrosoftLogo()
        }
        if (onMailAlone != null && !isSigningIn) MailAloneOffer(onMailAlone = onMailAlone)
        Column(Modifier.padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TextAction(stringResource(R.string.use_another_address), !isSigningIn, onOtherAddress)
            TextAction(stringResource(R.string.computer_scan), !isSigningIn, onComputer)
        }
        // Centred like the lines above when a language takes two lines to say it (Russian).
        Text(stringResource(R.string.private_by_default), style = MiradorTextStyle.Footnote.style, color = colors.textTertiary, textAlign = TextAlign.Center)
    }
}

/** One of the ways in under the providers' buttons. */
@Composable
private fun TextAction(title: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        title,
        style = MiradorTextStyle.BodyMedium.style,
        color = MiradorTheme.colors.accent,
        textAlign = TextAlign.Center,
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(8.dp),
    )
}

/** The icon, "Connect your inbox", and where the mail stays ([subtitle], wrapped at [subtitleWidth]). */
@Composable
private fun Hero(subtitle: Int = R.string.welcome_subtitle, subtitleWidth: Dp = 300.dp) {
    val colors = MiradorTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Image(painterResource(R.drawable.app_icon_preview), contentDescription = null, modifier = Modifier.size(112.dp))
        val title = stringResource(R.string.connect_your_inbox)
        val word = stringResource(R.string.connect_your_inbox_word)
        Text(
            text = buildAnnotatedString {
                val at = title.indexOf(word)
                if (at < 0) {
                    append(title)
                } else {
                    append(title.substring(0, at))
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(word) }
                    append(title.substring(at + word.length))
                }
            },
            style = MiradorTextStyle.LargeTitle.style,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(subtitle),
            style = MiradorTextStyle.Subhead.style,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = subtitleWidth),
        )
    }
}
