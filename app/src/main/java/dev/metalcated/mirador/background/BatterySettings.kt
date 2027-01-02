package dev.metalcated.mirador.background

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Android's battery settings for Mirador. Until the person chooses Unrestricted there, Android
 * holds background checks back while the phone rests, for hours overnight, and new mail notifies
 * that much later. Mirador only opens the page: asking for the exception in a prompt of its own
 * is against Google Play's rules for an app like this one.
 */
object BatterySettings {
    /** A page of Android's settings, by its action, and whether it is opened for Mirador alone. */
    data class Page(val action: String, val ofMirador: Boolean)

    /** Android 12 names the choice Unrestricted, on the app's own page; before it, Don't optimize, in a list of all apps. */
    val hasUnrestricted: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** Mirador's battery page. Not among the SDK's constants, and a phone's maker can leave it out. */
    private const val APP_BATTERY_USAGE = "android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL"

    /** Whether Android's battery saving holds Mirador's background checks back. */
    fun holdsBack(context: Context): Boolean =
        !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** The pages to try, the nearest to the choice first; every phone has the last. */
    fun pages(hasUnrestricted: Boolean): List<Page> = listOfNotNull(
        Page(APP_BATTERY_USAGE, ofMirador = true).takeIf { hasUnrestricted },
        Page(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, ofMirador = false),
        Page(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ofMirador = true),
    )

    /** Opens the first of [pages] that [start] can. */
    fun open(pages: List<Page>, start: (Page) -> Unit) {
        for (page in pages) {
            try {
                return start(page)
            } catch (_: ActivityNotFoundException) {
                // Not on this phone: the next one.
            } catch (_: SecurityException) {
                // There, but not for other apps to open.
            }
        }
    }

    fun open(context: Context) = open(pages(hasUnrestricted)) { page ->
        val intent = Intent(page.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (page.ofMirador) intent.data = Uri.fromParts("package", context.packageName, null)
        context.startActivity(intent)
    }
}
