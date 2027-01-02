package dev.metalcated.mirador.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.metalcated.mirador.R
import dev.metalcated.mirador.background.BatterySettings
import dev.metalcated.mirador.background.NotificationButton
import dev.metalcated.mirador.background.NotificationSound
import dev.metalcated.mirador.background.NotificationSoundPreview
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.MenuRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.NoticeRow
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.ToggleRow
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.FoldersChoice
import dev.metalcated.mirador.model.displayName
import dev.metalcated.mirador.model.loadNotificationSettings
import dev.metalcated.mirador.model.notifies
import dev.metalcated.mirador.model.setNotifies
import dev.metalcated.mirador.model.setNotificationButton
import dev.metalcated.mirador.model.setNotificationSound
import dev.metalcated.mirador.model.setPreference
import dev.metalcated.mirador.model.standardPreferences

/**
 * 08 · Settings · Notifications (iOS: NotificationSettingsView): whether new mail notifies,
 * about which folders (the Mac's Notify about), with a sound and which one, the badge, which accounts notify, and the buttons a notification shows (the
 * Mac's Notification buttons). While Android's battery saving can make notifications late, it
 * says so and opens the page that changes it. What is notified is Notifications' own work; this page keeps
 * the switches (the engine's preferences, each account's, and the buttons, kept on the device).
 */
@Composable
fun NotificationSettingsScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    // Battery and notifications may have changed in the system's settings while the app was away.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.loadNotificationSettings() }
    }
    SettingsScreen(stringResource(R.string.notifications), SheetLeading.Back, onBack) {
        GroupCard {
            ToggleRow(
                stringResource(R.string.notify_new_mail), preferences.notifications,
                { on -> model.setPreference { it.copy(notifications = on) } },
                icon = MiradorIcon.Bell, divider = false,
            )
            // The Mac's Notify about: mail a filter files away is in a folder, not the inbox.
            MenuRow(
                stringResource(R.string.notify_about),
                selection = FoldersChoice.of(preferences.notifyAllFolders),
                options = FoldersChoice.entries.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(notifyAllFolders = choice.allFolders) } },
                icon = MiradorIcon.Folder, enabled = preferences.notifications,
            )
            ToggleRow(
                stringResource(R.string.play_a_sound), preferences.notificationSound,
                { on -> model.setPreference { it.copy(notificationSound = on) } },
                icon = MiradorIcon.Bell, enabled = preferences.notifications,
            )
            if (preferences.notifications && preferences.notificationSound) {
                val context = LocalContext.current
                MenuRow(
                    stringResource(R.string.notification_sound),
                    selection = state.notifications.sound,
                    options = NotificationSound.entries.map { it to stringResource(it.label) },
                    onSelect = { sound ->
                        NotificationSoundPreview.play(context, sound)
                        model.setNotificationSound(sound)
                    },
                    icon = MiradorIcon.Bell,
                )
            }
            ToggleRow(
                stringResource(R.string.badge_app_icon), preferences.badge,
                { on -> model.setPreference { it.copy(badge = on) } },
                icon = MiradorIcon.Inbox,
            )
            // What the number counts: mail a filter files away is in a folder, not the inbox.
            MenuRow(
                stringResource(R.string.badge_counts),
                selection = FoldersChoice.of(preferences.badgeAllFolders),
                options = FoldersChoice.entries.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(badgeAllFolders = choice.allFolders) } },
                icon = MiradorIcon.Folder,
                enabled = preferences.badge,
            )
        }
        // What notifies, as Notify about says, and what the badge counts.
        GroupFootnote(
            stringResource(
                when {
                    preferences.notifyAllFolders && preferences.badgeAllFolders -> R.string.notifications_all_folders_badge_footnote
                    preferences.notifyAllFolders -> R.string.notifications_all_folders_footnote
                    preferences.badgeAllFolders -> R.string.notifications_badge_all_folders_footnote
                    else -> R.string.notifications_footnote
                },
            ),
        )

        if (preferences.notifications && state.notifications.canComeLate) BatteryHint()

        SettingsHeader(stringResource(R.string.from_header))
        GroupCard {
            state.accounts.forEachIndexed { index, account ->
                ToggleRow(
                    account.displayName, state.notifies(account.id),
                    { on -> model.setNotifies(on, account.id) },
                    icon = MiradorIcon.Mail, divider = index > 0, enabled = preferences.notifications,
                )
            }
        }

        SettingsHeader(stringResource(R.string.notification_buttons_header))
        GroupCard {
            NotificationButton.entries.forEachIndexed { index, button ->
                ToggleRow(
                    stringResource(button.title), button in state.notifications.buttons,
                    { on -> model.setNotificationButton(button, on) },
                    icon = button.icon, divider = index > 0, enabled = preferences.notifications,
                )
            }
        }
        GroupFootnote(stringResource(R.string.notification_actions_footnote))
    }
}

/** Why new mail can notify late on this phone, and the way to the setting of Android's that changes it. */
@Composable
private fun BatteryHint() {
    val colors = MiradorTheme.colors
    val context = LocalContext.current
    SettingsHeader(stringResource(R.string.battery_header))
    GroupCard {
        NoticeRow(MiradorIcon.Clock, colors.accent, stringResource(R.string.battery_holds_back))
        ListRow(
            stringResource(R.string.open_battery_settings),
            icon = MiradorIcon.Settings,
            titleColor = colors.accent,
            onClick = { BatterySettings.open(context) },
        )
    }
    GroupFootnote(stringResource(if (BatterySettings.hasUnrestricted) R.string.battery_unrestricted_footnote else R.string.battery_dont_optimize_footnote))
}
