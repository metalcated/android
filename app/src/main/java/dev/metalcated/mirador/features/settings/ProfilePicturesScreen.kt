package dev.metalcated.mirador.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.AvatarSource
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorSwitch
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.ReorderHandle
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.moveAvatarSource
import dev.metalcated.mirador.model.setAvatarSource
import dev.metalcated.mirador.model.shownAvatarSources

/**
 * 08 · Settings · Appearance · Profile Pictures (iOS: ProfilePicturesView): where senders'
 * pictures come from, in the order they are tried, each with its switch, reordered with the
 * handles as Edit accounts does (TalkBack has Move up and Move down). A change shows at once;
 * refused, it goes back (the alert says why). Settings reads the sources when it opens.
 */
@Composable
fun ProfilePicturesScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    val colors = MiradorTheme.colors
    val sources = state.shownAvatarSources
    // The order shown while a row is dragged; the model's once it is dropped.
    var order by remember(sources) { mutableStateOf(sources) }
    var dragged by remember { mutableStateOf<Any?>(null) }
    var dragStart by remember { mutableIntStateOf(0) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableFloatStateOf(1f) }
    val move by rememberUpdatedState<(Int, Int) -> Unit> { from, to -> model.moveAvatarSource(from, to) }
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)

    SettingsScreen(stringResource(R.string.profile_pictures), SheetLeading.Back, onBack) {
        GroupCard {
            order.forEachIndexed { index, source ->
                key(source.id) {
                    val isDragged = dragged == source.id
                    Box(
                        Modifier
                            .zIndex(if (isDragged) 1f else 0f)
                            .graphicsLayer { translationY = if (isDragged) offset else 0f }
                            .then(if (isDragged) Modifier.shadow(8.dp).background(colors.surfaceRaised) else Modifier)
                            .onSizeChanged { rowHeight = it.height.toFloat().coerceAtLeast(1f) }
                            .semantics {
                                customActions = listOfNotNull(
                                    if (index > 0) CustomAccessibilityAction(moveUp) { move(index, index - 1); true } else null,
                                    if (index < order.lastIndex) CustomAccessibilityAction(moveDown) { move(index, index + 1); true } else null,
                                )
                            },
                    ) {
                        Column {
                            if (index > 0) RowDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SourceRow(source, Modifier.weight(1f)) { model.setAvatarSource(source.id, it) }
                                Box(
                                    Modifier
                                        .size(44.dp)
                                        .pointerInput(source.id) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    dragged = source.id
                                                    dragStart = order.indexOfFirst { it.id == source.id }
                                                    offset = 0f
                                                },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    offset += amount.y
                                                    val at = order.indexOfFirst { it.id == source.id }
                                                    if (offset > rowHeight / 2 && at < order.lastIndex) {
                                                        order = order.toMutableList().apply { add(at + 1, removeAt(at)) }
                                                        offset -= rowHeight
                                                    } else if (offset < -rowHeight / 2 && at > 0) {
                                                        order = order.toMutableList().apply { add(at - 1, removeAt(at)) }
                                                        offset += rowHeight
                                                    }
                                                },
                                                onDragEnd = {
                                                    val end = order.indexOfFirst { it.id == source.id }
                                                    dragged = null
                                                    offset = 0f
                                                    if (end != dragStart) move(dragStart, end)
                                                },
                                                onDragCancel = {
                                                    dragged = null
                                                    offset = 0f
                                                    order = sources
                                                },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ReorderHandle()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The kit's Source Row: icon, title, what the source shows and reveals, the switch. The row
 * toggles it, and TalkBack reads it as one switch with what it reveals.
 */
@Composable
private fun SourceRow(source: AvatarSource, modifier: Modifier, onChange: (Boolean) -> Unit) {
    val colors = MiradorTheme.colors
    Row(
        modifier
            .toggleable(value = source.enabled, role = Role.Switch) { onChange(it) }
            .padding(start = 16.dp, top = 13.dp, bottom = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(source.id.icon, tint = colors.accent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(source.id.title), style = MiradorTextStyle.Body.style, color = colors.textPrimary)
            Text(stringResource(source.id.detail), style = MiradorTextStyle.Footnote.style, color = colors.textTertiary)
        }
        MiradorSwitch(source.enabled, onCheckedChange = null)
    }
}
