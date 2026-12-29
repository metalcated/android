package dev.metalcated.mirador.model

import android.content.Context
import android.content.SharedPreferences
import dev.metalcated.mirador.background.NotificationButton
import dev.metalcated.mirador.background.NotificationSound
import dev.metalcated.mirador.background.UsageCounts
import dev.metalcated.mirador.design.LabelIcons
import dev.metalcated.mirador.design.ThemeColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * What the app keeps on this phone beside the engine's preferences (iOS: its `@AppStorage`
 * keys): the theme and its colors, the swipe actions, Inbox type and Inbox zero's look, the Contacts switch, Anonymous usage counts, where the
 * inbox was left (an account id and a category), and which accounts' inboxes were listed once. Nothing about mail. [preferences] null keeps it all in memory (the tests and previews).
 *
 * Every setting a person changes in Settings goes in Settings › Backup too: a new one here is
 * added to [PhoneSettings] (and its test), or left out there with the reason. The choices about
 * remote images are in the backup too, in a part every device reads ([imagesInBackup]).
 */
class DeviceSettings(
    private val preferences: SharedPreferences? = null,
    /** Where [UsageCounts] reads its switch. */
    private val usage: SharedPreferences? = null,
) {
    private val memory = mutableMapOf<String, Any>()

    /** Settings › Appearance › Theme. */
    var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.name == string(APPEARANCE) } ?: Appearance.System
        set(value) = put(preferences, APPEARANCE, value.name)

    /** Settings › Appearance › Colors. */
    var themeColors: ThemeColors
        get() = ThemeColors.of(string(THEME_COLORS))
        set(value) = put(preferences, THEME_COLORS, value.key)

    /** Settings › Appearance › Label icons. */
    var labelIcons: LabelIcons
        get() = LabelIcons.of(string(LABEL_ICONS))
        set(value) = put(preferences, LABEL_ICONS, value.key)

    /** Settings › Appearance › App icon. */
    var appIcon: AppIcon
        get() = AppIcon.of(string(APP_ICON))
        set(value) = put(preferences, APP_ICON, value.key)

    /** Settings › Swipe Actions, each place under its own key ([Swipes.read]). */
    var swipes: Swipes
        get() = Swipes.read(::string)
        set(value) {
            for ((key, choice) in value.kept) put(preferences, key, choice)
        }

    /** Settings › Appearance › Inbox type. */
    var inboxType: InboxType
        get() = InboxType.of(string(INBOX_TYPE))
        set(value) = put(preferences, INBOX_TYPE, value.key)

    /** Settings › Appearance › Inbox Zero: the sun and the moon, or Classic. */
    var zeroLook: ZeroLook
        get() = ZeroLook.of(string(ZERO_LOOK))
        set(value) = put(preferences, ZERO_LOOK, value.key)

    /** Settings › Appearance › Navigation: what gets around the mailboxes on a phone. */
    var phoneNavigation: PhoneNavigation
        get() = PhoneNavigation.of(string(PHONE_NAVIGATION))
        set(value) = put(preferences, PHONE_NAVIGATION, value.key)

    /**
     * Settings › Appearance › Accounts in the sidebar: a phone's sidebar lists the accounts too
     * while the slim sidebar beside it has them, as on the desktop. On until turned off.
     */
    var sidebarAccounts: Boolean
        get() = flag(preferences, SIDEBAR_ACCOUNTS, true)
        set(value) = put(preferences, SIDEBAR_ACCOUNTS, value)

    /** Whether the phone's sidebar has been in use before (`openPhoneSidebar`). */
    var hasOpenedSidebar: Boolean
        get() = flag(preferences, SIDEBAR_OPENED, false)
        set(value) = put(preferences, SIDEBAR_OPENED, value)

    /**
     * Settings › Appearance › Account colors: a bar in its account's colour at the left of
     * each row of a list of several accounts. Off until turned on, so the calm list stays the
     * default.
     */
    var accountColors: Boolean
        get() = flag(preferences, ACCOUNT_COLORS, false)
        set(value) = put(preferences, ACCOUNT_COLORS, value)

    /** The calendar's view last used, and the calendar the last new event went in: what the app remembers, not settings. */
    var calendarView: CalendarView
        get() = CalendarView.entries.firstOrNull { it.name == string(CALENDAR_VIEW) } ?: CalendarView.Month
        set(value) = put(preferences, CALENDAR_VIEW, value.name)

    var calendarForEvents: String?
        get() = string(CALENDAR_FOR_EVENTS)
        set(value) = put(preferences, CALENDAR_FOR_EVENTS, value)

    /** Settings › Privacy & Security › Contacts: off until turned on. */
    var contactsOn: Boolean
        get() = flag(preferences, CONTACTS, false)
        set(value) = put(preferences, CONTACTS, value)

    /** Settings › Privacy & Security › Anonymous usage counts: on unless turned off. */
    var usageCounts: Boolean
        get() = flag(usage, UsageCounts.ON_KEY, true)
        set(value) = put(usage, UsageCounts.ON_KEY, value)

    /**
     * Settings › Appearance › Load remote images was turned on here, and not off since: the
     * engine's switch, which starts on, counts only then ([heldBack]).
     */
    var imagesAsked: Boolean
        get() = flag(preferences, IMAGES_ASKED, false)
        set(value) = put(preferences, IMAGES_ASKED, if (value) true else null)

    /**
     * Settings › Appearance › Always load images in: the account's mail loads its remote images
     * although Load remote images is off. Off until turned on, and forgotten with the account.
     */
    fun loadsImages(accountId: String): Boolean = flag(preferences, LOADS_IMAGES + accountId, false)

    fun setLoadsImages(accountId: String, on: Boolean) = put(preferences, LOADS_IMAGES + accountId, if (on) true else null)

    /**
     * Where the inbox was left: the account shown, its Split Inbox category and whether All
     * inboxes was picked (iOS: PlaceStore).
     */
    var place: Place?
        get() {
            val account = string(PLACE_ACCOUNT) ?: return null
            val split = string(PLACE_SPLIT)?.let(InboxSplit::saved)
            return Place(account, split, flag(preferences, PLACE_ALL_INBOXES, false))
        }
        set(value) {
            put(preferences, PLACE_ACCOUNT, value?.accountId)
            put(preferences, PLACE_SPLIT, value?.split?.saved)
            put(preferences, PLACE_ALL_INBOXES, value?.allInboxes)
        }

    /**
     * Where each Space was left, as [place] is for the app: the account shown in it, its
     * category and whether All inboxes was picked, so switching back opens it there
     * (AppModelSpaces). Device-only, keyed by the Space's id.
     */
    fun spacePlace(spaceId: String): Place? {
        val account = string(SPACE_PLACE + spaceId + ".account") ?: return null
        val split = string(SPACE_PLACE + spaceId + ".split")?.let(InboxSplit::saved)
        return Place(account, split, flag(preferences, SPACE_PLACE + spaceId + ".allInboxes", false))
    }

    fun setSpacePlace(spaceId: String, place: Place?) {
        put(preferences, SPACE_PLACE + spaceId + ".account", place?.accountId)
        put(preferences, SPACE_PLACE + spaceId + ".split", place?.split?.saved)
        put(preferences, SPACE_PLACE + spaceId + ".allInboxes", place?.allInboxes)
    }

    /**
     * Whether an account's inbox was listed on this phone at least once: its first sync is
     * over, and the first-sync card never shows for it again. Forgotten with the account.
     */
    fun loadedOnce(accountId: String): Boolean = flag(preferences, LOADED_ONCE + accountId, false)

    fun setLoadedOnce(accountId: String, loaded: Boolean) = put(preferences, LOADED_ONCE + accountId, if (loaded) true else null)

    /**
     * Security › Attach my public key: the account's new messages go with it. Off until turned on.
     * The account's, by its id on this phone, as its key is: not in a settings backup, which
     * carries no key either. Forgotten with the account.
     */
    fun attachesOwnKey(accountId: String): Boolean = flag(preferences, ATTACHES_KEY + accountId, false)

    fun setAttachesOwnKey(accountId: String, on: Boolean) = put(preferences, ATTACHES_KEY + accountId, if (on) true else null)

    private fun string(key: String): String? = synchronized(memory) {
        preferences?.getString(key, null) ?: memory[key] as String?
    }

    private fun flag(where: SharedPreferences?, key: String, default: Boolean): Boolean = synchronized(memory) {
        where?.getBoolean(key, default) ?: (memory[key] as Boolean? ?: default)
    }

    /** Keeps [value] at [key]; null takes it away. */
    private fun put(where: SharedPreferences?, key: String, value: Any?) = synchronized(memory) {
        if (where == null) {
            if (value == null) memory.remove(key) else memory[key] = value
            return@synchronized
        }
        where.edit().apply {
            when (value) {
                null -> remove(key)
                is String -> putString(key, value)
                is Boolean -> putBoolean(key, value)
            }
        }.apply()
    }

    companion object {
        internal const val APPEARANCE = "appearance"
        internal const val THEME_COLORS = "themeColors"
        internal const val LABEL_ICONS = "labelIcons"
        internal const val APP_ICON = "appIcon"
        internal const val CONTACTS = "contacts"
        /** iOS's `@AppStorage` key. */
        private const val INBOX_TYPE = "InboxType"
        private const val ZERO_LOOK = "InboxZeroLook"
        /** iOS's `@AppStorage` key. */
        private const val ACCOUNT_COLORS = "AccountColors"
        /** iOS's `@AppStorage` keys. */
        private const val PHONE_NAVIGATION = "PhoneNavigation"
        private const val SIDEBAR_ACCOUNTS = "SidebarAccounts"
        private const val SIDEBAR_OPENED = "sidebar.opened"
        private const val CALENDAR_VIEW = "calendar.view"
        private const val CALENDAR_FOR_EVENTS = "calendar.forEvents"
        private const val PLACE_ACCOUNT = "place.account"
        private const val PLACE_SPLIT = "place.split"
        private const val PLACE_ALL_INBOXES = "place.allInboxes"
        /** Followed by the account id. */
        private const val LOADED_ONCE = "loadedOnce."
        private const val ATTACHES_KEY = "attachesOwnKey."
        private const val IMAGES_ASKED = "images.asked"
        /** Followed by the account id. */
        private const val LOADS_IMAGES = "loadsImages."
        /** Followed by the Space's id and the part of its place. */
        private const val SPACE_PLACE = "spacePlace."

        /** This phone's. The demo keeps its own, away from a real install's. */
        fun live(context: Context, demo: Boolean = false) = DeviceSettings(
            preferences = context.getSharedPreferences(if (demo) "settings-demo" else "settings", Context.MODE_PRIVATE),
            usage = context.getSharedPreferences("usage", Context.MODE_PRIVATE),
        )
    }
}

