package dev.metalcated.mirador.features.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.model.AppIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Room for an icon and the longest word of a name, at the phone's usual font size. */
private val Column = 72.dp
private val Gap = 12.dp
private val IconSize = 60.dp

/**
 * 08 · Settings · Appearance · App icon (iOS: AppIconView): every icon the launcher can show for
 * the app, in the shape this phone gives its icons, the one picked ringed. Fewer in a row the
 * larger the text.
 */
@Composable
fun AppIconScreen(selected: AppIcon, onPick: (AppIcon) -> Unit, onBack: () -> Unit) {
    SettingsScreen(stringResource(R.string.app_icon), SheetLeading.Back, onBack) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
            val column = Column * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val inRow = ((maxWidth + Gap) / (column + Gap)).toInt().coerceAtLeast(1)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                for (row in AppIcon.entries.chunked(inRow)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                        for (icon in row) AppIconTile(icon, icon == selected, { onPick(icon) }, Modifier.weight(1f))
                        repeat(inRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        GroupFootnote(stringResource(R.string.app_icon_footnote))
    }
}

/** One icon with its name under it, the accent ring around the one picked. */
@Composable
private fun AppIconTile(icon: AppIcon, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MiradorTheme.colors
    val frame = RoundedCornerShape(20.dp)
    Column(
        modifier
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.then(if (isSelected) Modifier.border(2.dp, colors.accent, frame) else Modifier).padding(5.dp).size(IconSize)) {
            rememberPicture(icon)?.let { Image(it, contentDescription = null, Modifier.size(IconSize)) }
        }
        Text(
            stringResource(icon.label), style = MiradorTextStyle.Footnote.style, textAlign = TextAlign.Center,
            color = if (isSelected) colors.textPrimary else colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The icon as the launcher cuts it, drawn off the main thread; null until it is. */
@Composable
private fun rememberPicture(icon: AppIcon): ImageBitmap? {
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { IconSize.roundToPx() }
    val hairline = with(LocalDensity.current) { 1.dp.toPx() }
    val edge = MiradorTheme.colors.borderStrong.toArgb()
    val picture by produceState<ImageBitmap?>(null, icon, pixels, edge) {
        value = withContext(Dispatchers.Default) { picture(context, icon, pixels, hairline, edge) }
    }
    return picture
}

/** [icon] at [pixels], with a hairline at its edge: one in the page's own color still has its shape. */
internal fun picture(context: Context, icon: AppIcon, pixels: Int, hairline: Float, edge: Int): ImageBitmap {
    val bitmap = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val drawable = checkNotNull(context.getDrawable(icon.picture))
    drawable.setBounds(0, 0, pixels, pixels)
    drawable.draw(canvas)
    if (drawable is AdaptiveIconDrawable) {
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = hairline
            color = edge
        }
        canvas.drawPath(drawable.iconMask, line)
    }
    return bitmap.asImageBitmap()
}
