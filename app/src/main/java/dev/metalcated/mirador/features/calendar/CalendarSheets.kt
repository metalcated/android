package dev.metalcated.mirador.features.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.app.regular.ComposeSheet
import dev.metalcated.mirador.core.EventScope
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.engine.MailError
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.CalendarSheet
import dev.metalcated.mirador.model.Phase
import dev.metalcated.mirador.model.closeCalendarSheet
import dev.metalcated.mirador.model.refusedChangesSeen

/**
 * What the calendar opens over whatever is on screen, the calendar or the mail (an invitation, a
 * tapped reminder): an event, the editor and the calendars, and what a server would not take.
 * On a tablet ([centred]) each is the centred page the composer is there.
 */
@Composable
fun CalendarSheets(model: AppModel, state: AppState, centred: Boolean, width: Float, height: Float) {
    if (state.phase != Phase.SignedIn) return
    val open = state.calendar.sheet
    /** The one shown, kept while its sheet goes down after it closed. */
    var shown by remember { mutableStateOf(open) }
    val sheet = open ?: shown
    val clock = rememberCalendarClock()
    var discards by remember { mutableStateOf(false) }
    val form = (sheet as? CalendarSheet.Edit)?.form
    // Only its own button and the system's Back leave a calendar being added, as an account's.
    val adding = sheet == CalendarSheet.Calendars && state.calendar.adding != null
    val close: () -> Unit = { if (form?.isChanged == true) discards = true else model.closeCalendarSheet() }
    if (sheet != null) {
        // One sheet for what follows on another: from an event to its editor, only the page changes.
        SheetPage(
            open != null, centred, width, height, holds = { form?.isChanged == true }, staysOpen = adding, onDismiss = close, onGone = { shown = null },
        ) {
            when (sheet) {
                is CalendarSheet.Event -> EventPage(model, state, sheet, clock, close)
                is CalendarSheet.Edit -> key(sheet.form.id) { EventEditor(model, state, sheet.form, clock, close) }
                CalendarSheet.Calendars -> CalendarsPage(model, state, close)
            }
        }
    }
    LaunchedEffect(open) { if (open != null) shown = open }
    if (discards) {
        AskDialog(
            title = stringResource(R.string.calendar_discard_title),
            text = stringResource(R.string.calendar_discard_body),
            confirm = stringResource(R.string.calendar_discard),
            isDestructive = true,
            cancel = stringResource(R.string.calendar_keep_editing),
            onConfirm = {
                discards = false
                model.closeCalendarSheet()
            },
            onDismiss = { discards = false },
        )
    }
    val refused = state.calendar.list?.refused.orEmpty()
    if (refused.isNotEmpty() && state.alert == null) {
        val untitled = stringResource(R.string.calendar_no_title)
        val said = refused.map { stringResource(R.string.calendar_refused, it.title.ifEmpty { untitled }, MailError.calendarMessage(it.problem).text()) }
        AskDialog(
            title = stringResource(R.string.calendar_refused_title),
            text = said.joinToString("\n\n"),
            confirm = stringResource(R.string.ok),
            cancel = null,
            onConfirm = { model.refusedChangesSeen() },
            onDismiss = { model.refusedChangesSeen() },
        )
    }
}

