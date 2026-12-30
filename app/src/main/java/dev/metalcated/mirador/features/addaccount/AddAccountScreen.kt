package dev.metalcated.mirador.features.addaccount

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.Brand
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MicrosoftLogo
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.engine.OAuthProvider

/**
 * 09 · Add account: a welcome in Welcome's voice (the fan of providers, the heading font), then Google,
 * Microsoft, another address and a computer's accounts as cards, each saying what it covers.
 */
@Composable
fun AddAccountScreen(
    isSigningIn: Boolean,
    onClose: () -> Unit,
    onSignIn: (OAuthProvider) -> Unit,
    onOtherAddress: () -> Unit,
    /**
     * The Gmail form, with an app password: the Google card's, while Google's sign-in is
     * closed to new accounts (`OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW`).
     */
    onGmail: () -> Unit,
    /** The accounts of Mirador on a computer, from the code it shows. */
    onComputer: () -> Unit,
    /** Microsoft's sign-in once more, for the mail alone, after one that asked for the calendars too; null when it is not offered. */
    onMailAlone: (() -> Unit)? = null,
) {
    val colors = MiradorTheme.colors
    // Off until the sheet is up, then each part comes in after the one above it.
    var arrived by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { arrived = true }
    // The provider being signed in with: its card shows it is working.
    var signingIn by remember { mutableStateOf<OAuthProvider?>(null) }
    LaunchedEffect(isSigningIn) { if (!isSigningIn) signingIn = null }
    val signIn = { provider: OAuthProvider ->
        signingIn = provider
        onSignIn(provider)
    }

    // The close button sits over the page, which scrolls under it.
    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val visible = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = visible)
                    .padding(start = 20.dp, end = 20.dp, top = CLOSE_BAR + 8.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Column(Modifier.widthIn(max = WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
                    Hero(arrived)
                    Column(
                        Modifier.padding(top = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ProviderCard(
                            title = stringResource(R.string.add_account_google),
                            detail = stringResource(
                                if (OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW) R.string.add_account_google_detail else R.string.add_account_google_app_password,
                            ),
                            isWorking = isSigningIn && signingIn == OAuthProvider.Google,
                            enabled = !isSigningIn,
                            onClick = { if (OAuthProvider.GOOGLE_SIGN_IN_FOR_NEW) signIn(OAuthProvider.Google) else onGmail() },
                            modifier = Modifier.arrival(arrived, order = 2),
                        ) {
                            Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(22.dp))
                        }
                        ProviderCard(
                            title = stringResource(R.string.add_account_microsoft),
                            detail = stringResource(R.string.add_account_microsoft_detail),
                            isWorking = isSigningIn && signingIn == OAuthProvider.Microsoft,
                            enabled = !isSigningIn,
                            onClick = { signIn(OAuthProvider.Microsoft) },
                            modifier = Modifier.arrival(arrived, order = 3),
                        ) {
                            MicrosoftLogo()
                        }
                        ProviderCard(
                            title = stringResource(R.string.another_address),
                            detail = stringResource(R.string.add_account_other_detail),
                            isWorking = false,
                            enabled = !isSigningIn,
                            onClick = onOtherAddress,
                            modifier = Modifier.arrival(arrived, order = 4),
                        ) {
                            Icon(MiradorIcon.Mail, tint = colors.accent)
                        }
                        ProviderCard(
                            title = stringResource(R.string.computer_scan),
                            detail = stringResource(R.string.computer_scan_detail),
                            isWorking = false,
                            enabled = !isSigningIn,
                            onClick = onComputer,
                            modifier = Modifier.arrival(arrived, order = 5),
                        ) {
                            Icon(MiradorIcon.Qr, tint = colors.accent)
                        }
                        if (onMailAlone != null && !isSigningIn) {
                            MailAloneOffer(Modifier.padding(top = 4.dp)) {
                                signingIn = OAuthProvider.Microsoft
                                onMailAlone()
                            }
                        }
                    }
                    Row(
                        Modifier
                            .padding(top = 24.dp)
                            .arrival(arrived, order = 6)
                            .semantics(mergeDescendants = true) {},
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MiradorIcon.Lock, size = 13.dp, tint = colors.textTertiary)
                        Text(stringResource(R.string.private_by_default), style = MiradorTextStyle.Footnote.style, color = colors.textTertiary, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
            GlassIconButton(MiradorIcon.X, stringResource(R.string.close), onClose)
        }
    }
}

/**
 * After a sign-in at Microsoft that asked for the calendars too and came to nothing: the mail
 * alone, as an organization may allow only that.
 */
@Composable
internal fun MailAloneOffer(modifier: Modifier = Modifier, onMailAlone: () -> Unit) {
    val colors = MiradorTheme.colors
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.calendar_mail_alone_about),
            style = MiradorTextStyle.Footnote.style, color = colors.textTertiary, textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.calendar_mail_alone),
            style = MiradorTextStyle.BodyMedium.style, color = colors.accent, textAlign = TextAlign.Center,
            modifier = Modifier.clickable(role = Role.Button, onClick = onMailAlone).padding(12.dp),
        )
    }
}

