package dev.metalcated.mirador.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.FieldRow
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.SwipeAction
import dev.metalcated.mirador.design.SwipeActionsRow
import dev.metalcated.mirador.design.SwipeRole
import dev.metalcated.mirador.design.text
import dev.metalcated.mirador.model.AddressAdding
import dev.metalcated.mirador.model.Words
import kotlinx.coroutines.launch

/**
 * A list of addresses kept with an account (Always Bcc, shared mailboxes; iOS:
 * AddressListEditor): a row for each, removed with a swipe (or TalkBack's action [removeName]),
 * a field to add one, what was refused or what the list does ([footnote]) under them, and the
 * button that adds it, [addingTitle] while it does.
 */
@Composable
internal fun AddressListEditor(
    addresses: List<String>,
    placeholder: String,
    footnote: String,
    removeName: String,
    addingTitle: String = stringResource(R.string.add),
    add: suspend (String) -> AddressAdding,
    remove: suspend (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val field = remember { FocusRequester() }
    /** The row swiped open, by address. */
    val openRow = remember { mutableStateOf<String?>(null) }
    var typed by rememberSaveable { mutableStateOf("") }
    var refused by remember { mutableStateOf<Words?>(null) }
    var isAdding by remember { mutableStateOf(false) }
    val submit: () -> Unit = submit@{
        if (isAdding || typed.isBlank()) return@submit
        isAdding = true
        scope.launch {
            val done = add(typed)
            isAdding = false
            when (done) {
                AddressAdding.Added -> typed = ""
                is AddressAdding.Refused -> {
                    refused = done.why
                    field.requestFocus()
                }
                AddressAdding.Failed -> Unit
            }
        }
    }

    if (addresses.isNotEmpty()) {
        GroupCard {
            addresses.forEachIndexed { index, address ->
                key(address) {
                    val action = SwipeAction(
                        id = "remove", icon = MiradorIcon.Trash, title = stringResource(R.string.remove),
                        accessibilityName = removeName, role = SwipeRole.Destructive,
                    ) { scope.launch { remove(address) } }
                    SwipeActionsRow(id = address, openRow = openRow, trailing = listOf(action), fullSwipeTrailing = true) {
                        // Opaque over the button as it slides: the card's own fill on the sheet's.
                        Column(Modifier.background(MiradorTheme.colors.surfaceRaised).background(MiradorTheme.colors.surfaceHover)) {
                            ListRow(address, icon = MiradorIcon.Mail, divider = index > 0)
                        }
                    }
                }
            }
        }
    }
    GroupCard(Modifier.alpha(if (isAdding) 0.5f else 1f)) {
        FieldRow(
            label = stringResource(R.string.address_label),
            value = typed,
            onValueChange = {
                typed = it
                refused = null
            },
            divider = false,
            enabled = !isAdding,
            placeholder = placeholder,
            fieldModifier = Modifier.focusRequester(field).semantics { contentType = ContentType.EmailAddress },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
    }
    val why = refused
    if (why != null) {
        Text(
            why.text(),
            style = MiradorTextStyle.Footnote.style,
            color = MiradorTheme.colors.accentRose,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else {
        GroupFootnote(footnote)
    }
    Spacer(Modifier.height(8.dp))
    PrimaryButton(if (isAdding) addingTitle else stringResource(R.string.add), onClick = submit, enabled = !isAdding && typed.isNotBlank())
}
