package dev.metalcated.mirador.features.inboxzero

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.model.ZeroLook
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 07 · Inbox zero (iOS: `InboxZeroView`) as [look] draws it ([InboxZeroScene]): one flat
 * sky in the list's color with the Figma frame's stars, a falling star now and then and the
 * stars glinting ([NightSky]), and the day's line over it ([DailyLine]). Over the sky, the sun or the moon ([DaylightView]) as high as the time of day
 * puts it, the stars fading as the sun climbs and the day's line in the date's small capitals;
 * or Classic's headline under the whole starry sky, the day's line in the heading font's italic.
 * Laid out on the whole screen as in the 402 × 874 frame (or the tablet's), and arriving as on
 * the Mac: the stars come out, the sun or the moon rises from the horizon, and the words settle
 * into place (still with animations off).
 *
 * [pull]: how far the list over it is pulled down (pull to refresh); the sun, the moon or the
 * headline comes down with it, so the chips never reach it; the sky and the day's line stay.
 * [leadingInset]: what covers the screen's leading side (the tablet's sidebar); the words
 * center on the rest. [layout]: by the screen's size, or a foldable's open screen.
 */
@Composable
fun InboxZeroView(
    look: ZeroLook,
    modifier: Modifier = Modifier,
    pull: Dp = 0.dp,
    leadingInset: Dp = 0.dp,
    layout: InboxZeroLayout = InboxZeroLayout.BySize,
) {
    val still = rememberAnimationsOff()
    val arrived = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrived.animateTo(1f, tween(if (still) 300 else 1200, easing = FastOutSlowInEasing)) }
    // Once a minute, the sun or the moon moves on. Classic has no clock.
    val now by produceState(LocalTime.now(), look) {
        if (look == ZeroLook.Classic) return@produceState
        while (true) {
            value = LocalTime.now()
            delay(60_000L - value.second * 1000L)
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        InboxZeroScene(
            look,
            Placement(maxWidth.value, maxHeight.value, leadingInset.value, layout),
            painterResource(R.drawable.aurora_stars),
            now,
            arrived = { arrived.value },
            settle = { if (still) 0f else (1f - arrived.value) * 8f },
            pull = pull,
            live = true,
        )
    }
}

/**
 * A picture of Inbox zero as [look] draws it, for its choice in Settings › Appearance: the
 * screen's own scene ([InboxZeroScene]), still, laid out as the tablet's landscape frame
 * [PICTURE_WIDTH] wide and scaled down to fit, the sun or the moon where the clock puts it now.
 */
@Composable
fun InboxZeroPicture(look: ZeroLook, modifier: Modifier = Modifier) {
    val now = remember { LocalTime.now() }
    val stars = rememberSmallArtwork(R.drawable.aurora_stars)
    BoxWithConstraints(modifier.clipToBounds().clearAndSetSemantics {}) {
        val scale = maxWidth / PICTURE_WIDTH.dp
        val height = maxHeight.value / scale
        Box(
            Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints.fixed(PICTURE_WIDTH.dp.roundToPx(), height.dp.roundToPx()))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.placeWithLayer(0, 0) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            },
        ) {
            InboxZeroScene(look, Placement(PICTURE_WIDTH, height), stars, now, arrived = { 1f }, settle = { 0f }, pull = 0.dp, live = false)
        }
    }
}

/** How wide the picture's scene is laid out (dp): the narrowest the tablet's landscape frame is used. */
private const val PICTURE_WIDTH = 700f

/**
 * The artwork at a quarter of its size, enough for a picture of it and a sixteenth of the
 * memory, decoded off the main thread; null until it is.
 */
@Composable
private fun rememberSmallArtwork(@DrawableRes id: Int): Painter? {
    val resources = LocalResources.current
    val bitmap by produceState<ImageBitmap?>(null, resources, id) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
        }
    }
    return bitmap?.let { remember(it) { BitmapPainter(it) } }
}

/**
 * Inbox zero itself, on the screen and in its picture: the sky (its stars, the tablet's
 * horizon) both looks share, then what [look] puts over it, and the day's line.
 * [live]: the screen's, with the stars glinting and falling and the sun or the moon rising;
 * the picture is still. [stars]: null while the picture's are still being read.
 */
