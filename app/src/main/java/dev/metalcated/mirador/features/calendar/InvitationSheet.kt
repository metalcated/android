package dev.metalcated.mirador.features.calendar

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
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EventAnswer
import dev.metalcated.mirador.core.EventInvitation
import dev.metalcated.mirador.core.EventKey
import dev.metalcated.mirador.core.InvitationStand
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.MenuRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.SheetNavBar
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.addInvitation
import dev.metalcated.mirador.model.answerInvitation
import dev.metalcated.mirador.model.invitationsIn
import dev.metalcated.mirador.model.openEvent
import dev.metalcated.mirador.model.readCalendar
import dev.metalcated.mirador.model.removeCalledOff
import dev.metalcated.mirador.model.updateFromInvitation
import kotlinx.coroutines.launch

/** A calendar file of an email that a calendar in Mirador has a use for: its bytes, and its events. */
class OpenInvitation(val file: ByteArray, val events: List<EventInvitation>, val accountId: String)

/** Whether a calendar here can do something with one of them; without, the phone's calendar app is offered as before. */
fun List<EventInvitation>.hasUse(): Boolean = any { it.stand != InvitationStand.Elsewhere && it.stand != InvitationStand.Nothing }

/**
 * An invitation in an email (desktop: `invite.rs`): each of its events, and what can be done
 * with it in Mirador's calendar. [elsewhere] adds it with the phone's own calendar app instead,
 * null where that has nothing to add.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvitationSheet(model: AppModel, state: AppState, invitation: OpenInvitation, elsewhere: (() -> Unit)?, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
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
                        ListRow(stringResource(R.string.calendar_invite_elsewhere), icon = MiradorIcon.Calendar, divider = false, onClick = { close(elsewhere) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Invited(event: EventInvitation) {
    val colors = MiradorTheme.colors
    val context = LocalContext.current
    GroupCard {
        Text(
            event.title.ifEmpty { stringResource(R.string.calendar_no_title) },
            style = MiradorTextStyle.Headline.style, color = colors.textPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        Fact(MiradorIcon.Clock) {
            Text(whenText(context, event.startsAtMs, event.endsAtMs, event.firstDay != null), style = MiradorTextStyle.Body.style, color = colors.textPrimary)
            if (event.firstDay != null) Quiet(stringResource(R.string.calendar_all_day))
            if (event.repeats) Quiet(stringResource(R.string.calendar_repeats))
        }
        if (event.place.isNotEmpty()) Fact(MiradorIcon.House) { Text(event.place, style = MiradorTextStyle.Body.style, color = colors.textPrimary) }
        event.organizer?.let { organizer ->
            Fact(MiradorIcon.User) {
                Text(organizer.shown, style = MiradorTextStyle.Body.style, color = colors.textPrimary)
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
                        icon = MiradorIcon.Calendar, divider = false,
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
    ListRow(stringResource(R.string.calendar_invite_open), icon = MiradorIcon.Calendar, divider = false, titleColor = MiradorTheme.colors.accent, onClick = onClick)
}