/**
 * [content] in a bottom sheet of its full height, or a tablet's centred page. While it [holds]
 * something not saved, pulling it down asks ([onDismiss]) instead of closing it; one that
 * [staysOpen] is closed neither by that nor by a tap beside it. [onGone] once it is off the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SheetPage(
    isOpen: Boolean,
    centred: Boolean,
    width: Float,
    height: Float,
    holds: () -> Boolean = { false },
    staysOpen: Boolean = false,
    onDismiss: () -> Unit,
    onGone: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (centred) {
        LaunchedEffect(isOpen) { if (!isOpen) onGone() }
        if (!isOpen) return
        ComposeSheet(width, height) {
            Box(Modifier.fillMaxSize().background(MiradorTheme.colors.surfaceRaised).padding(top = 8.dp)) {
                BackHandler(onBack = onDismiss)
                content()
            }
        }
        return
    }
    val held by rememberUpdatedState(holds)
    val dismiss by rememberUpdatedState(onDismiss)
    var closing by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { value ->
            if (value == SheetValue.Hidden && !closing && held()) {
                dismiss()
                false
            } else {
                true
            }
        },
    )
    LaunchedEffect(isOpen) {
        closing = !isOpen
        if (!isOpen) {
            sheet.hide()
            onGone()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        sheetGesturesEnabled = !staysOpen,
        containerColor = MiradorTheme.colors.surfaceRaised,
        contentColor = MiradorTheme.colors.textPrimary,
        scrimColor = MiradorTheme.colors.scrim,
        dragHandle = null,
        properties = ModalBottomSheetProperties(shouldDismissOnClickOutside = !staysOpen),
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            content()
            if (!staysOpen) BottomSheetDefaults.DragHandle(Modifier.align(Alignment.TopCenter).offset(y = (-16).dp), color = MiradorTheme.colors.textFaint)
        }
    }
}

/** A calendar sheet's bar: Close, the title in the middle, and what it can do on the right. */
@Composable
internal fun SheetBar(title: String, onClose: () -> Unit, closes: Boolean = true, trailing: (@Composable () -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
        Text(
            title,
            style = MiradorTextStyle.Headline.style, color = MiradorTheme.colors.textPrimary, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            // A long title ("Microsoft 365 or Outlook.com") is a little smaller before it is cut.
            autoSize = TextAutoSize.StepBased(minFontSize = MiradorTextStyle.Headline.style.fontSize * 0.75f, maxFontSize = MiradorTextStyle.Headline.style.fontSize),
            // Two buttons fit beside it, or only the one on the left.
            modifier = Modifier.padding(horizontal = if (trailing == null) 56.dp else 108.dp).semantics { heading() },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(
                if (closes) MiradorIcon.X else MiradorIcon.Back,
                stringResource(if (closes) R.string.close else R.string.back),
                onClose,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { trailing?.invoke() }
        }
    }
}

/** A question in a dialog: one yes, and Cancel (or [cancel]'s words; null for none). */
@Composable
internal fun AskDialog(
    title: String,
    text: String?,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDestructive: Boolean = false,
    cancel: String? = stringResource(R.string.cancel),
) {
    val colors = MiradorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        title = { Text(title, style = MiradorTextStyle.Headline.style, color = colors.textPrimary) },
        text = text?.let { { Text(it, style = MiradorTextStyle.Subhead.style, color = colors.textSecondary) } },
        confirmButton = {
            TextButton(onConfirm) {
                Text(confirm, style = MiradorTextStyle.BodyMedium.style, color = if (isDestructive) colors.accentRose else colors.accent)
            }
        },
        dismissButton = cancel?.let {
            { TextButton(onDismiss) { Text(it, style = MiradorTextStyle.Body.style, color = colors.accent) } }
        },
    )
}

/** Which of a repeating event something is for. */
@Composable
internal fun ScopeDialog(title: String, scopes: List<EventScope>, note: String?, onPick: (EventScope) -> Unit, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        title = { Text(title, style = MiradorTextStyle.Headline.style, color = colors.textPrimary) },
        text = {
            Column {
                if (note != null) Text(note, style = MiradorTextStyle.Subhead.style, color = colors.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
                for (scope in scopes) {
                    Box(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(scope) }.heightIn(min = 48.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text(scope.text(), style = MiradorTextStyle.Body.style, color = colors.accent) }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onDismiss) { Text(stringResource(R.string.cancel), style = MiradorTextStyle.Body.style, color = colors.textSecondary) }
        },
    )
}

@Composable
private fun EventScope.text(): String = stringResource(
    when (this) {
        EventScope.ONE -> R.string.calendar_scope_one
        EventScope.FOLLOWING -> R.string.calendar_scope_following
        EventScope.ALL -> R.string.calendar_scope_all
    },
)