/** The providers fanned out, the title and the line on privacy. */
@Composable
private fun Hero(arrived: Boolean) {
    val colors = MiradorTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.padding(bottom = 10.dp)) { ProviderFan(arrived) }
        val title = stringResource(R.string.add_account_title)
        val word = stringResource(R.string.add_account_title_word)
        Text(
            text = buildAnnotatedString {
                val at = title.lastIndexOf(word)
                if (at < 0) {
                    append(title)
                } else {
                    append(title.substring(0, at))
                    withStyle(SpanStyle(fontStyle = MiradorTextStyle.LargeTitleItalic.style.fontStyle)) { append(word) }
                    append(title.substring(at + word.length))
                }
            },
            style = MiradorTextStyle.LargeTitle.style,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.arrival(arrived, order = 1).semantics { heading() },
        )
        Text(
            stringResource(R.string.add_account_subtitle),
            style = MiradorTextStyle.Subhead.style,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp).arrival(arrived, order = 1),
        )
    }
}

/**
 * Google, Microsoft and a mail glyph on raised tiles, fanned out and overlapping: what can be
 * added, at a glance. They rise into place as the sheet comes up.
 */
@Composable
private fun ProviderFan(arrived: Boolean) {
    Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
        FanTile(arrived, angle = -10f, lift = 6.dp, order = 0) {
            Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(28.dp))
        }
        FanTile(arrived, angle = 0f, lift = (-4).dp, order = 1, fill = Brand.button, modifier = Modifier.zIndex(1f)) {
            Icon(MiradorIcon.Mail, size = 28.dp, tint = Color.White)
        }
        FanTile(arrived, angle = 10f, lift = 6.dp, order = 2) {
            MicrosoftLogo(size = 27.dp)
        }
    }
}

@Composable
private fun FanTile(
    arrived: Boolean,
    angle: Float,
    lift: Dp,
    order: Int,
    modifier: Modifier = Modifier,
    fill: Color? = null,
    logo: @Composable () -> Unit,
) {
    val colors = MiradorTheme.colors
    val shape = RoundedCornerShape(TILE_RADIUS)
    val progress = remember { Animatable(if (arrived) 1f else 0f) }
    LaunchedEffect(arrived) {
        if (arrived && progress.value < 1f) {
            kotlinx.coroutines.delay(50L * order)
            progress.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow))
        }
    }
    val opacity by animateFloatAsState(if (arrived) 1f else 0f, tween(300, delayMillis = 50 * order), label = "tile")
    Box(
        modifier
            .graphicsLayer {
                val p = progress.value
                rotationZ = angle * p
                translationY = (18.dp.toPx() + (lift.toPx() - 18.dp.toPx()) * p)
                alpha = opacity
            }
            .size(TILE_SIZE)
            .dropShadow(shape, Shadow(radius = 28.dp, color = Color.Black.copy(alpha = 0.22f), offset = DpOffset(0.dp, 8.dp)))
            .clip(shape)
            .background(colors.surfaceRaised)
            .then(if (fill != null) Modifier.background(fill) else Modifier.background(colors.surfaceHover))
            .border(1.dp, colors.borderSubtle, shape),
        contentAlignment = Alignment.Center,
    ) {
        logo()
    }
}

/**
 * A way to add an account: its logo on a tile, its name and what it covers, and a chevron
 * (a spinner while it signs in). Gives under the finger: a touch smaller and dimmer.
 */
@Composable
private fun ProviderCard(
    title: String,
    detail: String,
    isWorking: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    logo: @Composable () -> Unit,
) {
    val colors = MiradorTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val tileShape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(180), label = "press")
    Row(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (pressed) 0.85f else 1f
            }
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceHover)
            .border(1.dp, colors.borderSubtle, shape)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(tileShape)
                .background(colors.surfaceRaised)
                .border(1.dp, colors.borderSubtle, tileShape),
            contentAlignment = Alignment.Center,
        ) { logo() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MiradorTextStyle.Headline.style, color = colors.textPrimary)
            Text(detail, style = MiradorTextStyle.Footnote.style, color = colors.textTertiary)
        }
        Crossfade(isWorking, Modifier.width(20.dp), animationSpec = tween(200), label = "working") { working ->
            Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                if (working) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = colors.textSecondary, strokeWidth = 2.dp)
                } else {
                    Icon(MiradorIcon.Next, size = 16.dp, tint = colors.textTertiary)
                }
            }
        }
    }
}

/** Fades and rises into place, after the parts before it. */
@Composable
private fun Modifier.arrival(arrived: Boolean, order: Int): Modifier {
    val progress by animateFloatAsState(
        if (arrived) 1f else 0f,
        tween(550, delayMillis = 120 + 60 * order),
        label = "arrival",
    )
    return graphicsLayer {
        alpha = progress
        translationY = 14.dp.toPx() * (1f - progress)
    }
}

private val WIDTH = 440.dp

/** The close button's bar: the button and the room above it. */
private val CLOSE_BAR = 52.dp
private val TILE_SIZE = 68.dp
private val TILE_RADIUS = 20.dp
