package com.riangle.nimbra.features.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.EventAnswer
import com.riangle.nimbra.core.EventInvitation
import com.riangle.nimbra.core.EventKey
import com.riangle.nimbra.core.InvitationStand
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.MenuRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SheetNavBar
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.addInvitation
import com.riangle.nimbra.model.answerInvitation
import com.riangle.nimbra.model.invitationsIn
import com.riangle.nimbra.model.openEvent
import com.riangle.nimbra.model.readCalendar
import com.riangle.nimbra.model.removeCalledOff
import com.riangle.nimbra.model.updateFromInvitation
import kotlinx.coroutines.launch

/** A calendar file of an email that a calendar in Nimbra has a use for: its bytes, and its events. */
class OpenInvitation(val file: ByteArray, val events: List<EventInvitation>, val accountId: String)

/** Whether a calendar here can do something with one of them; without, the phone's calendar app is offered as before. */
fun List<EventInvitation>.hasUse(): Boolean = any { it.stand != InvitationStand.Elsewhere && it.stand != InvitationStand.Nothing }

/**
 * An invitation in an email (desktop: `invite.rs`): each of its events, and what can be done
 * with it in Nimbra's calendar. [elsewhere] adds it with the phone's own calendar app instead,
 * null where that has nothing to add.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvitationSheet(model: AppModel, state: AppState, invitation: OpenInvitation, elsewhere: (() -> Unit)?, onDismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var events by remember(invitation) { mutableStateOf(invitation.events) }
    var isBusy by remember { mutableStateOf(false) }
    val close: (then: () -> Unit) -> Unit = { then -> scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss(); then() } }
    // The calendars' names, where the calendar was not opened yet.
    LaunchedEffect(Unit) { if (state.calendar.list == null) model.readCalendar() }

    /** Runs what was tapped, then shows how the events stand after it. */
    fun act(call: suspend () -> Boolean) {
        if (isBusy) return
        isBusy = true
        scope.launch {
            if (call()) events = model.invitationsIn(invitation.file)
            isBusy = false
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            SheetNavBar(stringResource(R.string.calendar_invitation), SheetLeading.Close, { close {} })
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                for (event in events) {
                    Invited(event)
                    Actions(
                        state, event, enabled = !isBusy,
                        add = { calendar -> act { model.addInvitation(invitation.file, event.uid, calendar) } },
                        update = { key -> act { model.updateFromInvitation(invitation.file, event.uid, key) } },
                        remove = { key -> act { model.removeCalledOff(invitation.file, event.uid, key) } },
                        answer = { answer -> act { model.answerInvitation(invitation.file, event.uid, invitation.accountId, answer, replySubject(context)) } },
                        open = { key -> close { model.openEvent(key, null) } },
                    )
                }
                if (elsewhere != null) {
                    GroupCard {
                        ListRow(stringResource(R.string.calendar_invite_elsewhere), icon = NimbraIcon.Calendar, divider = false, onClick = { close(elsewhere) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Invited(event: EventInvitation) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    GroupCard {
        Text(
            event.title.ifEmpty { stringResource(R.string.calendar_no_title) },
            style = NimbraTextStyle.Headline.style, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        Fact(NimbraIcon.Clock) {
            Text(whenText(context, event.startsAtMs, event.endsAtMs, event.firstDay != null), style = NimbraTextStyle.Body.style, color = colors.textPrimary)
            if (event.firstDay != null) Quiet(stringResource(R.string.calendar_all_day))
            if (event.repeats) Quiet(stringResource(R.string.calendar_repeats))
        }
        if (event.place.isNotEmpty()) Fact(NimbraIcon.House) { Text(event.place, style = NimbraTextStyle.Body.style, color = colors.textPrimary) }
        event.organizer?.let { organizer ->
            Fact(NimbraIcon.User) {
                Text(organizer.shown, style = NimbraTextStyle.Body.style, color = colors.textPrimary)
                Quiet(stringResource(R.string.calendar_organizer))
            }
        }
    }
}

@Composable
private fun Actions(
    state: AppState,
    event: EventInvitation,
    enabled: Boolean,
    add: (calendarId: String) -> Unit,
    update: (EventKey) -> Unit,
    remove: (EventKey) -> Unit,
    answer: (EventAnswer) -> Unit,
    open: (EventKey) -> Unit,
) {
    when (val stand = event.stand) {
        InvitationStand.Elsewhere -> Unit
        InvitationStand.Nothing -> if (event.cancelled) GroupFootnote(stringResource(R.string.calendar_invite_off))
        is InvitationStand.Add -> {
            val calendars = state.calendar.calendars.filter { it.writable }
            var chosen by remember(stand) { mutableStateOf(stand.calendarId) }
            val unnamed = stringResource(R.string.calendar_unnamed)
            if (calendars.size > 1) {
                GroupCard {
                    MenuRow(
                        stringResource(R.string.calendar_calendar), chosen, calendars.map { it.id to it.name.ifEmpty { unnamed } }, { chosen = it },
                        icon = NimbraIcon.Calendar, divider = false,
                    )
                }
            }
            val name = calendars.firstOrNull { it.id == chosen }?.name?.ifEmpty { null } ?: unnamed
            PrimaryButton(stringResource(R.string.calendar_invite_add, name), { add(chosen) }, enabled = enabled)
        }
        is InvitationStand.There -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GroupFootnote(stringResource(if (stand.newer) R.string.calendar_invite_newer else R.string.calendar_invite_there))
            if (stand.newer) PrimaryButton(stringResource(R.string.calendar_invite_update), { update(stand.key) }, enabled = enabled)
            Open { open(stand.key) }
        }
        is InvitationStand.Invited -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnswerButtons(stand.answer) { if (enabled) answer(it) }
            event.organizer?.let { AnswerNote(it, stand.serverTells) }
            stand.key?.let { key -> Open { open(key) } }
        }
        is InvitationStand.CalledOff -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GroupFootnote(stringResource(R.string.calendar_invite_off))
            PrimaryButton(stringResource(R.string.calendar_invite_remove), { remove(stand.key) }, enabled = enabled)
            Open { open(stand.key) }
        }
    }
}

@Composable
private fun Open(onClick: () -> Unit) = GroupCard {
    ListRow(stringResource(R.string.calendar_invite_open), icon = NimbraIcon.Calendar, divider = false, titleColor = NimbraTheme.colors.accent, onClick = onClick)
}
