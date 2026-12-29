package dev.metalcated.mirador.features.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AppPasswordProvider
import dev.metalcated.mirador.core.CalendarProvider
import dev.metalcated.mirador.core.EventCalendar
import dev.metalcated.mirador.design.FieldRow
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.NoticeLink
import dev.metalcated.mirador.design.NoticeRow
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.engine.helpUrl
import dev.metalcated.mirador.model.AddWay
import dev.metalcated.mirador.model.AddingCalendar
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.ImapSetup
import dev.metalcated.mirador.model.addCalendarAccount
import dev.metalcated.mirador.model.addCalendarLink
import dev.metalcated.mirador.model.addDeviceCalendar
import dev.metalcated.mirador.model.addGoogleCalendars
import dev.metalcated.mirador.model.addMailAccountCalendars
import dev.metalcated.mirador.model.changeCalendarAccount
import dev.metalcated.mirador.model.isGoogles
import dev.metalcated.mirador.model.signInToCalendars
import dev.metalcated.mirador.model.startAdding

/** One way to add a calendar, or to sign in to one again: its fields, how it goes and why it did not. */
@Composable
internal fun AddCalendarPage(model: AppModel, state: AppState, adding: AddingCalendar, back: () -> Unit) {
    val colors = MiradorTheme.colors
    val way = adding.way
    // What is typed lasts as long as the page, and no longer: a password is never kept.
    var user by remember(way) { mutableStateOf((way as? AddWay.Edit)?.user ?: (way as? AddWay.Google)?.user.orEmpty()) }
    var password by remember(way) { mutableStateOf("") }
    var server by remember(way) { mutableStateOf((way as? AddWay.Edit)?.server.orEmpty()) }
    var link by remember(way) { mutableStateOf("") }
    var name by remember(way) { mutableStateOf("") }
    val taken = state.calendar.calendars.map { it.color }
    var color by remember(way) { mutableStateOf(calendarColors.map { it.first }.firstOrNull { it !in taken } ?: calendarColors.first().first) }

    fun add(server: String) = when (way) {
        is AddWay.MailAccount -> model.addMailAccountCalendars(way.accountId, server)
        is AddWay.Provider -> model.signInToCalendars(way)
        is AddWay.Google -> model.addGoogleCalendars(user, password)
        AddWay.Account -> model.addCalendarAccount(server, user, password)
        is AddWay.Link -> model.addCalendarLink(link, name)
        AddWay.Device -> model.addDeviceCalendar(name, color)
        is AddWay.Edit -> model.changeCalendarAccount(way.sourceId, server, user, password)
    }
    val canAdd = !adding.isBusy && when (way) {
        is AddWay.MailAccount, is AddWay.Provider -> true
        is AddWay.Google, AddWay.Account -> user.isNotBlank() && password.isNotBlank()
        is AddWay.Link -> link.isNotBlank()
        AddWay.Device -> name.isNotBlank()
        is AddWay.Edit -> server.isNotBlank() && user.isNotBlank()
    }
    val go = { if (canAdd) add(server) }

    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize()) {
        SheetBar(way.title(), back, closes = false)
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            adding.refusal?.let { why -> GroupCard { NoticeRow(MiradorIcon.Alert, colors.accentRose, why.text()) } }
            when (way) {
                is AddWay.MailAccount -> LaunchedEffect(way) { model.addMailAccountCalendars(way.accountId) }
                is AddWay.Provider -> ProviderNote(way, adding.inBrowser)
                is AddWay.Google -> {
                    AppPasswordNote()
                    GroupCard {
                        AddressField(
                            user, { user = it }, stringResource(R.string.calendar_google_address), stringResource(R.string.calendar_user_example),
                            divider = false, enabled = !adding.isBusy, takesFocus = way.user.isEmpty(),
                        )
                        PasswordField(
                            password, { password = it }, divider = true, enabled = !adding.isBusy, action = ImeAction.Done, onDone = go,
                            label = stringResource(R.string.imap_app_password), placeholder = stringResource(R.string.imap_app_password_prompt),
                        )
                    }
                }
                AddWay.Account -> Column {
                    GroupCard {
                        AddressField(user, { user = it }, stringResource(R.string.calendar_user), stringResource(R.string.calendar_user_example), divider = false, enabled = !adding.isBusy)
                        PasswordField(password, { password = it }, divider = true, enabled = !adding.isBusy, action = ImeAction.Next) {}
                        ServerField(server, { server = it }, enabled = !adding.isBusy, onDone = go)
                    }
                    GroupFootnote(stringResource(R.string.calendar_account_note), Modifier.padding(top = 4.dp))
                }
                is AddWay.Link -> Column {
                    GroupCard {
                        LinkField(link, { link = it }, enabled = !adding.isBusy, label = stringResource(if (way.ofGoogle) R.string.calendar_google_link else R.string.calendar_link))
                        NameField(name, { name = it }, divider = true, enabled = !adding.isBusy, onDone = go)
                    }
                    GroupFootnote(stringResource(if (way.ofGoogle) R.string.calendar_google_link_note else R.string.calendar_link_note), Modifier.padding(top = 4.dp))
                }
                AddWay.Device -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GroupCard { NameField(name, { name = it }, divider = false, enabled = !adding.isBusy, onDone = go) }
                    CalendarSwatches(color) { color = it }
                    GroupFootnote(stringResource(R.string.calendar_here_note))
                }
                is AddWay.Edit -> Column {
                    if (isGoogles(way.server)) AppPasswordNote(Modifier.padding(bottom = 12.dp))
                    GroupCard {
                        AddressField(user, { user = it }, stringResource(R.string.calendar_user), stringResource(R.string.calendar_user_example), divider = false, enabled = !adding.isBusy, takesFocus = false)
                        PasswordField(password, { password = it }, divider = true, enabled = !adding.isBusy, action = ImeAction.Next, placeholder = stringResource(R.string.calendar_password_unchanged)) {}
                        ServerField(server, { server = it }, enabled = !adding.isBusy, placeholder = "", onDone = go)
                    }
                    GroupFootnote(stringResource(R.string.calendar_edit_account_note), Modifier.padding(top = 4.dp))
                }
            }
            if (adding.isBusy) {
                GroupCard {
                    NoticeRow(
                        MiradorIcon.Loader, colors.accent,
                        stringResource(if (adding.inBrowser) R.string.calendar_browser_waiting else R.string.calendar_looking), spins = true,
                    )
                }
            }
            // A mail account's sign-in is known: it is looked up at once, and again only once it failed.
            if (way !is AddWay.MailAccount || adding.refusal != null) {
                val signsIn = way is AddWay.Provider || way is AddWay.Google || way is AddWay.Account
                val title = when {
                    way is AddWay.MailAccount -> R.string.try_again
                    way is AddWay.Edit -> R.string.save
                    signsIn -> R.string.calendar_sign_in
                    else -> R.string.calendar_add_go
                }
                PrimaryButton(stringResource(title), go, enabled = canAdd)
            }
            // Some work and school accounts can make none.
            if (way is AddWay.Google) {
                GroupCard {
                    ListRow(stringResource(R.string.calendar_google_by_link), icon = MiradorIcon.Link, divider = false, enabled = !adding.isBusy, onClick = { model.startAdding(AddWay.Link(ofGoogle = true)) })
                }
            }
        }
    }
    adding.elsewhere?.let { url ->
        val host = hostOf(url)
        AskDialog(
            title = stringResource(R.string.calendar_elsewhere_title, host),
            text = stringResource(R.string.calendar_elsewhere_body, host),
            confirm = stringResource(R.string.calendar_sign_in),
            onConfirm = {
                server = url
                add(url)
            },
            onDismiss = { model.startAdding(way) },
        )
    }
}

