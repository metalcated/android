package dev.metalcated.mirador.features.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Account
import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.core.AvatarSourceId
import dev.metalcated.mirador.core.MarkReadChoice
import dev.metalcated.mirador.core.SortedKind
import dev.metalcated.mirador.core.SortingStrength
import dev.metalcated.mirador.core.TextSize
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.engine.OAuthProvider
import dev.metalcated.mirador.model.AppIcon
import dev.metalcated.mirador.model.Appearance
import dev.metalcated.mirador.model.CheckInterval
import dev.metalcated.mirador.model.FoldersChoice
import dev.metalcated.mirador.model.InboxType
import dev.metalcated.mirador.model.PhoneNavigation
import dev.metalcated.mirador.model.SwipeChoice
import dev.metalcated.mirador.model.UndoSendDelay
import dev.metalcated.mirador.model.ZeroLook
import dev.metalcated.mirador.model.isFastmail

// How Settings' choices read (iOS: SettingsChoices.swift's labels, Account+Settings.swift and
// AvatarSourceId+Display.swift).

@get:StringRes
val CheckInterval.label: Int
    get() = when (this) {
        CheckInterval.TenSeconds -> R.string.seconds_10
        CheckInterval.ThirtySeconds -> R.string.seconds_30
        CheckInterval.OneMinute -> R.string.minute_1
        CheckInterval.FiveMinutes -> R.string.minutes_5
    }

@get:StringRes
val UndoSendDelay.label: Int
    get() = when (this) {
        UndoSendDelay.Off -> R.string.setting_off
        UndoSendDelay.Five -> R.string.seconds_5
        UndoSendDelay.Ten -> R.string.seconds_10
        UndoSendDelay.Twenty -> R.string.seconds_20
        UndoSendDelay.Thirty -> R.string.seconds_30
    }

@get:StringRes
val SwipeChoice.label: Int
    get() = when (this) {
        SwipeChoice.None -> R.string.swipe_choice_none
        SwipeChoice.Done -> R.string.swipe_choice_done
        SwipeChoice.Snooze -> R.string.swipe_choice_snooze
        SwipeChoice.Trash -> R.string.swipe_choice_trash
        SwipeChoice.Read -> R.string.swipe_choice_read
        SwipeChoice.Star -> R.string.swipe_choice_star
    }

@get:StringRes
val InboxType.label: Int
    get() = when (this) {
        InboxType.Standard -> R.string.inbox_type_default
        InboxType.StarredFirst -> R.string.inbox_type_starred_first
    }

@get:StringRes
val SortingStrength.label: Int
    get() = when (this) {
        SortingStrength.RELAXED -> R.string.strength_relaxed
        SortingStrength.BALANCED -> R.string.strength_balanced
        SortingStrength.STRICT -> R.string.strength_strict
    }

/** What it does, under the choice. */
@get:StringRes
val SortingStrength.does: Int
    get() = when (this) {
        SortingStrength.RELAXED -> R.string.strength_relaxed_does
        SortingStrength.BALANCED -> R.string.strength_balanced_does
        SortingStrength.STRICT -> R.string.strength_strict_does
    }

@get:StringRes
val SortedKind.label: Int
    get() = when (this) {
        SortedKind.NEWSLETTERS -> R.string.kind_newsletters
        SortedKind.PROMOTIONS -> R.string.kind_promotions
        SortedKind.LISTS -> R.string.kind_lists
        SortedKind.RECEIPTS -> R.string.kind_receipts
    }

@get:StringRes
val PhoneNavigation.label: Int
    get() = when (this) {
        PhoneNavigation.SlimSidebar -> R.string.navigation_slim_sidebar
        PhoneNavigation.Sidebar -> R.string.navigation_sidebar
        PhoneNavigation.BottomBar -> R.string.navigation_bottom_bar
    }

/** What the choice picked does, under it. */
@get:StringRes
val PhoneNavigation.footnote: Int
    get() = when (this) {
        PhoneNavigation.SlimSidebar -> R.string.navigation_slim_sidebar_footnote
        PhoneNavigation.Sidebar -> R.string.navigation_sidebar_footnote
        PhoneNavigation.BottomBar -> R.string.navigation_bottom_bar_footnote
    }

@get:StringRes
val ZeroLook.label: Int
    get() = when (this) {
        ZeroLook.SunAndMoon -> R.string.inbox_zero_sun_and_moon
        ZeroLook.Classic -> R.string.inbox_zero_classic
    }

@get:StringRes
val AppIcon.label: Int
    get() = when (this) {
        AppIcon.Sealed -> R.string.app_icon_sealed
        AppIcon.SealedDark -> R.string.app_icon_sealed_dark
        AppIcon.Ink -> R.string.app_icon_ink
        AppIcon.Coast -> R.string.app_icon_coast
        AppIcon.Fern -> R.string.app_icon_fern
        AppIcon.Cloud -> R.string.app_icon_cloud
        AppIcon.Rose -> R.string.app_icon_rose
        AppIcon.Horizon -> R.string.app_icon_horizon
        AppIcon.HorizonNight -> R.string.app_icon_horizon_night
        AppIcon.Letter -> R.string.app_icon_letter
        AppIcon.LetterDark -> R.string.app_icon_letter_dark
        AppIcon.Outline -> R.string.app_icon_outline
        AppIcon.OutlineDark -> R.string.app_icon_outline_dark
        AppIcon.Swift -> R.string.app_icon_swift
        AppIcon.SwiftDark -> R.string.app_icon_swift_dark
    }

