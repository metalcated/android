package dev.metalcated.mirador.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.ToastView
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.firstSync
import dev.metalcated.mirador.updates.NewVersion
import dev.metalcated.mirador.updates.UpdateCheck
import kotlinx.coroutines.delay

/**
 * "Mirador 0.1.1201 is available" with Update, where the toast floats ([modifier] places it as
 * the toast): once for each version, for ten seconds, when no toast and no first sync has the
 * place. Settings and About go on offering it.
 */
@Composable
fun UpdateHost(state: AppState, modifier: Modifier = Modifier) {
    if (LocalInspectionMode.current) return
    val context = LocalContext.current
    val updates = remember(context) { UpdateCheck.of(context) }
    val update by updates.state.collectAsStateWithLifecycle()
    val inFront by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val version = update.found.takeIf {
        update.isNews && state.toast == null && state.firstSync == null && inFront.isAtLeast(Lifecycle.State.RESUMED)
    }
    // The words stay as they were while it fades out.
    val last = remember { arrayOfNulls<NewVersion>(1) }
    if (version != null) {
        last[0] = version
        LaunchedEffect(version) {
            delay(SHOWN_MS)
            updates.told()
        }
    }
    AnimatedVisibility(
        visible = version != null,
        modifier = modifier,
        enter = fadeIn(tween(250)),
        exit = fadeOut(tween(200)),
        label = "update",
    ) {
        last[0]?.let {
            ToastView(
                MiradorIcon.Download,
                updateText(it),
                action = stringResource(R.string.update_action),
                onAction = {
                    updates.told()
                    openUpdatePage(context, updates.source.page)
                },
            )
        }
    }
}

/** "Mirador 0.1.1201 is available.", or that a new version is, where Play doesn't name it. */
@Composable
fun updateText(version: NewVersion): String = when (val name = version.name) {
    null -> stringResource(R.string.update_available_unnamed)
    else -> stringResource(R.string.update_available, name)
}

/** Opens the page a newer version is taken from: the Play Store's own, or the browser's. */
fun openUpdatePage(context: Context, page: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

private const val SHOWN_MS = 10_000L