/** The host of a server's address, which is what is agreed to. */
private fun hostOf(url: String): String = runCatching { java.net.URI(url).host }.getOrNull() ?: url

@Composable
private fun AddWay.title(): String = when (this) {
    is AddWay.MailAccount -> email
    is AddWay.Provider -> stringResource(if (provider == CalendarProvider.GOOGLE) R.string.calendar_add_google else R.string.calendar_add_microsoft)
    is AddWay.Google -> stringResource(R.string.calendar_add_google)
    AddWay.Account -> stringResource(R.string.calendar_add_account)
    is AddWay.Link -> stringResource(R.string.calendar_add_link)
    AddWay.Device -> stringResource(R.string.calendar_add_here)
    is AddWay.Edit -> stringResource(R.string.calendar_edit_account)
}

@Composable
private fun ProviderNote(way: AddWay.Provider, inBrowser: Boolean) {
    val company = if (way.provider == CalendarProvider.GOOGLE) "Google" else "Microsoft"
    Text(
        stringResource(R.string.calendar_browser_body, company),
        style = MiradorTextStyle.Subhead.style, color = MiradorTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = 4.dp),
    )
    val user = way.hint
    if (way.sourceId != null && user != null && !inBrowser) GroupFootnote(stringResource(R.string.calendar_sign_in_as, user))
}

