package dev.metalcated.mirador.features.labels

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AccountKind
import dev.metalcated.mirador.design.ColorSwatches
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.LabelRow
import dev.metalcated.mirador.design.NavTitle
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SectionHeader
import dev.metalcated.mirador.design.labelTint
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.LabelEdit
import dev.metalcated.mirador.model.LabelFolds
import dev.metalcated.mirador.model.LabelTree
import dev.metalcated.mirador.model.hasLabels
import dev.metalcated.mirador.model.labels
import dev.metalcated.mirador.model.lookAlikeSlash
import dev.metalcated.mirador.model.palette
import dev.metalcated.mirador.model.saveLabel
import kotlinx.coroutines.launch

/**
 * 15 · Labels · Edit label and New label (inside) (iOS: LabelEditSheet): the label's own name,
 * its colour (the Mac's swatches), and under Nest under, the label it goes inside (Top level, or any label but itself and those
 * inside it), as a tree. One design for every kind of account: Gmail's labels, a server's
 * folders. Saved, the engine renames or makes it there, the labels inside going along. A "/"
 * typed in the name nests it, which is said under it, with a slash that only looks the same to
 * pick instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelEditSheet(model: AppModel, state: AppState, edit: LabelEdit, onDone: () -> Unit) {
    val colors = MiradorTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var folds by rememberLabelFolds()
    val account = edit.accountId
    val labels = state.labels(account)
    val names = labels.map { it.name }.toSet()
    val editing = (edit as? LabelEdit.Rename)?.label?.name
    val isNew = edit is LabelEdit.New
    val kind = state.account(account)?.kind
    // Labels (Gmail, JMAP) or folders (IMAP, Microsoft): the words follow the account.
    val hasLabels = kind?.hasLabels ?: true
    val gmail = kind == AccountKind.GMAIL
    // The inbox as a place for it, where its server takes folders there.
    val inbox = state.inboxFolders[account]

    // Where it starts: New, inside the label it was asked in; Edit, where the label is.
    val startParent = when (edit) {
        is LabelEdit.New -> edit.inside
        is LabelEdit.Rename -> LabelTree.parent(edit.label.name, names) ?: inbox?.takeIf { LabelTree.isInInbox(edit.label.name, it) }
        is LabelEdit.Delete -> null
    }
    var name by rememberSaveable { mutableStateOf(if (edit is LabelEdit.Rename) LabelTree.own(edit.label.name, startParent) else "") }
    /** The label it goes inside, by name; null at the top. */
    var parent by rememberSaveable { mutableStateOf(startParent) }
    /** Its colour (`#rrggbb`), null for none. */
    var color by rememberSaveable {
        mutableStateOf((edit as? LabelEdit.Rename)?.let { rename -> labels.firstOrNull { it.id == rename.label.id }?.color })
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    // The name typed, without a "/" at either end; its whole name once saved: "Parent/Name".
    val own = name.trim().trim('/').trim()
    val path = parent?.let { "$it/$own" } ?: own
    val slash = LabelTree.slash(own, path, was = editing)
    val refused = own.isEmpty() || slash == LabelTree.Slash.Itself

    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { onDone() } }
    val save: () -> Unit = save@{
        if (refused) return@save
        model.saveLabel(edit, path, color) { before ->
            if (edit is LabelEdit.Rename) folds = LabelFolds.renamed(edit.label.name, path, account, before, folds)
        }
        close()
    }

    val title = stringResource(
        when {
            isNew && hasLabels -> R.string.new_label
            isNew -> R.string.new_folder
            hasLabels -> R.string.edit_label
            else -> R.string.edit_folder
        },
    )
    // Where it is (Edit: its path as it will be), or where it is made (New: "In …").
    val inboxName = stringResource(R.string.inbox)
    fun shown(path: String) = when {
        path == inbox -> inboxName
        LabelTree.isInInbox(path, inbox) -> LabelTree.shown(inboxName + path.drop(inbox.orEmpty().length))
        else -> LabelTree.shown(path)
    }
    val subtitle = if (isNew) {
        parent?.let { stringResource(R.string.label_in, shown(it)) }
    } else {
        if (own.isEmpty()) null else shown(path)
    }

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(MiradorIcon.X, stringResource(R.string.cancel), close)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { NavTitle(title, subtitle = subtitle) }
                    GlassIconButton(
                        MiradorIcon.Check,
                        stringResource(if (isNew) R.string.create else R.string.save),
                        save,
                        Modifier.alpha(if (refused) 0.4f else 1f).semantics { if (refused) disabled() },
                    )
                }
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NameField(name, { name = it }, stringResource(if (hasLabels) R.string.label_name else R.string.folder_name), focus, save)
                    if (slash != null) SlashNote(slash, model.lookAlikeSlash(own), hasLabels) { name = it }
                    SectionHeader(stringResource(R.string.color_header), Modifier.padding(start = 4.dp, top = 10.dp))
                    GroupCard {
                        ColorSwatches(model.palette(), color, { color = it }, Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                    }
                    // Where its colour is kept: in Gmail (which shows it too), else on this phone.
                    GroupFootnote(stringResource(if (gmail) R.string.label_color_gmail_footnote else R.string.label_color_here_footnote))
                    SectionHeader(stringResource(R.string.nest_under_header), Modifier.padding(start = 4.dp, top = 10.dp))
                    GroupCard {
                        // Top level, then every label it can go inside.
                        LabelRow(stringResource(R.string.top_level), onClick = { parent = null }, tint = null, isChecked = parent == null, divider = false)
                        val (inside, others) = LabelTree.nodes(labels, leaving = editing, inbox = inbox).partition { it.inInbox }
                        if (inbox != null) LabelRow(inboxName, onClick = { parent = inbox }, tint = null, isChecked = parent == inbox)
                        for (node in inside + others) {
                            LabelRow(
                                node.own,
                                onClick = { parent = node.label.name },
                                tint = labelTint(node),
                                isChecked = parent == node.label.name,
                                depth = node.depth,
                            )
                        }
                    }
                    GroupFootnote(footnote(state, edit, parent, hasLabels, gmail))
                }
            }
            BottomSheetDefaults.DragHandle(Modifier.align(Alignment.TopCenter).offset(y = (-16).dp), color = colors.textFaint)
        }
    }
}

