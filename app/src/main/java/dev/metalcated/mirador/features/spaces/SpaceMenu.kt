package dev.metalcated.mirador.features.spaces

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.PaletteColor
import dev.metalcated.mirador.core.Space
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SpaceGlyph
import dev.metalcated.mirador.design.SpaceIcons
import dev.metalcated.mirador.design.SpaceWash
import dev.metalcated.mirador.design.engineColor
import dev.metalcated.mirador.design.spaceColor
import dev.metalcated.mirador.design.spaceColorName
import dev.metalcated.mirador.design.spaceIconName
import dev.metalcated.mirador.design.spaceInk
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.hideSpaceFromBadge
import dev.metalcated.mirador.model.muteSpace
import dev.metalcated.mirador.model.palette
import dev.metalcated.mirador.model.setSpaceColor
import dev.metalcated.mirador.model.setSpaceIcon

/**
 * A Space's menu, on a long press of its item (18 · Spaces · Space menu): Rename…, Icon ›
 * (its grid in the menu's place), the colours inline, Mute or Unmute notifications,
 * Hide from or Show on badge, and Delete Space… (which asks first). Android's own menu, laid out as the frame.
 */
@Composable
fun SpaceMenu(model: AppModel, space: Space, onRename: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    var picksIcon by remember { mutableStateOf(false) }
    DropdownMenu(expanded = true, onDismissRequest = onDismiss, containerColor = colors.surfaceRaised) {
        if (picksIcon) {
            SpaceIconGrid(
                selection = space.icon,
                name = space.name,
                tint = spaceColor(space.color),
                onPick = { icon ->
                    model.setSpaceIcon(space.id, icon)
                    onDismiss()
                },
                columns = 5,
                modifier = Modifier.width(MenuWidth).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        } else {
            SpaceMenuItems(model, space, onRename, { picksIcon = true }, onDelete, onDismiss)
        }
    }
}

/** The menu's rows: Rename…, Icon ›, Color, Mute or Unmute notifications, Delete Space…. */
@Composable
private fun SpaceMenuItems(model: AppModel, space: Space, onRename: () -> Unit, onIcon: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    MenuItem(stringResource(R.string.spaces_menu_rename), MiradorIcon.Pencil, onClick = onRename)
    HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
    MenuItem(stringResource(R.string.spaces_menu_icon), MiradorIcon.Next, onClick = onIcon)
    HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
    Column(Modifier.width(MenuWidth).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp)) {
        Text(stringResource(R.string.spaces_menu_color), style = MiradorTextStyle.Body.style, color = colors.textPrimary)
        SpaceColorRow(
            palette = model.palette(),
            selection = space.color,
            onPick = { color ->
                model.setSpaceColor(space.id, color)
                onDismiss()
            },
            modifier = Modifier.padding(top = 8.dp),
            dot = 18.dp,
        )
    }
    HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
    MenuItem(
        stringResource(if (space.muted) R.string.spaces_menu_unmute else R.string.spaces_menu_mute),
        if (space.muted) MiradorIcon.Bell else MiradorIcon.BellOff,
        onClick = {
            model.muteSpace(space.id, !space.muted)
            onDismiss()
        },
    )
    HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
    MenuItem(
        stringResource(if (space.hiddenFromBadge) R.string.spaces_menu_badge_show else R.string.spaces_menu_badge_hide),
        if (space.hiddenFromBadge) MiradorIcon.Eye else MiradorIcon.EyeOff,
        onClick = {
            model.hideSpaceFromBadge(space.id, !space.hiddenFromBadge)
            onDismiss()
        },
    )
    HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
    MenuItem(stringResource(R.string.spaces_menu_delete), MiradorIcon.Trash, destructive = true, onClick = onDelete)
}

/** The menu's width (the frame's 292 pt): room for the eleven swatches in one row. */
private val MenuWidth = 292.dp

/** A row of the menu: its words left, its glyph right, as iOS menus (the kit's iOS/Menu Item). */
@Composable
private fun MenuItem(title: String, icon: MiradorIcon, destructive: Boolean = false, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    val tint = if (destructive) colors.accentRose else colors.textPrimary
    DropdownMenuItem(
        text = { Text(title, style = MiradorTextStyle.Body.style, color = tint, modifier = Modifier.padding(vertical = 8.dp)) },
        trailingIcon = { Icon(icon, tint = tint) },
        onClick = onClick,
    )
}

/**
 * The colours a Space can wear, in one row: none first (a dashed ring: the accent), then the
 * engine's palette. The one picked ([selection], `#rrggbb`) has a ring. Each a button TalkBack
 * names, selected as its state.
 */
@Composable
fun SpaceColorRow(palette: List<PaletteColor>, selection: String?, onPick: (String?) -> Unit, modifier: Modifier = Modifier, dot: Dp = 20.dp) {
    val swatches: List<Pair<String?, String?>> = listOf<Pair<String?, String?>>(null to null) + palette.map { it.hex to it.name }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        for ((hex, name) in swatches) {
            val picked = selection?.lowercase() == hex || (selection == null && hex == null)
            SpaceSwatch(hex, stringResource(spaceColorName(name)), picked, dot) { onPick(hex) }
        }
    }
}

@Composable
private fun SpaceSwatch(hex: String?, name: String, isPicked: Boolean, dot: Dp, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    val color = engineColor(hex)
    Box(
        Modifier
            .size(dot + 4.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = name
                selected = isPicked
            },
        contentAlignment = Alignment.Center,
    ) {
        val inner = if (isPicked) dot - 6.dp else dot - 4.dp
        if (color != null) {
            Box(Modifier.size(inner).background(color, CircleShape))
        } else {
            val dashed = colors.textTertiary
            Canvas(Modifier.size(inner)) {
                val width = 1.dp.toPx()
                drawCircle(
                    dashed,
                    radius = size.minDimension / 2 - width / 2,
                    style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))),
                )
            }
        }
        if (isPicked) Box(Modifier.fillMaxSize().border(1.5.dp, colors.textPrimary, CircleShape))
    }
}

/**
 * The icons a Space can wear, in a grid: Letter (its name's first letter) first, then the
 * Mac's icons. The one picked ([selection], null for the letter) sits on its colour's wash.
 */
@Composable
fun SpaceIconGrid(
    selection: String?,
    name: String,
    tint: Color,
    onPick: (String?) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 8,
) {
    val colors = MiradorTheme.colors
    val choices: List<String?> = listOf<String?>(null) + SpaceIcons.map { it.first }
    // An icon the app doesn't know shows the letter, so the letter is picked.
    val picked = selection?.takeIf { icon -> SpaceIcons.any { it.first == icon } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in choices.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (icon in row) {
                    val isPicked = icon == picked
                    val label = stringResource(spaceIconName(icon))
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isPicked) tint.copy(alpha = SpaceWash) else Color.Transparent)
                            .clickable { onPick(icon) }
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = label
                                selected = isPicked
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        val ink = if (isPicked) spaceInk(tint, colors.surfaceRaised, colors.isDark) else colors.textSecondary
                        SpaceGlyph(icon, name, ink, size = 18.dp)
                    }
                }
                // The last row keeps the columns' places.
                repeat(columns - row.size) { Box(Modifier.size(36.dp)) }
            }
        }
    }
}
