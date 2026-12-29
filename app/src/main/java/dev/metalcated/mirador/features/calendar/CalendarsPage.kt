package dev.metalcated.mirador.features.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.CalendarOrigin
import dev.metalcated.mirador.core.CalendarMailLogin
import dev.metalcated.mirador.core.CalendarProblem
import dev.metalcated.mirador.core.CalendarProvider
import dev.metalcated.mirador.core.CalendarSource
import dev.metalcated.mirador.core.EventCalendar
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.NoticeRow
import dev.metalcated.mirador.design.SectionHeader
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.model.AddWay
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.addCalendarsOf
import dev.metalcated.mirador.model.addOfferedCalendars
import dev.metalcated.mirador.model.declineMailCalendars
import dev.metalcated.mirador.model.deleteCalendar
import dev.metalcated.mirador.model.loadCalendarOffers
import dev.metalcated.mirador.model.removeCalendarSource
import dev.metalcated.mirador.model.setCalendarLook
import dev.metalcated.mirador.model.showCalendar
import dev.metalcated.mirador.model.showOnly
import dev.metalcated.mirador.model.showWholeCalendarAccount
import dev.metalcated.mirador.model.startAdding
import dev.metalcated.mirador.model.stopAdding
import dev.metalcated.mirador.model.syncCalendarsNow

/** The calendars (desktop: the sidebar's list and `sheets.rs`): shown or hidden, named and coloured, added and removed. */
@Composable
internal fun CalendarsPage(model: AppModel, state: AppState, close: () -> Unit) {
    val adding = state.calendar.adding
    LaunchedEffect(state.calendar.list) { model.loadCalendarOffers() }
    if (adding != null) {
        AddCalendarPage(model, state, adding) { model.stopAdding() }
        return
    }
    val calendar = state.calendar
    val clock = rememberCalendarClock()
    var asks by remember { mutableStateOf<Ask?>(null) }
    Column(Modifier.fillMaxSize()) {
        SheetBar(stringResource(R.string.calendar_calendars), close) {
            if (calendar.isSyncing) {
                val label = stringResource(R.string.calendar_syncing)
                Box(Modifier.size(44.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = MiradorTheme.colors.accent, strokeWidth = 2.dp)
                }
            } else if (calendar.syncs) {
                GlassIconButton(MiradorIcon.Reload, stringResource(R.string.calendar_sync), { model.syncCalendarsNow() })
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (offer in calendar.offers) OfferCard(model, offer, Modifier.padding(top = 8.dp))
            for (source in calendar.sources) {
                val calendars = calendar.calendarsOf(source.id)
                if (calendars.isEmpty() && source.origin == CalendarOrigin.Device) continue
                SourceGroup(model, source, calendars) { asks = it }
            }
            val updated = calendar.list?.updatedMs
            if (updated != null && calendar.syncs) GroupFootnote(stringResource(R.string.calendar_updated, clock.time(updated)))
            AddRows(model, state)
        }
    }
    val done = { asks = null }
    when (val ask = asks) {
        null -> Unit
        is Ask.Look -> LookDialog(ask.calendar, { name, color -> model.setCalendarLook(ask.calendar, name, color) }, done)
        is Ask.Delete -> AskDialog(
            title = stringResource(R.string.calendar_delete_calendar_title, ask.calendar.name.ifEmpty { stringResource(R.string.calendar_unnamed) }),
            text = stringResource(R.string.calendar_delete_calendar_body),
            confirm = stringResource(R.string.calendar_delete), isDestructive = true,
            onConfirm = {
                done()
                model.deleteCalendar(ask.calendar)
            },
            onDismiss = done,
        )
        is Ask.Remove -> AskDialog(
            title = stringResource(R.string.calendar_remove_title, ask.name),
            text = stringResource(R.string.calendar_remove_body),
            confirm = stringResource(R.string.calendar_remove), isDestructive = true,
            onConfirm = {
                done()
                model.removeCalendarSource(ask.source.id)
            },
            onDismiss = done,
        )
    }
}

/** What a dialog over the calendars asks. */
private sealed interface Ask {
    data class Look(val calendar: EventCalendar) : Ask
    data class Delete(val calendar: EventCalendar) : Ask
    data class Remove(val source: CalendarSource, val name: String) : Ask
}

/** Where some calendars come from: its name, what is wrong with it, and each of them. */
@Composable
private fun SourceGroup(model: AppModel, source: CalendarSource, calendars: List<EventCalendar>, ask: (Ask) -> Unit) {
    val colors = MiradorTheme.colors
    val title = source.title()
    val again = source.again()
    // A link has one calendar, which has the menu itself.
    val single = calendars.singleOrNull().takeIf { source.origin is CalendarOrigin.Link }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(title, Modifier.weight(1f).padding(start = 4.dp))
            if (source.origin != CalendarOrigin.Device && single == null) {
                Options(title) { close ->
                    if (again is AddWay.Edit) {
                        MenuItem(MiradorIcon.Pencil, stringResource(R.string.calendar_edit_account)) {
                            close()
                            model.startAdding(again)
                        }
                        if (source.oneCalendar) {
                            MenuItem(MiradorIcon.Calendar, stringResource(R.string.calendar_show_whole)) {
                                close()
                                model.showWholeCalendarAccount(again)
                            }
                        }
                    } else if (again != null) {
                        MenuItem(MiradorIcon.Key, stringResource(R.string.calendar_sign_in_again)) {
                            close()
                            model.startAdding(again)
                        }
                    }
                    MenuItem(MiradorIcon.Trash, stringResource(R.string.calendar_remove_source), colors.accentRose) {
                        close()
                        ask(Ask.Remove(source, title))
                    }
                }
            }
        }
        GroupCard {
            val problem = source.problem
            if (problem != null) {
                NoticeRow(if (problem == CalendarProblem.Offline) MiradorIcon.WifiOff else MiradorIcon.Alert, colors.accentAmber, MailError.calendarMessage(problem).text())
                if (problem == CalendarProblem.SignIn && again != null) {
                    ListRow(
                        stringResource(if (again is AddWay.Edit) R.string.calendar_edit_account else R.string.calendar_sign_in_again),
                        icon = if (again is AddWay.Edit) MiradorIcon.Pencil else MiradorIcon.Key, titleColor = colors.accent, onClick = { model.startAdding(again) },
                    )
                }
            }
            calendars.forEachIndexed { index, calendar ->
                CalendarRow(calendar, divider = index > 0 || problem != null, onShow = { model.showCalendar(calendar, it) }) { close ->
                    MenuItem(MiradorIcon.Eye, stringResource(R.string.calendar_show_only)) { close(); model.showOnly(calendar) }
                    MenuItem(MiradorIcon.Palette, stringResource(R.string.calendar_rename)) { close(); ask(Ask.Look(calendar)) }
                    if (source.origin == CalendarOrigin.Device) {
                        MenuItem(MiradorIcon.Trash, stringResource(R.string.calendar_delete_calendar), colors.accentRose) { close(); ask(Ask.Delete(calendar)) }
                    } else if (single != null) {
                        MenuItem(MiradorIcon.Trash, stringResource(R.string.calendar_remove_source), colors.accentRose) { close(); ask(Ask.Remove(source, calendar.name)) }
                    }
                }
            }
        }
    }
}