/**
 * The settings this phone keeps itself ([DeviceSettings], and the notification choices in
 * `NotificationStore`), as Settings › Backup carries them: the object under the backup's
 * `app.android` (core's `Backup.app`, each app's own part, kept by the engine as written and
 * read only by that app). The engine's own `Preferences` travel in the backup itself.
 *
 * Each value is kept as it is stored on this phone. Nothing secret and nothing about mail:
 * choices, and the addresses of accounts the backup already names.
 *
 * Left out on purpose, as they are not settings but what the app remembers: where the inbox
 * was left (`place.*`, and each Space's, `spacePlace.*`) and which inboxes were listed once (`loadedOnce.*`), which only mean
 * something for this phone's accounts and run; the notifications' cursors, the scheduled
 * returns and whether Ask or Android's prompt was shown; the calendar's view and the calendar
 * last used (`calendar.*`, ids of this phone's); the label folds; the day of the last
 * open counted; whether the sidebar was in use before; and what Snooze remembers from its last use (Only if nobody replies and the
 * time last picked), which the snooze sheet sets on every use rather than Settings.
 */
data class PhoneSettings(
    val appearance: Appearance,
    val themeColors: ThemeColors,
    /** Settings › Appearance › Label icons. */
    val labelIcons: LabelIcons,
    /** Settings › Appearance › App icon. */
    val appIcon: AppIcon,
    val swipes: Swipes,
    val inboxType: InboxType,
    val zeroLook: ZeroLook,
    val accountColors: Boolean,
    /** Settings › Appearance › Navigation. */
    val phoneNavigation: PhoneNavigation,
    val sidebarAccounts: Boolean,
    /**
     * Settings › Privacy & Security › Contacts. Imported on, it goes through the switch's own
     * way: Android is asked when it never was, and it stays off when access is refused.
     */
    val contacts: Boolean,
    val usageCounts: Boolean,
    /** Settings › Notifications › Notification buttons. */
    val notificationButtons: List<NotificationButton>,
    /** Settings › Notifications › Notification sound. */
    val notificationSound: NotificationSound = NotificationSound.MiradorChime,
) {
    /** The `app.android` object. */
    fun encoded(): JsonObject = buildJsonObject {
        put(Key.APPEARANCE, appearance.name)
        put(Key.THEME_COLORS, themeColors.key)
        put(Key.LABEL_ICONS, labelIcons.key)
        put(Key.APP_ICON, appIcon.key)
        put(Key.INBOX_TYPE, inboxType.key)
        put(Key.INBOX_ZERO, zeroLook.key)
        put(Key.ACCOUNT_COLORS, accountColors)
        put(Key.PHONE_NAVIGATION, phoneNavigation.key)
        put(Key.SIDEBAR_ACCOUNTS, sidebarAccounts)
        putJsonObject(Key.SWIPES) {
            put(Key.SWIPE_RIGHT, swipes.right.key)
            put(Key.SWIPE_LEFT, swipes.left.key)
            put(Key.SWIPE_LEFT_FULL, swipes.leftFull.key)
        }
        put(Key.CONTACTS, contacts)
        put(Key.USAGE_COUNTS, usageCounts)
        putJsonArray(Key.NOTIFICATION_BUTTONS) { notificationButtons.forEach { add(JsonPrimitive(it.saved)) } }
        put(Key.NOTIFICATION_SOUND, notificationSound.saved)
    }

    /**
     * These settings with each one [backup] (an `app.android` object) holds in its place. A
     * value missing, of the wrong type or unknown to this version (a later one's) leaves the
     * setting as it is.
     */
    fun updated(backup: JsonObject): PhoneSettings {
        val swiped = backup[Key.SWIPES] as? JsonObject
        fun swipe(key: String, current: SwipeChoice) = SwipeChoice.of(swiped?.text(key)) ?: current
        return PhoneSettings(
            appearance = backup.text(Key.APPEARANCE)?.let { name -> Appearance.entries.firstOrNull { it.name == name } } ?: appearance,
            themeColors = backup.text(Key.THEME_COLORS)?.let { key -> ThemeColors.entries.firstOrNull { it.key == key } } ?: themeColors,
            labelIcons = backup.text(Key.LABEL_ICONS)?.let { key -> LabelIcons.entries.firstOrNull { it.key == key } } ?: labelIcons,
            appIcon = backup.text(Key.APP_ICON)?.let { key -> AppIcon.entries.firstOrNull { it.key == key } } ?: appIcon,
            swipes = Swipes(swipe(Key.SWIPE_RIGHT, swipes.right), swipe(Key.SWIPE_LEFT, swipes.left), swipe(Key.SWIPE_LEFT_FULL, swipes.leftFull)),
            inboxType = backup.text(Key.INBOX_TYPE)?.let { key -> InboxType.entries.firstOrNull { it.key == key } } ?: inboxType,
            zeroLook = backup.text(Key.INBOX_ZERO)?.let { key -> ZeroLook.entries.firstOrNull { it.key == key } } ?: zeroLook,
            accountColors = backup.flag(Key.ACCOUNT_COLORS) ?: accountColors,
            phoneNavigation = backup.text(Key.PHONE_NAVIGATION)?.let { key -> PhoneNavigation.entries.firstOrNull { it.key == key } } ?: phoneNavigation,
            sidebarAccounts = backup.flag(Key.SIDEBAR_ACCOUNTS) ?: sidebarAccounts,
            contacts = backup.flag(Key.CONTACTS) ?: contacts,
            usageCounts = backup.flag(Key.USAGE_COUNTS) ?: usageCounts,
            notificationButtons = buttons(backup[Key.NOTIFICATION_BUTTONS]) ?: notificationButtons,
            notificationSound = NotificationSound.known(backup.text(Key.NOTIFICATION_SOUND)) ?: notificationSound,
        )
    }

    /** The keys of `app.android`: a file format, so never renamed. Those shared with [DeviceSettings] are its own. */
    object Key {
        const val APPEARANCE = DeviceSettings.APPEARANCE
        const val THEME_COLORS = DeviceSettings.THEME_COLORS
        const val LABEL_ICONS = DeviceSettings.LABEL_ICONS
        const val APP_ICON = DeviceSettings.APP_ICON
        const val INBOX_TYPE = "inboxType"
        const val INBOX_ZERO = "inboxZero"
        const val ACCOUNT_COLORS = "accountColors"
        const val PHONE_NAVIGATION = "phoneNavigation"
        const val SIDEBAR_ACCOUNTS = "sidebarAccounts"
        const val SWIPES = "swipes"
        const val SWIPE_RIGHT = "right"
        const val SWIPE_LEFT = "left"
        const val SWIPE_LEFT_FULL = "leftFull"
        const val CONTACTS = DeviceSettings.CONTACTS
        const val USAGE_COUNTS = UsageCounts.ON_KEY
        const val NOTIFICATION_BUTTONS = "notificationButtons"
        const val NOTIFICATION_SOUND = "notificationSound"
        const val NOTIFIES = "notifies"
    }

    companion object {
        /**
         * The accounts an earlier version's backup muted, by their address in lower case: it kept
         * each one's switch here. The engine's own part of a backup has them now.
         */
        fun mutedAddresses(backup: JsonObject): Set<String> =
            (backup[Key.NOTIFIES] as? JsonObject)?.let { kept -> kept.keys.filter { kept.flag(it) == false }.map { it.lowercase() }.toSet() }.orEmpty()

        private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

        /** A list of buttons, each one this version knows; null for anything else. */
        fun buttons(element: JsonElement?): List<NotificationButton>? {
            val names = (element as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { name -> name.isString }?.content ?: return null } ?: return null
            if (names.any { name -> NotificationButton.entries.none { it.saved == name } }) return null
            return NotificationButton.saved(names)
        }
    }
}
