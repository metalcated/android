package dev.metalcated.mirador.features.addaccount

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.text

// What both ways of a computer's code share: the pages, the camera and the rows (iOS: CodeScanner).

private val PageWidth = 440.dp

/** A step's page, which scrolls, over its own button, which stays in view under a long list. */
@Composable
internal fun ScanPage(button: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.widthIn(max = PageWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
        if (button != null) Box(Modifier.widthIn(max = PageWidth).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) { button() }
    }
}

// The camera

private enum class CameraAccess { NotAsked, Allowed, Denied, None }

private fun cameraAccess(context: Context, asked: Boolean): CameraAccess = when {
    !context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> CameraAccess.None
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> CameraAccess.Allowed
    else -> if (asked) CameraAccess.Denied else CameraAccess.NotAsked
}

/** What the phone is called, as its computer shows it: the name its owner gave it, or the model's. */
fun deviceName(context: Context): String =
    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL

/**
 * The camera looking for a code Mirador shows on a computer, over [how] to have it shown there;
 * or why there is no camera. For both ways: accounts that come here ([ComputerScanScreen]) and
 * those that go to a computer (`ComputerHandoverScreen`). [saw] hears of each code and what the
 * computer knows this phone as.
 */
@Composable
internal fun CodeScanner(how: String, saw: (text: String, deviceName: String) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val colors = MiradorTheme.colors
    var asked by rememberSaveable { mutableStateOf(false) }
    var access by remember { mutableStateOf(cameraAccess(context, asked)) }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        asked = true
        access = cameraAccess(context, asked = true)
    }
    LaunchedEffect(Unit) { if (access == CameraAccess.NotAsked) question.launch(Manifest.permission.CAMERA) }
    // Allowed in Android's Settings meanwhile.
    LifecycleResumeEffect(Unit) {
        access = cameraAccess(context, asked)
        onPauseOrDispose {}
    }
    ScanPage(
        button = if (access != CameraAccess.Denied) null else ({
            PrimaryButton(stringResource(R.string.computer_camera_allow), {
                // Refused for good, Android no longer asks: its own page has the switch.
                if (activity != null && activity.asksAgain()) question.launch(Manifest.permission.CAMERA) else openAppSettings(context)
            })
        }),
    ) {
        val shape = RoundedCornerShape(24.dp)
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp, bottom = 12.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(colors.surfaceHover)
                .border(1.dp, colors.borderSubtle, shape),
            contentAlignment = Alignment.Center,
        ) {
            when (access) {
                CameraAccess.NotAsked -> Unit
                CameraAccess.Allowed -> {
                    val label = stringResource(R.string.computer_camera)
                    CodeCamera(
                        saw = { saw(it, deviceName(context)) },
                        unavailable = { access = CameraAccess.None },
                        modifier = Modifier.fillMaxSize().semantics { contentDescription = label },
                    )
                }
                CameraAccess.Denied -> NoCamera(stringResource(R.string.computer_camera_denied))
                CameraAccess.None -> NoCamera(stringResource(R.string.computer_camera_none))
            }
        }
        Centred(how, colors.textSecondary)
        Centred(stringResource(R.string.computer_same_network), colors.textTertiary)
    }
}

private fun Activity.asksAgain() = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)

private fun openAppSettings(context: Context) =
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))

@Composable
private fun NoCamera(why: String) {
    Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(MiradorIcon.EyeOff, size = 28.dp, tint = MiradorTheme.colors.textTertiary)
        Centred(why, MiradorTheme.colors.textSecondary)
    }
}

@Composable
internal fun Centred(text: String, color: Color) =
    Text(text, style = MiradorTextStyle.Subhead.style, color = color, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())

@Composable
internal fun CentredTitle(text: String) =
    Text(text, style = MiradorTextStyle.Headline.style, color = MiradorTheme.colors.textPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())

/** The number that this phone and a computer both show, "482 913". */
@Composable
internal fun NumberToCompare(number: String) {
    Text(
        number,
        style = MiradorTextStyle.Subject.style.copy(fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
        color = MiradorTheme.colors.textPrimary,
        maxLines = 1,
        // Read out at once, digit by digit.
        modifier = Modifier.semantics {
            liveRegion = LiveRegionMode.Assertive
            contentDescription = number.toList().joinToString(" ")
        },
    )
}

/**
 * An account or a calendar that comes from a computer, or goes to one. What needs something says
 * so in amber. With a `toggleable` for its [modifier] it [isSwitch]: read as one, by its title.
 */
@Composable
internal fun ScannedRow(
    title: String,
    detail: String?,
    icon: MiradorIcon,
    tint: Color,
    divider: Boolean,
    modifier: Modifier = Modifier,
    isSwitch: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    val colors = MiradorTheme.colors
    Column(Modifier.fillMaxWidth()) {
        if (divider) RowDivider()
        Row(
            modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).semantics(mergeDescendants = !isSwitch) {},
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, tint = tint)
                Column(Modifier.weight(1f)) {
                    // On as many lines as it takes: an address cut short may not say which account it is.
                    Text(title, style = MiradorTextStyle.Body.style, color = colors.textPrimary)
                    if (detail != null) {
                        Text(detail, style = MiradorTextStyle.Footnote.style, color = if (tint == colors.accentAmber) colors.accentAmber else colors.textTertiary)
                    }
                }
            }
            trailing()
        }
    }
}