/** How a source is signed in to again: on its provider's page, or with what is changed of its account. */
private fun CalendarSource.again(): AddWay? = when (val from = origin) {
    CalendarOrigin.Device, is CalendarOrigin.Link -> null
    is CalendarOrigin.Microsoft -> AddWay.Provider(CalendarProvider.MICROSOFT, id, from.user)
    is CalendarOrigin.Google -> AddWay.Provider(CalendarProvider.GOOGLE, id, from.user)
    is CalendarOrigin.Account -> AddWay.Edit(id, from.address, from.user)
}

/**
 * An account whose mail is here without its calendars: Microsoft's page adds them, or at Google
 * the app password it has, or they are not wanted.
 */
@Composable
internal fun OfferCard(model: AppModel, offer: CalendarMailLogin, modifier: Modifier = Modifier) {
    val colors = MiradorTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(offer.email, Modifier.padding(start = 4.dp))
        GroupCard {
            NoticeRow(MiradorIcon.Calendar, colors.accent, stringResource(if (offer.provider == null) R.string.calendar_offer_password else R.string.calendar_offer))
            ListRow(stringResource(R.string.calendar_offer_add), icon = MiradorIcon.Plus, titleColor = colors.accent, onClick = { model.addOfferedCalendars(offer) })
            ListRow(stringResource(R.string.calendar_offer_no), icon = MiradorIcon.X, onClick = { model.declineMailCalendars(offer) })
        }
    }
}

