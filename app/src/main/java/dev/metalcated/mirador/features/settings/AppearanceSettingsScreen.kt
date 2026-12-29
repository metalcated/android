package dev.metalcated.mirador.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.app.AppLayout
import dev.metalcated.mirador.app.rememberWindowShape
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.LabelIcons
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.ListRowValue
import dev.metalcated.mirador.design.MenuRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.PictureTile
import dev.metalcated.mirador.design.SegmentedControl
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.ThemeColors
import dev.metalcated.mirador.design.ThemeTile
import dev.metalcated.mirador.design.ToggleRow
import dev.metalcated.mirador.features.inboxzero.InboxZeroPicture
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.Appearance
import dev.metalcated.mirador.model.PhoneNavigation
import dev.metalcated.mirador.model.setAccountColors
import dev.metalcated.mirador.model.setAppearance
import dev.metalcated.mirador.model.InboxType
import dev.metalcated.mirador.model.setInboxType
import dev.metalcated.mirador.model.setLabelIcons
import dev.metalcated.mirador.model.setPhoneNavigation
import dev.metalcated.mirador.model.setPreference
import dev.metalcated.mirador.model.setSidebarAccounts
import dev.metalcated.mirador.model.ZeroLook
import dev.metalcated.mirador.model.setZeroLook
import dev.metalcated.mirador.model.setThemeColors
import dev.metalcated.mirador.model.standardPreferences

/**
 * 08 · Settings · Appearance (iOS: AppearanceSettingsView): the theme (the phone's, light or
 * dark, for the whole app), its colors and those of labels' icons, the app's icon, what Inbox zero shows (the sun and the moon, or
 * Classic), on a phone what gets around the mailboxes, the layout (the size of mail text, Inbox type, the order of a conversation, the
 * subject's line in a list, account colors, senders' pictures) and how mail is shown: its
 * original formatting, dark emails, remote images, and when a thread counts as read.
 */