@Composable
private fun InboxZeroScene(
    look: ZeroLook,
    place: Placement,
    stars: Painter?,
    now: LocalTime,
    arrived: () -> Float,
    settle: () -> Float,
    pull: Dp,
    live: Boolean,
) {
    val colors = MiradorTheme.colors
    val classic = look == ZeroLook.Classic
    val (body, height) = Daylight.place(now)
    // Classic's sky is the whole night, whatever the time.
    val night = if (classic) 1f else Daylight.stars(body, height).toFloat()
    val lines = stringArrayResource(R.array.daily_lines).toList()
    val day = remember(lines) { DailyLine.line(lines) }
    val density = LocalDensity.current

    Box(Modifier.fillMaxSize().background(colors.bgList)) {
        // The stars fade as the sun climbs.
        stars?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.at(place.artwork).graphicsLayer { alpha = arrived() * night })
        }
        // The tablet's horizon: a hairline across the sky.
        place.horizon?.let { horizon ->
            Box(
                Modifier.at(horizon)
                    .graphicsLayer { alpha = arrived() }
                    .background(colors.horizon),
            )
        }
        if (live) {
            val artwork = with(density) {
                Rect(place.artwork.left.dp.toPx(), place.artwork.top.dp.toPx(), place.artwork.right.dp.toPx(), place.artwork.bottom.dp.toPx())
            }
            NightSky(artwork, Modifier.fillMaxSize().graphicsLayer { alpha = arrived() }, night = night)
        }
        if (classic) {
            ClassicHeadline(
                Modifier
                    .centeredAt(place.centerX.dp, place.heroY.dp, place.textWidth?.dp)
                    .padding(horizontal = 20.dp)
                    .graphicsLayer {
                        alpha = arrived()
                        translationY = (settle().dp + pull).toPx()
                    },
            )
        } else {
            // The sun or the moon, in the headline's place, rising from the horizon.
            DaylightView(
                body, height,
                centerX = place.centerX.dp, highest = place.heroY.dp, horizon = place.horizonY.dp, pull = pull,
                modifier = Modifier.fillMaxSize(),
                rises = live,
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .centeredAt(place.centerX.dp, place.lineY.dp, place.textWidth?.dp)
                .padding(horizontal = 20.dp)
                .graphicsLayer {
                    alpha = arrived()
                    translationY = settle().dp.toPx()
                }
                .clearAndSetSemantics { contentDescription = listOfNotNull(day.line, day.author).joinToString("\n") },
        ) {
            if (classic) {
                Text(day.line, style = MiradorTextStyle.Quote.style, color = colors.textSecondary, textAlign = TextAlign.Center)
            } else {
                // In the date's small capitals, as on the Mac.
                Text(day.line.uppercase(), style = MiradorTextStyle.Overline.style, color = colors.textTertiary, textAlign = TextAlign.Center)
            }
            day.author?.let { author ->
                // A quote's author, set apart below it (fainter under the sun and the moon).
                Text(
                    author.uppercase(),
                    style = MiradorTextStyle.Overline.style,
                    color = if (classic) colors.textTertiary else colors.textFaint,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Classic's "Inbox zero." in the heading font, its last word in italic, on one line: as large as the
 * display type, or smaller where the words are longer. Scripts the font lacks fall back to
 * the system's.
 */
@Composable
private fun ClassicHeadline(modifier: Modifier) {
    val title = stringResource(R.string.inbox_zero_title)
    val word = stringResource(R.string.inbox_zero_title_word)
    val size = MiradorTextStyle.Display.style.fontSize.value
    BasicText(
        text = buildAnnotatedString {
            val at = title.lastIndexOf(word)
            if (at < 0) {
                append(title)
            } else {
                append(title.substring(0, at))
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(word) }
                append(title.substring(at + word.length))
            }
        },
        style = MiradorTextStyle.Display.style.copy(color = MiradorTheme.colors.textPrimary, textAlign = TextAlign.Center),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = (size * 0.6f).sp, maxFontSize = size.sp, stepSize = 1.sp),
        modifier = modifier.semantics { heading() },
    )
}

/** Placed with its top left at the rectangle's (dp), at its size, wherever that is on the screen. */
private fun Modifier.at(rect: Rect) = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints.fixed(rect.width.dp.roundToPx(), rect.height.dp.roundToPx()))
    layout(0, 0) { placeable.place(rect.left.dp.roundToPx(), rect.top.dp.roundToPx()) }
}

/** Centered on a point, as wide as the screen (or [maxWidth]) allows at most. */
private fun Modifier.centeredAt(x: Dp, y: Dp, maxWidth: Dp? = null) = layout { measurable, constraints ->
    val widest = maxWidth?.roundToPx()?.coerceAtMost(constraints.maxWidth) ?: constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = widest))
    layout(0, 0) { placeable.place(x.roundToPx() - placeable.width / 2, y.roundToPx() - placeable.height / 2) }
}

/**
 * Where things go on the screen (Figma: 07 · Inbox zero; its tablet twins; and its Open
 * landscape and Open portrait twins on the iPhone Duo page, a foldable's open screen).
 */