/**
 * Under the name: what the "/" typed in it does, and the name with one that only looks the same
 * ([lookAlike]), to [keep] by a tap.
 */
@Composable
private fun SlashNote(slash: LabelTree.Slash, lookAlike: String, hasLabels: Boolean, keep: (String) -> Unit) {
    val colors = MiradorTheme.colors
    val style = MiradorTextStyle.Footnote.style
    Column(Modifier.padding(horizontal = 4.dp)) {
        Text(
            when (slash) {
                LabelTree.Slash.Itself -> stringResource(if (hasLabels) R.string.slash_label else R.string.slash_folder)
                is LabelTree.Slash.Nests -> stringResource(R.string.slash_nests, slash.name, slash.parent)
            },
            style = style,
            color = if (slash == LabelTree.Slash.Itself) colors.accentRose else colors.textSecondary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Box(
            Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { keep(lookAlike) },
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(stringResource(R.string.slash_look_alike, lookAlike), style = style, color = colors.accent)
        }
    }
}

/** The label's own name, in Body on the kit's field. */
@Composable
private fun NameField(value: String, onValueChange: (String) -> Unit, label: String, focus: FocusRequester, onDone: () -> Unit) {
    val colors = MiradorTheme.colors
    // The cursor after the name it starts with (Edit label).
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    // Set from outside (a look-alike slash): shown, the cursor after it.
    LaunchedEffect(value) { if (field.text != value) field = TextFieldValue(value, TextRange(value.length)) }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .background(colors.surfaceHover, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(label, style = MiradorTextStyle.Body.style, color = colors.textTertiary)
        BasicTextField(
            value = field,
            onValueChange = {
                field = it
                onValueChange(it.text)
            },
            singleLine = true,
            textStyle = MiradorTextStyle.Body.style.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label },
        )
    }
}

/** What saving does: where it is renamed or made, and what moves along. */
@Composable
private fun footnote(state: AppState, edit: LabelEdit, parent: String?, hasLabels: Boolean, gmail: Boolean): String {
    val labels = state.labels(edit.accountId)
    return when (edit) {
        is LabelEdit.Rename -> {
            val inside = labels.filter { LabelTree.isInside(it.name, edit.label.name) }
            val where = stringResource(if (gmail) R.string.renamed_in_gmail else R.string.renamed_on_server)
            when (inside.size) {
                0 -> where
                1 -> stringResource(
                    if (hasLabels) R.string.label_inside_moves else R.string.folder_inside_moves,
                    LabelTree.own(inside[0].name, edit.label.name),
                    where,
                )
                else -> pluralStringResource(
                    if (hasLabels) R.plurals.labels_inside_move else R.plurals.folders_inside_move,
                    inside.size,
                    inside.size,
                    where,
                )
            }
        }
        is LabelEdit.New -> {
            val made = if (parent != null) {
                val inbox = state.inboxFolders[edit.accountId]
                val own = if (parent == inbox) {
                    stringResource(R.string.inbox)
                } else {
                    LabelTree.own(parent, LabelTree.parent(parent, labels.map { it.name }.toSet()) ?: inbox)
                }
                stringResource(if (gmail) R.string.made_in_gmail_inside else R.string.made_on_server_inside, own)
            } else {
                stringResource(if (gmail) R.string.made_in_gmail else R.string.made_on_server)
            }
            if (edit.thread == null) made else stringResource(R.string.goes_on_conversation, made)
        }
        is LabelEdit.Delete -> ""
    }
}
