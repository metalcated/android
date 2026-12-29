package dev.metalcated.mirador.app.phone

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.app.regular.RegularColumnWidths
import dev.metalcated.mirador.design.MiradorTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How far the phone's sidebar is out, for its button, its swipe and what it covers. */
@Stable
class PhoneSidebarState(private val scope: CoroutineScope) {
    private val out = Animatable(0f)

    /** Whether it is out, or on its way there. */
    var isOut by mutableStateOf(false)
        private set

    /** 0 put away, 1 out. */
    val progress: Float get() = out.value

    /** How far it slides, in pixels, once measured. */
    internal var distance by mutableFloatStateOf(1f)

    fun show() = settle(true)

    fun hide() = settle(false)

    fun toggle() = settle(!isOut)

    /** A finger moved it by [pixels], out when positive. */
    internal fun drag(pixels: Float) {
        scope.launch { out.snapTo((out.value + pixels / distance).coerceIn(0f, 1f)) }
    }

    /** The finger left it at [velocity] pixels a second, out when positive. */
    internal fun drop(velocity: Float) = settle(settlesOut(out.value, velocity / distance), velocity / distance)

    private fun settle(isOut: Boolean, velocity: Float = 0f) {
        this.isOut = isOut
        val motion: AnimationSpec<Float> = if (ValueAnimator.areAnimatorsEnabled()) spring(dampingRatio = 1f, stiffness = 500f) else tween(0)
        scope.launch { out.animateTo(if (isOut) 1f else 0f, motion, velocity) }
    }

    internal companion object {
        /** A quicker swipe than this, in sidebars a second, goes its own way wherever the sidebar is. */
        private const val FLING = 1.2f

        /** Whether a sidebar let go at [progress] and [velocity] ends out: the way it was thrown, else the nearer. */
        fun settlesOut(progress: Float, velocity: Float): Boolean = when {
            velocity > FLING -> true
            velocity < -FLING -> false
            else -> progress > 0.5f
        }
    }
}

@Composable
fun rememberPhoneSidebarState(): PhoneSidebarState {
    val scope = rememberCoroutineScope()
    return remember { PhoneSidebarState(scope) }
}

/** A sideways swipe here brings the sidebar out, or puts it away. What is on the way (a row's own swipe) keeps its swipes. */
@Composable
fun Modifier.slidesSidebar(sidebar: PhoneSidebarState, enabled: Boolean = true): Modifier {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return draggable(
        state = rememberDraggableState { sidebar.drag(it) },
        orientation = Orientation.Horizontal,
        enabled = enabled,
        reverseDirection = isRtl,
        onDragStopped = { sidebar.drop(it) },
    )
}

/**
 * The phone's sidebar ([content]) over the page: out from [start], the slim sidebar's side of it
 * or the screen's edge, on the tablet's rounded panel over a scrim (iOS: PhoneSidebar), which the
 * slim sidebar is drawn over. It goes with a tap or a swipe beside it, and with Back.
 */
@Composable
fun PhoneSidebarHost(sidebar: PhoneSidebarState, start: Dp, content: @Composable (Modifier) -> Unit) {
    // Composed as it comes out, so it is asked before the page's own.
    if (sidebar.isOut) BackHandler { sidebar.hide() }
    // Measured while it is away too, for the swipe that brings it out.
    val density = LocalDensity.current
    val width = phoneSidebarWidth(with(density) { LocalWindowInfo.current.containerSize.width.toDp() }, start)
    val distance = with(density) { (width + PANEL_INSET).toPx() }
    SideEffect { sidebar.distance = distance }
    if (!sidebar.isOut && sidebar.progress == 0f) return
    val colors = MiradorTheme.colors
    val hide = stringResource(R.string.hide_sidebar)
    Box(Modifier.fillMaxSize().slidesSidebar(sidebar)) {
        Box(
            Modifier
                .fillMaxSize()
                .alpha(sidebar.progress)
                .background(colors.scrim)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { sidebar.hide() }
                .semantics { contentDescription = hide },
        )
        // Out from behind the slim sidebar.
        Box(Modifier.padding(start = start).clipToBounds()) {
            content(
                Modifier
                    .offset { IntOffset(((sidebar.progress - 1f) * distance).roundToInt(), 0) }
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = PANEL_INSET, top = 6.dp, bottom = PANEL_INSET)
                    .width(width)
                    // Nothing of the list shows through it.
                    .clip(PANEL_SHAPE)
                    .background(colors.surfaceRaised)
                    .border(1.dp, colors.borderSubtle, PANEL_SHAPE),
            )
        }
    }
}

/** The panel's width on a screen [screen] wide, right of [start]: the tablet's, less where the page would not show beside it. */
internal fun phoneSidebarWidth(screen: Dp, start: Dp): Dp =
    minOf(RegularColumnWidths.SIDEBAR_WIDTH.dp, screen - start - PANEL_INSET - PAGE_BESIDE)

/** The panel's corners, as on the tablet. */
private val PANEL_SHAPE = RoundedCornerShape(26.dp)

/** Around the panel, as on the tablet. */
private val PANEL_INSET = 8.dp

/** What still shows of the page beside it, to tap. */
private val PAGE_BESIDE = 40.dp