/** The icon as the launcher draws it. */
@get:DrawableRes
val AppIcon.picture: Int
    get() = when (this) {
        AppIcon.Sealed -> R.mipmap.ic_launcher_adaptive
        AppIcon.SealedDark -> R.mipmap.ic_app_mirador_dark
        AppIcon.Ink -> R.mipmap.ic_app_ink
        AppIcon.Coast -> R.mipmap.ic_app_coast
        AppIcon.Fern -> R.mipmap.ic_app_fern
        AppIcon.Cloud -> R.mipmap.ic_app_cloud
        AppIcon.Rose -> R.mipmap.ic_app_rose
        AppIcon.Horizon -> R.mipmap.ic_app_horizon
        AppIcon.HorizonNight -> R.mipmap.ic_app_horizon_night
        AppIcon.Letter -> R.mipmap.ic_app_letter
        AppIcon.LetterDark -> R.mipmap.ic_app_letter_dark
        AppIcon.Outline -> R.mipmap.ic_app_outline
        AppIcon.OutlineDark -> R.mipmap.ic_app_outline_dark
        AppIcon.Swift -> R.mipmap.ic_app_swift
        AppIcon.SwiftDark -> R.mipmap.ic_app_swift_dark
    }

@get:StringRes
val FoldersChoice.label: Int
    get() = when (this) {
        FoldersChoice.Inbox -> R.string.folders_choice_inbox
        FoldersChoice.AllFolders -> R.string.folders_choice_all
    }

/** The choices in Mark as read's menu, in the Mac's order. */
val markReadChoices = listOf(MarkReadChoice.OPEN, MarkReadChoice.DELAY, MarkReadChoice.NEVER)

@get:StringRes
val MarkReadChoice.label: Int
    get() = when (this) {
        MarkReadChoice.OPEN -> R.string.mark_read_open
        MarkReadChoice.DELAY -> R.string.mark_read_delay
        MarkReadChoice.NEVER -> R.string.mark_read_never
    }

/** The sizes in Mail text size's menu. */
val textSizes = listOf(TextSize.SMALL, TextSize.DEFAULT, TextSize.LARGE, TextSize.EXTRA_LARGE)

@get:StringRes
val TextSize.label: Int
    get() = when (this) {
        TextSize.SMALL -> R.string.text_size_small
        TextSize.DEFAULT -> R.string.text_size_default
        TextSize.LARGE -> R.string.text_size_large
        TextSize.EXTRA_LARGE -> R.string.text_size_extra_large
    }

@get:StringRes
val Appearance.label: Int
    get() = when (this) {
        Appearance.System -> R.string.appearance_system
        Appearance.Light -> R.string.appearance_light
        Appearance.Dark -> R.string.appearance_dark
    }

/**
 * Who signs it in again: Google or Microsoft (an account with its own servers takes its
 * password again in its setup instead, and a JMAP account a new API token).
 */
val Account.provider: OAuthProvider?
    get() = when (kind) {
        AccountKind.GMAIL -> OAuthProvider.Google
        AccountKind.MICROSOFT -> OAuthProvider.Microsoft
        AccountKind.IMAP, AccountKind.JMAP -> null
    }

/** What the account is, after its address ("luan@riangle.com · Gmail"). */
@get:StringRes
val Account.providerLabel: Int
    get() = when {
        isFastmail -> R.string.provider_fastmail
        else -> when (kind) {
            AccountKind.GMAIL -> R.string.provider_gmail
            AccountKind.MICROSOFT -> R.string.provider_microsoft
            AccountKind.IMAP -> R.string.provider_imap
            AccountKind.JMAP -> R.string.provider_jmap
        }
    }

/** A source of senders' pictures, in the Mac's words: what it shows and who learns what from it. */
@get:StringRes
val AvatarSourceId.title: Int
    get() = when (this) {
        AvatarSourceId.APPLE -> R.string.source_contacts
        AvatarSourceId.BUSINESS -> R.string.source_business
        AvatarSourceId.GRAVATAR -> R.string.source_gravatar
        AvatarSourceId.WEBSITE -> R.string.source_website
        AvatarSourceId.GOOGLE -> R.string.source_google
    }

@get:StringRes
val AvatarSourceId.detail: Int
    get() = when (this) {
        AvatarSourceId.APPLE -> R.string.source_contacts_detail
        AvatarSourceId.BUSINESS -> R.string.source_business_detail
        AvatarSourceId.GRAVATAR -> R.string.source_gravatar_detail
        AvatarSourceId.WEBSITE -> R.string.source_website_detail
        AvatarSourceId.GOOGLE -> R.string.source_google_detail
    }

val AvatarSourceId.icon: MiradorIcon
    get() = when (this) {
        AvatarSourceId.APPLE -> MiradorIcon.Users
        AvatarSourceId.BUSINESS -> MiradorIcon.Mail
        AvatarSourceId.GRAVATAR -> MiradorIcon.User
        AvatarSourceId.WEBSITE -> MiradorIcon.Link
        AvatarSourceId.GOOGLE -> MiradorIcon.Search
    }

/** A signature's name, or "Untitled" for one without. */
@androidx.compose.runtime.Composable
fun dev.metalcated.mirador.core.SignatureInfo.displayName(): String =
    name.trim().ifEmpty { androidx.compose.ui.res.stringResource(R.string.untitled) }
