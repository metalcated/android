package dev.metalcated.mirador.updates

import android.content.Context
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Google Play, for a copy that Play installed: the Play Store on the phone says whether it has
 * a newer one (it knows what it installed), and its page of Mirador has the Update button. Play
 * gives no version's name.
 */
class PlayUpdates(private val context: Context) : UpdateSource {
    override val page = "https://play.google.com/store/apps/details?id=${context.packageName}"

    override suspend fun newer(): NewVersion? = suspendCancellableCoroutine { waiting ->
        AppUpdateManagerFactory.create(context).appUpdateInfo
            .addOnSuccessListener { info ->
                val isThere = when (info.updateAvailability()) {
                    UpdateAvailability.UPDATE_AVAILABLE, UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> true
                    else -> false
                }
                waiting.resume(if (isThere) NewVersion(null) else null)
            }
            .addOnFailureListener { waiting.resumeWithException(it) }
    }
}
