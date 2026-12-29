package dev.metalcated.mirador.app

import androidx.annotation.StringRes
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.MiradorIcon

/** The tab bar's tabs (Snoozed is a mailbox). */
enum class AppTab(@StringRes val title: Int, val icon: MiradorIcon) {
    Inbox(R.string.inbox, MiradorIcon.Inbox),
    Mailboxes(R.string.tab_mailboxes, MiradorIcon.Sidebar),
    Calendar(R.string.calendar_name, MiradorIcon.Calendar),
}
