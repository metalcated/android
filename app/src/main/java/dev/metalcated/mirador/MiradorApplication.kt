package dev.metalcated.mirador

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import dev.metalcated.mirador.background.BackgroundRefresh
import dev.metalcated.mirador.background.FirebasePushTokens
import dev.metalcated.mirador.background.PushConfig
import dev.metalcated.mirador.background.SystemNotifier
import dev.metalcated.mirador.background.UsageCounts
import kotlinx.coroutines.launch

/**
 * The app: counts each time it comes to the front (`UsageCounts`), and sets up the new mail
 * channel and the background refresh, which checks for mail while Mirador is not in front.
 */
class MiradorApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SystemNotifier.makeChannel(this)
        BackgroundRefresh.keepPeriodic(this)
        // Firebase is set up by the app, and only in a build that pushes (no token until push is on).
        if (PushConfig.available) FirebasePushTokens.start(this)
        val usage = UsageCounts.live(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    owner.lifecycleScope.launch { usage.opened() }
                }
            },
        )
    }
}