@Composable
fun AppearanceSettingsScreen(model: AppModel, state: AppState, open: (SettingsPage) -> Unit, onBack: () -> Unit) {
    val preferences = state.preferences ?: standardPreferences
    SettingsScreen(stringResource(R.string.appearance), SheetLeading.Back, onBack) {
        SettingsHeader(stringResource(R.string.theme_header))
        SegmentedControl(
            options = Appearance.entries.map { it to stringResource(it.label) },
            selection = state.appearance,
            onSelect = { model.setAppearance(it) },
        )
        GroupFootnote(stringResource(R.string.theme_footnote))

        SettingsHeader(stringResource(R.string.colors_header))
        // The sides each tile shows: both while Theme follows the phone.
        val sides = when (state.appearance) {
            Appearance.System -> listOf(false, true)
            Appearance.Light -> listOf(false)
            Appearance.Dark -> listOf(true)
        }
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (row in ThemeColors.entries.chunked(3)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (theme in row) {
                        ThemeTile(theme, sides, isSelected = theme == state.themeColors, onClick = { model.setThemeColors(theme) }, modifier = Modifier.weight(1f))
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        GroupFootnote(stringResource(R.string.colors_footnote))
        GroupCard {
            MenuRow(
                stringResource(R.string.label_icons),
                selection = state.labelIcons.plain(state.themeColors),
                options = listOf(false to stringResource(R.string.label_icons_multicolor), true to stringResource(R.string.label_icons_one_color)),
                onSelect = { plain -> model.setLabelIcons(LabelIcons.picked(plain, state.themeColors)) },
                icon = MiradorIcon.Tag,
                divider = false,
            )
        }
        GroupFootnote(stringResource(R.string.label_icons_footnote))

        SettingsHeader(stringResource(R.string.app_icon_header))
        GroupCard {
            ListRow(stringResource(R.string.app_icon), icon = MiradorIcon.Mail, divider = false, onClick = { open(SettingsPage.AppIcon) }) {
                ListRowValue(stringResource(state.appIcon.label))
                ListRowChevron()
            }
        }

        SettingsHeader(stringResource(R.string.inbox_zero_header))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (look in ZeroLook.entries) {
                PictureTile(stringResource(look.label), isSelected = look == state.zeroLook, onClick = { model.setZeroLook(look) }, modifier = Modifier.weight(1f)) {
                    InboxZeroPicture(look, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }

        // A tablet has a sidebar of its own, unless its window is as narrow as a phone's.
        val window = rememberWindowShape()
        if (!window.isTablet || window.layout == AppLayout.Compact) NavigationSettings(model, state)

        SettingsHeader(stringResource(R.string.layout_header))
        GroupCard {
            MenuRow(
                stringResource(R.string.mail_text_size),
                selection = preferences.textSize,
                options = textSizes.map { it to stringResource(it.label) },
                onSelect = { size -> model.setPreference { it.copy(textSize = size) } },
                icon = MiradorIcon.Type,
                divider = false,
            )
            MenuRow(
                stringResource(R.string.inbox_type),
                selection = state.inboxType,
                options = InboxType.entries.map { it to stringResource(it.label) },
                onSelect = { model.setInboxType(it) },
                icon = MiradorIcon.Star,
            )
            ListRow(stringResource(R.string.focused_inbox), icon = MiradorIcon.Inbox, onClick = { open(SettingsPage.FocusedInbox) }) {
                ListRowValue(stringResource(if (state.focusedInbox) R.string.setting_on else R.string.setting_off))
                ListRowChevron()
            }
            ToggleRow(
                stringResource(R.string.group_conversations), preferences.conversations,
                { on -> model.setPreference { it.copy(conversations = on) } }, icon = MiradorIcon.Mail,
            )
            ToggleRow(
                stringResource(R.string.newest_message_first), preferences.newestFirst,
                { on -> model.setPreference { it.copy(newestFirst = on) } }, icon = MiradorIcon.Sort,
            )
            ToggleRow(
                stringResource(R.string.subject_own_line), preferences.subjectOwnLine,
                { on -> model.setPreference { it.copy(subjectOwnLine = on) } }, icon = MiradorIcon.List,
            )
            // Only a list of several accounts has rows to tell apart.
            if (state.accounts.size > 1) {
                ToggleRow(stringResource(R.string.account_colors), state.accountColors, { model.setAccountColors(it) }, icon = MiradorIcon.Users)
            }
            val sources = state.settings.avatarSources
            ListRow(stringResource(R.string.profile_pictures), icon = MiradorIcon.User, onClick = { open(SettingsPage.ProfilePictures) }) {
                if (sources.isNotEmpty()) ListRowValue(stringResource(if (sources.any { it.enabled }) R.string.setting_on else R.string.setting_off))
                ListRowChevron()
            }
        }
        // The size applies to the text of emails only: the rest of the app follows the phone's font size.
        GroupFootnote(stringResource(R.string.text_size_footnote))
        GroupFootnote(stringResource(R.string.focused_inbox_footnote))
        GroupFootnote(stringResource(R.string.group_conversations_footnote))

        SettingsHeader(stringResource(R.string.reading_header))
        GroupCard {
            ToggleRow(
                stringResource(R.string.show_original_formatting), preferences.originalView,
                { on -> model.setPreference { it.copy(originalView = on) } }, icon = MiradorIcon.Brush, divider = false,
            )
            ToggleRow(
                stringResource(R.string.darken_emails), preferences.darkEmails,
                { on -> model.setPreference { it.copy(darkEmails = on) } }, icon = MiradorIcon.Moon,
            )
            ToggleRow(
                stringResource(R.string.load_remote_images), preferences.loadImages,
                { on -> model.setPreference { it.copy(loadImages = on) } }, icon = MiradorIcon.Image,
            )
            ToggleRow(
                stringResource(R.string.show_images_in_reader_mode), preferences.readerImages,
                { on -> model.setPreference { it.copy(readerImages = on) } }, icon = MiradorIcon.News,
            )
            ListRow(stringResource(R.string.always_load_images_in), icon = MiradorIcon.Mail, onClick = { open(SettingsPage.ImagesIn) }) {
                if (state.imagesIn.isNotEmpty()) ListRowValue("%,d".format(state.imagesIn.size))
                ListRowChevron()
            }
            ListRow(stringResource(R.string.always_load_images_from), icon = MiradorIcon.Users, onClick = { open(SettingsPage.ImagesFrom) }) {
                if (preferences.imagesFrom.isNotEmpty()) ListRowValue("%,d".format(preferences.imagesFrom.size))
                ListRowChevron()
            }
            MenuRow(
                stringResource(R.string.show_attachments),
                selection = preferences.attachmentsAbove,
                options = listOf(false to stringResource(R.string.attachments_below), true to stringResource(R.string.attachments_above)),
                onSelect = { above -> model.setPreference { it.copy(attachmentsAbove = above) } },
                icon = MiradorIcon.Clip,
            )
            MenuRow(
                stringResource(R.string.mark_as_read_setting),
                selection = preferences.markRead,
                options = markReadChoices.map { it to stringResource(it.label) },
                onSelect = { choice -> model.setPreference { it.copy(markRead = choice) } },
                icon = MiradorIcon.Eye,
            )
        }
        GroupFootnote(stringResource(R.string.reading_footnote))
    }
}

/** NAVIGATION: the slim sidebar, the sidebar alone or the bottom bar, and whether the accounts are in the sidebar too. */
@Composable
private fun NavigationSettings(model: AppModel, state: AppState) {
    SettingsHeader(stringResource(R.string.navigation_header))
    SegmentedControl(
        options = PhoneNavigation.entries.map { it to stringResource(it.label) },
        selection = state.phoneNavigation,
        onSelect = { model.setPhoneNavigation(it) },
    )
    GroupFootnote(stringResource(state.phoneNavigation.footnote))
    // Only beside the slim sidebar, which has them too.
    if (state.phoneNavigation == PhoneNavigation.SlimSidebar) {
        GroupCard {
            ToggleRow(stringResource(R.string.sidebar_accounts), state.sidebarAccounts, { model.setSidebarAccounts(it) }, icon = MiradorIcon.Users, divider = false)
        }
        GroupFootnote(stringResource(R.string.sidebar_accounts_footnote))
    }
}
