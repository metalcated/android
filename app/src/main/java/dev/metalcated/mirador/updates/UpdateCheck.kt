package dev.metalcated.mirador.updates

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import dev.metalcated.mirador.BuildConfig
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A newer Mirador. [name] is its version, such as "0.1.1201"; null when the store doesn't say which it is. */
data class NewVersion(val name: String?)

/** What the last check for a newer version found. */
data class UpdateState(
    /** A newer version that is there to take. */
    val found: NewVersion? = null,
    /** A check is running. */
    val isChecking: Boolean = false,
    /** How the last check ended; null before the first. */
    val last: Outcome? = null,
    /** [found] has not been told over the mail yet (`UpdateHost`). */
    val isNews: Boolean = false,
) {
    enum class Outcome { Current, Newer, Failed }
}

/** Where a copy of Mirador comes from, and so where its updates are. */
interface UpdateSource {
    /** The page a newer version is taken from. */
    val page: String

    /** The newer version there, or null when this one is the newest. Throws when it gets no answer. */
    suspend fun newer(): NewVersion?
}

/**
 * Looks for a newer Mirador where this copy came from: Google Play when Play installed it,
 * Mirador's GitHub releases for a downloaded APK or a build of one's own. It looks each time
 * Mirador comes to the front, at most every six hours, as on the computers, and has no switch.
 * It only says that a version is there: Play or the person installs it.
 *
 * The question names no person, phone or version, and the answer goes nowhere but the screen.
 */
class UpdateCheck(
    val source: UpdateSource,
    private val preferences: SharedPreferences,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Mirador came to the front: looks again when the last answer is six hours old. */
    suspend fun cameToFront() {
        // Never less than nothing: a clock set back must not stop the checks.
        val isRecent = now() - preferences.getLong(LAST, 0) in 0 until EVERY_MS
        // Started anew since a newer version was found: asked again, so Settings offers it.
        val isLost = state.value.found == null && preferences.getBoolean(WAITING, false)
        if (!isRecent || isLost) check()
    }

    /** Looks now, as About's Check for updates does. */
    suspend fun check() {
        var started = false
        _state.update {
            started = !it.isChecking
            it.copy(isChecking = true)
        }
        if (!started) return
        try {
            val found = source.newer()
            preferences.edit().putLong(LAST, now()).putBoolean(WAITING, found != null).apply()
            _state.update {
                UpdateState(
                    found = found,
                    last = if (found == null) UpdateState.Outcome.Current else UpdateState.Outcome.Newer,
                    isNews = found != null && preferences.getString(TOLD, null) != told(found),
                )
            }
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(isChecking = false) }
            throw cancelled
        } catch (_: Exception) {
            // Offline, or no answer: asked again the next time Mirador comes to the front.
            _state.update { it.copy(isChecking = false, last = UpdateState.Outcome.Failed) }
        }
    }

    /** The newer version was told over the mail: once for each. Settings goes on offering it. */
    fun told() {
        val found = state.value.found ?: return
        preferences.edit().putString(TOLD, told(found)).apply()
        _state.update { it.copy(isNews = false) }
    }

    private fun told(version: NewVersion) = version.name ?: "after ${BuildConfig.VERSION_NAME}"

    companion object {
        val EVERY_MS = TimeUnit.HOURS.toMillis(6)
        /** When a check last got an answer, whether it was a newer version, and the last one told. */
        private const val LAST = "lastAnswer"
        private const val WAITING = "waiting"
        private const val TOLD = "told"

        @Volatile private var shared: UpdateCheck? = null

        /** The app's own. */
        fun of(context: Context): UpdateCheck = shared ?: synchronized(this) {
            shared ?: context.applicationContext.let { app ->
                UpdateCheck(
                    if (isFromPlay(app)) PlayUpdates(app) else GitHubUpdates(),
                    app.getSharedPreferences("updates", Context.MODE_PRIVATE),
                )
            }.also { shared = it }
        }

        /** Whether Google Play installed this copy. */
        private fun isFromPlay(context: Context): Boolean = installer(context) == "com.android.vending"

        private fun installer(context: Context): String? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        /** Whether [a] is a newer version than [b], number by number: 0.1.1201 is newer than 0.1.13. */
        fun isNewer(a: String, b: String): Boolean {
            val left = numbers(a) ?: return false
            val right = numbers(b) ?: return false
            for (i in 0 until maxOf(left.size, right.size)) {
                val order = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
                if (order != 0) return order > 0
            }
            return false
        }

        private fun numbers(version: String): List<Long>? =
            version.trim().split('.').map { it.toLongOrNull() ?: return null }
    }
}