/** A calendar: a tick in its colour while it is shown, its name, and its menu. */
@Composable
private fun CalendarRow(calendar: EventCalendar, divider: Boolean, onShow: (Boolean) -> Unit, menu: @Composable (close: () -> Unit) -> Unit) {
    val colors = MiradorTheme.colors
    val name = calendar.name.ifEmpty { stringResource(R.string.calendar_unnamed) }
    if (divider) HorizontalDivider(color = colors.borderSubtle)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).toggleable(calendar.shown, role = Role.Checkbox, onValueChange = onShow).rowHeight().padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Tick(calendar.shown, calendarColor(calendar.color))
            Text(name, style = MiradorTextStyle.Body.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (!calendar.writable) Text(stringResource(R.string.calendar_read_only), style = MiradorTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1)
        }
        Options(name, menu)
    }
}

@Composable
private fun Tick(isOn: Boolean, color: Color) {
    Box(
        Modifier.size(22.dp).clip(CircleShape).then(if (isOn) Modifier.background(color) else Modifier.border(2.dp, color, CircleShape)),
        contentAlignment = Alignment.Center,
    ) { if (isOn) Icon(MiradorIcon.Check, size = 14.dp, tint = Color.White) }
}

/** The three dots of a row, and what they open. */
@Composable
private fun Options(name: String, menu: @Composable (close: () -> Unit) -> Unit) {
    val colors = MiradorTheme.colors
    val label = stringResource(R.string.calendar_options_for, name)
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.semantics { contentDescription = label }) { Icon(MiradorIcon.More, tint = colors.textTertiary) }
        DropdownMenu(open, { open = false }, containerColor = colors.surfaceRaised) { menu { open = false } }
    }
}

/** What can be added: the calendars of the mail accounts here, an account, a link, one only here. */
@Composable
private fun AddRows(model: AppModel, state: AppState) {
    val calendar = state.calendar
    // An account of Google or Microsoft only where this build has a sign-in for its calendars.
    val logins = calendar.logins.filter { it.provider == null || it.provider in calendar.providers }
    SectionHeader(stringResource(R.string.calendar_add), Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp))
    GroupCard {
        var first = true
        @Composable
        fun way(icon: MiradorIcon, title: String, about: String, onClick: () -> Unit) {
            val divider = !first
            first = false
            WayRow(icon, title, about, divider, onClick)
        }
        for (login in logins) {
            way(MiradorIcon.Mail, login.email, stringResource(R.string.calendar_use_login)) { model.addCalendarsOf(login) }
        }
        for (provider in calendar.providers) {
            val (title, about) = when (provider) {
                CalendarProvider.MICROSOFT -> R.string.calendar_add_microsoft to R.string.calendar_add_microsoft_about
                CalendarProvider.GOOGLE -> R.string.calendar_add_google to R.string.calendar_add_google_about
            }
            way(MiradorIcon.Calendar, stringResource(title), stringResource(about)) { model.startAdding(AddWay.Provider(provider)) }
        }
        // With an app password, where this build has no sign-in on Google's page.
        if (CalendarProvider.GOOGLE !in calendar.providers) {
            way(MiradorIcon.Calendar, stringResource(R.string.calendar_add_google), stringResource(R.string.calendar_add_google_about)) { model.startAdding(AddWay.Google()) }
        }
        way(MiradorIcon.User, stringResource(R.string.calendar_add_account), stringResource(R.string.calendar_add_account_about)) { model.startAdding(AddWay.Account) }
        way(MiradorIcon.Link, stringResource(R.string.calendar_add_link), stringResource(R.string.calendar_add_link_about)) { model.startAdding(AddWay.Link()) }
        way(MiradorIcon.House, stringResource(R.string.calendar_add_here), stringResource(R.string.calendar_add_here_about)) { model.startAdding(AddWay.Device) }
    }
}

@Composable
private fun WayRow(icon: MiradorIcon, title: String, about: String, divider: Boolean, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    Fact(icon, divider, colors.accent, onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MiradorTextStyle.Body.style, color = colors.textPrimary)
                Text(about, style = MiradorTextStyle.Footnote.style, color = colors.textTertiary)
            }
            ListRowChevron()
        }
    }
}
