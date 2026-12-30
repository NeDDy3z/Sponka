package com.neddy.nnotes.ui

import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.positionChange

/** A sweep select in progress: what was picked before it, the tiles it runs along, where it began and the tile last under the finger. */
internal class SweepRange<T>(private val base: List<T>, val list: List<T>, private val from: Int, private val key: (T) -> Any) {
    private var last = -1

    /** The picks with the finger over the tile at [at]; null when it is still over the same one. */
    fun over(at: Int): List<T>? {
        if (at !in list.indices || at == last) return null
        last = at
        val range = list.subList(minOf(from, at), maxOf(from, at) + 1)
        val inRange = range.map(key).toSet()
        return base.filter { key(it) !in inRange } + range
    }
}

/**
 * Waits for a held, near-stationary single finger; null when it lifted, moved off or was joined by a second one
 * first, which leaves the gesture to whatever is beneath. [onDown] runs before the tiles' own long-press can.
 */
internal suspend fun AwaitPointerEventScope.awaitHold(onDown: () -> Unit): PointerInputChange? {
    val down = awaitFirstDown(requireUnconsumed = false)
    onDown()
    val held = try {
        withTimeout(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val e = awaitPointerEvent()
                val c = e.changes.firstOrNull { it.id == down.id }
                if (c == null || !c.pressed || c.isConsumed) return@withTimeout false
                if (e.changes.any { it.id != down.id && it.pressed }) return@withTimeout false
                if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeout false
            }
            @Suppress("UNREACHABLE_CODE") false
        }
    } catch (_: PointerEventTimeoutCancellationException) {
        true
    }
    return down.takeIf { held }
}

/** Follows [down]'s finger until it lifts, ahead of the tiles so no click of theirs toggles one back; [onMove] gets how far it went. */
internal suspend fun AwaitPointerEventScope.followHeld(down: PointerInputChange, onMove: (Offset) -> Unit) {
    while (true) {
        val e = awaitPointerEvent(PointerEventPass.Initial)
        val c = e.changes.firstOrNull { it.id == down.id } ?: break
        // Read the delta before consuming: positionChange() reports zero once consumed.
        val delta = c.positionChange()
        e.changes.forEach { it.consume() }
        if (!c.pressed) break
        onMove(delta)
    }
}
