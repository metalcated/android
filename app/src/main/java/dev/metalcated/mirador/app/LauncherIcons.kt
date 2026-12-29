package dev.metalcated.mirador.app

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import android.os.Build
import dev.metalcated.mirador.model.AppIcon
import dev.metalcated.mirador.model.DeviceSettings
import dev.metalcated.mirador.model.LauncherIcon

/**
 * The launcher's icon ([AppIcon]). Android gives an app the icon of the entry that opens it, so
 * the manifest has one for each icon, all opening MainActivity, and the one picked is on. Android
 * keeps which, through restarts and updates.
 */
class LauncherIcons(private val context: Context) : LauncherIcon {
    private val packages: PackageManager = context.packageManager

    override fun show(icon: AppIcon) {
        // The one picked first: the app is never without an entry.
        val changes = AppIcon.entries.filter { isOn(it) != (it == icon) }.sortedByDescending { it == icon }
        if (changes.isEmpty()) return
        fun state(of: AppIcon) = if (of == icon) COMPONENT_ENABLED_STATE_ENABLED else COMPONENT_ENABLED_STATE_DISABLED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // All at once, so the launcher hears of one change.
            packages.setComponentEnabledSettings(changes.map { PackageManager.ComponentEnabledSetting(entry(it), state(it), DONT_KILL_APP) })
        } else {
            for (change in changes) packages.setComponentEnabledSetting(entry(change), state(change), DONT_KILL_APP)
        }
    }

    /** Until a first pick, as the manifest has them: the app's own icon alone. */
    private fun isOn(icon: AppIcon): Boolean = when (packages.getComponentEnabledSetting(entry(icon))) {
        COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.Sealed
        COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }

    private fun entry(icon: AppIcon) = ComponentName(context.packageName, "$NAMESPACE.${icon.alias}")

    private companion object {
        /** The manifest's names are under it, whatever id the app is installed with. */
        const val NAMESPACE = "dev.metalcated.mirador"
    }
}

/**
 * The app was updated: a version without the icon picked has no entry on for it, and the app
 * would be gone from the launcher, so its own icon comes back.
 */
class LauncherIconReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) LauncherIcons(context).show(DeviceSettings.live(context).appIcon)
    }
}
