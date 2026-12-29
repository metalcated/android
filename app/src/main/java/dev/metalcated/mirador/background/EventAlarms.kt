package dev.metalcated.mirador.background

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateUtils
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.EventReminder
import dev.metalcated.mirador.model.clockChanged
import dev.metalcated.mirador.model.isAllDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** A reminder of an event, before it becomes a notification: which event, when it shows, and what it says. */
data class EventAlert(
    val key: EventKey,
    /** Which of its series it is. */
    val occurrence: String?,
    val title: String,
    val place: String,
    val startsAtMs: Long,
    val endsAtMs: Long,
    val isAllDay: Boolean,
    /** When it shows, in ms since 1970. */
    val fireAtMs: Long,
) {
    /**
     * Its alarm's id. What it says is in it, so an event that was moved or renamed gets another
     * alarm in place of the one it had.
     */
    val id: String
        get() = "event:" + listOf(key.calendarId, key.address, occurrence.orEmpty(), fireAtMs, startsAtMs, endsAtMs, title, place)
            .joinToString("\u0000").toByteArray().let(java.util.UUID::nameUUIDFromBytes)

    /** Its notification's: a later reminder of the same event takes the earlier one's place. */
    val tag: String get() = "event:${key.calendarId}:${key.address}:${occurrence.orEmpty()}"

    companion object {
        fun of(reminder: EventReminder) = reminder.event.let {
            EventAlert(it.key, it.occurrence, it.title, it.place, it.startsAtMs, it.endsAtMs, it.isAllDay, reminder.atMs)
        }
    }
}

/**
 * The calendar's reminders shown at their time (iOS: a `UNCalendarNotificationTrigger` each): an
 * alarm for each, which posts the notification when it goes off ([EventReminderReceiver]), as
 * [SnoozeAlarms] does for snoozes. The ids of those set are kept in
 * [NotificationStore.eventAlarms], as the system does not list alarms.
 */
