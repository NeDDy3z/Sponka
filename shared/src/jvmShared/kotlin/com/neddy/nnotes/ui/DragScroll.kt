package com.neddy.nnotes.ui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Press-and-drag scrolling for desktop, where a stylus or touchscreen often reports as a mouse and
 * Compose scrolls a mouse only by the wheel. Put it before the container's own scroll modifier.
 */
fun Modifier.dragScroll(state: ScrollableState, orientation: Orientation = Orientation.Vertical): Modifier =
    dragScroll(state, orientation) { velocity ->
        val decay = splineBasedDecay<Float>(this)
        state.scroll {
            var last = 0f
            AnimationState(0f, -velocity).animateDecay(decay) {
                val used = scrollBy(value - last)
                last = value
                if (abs(used) < 0.5f && abs(velocity) > 0f) cancelAnimation()
            }
        }
    }

/** [dragScroll] for a pager: follows the drag, then settles on the page the drag and its speed point at. */
fun Modifier.dragScroll(pager: PagerState): Modifier =
    dragScroll(pager, Orientation.Horizontal) { velocity ->
        val target = when {
            velocity < -FLING -> pager.settledPage + 1
            velocity > FLING -> pager.settledPage - 1
            else -> pager.currentPage
        }
        pager.animateScrollToPage(target.coerceIn(0, pager.pageCount - 1))
    }.shiftWheelPages(pager)

/** Shift and the wheel turn the pager a page per notch. */
private fun Modifier.shiftWheelPages(pager: PagerState): Modifier = pointerInput(pager) {
    coroutineScope {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll || !event.keyboardModifiers.isShiftPressed) continue
                val delta = event.changes.fold(Offset.Zero) { sum, c -> sum + c.scrollDelta }
                // The platform may already have turned a shifted wheel into a sideways one.
                val along = if (abs(delta.x) > abs(delta.y)) delta.x else delta.y
                if (along == 0f) continue
                event.changes.forEach { it.consume() }
                val target = (pager.targetPage + if (along > 0f) 1 else -1).coerceIn(0, pager.pageCount - 1)
                launch { pager.animateScrollToPage(target) }
            }
        }
    }
}

private const val FLING = 400f

private fun Modifier.dragScroll(
    state: ScrollableState,
    orientation: Orientation,
    settle: suspend androidx.compose.ui.input.pointer.PointerInputScope.(velocity: Float) -> Unit,
): Modifier = if (!com.neddy.nnotes.Flavor.desktop) this else pointerInput(state, orientation) {
    val tracker = VelocityTracker()
    var mouse = false
    coroutineScope {
        val start: (androidx.compose.ui.geometry.Offset) -> Unit = { tracker.resetTracking() }
        val end: () -> Unit = {
            if (mouse) {
                val v = tracker.calculateVelocity()
                launch { settle(if (orientation == Orientation.Vertical) v.y else v.x) }
            }
            mouse = false
        }
        // Touch already scrolls natively; only the mouse-typed drags that Compose ignores are taken.
        val drag: (PointerInputChange, Float) -> Unit = { change, delta ->
            if (change.type == PointerType.Mouse) {
                mouse = true
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
                state.dispatchRawDelta(-delta)
            }
        }
        if (orientation == Orientation.Vertical) {
            detectVerticalDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = { mouse = false }, onVerticalDrag = drag)
        } else {
            detectHorizontalDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = { mouse = false }, onHorizontalDrag = drag)
        }
    }
}

/** [androidx.compose.foundation.verticalScroll] that a desktop stylus can also drag. */
fun Modifier.dragVerticalScroll(state: androidx.compose.foundation.ScrollState): Modifier =
    dragScroll(state).verticalScroll(state)

/** [androidx.compose.foundation.horizontalScroll] that a desktop stylus can also drag. */
fun Modifier.dragHorizontalScroll(state: androidx.compose.foundation.ScrollState): Modifier =
    dragScroll(state, Orientation.Horizontal).horizontalScroll(state)
