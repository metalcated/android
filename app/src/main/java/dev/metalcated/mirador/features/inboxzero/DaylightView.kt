package dev.metalcated.mirador.features.inboxzero

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.Brand
import dev.metalcated.mirador.design.MiradorTheme
import kotlinx.coroutines.delay

/** The sun's and the moon's size: as the Mac's beside its headline (104 by 72), by the display type (64). */
private val SIZE = 92.dp

/**
 * The sun or the moon over Inbox zero ([Daylight]; iOS: `DaylightView`), in the headline's
 * place as on the Mac: centred on [centerX], at [highest] when it is at its highest and on
 * [horizon] when it is on it, clipped at the horizon, and [pull] lower with the list. Each time
 * it comes up it rises from under the horizon into its place (already there with animations
 * off, or without [rises], as in Settings' picture of it).
 */
@Composable
fun DaylightView(
    body: Daylight.Body,
    height: Double,
    centerX: Dp,
    highest: Dp,
    horizon: Dp,
    pull: Dp,
    modifier: Modifier = Modifier,
    rises: Boolean = true,
) {
    val still = rememberAnimationsOff() || !rises
    val rise = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(still) {
        if (still) {
            rise.snapTo(1f)
            return@LaunchedEffect
        }
        // After the sky comes up, as on the Mac.
        delay(500)
        rise.animateTo(1f, tween(Daylight.RISE_MILLIS, easing = LinearEasing))
    }
    val ink = MiradorTheme.colors.textPrimary
    val crescent = rememberVectorPainter(ImageVector.vectorResource(R.drawable.ic_crescent))

    Canvas(modifier.clearAndSetSemantics {}) {
        val progress = rise.value
        val disc = SIZE.toPx()
        val horizonY = horizon.toPx()
        // Its place by how high it is, and below the horizon (out of sight) before it rises.
        val place = horizonY + (highest.toPx() - horizonY) * height.toFloat()
        val under = horizonY + disc / 2 + 48.dp.toPx()
        val center = Offset(centerX.toPx(), under + (place - under) * Daylight.up(progress) + pull.toPx())
        clipRect(bottom = horizonY + pull.toPx()) {
            when (body) {
                Daylight.Body.Sun -> drawCircle(Brand.sun, radius = disc / 2, center = center)
                Daylight.Body.Moon -> {
                    drawCircle(ink.copy(alpha = 0.035f), radius = disc / 2, center = center)
                    translate(center.x - disc / 2, center.y - disc / 2) {
                        with(crescent) { draw(Size(disc, disc), colorFilter = ColorFilter.tint(ink)) }
                    }
                }
            }
        }
    }
}
