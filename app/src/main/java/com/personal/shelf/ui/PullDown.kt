package com.personal.shelf.ui

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp

/**
 * Pull-down gestures for a page that was opened from a tab (details, person pages), in the spirit of
 * Telegram's profile screen:
 *
 * 1. At the top of the page, pulling down grows the banner with the finger, 1:1. Letting go settles it
 *    fully open or closed (whichever is nearer, or the way it was flicked).
 * 2. Once the banner is fully open (or if the page has none), the next pull drags the whole page down
 *    like a sheet. Let go far enough, or flick, and it slides off the bottom and [onExit] runs;
 *    otherwise it springs back.
 *
 * Pushing up undoes things in reverse: first the page offset, then the banner, then the list scrolls.
 * The values are plain float states read in layout/draw lambdas, so dragging never recomposes the page.
 */
@Stable
class PullDownState internal constructor() {
    /** How far the banner has grown beyond its collapsed height, in pixels (0…[expandRange]). */
    val expand = mutableFloatStateOf(0f)

    /** How far the banner can grow: its full height minus its collapsed height. 0 when there's no banner. */
    var expandRange: Float = 0f
        set(value) {
            field = value.coerceAtLeast(0f)
            if (expand.floatValue > field) expand.floatValue = field
        }

    /** How far the whole page has been dragged down, in pixels. */
    val offset = mutableFloatStateOf(0f)

    val expandFraction: Float get() = if (expandRange > 0f) (expand.floatValue / expandRange).coerceIn(0f, 1f) else 0f

    internal var isAtTop: () -> Boolean = { true }
    internal var onExit: () -> Unit = {}
    internal var exitDistance = 2000f
    internal var exitThreshold = 300f

    private var leaving = false
    private var gestureActive = false
    /** A gesture may drag the page only if it started with the banner already fully open. */
    private var pageDragAllowed = false

    private fun beginGestureIfNeeded() {
        if (!gestureActive) {
            gestureActive = true
            pageDragAllowed = expand.floatValue >= expandRange - 1f
        }
    }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
            beginGestureIfNeeded()
            var left = available.y
            // Finger moving up: give back the page offset first...
            if (offset.floatValue > 0f) {
                val used = maxOf(left, -offset.floatValue)
                offset.floatValue += used
                left -= used
            }
            // ...then fold the banner, as long as the list is at its top.
            if (left < 0f && expand.floatValue > 0f && isAtTop()) {
                val used = maxOf(left, -expand.floatValue)
                expand.floatValue += used
                left -= used
            }
            return Offset(0f, available.y - left)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // Only what the list couldn't use (it's at the top) becomes a pull.
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            beginGestureIfNeeded()
            var left = available.y
            if (expand.floatValue < expandRange) {
                val used = minOf(left, expandRange - expand.floatValue)
                expand.floatValue += used
                left -= used
            }
            if (left > 0f && pageDragAllowed) {
                offset.floatValue += left * PAGE_DRAG_RATE
                left = 0f
            }
            return Offset(0f, available.y - left)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            gestureActive = false
            val dragged = offset.floatValue
            if (dragged > 0f) {
                if (!leaving && (dragged > exitThreshold || available.y > FLICK_VELOCITY)) {
                    leaving = true
                    animate(dragged, exitDistance, animationSpec = tween(220, easing = FastOutLinearInEasing)) { v, _ ->
                        offset.floatValue = v
                    }
                    onExit()
                } else if (!leaving) {
                    animate(dragged, 0f, available.y, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)) { v, _ ->
                        offset.floatValue = v
                    }
                }
                return available
            }
            val grown = expand.floatValue
            if (grown > 0f && grown < expandRange) {
                val target = when {
                    available.y > FLICK_VELOCITY / 3 -> expandRange
                    available.y < -FLICK_VELOCITY / 3 -> 0f
                    grown > expandRange / 2 -> expandRange
                    else -> 0f
                }
                animate(grown, target, available.y, spring(dampingRatio = 1f, stiffness = 500f)) { v, _ ->
                    expand.floatValue = v.coerceIn(0f, expandRange)
                }
                return available
            }
            return Velocity.Zero
        }
    }

    private companion object {
        const val PAGE_DRAG_RATE = 0.85f
        const val FLICK_VELOCITY = 1800f
    }
}

/**
 * @param isAtTop whether the page's list is scrolled all the way up (only then does a pull start).
 * @param onExit  runs once the page has slid off the bottom.
 */
@Composable
fun rememberPullDownState(isAtTop: () -> Boolean, onExit: () -> Unit): PullDownState {
    val state = remember { PullDownState() }
    val density = LocalDensity.current
    val screenHeight = LocalConfiguration.current.screenHeightDp
    state.isAtTop = isAtTop
    state.onExit = onExit
    state.exitDistance = with(density) { (screenHeight + 48).dp.toPx() }
    state.exitThreshold = with(density) { 120.dp.toPx() }
    // Tell the app frame how far this page has slid, so the tab behind it can show and unblur.
    val shared = LocalPageDrag.current
    if (shared != null) {
        LaunchedEffect(state, shared) {
            snapshotFlow { state.offset.floatValue }
                .collect { shared.floatValue = (it / (state.exitDistance * 0.6f)).coerceIn(0f, 1f) }
        }
        DisposableEffect(state, shared) { onDispose { shared.floatValue = 0f } }
    }
    return state
}

/** Moves the page with the drag, with rounded top corners and a shadow so it reads as a sheet. */
fun Modifier.pullDownPage(state: PullDownState): Modifier = graphicsLayer {
    val y = state.offset.floatValue
    translationY = y
    if (y > 0f) {
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        clip = true
        shadowElevation = 16.dp.toPx()
    }
}

/**
 * How far the top page has been dragged towards leaving, 0…1, shared with the app frame so it can show
 * the tab behind the page (and unblur it as the page slides away). Null outside the app's NavHost.
 */
val LocalPageDrag = staticCompositionLocalOf<MutableFloatState?> { null }