/** What Google takes in place of its password, with its page for making one and the steps to it. */
@Composable
private fun AppPasswordNote(modifier: Modifier = Modifier) {
    val make = stringResource(R.string.imap_make_app_password)
    val steps = stringResource(R.string.imap_step_by_step)
    GroupCard(modifier) {
        NoticeRow(
            MiradorIcon.Key, MiradorTheme.colors.accent, stringResource(R.string.calendar_google_note),
            links = listOf(
                NoticeLink(make, make, ImapSetup.GOOGLE_APP_PASSWORDS),
                NoticeLink(steps, steps, AppPasswordProvider.GOOGLE.helpUrl),
            ),
        )
    }
}

// Fields

private val addressKeyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)
private val linkKeyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)

@Composable
private fun AddressField(value: String, onChange: (String) -> Unit, label: String, example: String, divider: Boolean, enabled: Boolean, takesFocus: Boolean = true) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (takesFocus) focus.requestFocus() }
    FieldRow(
        label, value, onChange, divider, placeholder = example, enabled = enabled, keyboardOptions = addressKeyboard,
        fieldModifier = Modifier.focusRequester(focus).semantics { contentType = ContentType.Username + ContentType.EmailAddress },
    )
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, divider: Boolean, enabled: Boolean, action: ImeAction, label: String = stringResource(R.string.calendar_password), placeholder: String = "", onDone: () -> Unit) {
    FieldRow(
        label, value, onChange, divider, placeholder = placeholder, enabled = enabled,
        fieldModifier = Modifier.semantics { contentType = ContentType.Password },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = action),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
    )
}

@Composable
private fun ServerField(value: String, onChange: (String) -> Unit, enabled: Boolean, placeholder: String = stringResource(R.string.calendar_server_example), onDone: () -> Unit) {
    FieldRow(
        stringResource(R.string.calendar_server), value, onChange, divider = true, placeholder = placeholder, enabled = enabled,
        keyboardOptions = linkKeyboard.copy(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
    )
}

@Composable
private fun LinkField(value: String, onChange: (String) -> Unit, enabled: Boolean, label: String) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    FieldRow(
        label, value, onChange, divider = false, placeholder = stringResource(R.string.calendar_link_example), enabled = enabled,
        keyboardOptions = linkKeyboard, fieldModifier = Modifier.focusRequester(focus),
    )
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit, divider: Boolean, enabled: Boolean, onDone: () -> Unit) {
    FieldRow(
        stringResource(R.string.calendar_calendar_name), value, onChange, divider, placeholder = stringResource(R.string.calendar_name_example), enabled = enabled,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
    )
}

// Name and colour

/** The colours a calendar can have; [selection] may be one of its server's, which none of them is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CalendarSwatches(selection: UInt, onPick: (UInt) -> Unit) {
    val colors = MiradorTheme.colors
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((color, words) in calendarColors) {
            val name = stringResource(words)
            val isPicked = color == selection
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.RadioButton) { onPick(color) }
                    .semantics {
                        contentDescription = name
                        selected = isPicked
                    }
                    .then(if (isPicked) Modifier.border(2.dp, colors.accent, CircleShape) else Modifier)
                    .padding(6.dp)
                    .background(calendarColor(color), CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (isPicked) Icon(MiradorIcon.Check, size = 16.dp, tint = Color.White) }
        }
    }
}

/** A calendar's name and colour here. */
@Composable
internal fun LookDialog(calendar: EventCalendar, onSave: (String, UInt) -> Unit, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    var name by remember { mutableStateOf(calendar.name) }
    var color by remember { mutableStateOf(calendar.color) }
    val save = {
        onSave(name, color)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        title = { Text(stringResource(R.string.calendar_rename), style = MiradorTextStyle.Headline.style, color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                GroupCard { NameField(name, { name = it }, divider = false, enabled = true, onDone = { if (name.isNotBlank()) save() }) }
                CalendarSwatches(color) { color = it }
            }
        },
        confirmButton = {
            TextButton(save, enabled = name.isNotBlank()) { Text(stringResource(R.string.save), style = MiradorTextStyle.BodyMedium.style, color = colors.accent) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), style = MiradorTextStyle.Body.style, color = colors.accent) } },
    )
}