sealed interface InboxZeroLayout {
    /** The phone's 402 × 874 frame, or the tablet's, by the screen's size. */
    data object BySize : InboxZeroLayout

    /** Open landscape: the words centred over the list's half ([listWidth], dp), the stars across both halves. */
    data class DuoLandscape(val listWidth: Float) : InboxZeroLayout

    /** Open portrait: the headline above the crease, the line below it. */
    data object DuoPortrait : InboxZeroLayout
}

/**
 * Where the artwork and the words go (dp): as in the phone's 402 × 874 frame, or the tablet's
 * 1376 × 1032 and 1032 × 1376 (the artwork larger and higher, a horizon across it, the words
 * over the space beside the sidebar), or a foldable's open screen.
 */
internal class Placement(width: Float, height: Float, leadingInset: Float = 0f, layout: InboxZeroLayout = InboxZeroLayout.BySize) {
    /** The stars' picture, as the frame places it. */
    val artwork: Rect
    val horizon: Rect?
    var centerX = leadingInset + (width - leadingInset) / 2
    /** Where Classic's headline sits, and the sun or the moon at its highest. */
    val heroY: Float
    val lineY: Float
    /** Where it rises from and sets: the tablet's horizon, or a little above the day's line (the phone's frame has no line for it). */
    val horizonY: Float
    /** How wide the words may be (the foldable's list half); null: the screen's. */
    val textWidth: Float?

    init {
        textWidth = (layout as? InboxZeroLayout.DuoLandscape)?.listWidth
        when {
            layout is InboxZeroLayout.DuoLandscape -> {
                // The artwork's left edge 100 off the screen, its top 436 above the bottom; the
                // headline and the line 70 apart, over the list's half.
                val left = -100 - (ARTWORK_WIDTH - DUO_ARTWORK_WIDTH) / 2
                artwork = Rect(left, height - 436, left + ARTWORK_WIDTH, height - 436 + ARTWORK_HEIGHT)
                horizon = null
                centerX = layout.listWidth / 2
                heroY = height / 2 - 80
                lineY = height / 2 - 10
                horizonY = lineY - 32
            }
            layout == InboxZeroLayout.DuoPortrait -> {
                // The headline 113 above the crease, the line 133 below it.
                artwork = Rect(width / 2 - 10 - ARTWORK_WIDTH / 2, height - 476, width / 2 - 10 + ARTWORK_WIDTH / 2, height - 476 + ARTWORK_HEIGHT)
                horizon = null
                heroY = height / 2 - 113
                lineY = height / 2 + 133
                // Above the crease, not across it.
                horizonY = height / 2 - 20
            }
            width < 700 -> {
                // Its top 475.6 above the bottom, 10 left of center, as in the frame.
                artwork = Rect(width / 2 - 10 - ARTWORK_WIDTH / 2, height - 475.6f, width / 2 - 10 + ARTWORK_WIDTH / 2, height - 475.6f + ARTWORK_HEIGHT)
                horizon = null
                heroY = height * 295 / 874
                lineY = height - 201
                horizonY = lineY - 48
            }
            width > height -> {
                // 1636.8 wide from 130 left of the screen, its top 854 above the bottom.
                artwork = artwork(1636.8f * width / 1376, width / 2, height - 854 * height / 1032)
                heroY = height * 356 / 1032
                horizon = Rect(0f, height - 151 * height / 1032, width, height - 151 * height / 1032 + 1.364f)
                lineY = belowHorizon(horizon, height)
                horizonY = horizon.center.y
            }
            else -> {
                // 2046 wide, centered, its top 1108 above the bottom.
                artwork = artwork(2046f * width / 1032, width / 2, height - 1108 * height / 1376)
                heroY = height * 456 / 1376
                horizon = Rect(0f, height - 229.2f * height / 1376, width, height - 229.2f * height / 1376 + 1.705f)
                lineY = belowHorizon(horizon, height)
                horizonY = horizon.center.y
            }
        }
    }

    private companion object {
        /** The artwork's size in the frame. */
        const val ARTWORK_WIDTH = 1066.4f
        const val ARTWORK_HEIGHT = 644.8f

        /** The part of it the foldable's frame places (Figma: 744). */
        const val DUO_ARTWORK_WIDTH = 744f

        fun artwork(width: Float, centerX: Float, top: Float): Rect {
            val height = width * ARTWORK_HEIGHT / ARTWORK_WIDTH
            return Rect(centerX - width / 2, top, centerX + width / 2, top + height)
        }

        /** The tablet's day's line: under the horizon, in the middle of the ground below it (a little higher). */
        fun belowHorizon(horizon: Rect, height: Float) = horizon.center.y + (height - horizon.center.y) / 2 - 8
    }
}