internal class EventAlarms(private val context: Context, private val store: NotificationStore) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Sets an alarm for each of [alerts] that has none yet, and takes back those not among them. */
    @Synchronized
    fun set(alerts: List<EventAlert>) {
        val byId = alerts.associateBy { it.id }
        val before = store.eventAlarms
        for (gone in before - byId.keys) {
            PendingIntent.getBroadcast(context, gone.hashCode(), intent(gone), SystemNotifier.FLAGS or PendingIntent.FLAG_NO_CREATE)?.let {
                alarms.cancel(it)
                it.cancel()
            }
        }
        for ((id, alert) in byId) {
            // Alarms do not outlive a restart, their intents neither: one still there is still set.
            if (id in before && PendingIntent.getBroadcast(context, id.hashCode(), intent(id), SystemNotifier.FLAGS or PendingIntent.FLAG_NO_CREATE) != null) continue
            val pending = PendingIntent.getBroadcast(context, id.hashCode(), intent(id).put(alert), SystemNotifier.FLAGS)
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alert.fireAtMs, pending)
                else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alert.fireAtMs, pending)
            } catch (_: SecurityException) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alert.fireAtMs, pending)
            }
        }
        store.eventAlarms = byId.keys.toSet()
    }

    private fun intent(id: String) = Intent(context, EventReminderReceiver::class.java).setAction(REMIND).setIdentifier(id)

    companion object {
        private const val REMIND = "dev.metalcated.mirador.EVENT_REMINDER"
        /** A tap: MainActivity opens the event. */
        private const val OPEN = "dev.metalcated.mirador.OPEN_EVENT"
        private const val CALENDAR = "mirador.calendar"
        private const val ADDRESS = "mirador.address"
        private const val OCCURRENCE = "mirador.occurrence"
        private const val TITLE = "mirador.title"
        private const val PLACE = "mirador.place"
        private const val STARTS = "mirador.starts"
        private const val ENDS = "mirador.ends"
        private const val ALL_DAY = "mirador.allDay"
        private const val AT = "mirador.at"
        private const val CHANNEL = "calendar"
        private const val NOTE = 3

        private fun Intent.put(alert: EventAlert) = this
            .putExtra(CALENDAR, alert.key.calendarId).putExtra(ADDRESS, alert.key.address).putExtra(OCCURRENCE, alert.occurrence)
            .putExtra(TITLE, alert.title).putExtra(PLACE, alert.place)
            .putExtra(STARTS, alert.startsAtMs).putExtra(ENDS, alert.endsAtMs).putExtra(ALL_DAY, alert.isAllDay)
            .putExtra(AT, alert.fireAtMs)

        private fun Intent.key(): EventKey? {
            return EventKey(getStringExtra(CALENDAR) ?: return null, getStringExtra(ADDRESS) ?: return null)
        }

        /** The reminder an alarm stands for; null for an intent that is not one. */
        internal fun alertOf(intent: Intent): EventAlert? {
            if (intent.action != REMIND) return null
            return EventAlert(
                key = intent.key() ?: return null,
                occurrence = intent.getStringExtra(OCCURRENCE),
                title = intent.getStringExtra(TITLE).orEmpty(),
                place = intent.getStringExtra(PLACE).orEmpty(),
                startsAtMs = intent.getLongExtra(STARTS, 0),
                endsAtMs = intent.getLongExtra(ENDS, 0),
                isAllDay = intent.getBooleanExtra(ALL_DAY, false),
                fireAtMs = intent.getLongExtra(AT, 0),
            )
        }

        /** The event a tapped reminder opened the app with, and which of its series, if one did. */
        fun opened(intent: Intent?): Pair<EventKey, String?>? {
            if (intent?.action != OPEN) return null
            return (intent.key() ?: return null) to intent.getStringExtra(OCCURRENCE)
        }

        /** Shows a reminder now: the event's title, and when and where it is. */
        internal fun show(context: Context, alert: EventAlert) {
            val manager = NotificationManagerCompat.from(context)
            val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!allowed || !manager.areNotificationsEnabled()) return
            val system = context.getSystemService(NotificationManager::class.java)
            system.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.calendar_channel), NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = context.getString(R.string.calendar_channel_about) },
            )
            val open = SystemNotifier.mainActivity(context).setAction(OPEN).setIdentifier(alert.tag).put(alert)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val note = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_calendar)
                .setColor(ContextCompat.getColor(context, R.color.accent))
                .setContentTitle(alert.title.ifEmpty { context.getString(R.string.calendar_no_title) })
                .setContentText(listOf(time(context, alert), alert.place).filter { it.isNotEmpty() }.joinToString(" · "))
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setWhen(alert.startsAtMs)
                .setShowWhen(!alert.isAllDay)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, alert.tag.hashCode(), open, SystemNotifier.FLAGS))
                .build()
            try {
                manager.notify(alert.tag, NOTE, note)
            } catch (_: SecurityException) {
                // Turned off between the check and the post: nothing shows.
            }
        }

        /** When it is, in the phone's words: its times when it starts today, with the day else. */
        private fun time(context: Context, alert: EventAlert): String {
            val day = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL
            return when {
                // Its end is the midnight after its last day.
                alert.isAllDay -> DateUtils.formatDateRange(context, alert.startsAtMs, maxOf(alert.startsAtMs, alert.endsAtMs - 1), day)
                DateUtils.isToday(alert.startsAtMs) -> DateUtils.formatDateRange(context, alert.startsAtMs, alert.endsAtMs, DateUtils.FORMAT_SHOW_TIME)
                else -> DateUtils.formatDateRange(context, alert.startsAtMs, alert.endsAtMs, day or DateUtils.FORMAT_SHOW_TIME)
            }
        }
    }
}

/** An event's reminder whose time came: shown now. */
class EventReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        EventAlarms.show(context, EventAlarms.alertOf(intent) ?: return)
    }
}

/**
 * The phone started again, was updated, or its clock changed: alarms are gone, or are for the
 * old time zone, so the reminders are set again.
 */
class EventClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in CHANGES) return
        val pending = goAsync()
        scope.launch(Dispatchers.Main) {
            try {
                BackgroundModel.of(context).clockChanged()
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val CHANGES = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)
        val scope = CoroutineScope(SupervisorJob())
    }
}
