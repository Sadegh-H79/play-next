package com.personal.shelf.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.personal.shelf.model.PRIORITY_DEFAULT
import com.personal.shelf.model.PRIORITY_MAX
import com.personal.shelf.model.PRIORITY_MIN
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val STEP = 30.dp
private val SCALE_PADDING = 6.dp

/**
 * "Priority 7" that you set by holding it: a vertical scale from 10 (top) to 1 pops up beside your
 * finger, sliding up or down moves the number, and letting go sets it. A quick tap only shows a hint,
 * so a priority never changes by accident.
 */
@Composable
fun PriorityPicker(
    value: Int,
    onSet: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var picking by remember { mutableStateOf<Int?>(null) }
    var start by remember { mutableStateOf(value) }
    var hint by remember { mutableStateOf(false) }
    // The number the scale shows, kept while it fades out after the finger lifts.
    var lastShown by remember { mutableStateOf(value) }
    val stepPx = with(LocalDensity.current) { STEP.toPx() }
    val paddingPx = with(LocalDensity.current) { SCALE_PADDING.toPx() }
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(value)
    val set by rememberUpdatedState(onSet)

    LaunchedEffect(hint) {
        if (hint) {
            delay(1_500)
            hint = false
        }
    }

    val view = LocalView.current
    val anchor = remember { ScreenAnchor() }

    Box(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .onGloballyPositioned { coordinates ->
                    val origin = IntArray(2).also(view::getLocationOnScreen)
                    val box = coordinates.boundsInWindow()
                    anchor.bounds = IntRect(
                        box.left.roundToInt() + origin[0], box.top.roundToInt() + origin[1],
                        box.right.roundToInt() + origin[0], box.bottom.roundToInt() + origin[1],
                    )
                }
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                // One handler for the whole gesture: a quick tap shows the hint, a hold opens the scale,
                // sliding changes the number, and lifting the finger sets it.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val hold = awaitLongPressOrCancellation(down.id)
                        if (hold == null) {
                            if (currentEvent.changes.all { it.changedToUp() }) hint = true
                            return@awaitEachGesture
                        }
                        start = current
                        picking = current
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        var moved = 0f
                        val released = drag(hold.id) { change ->
                            moved -= change.positionChange().y // Up is higher.
                            change.consume()
                            val next = (start + (moved / stepPx).roundToInt()).coerceIn(PRIORITY_MIN, PRIORITY_MAX)
                            if (next != picking) {
                                picking = next
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        val chosen = picking
                        picking = null
                        if (released && chosen != null && chosen != current) set(chosen)
                    }
                }
                .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Icon(
                Icons.Outlined.UnfoldMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (hint) "Hold, then slide" else "Priority ${picking ?: value}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        // The scale fades (and slightly grows) in while you hold, and fades out after you let go.
        val showing = remember { MutableTransitionState(false) }
        showing.targetState = picking != null
        if (picking != null) lastShown = picking!!
        if (showing.currentState || showing.targetState) {
            Popup(
                popupPositionProvider = remember(start) { ScalePosition(start, stepPx, paddingPx, anchor) },
                properties = PopupProperties(focusable = false),
            ) {
                AnimatedVisibility(
                    visibleState = showing,
                    enter = fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.92f),
                    exit = fadeOut(tween(140)),
                ) {
                    PriorityScale(lastShown)
                }
            }
        }
    }
}

/** The 10…1 scale, with the chosen number highlighted and everything below it tinted. */
@Composable
private fun PriorityScale(selected: Int) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.width(52.dp).padding(vertical = SCALE_PADDING)) {
            (PRIORITY_MAX downTo PRIORITY_MIN).forEach { n ->
                val isSelected = n == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(STEP)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                isSelected -> MaterialTheme.colorScheme.primary
                                n < selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        ),
                ) {
                    Text(
                        text = "$n",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected || n == PRIORITY_DEFAULT) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** Where the control is on the screen, updated as it's laid out (a plain holder: no recomposition). */
private class ScreenAnchor {
    var bounds: IntRect = IntRect.Zero
}

/**
 * Puts the scale beside the control (right of it, or left if there's no room), lined up so the
 * number you started on sits level with your finger; sliding then moves the highlight under it.
 *
 * It uses the control's position on the screen rather than the bounds Compose passes in: inside the
 * long-press menu (itself a popup) those are relative to the menu, which put the scale in the wrong place.
 */
private class ScalePosition(
    private val start: Int,
    private val stepPx: Float,
    private val paddingPx: Float,
    private val anchor: ScreenAnchor,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        @Suppress("NAME_SHADOWING")
        val anchorBounds = anchor.bounds.takeIf { it != IntRect.Zero } ?: anchorBounds
        val gap = (stepPx / 2).roundToInt()
        val right = anchorBounds.right + gap
        val x = if (right + popupContentSize.width <= windowSize.width) right
        else (anchorBounds.left - gap - popupContentSize.width).coerceAtLeast(0)
        val rowsAbove = PRIORITY_MAX - start
        val y = anchorBounds.center.y - (paddingPx + stepPx * (rowsAbove + 0.5f)).roundToInt()
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

