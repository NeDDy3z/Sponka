package com.neddy.nnotes.platform

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput

actual fun Modifier.motionEvents(onEvent: (MotionEvent) -> Boolean): Modifier = pointerInput(Unit) {
    var down = 0L
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.changes.count { it.pressed } == 1) down = event.changes[0].uptimeMillis
            val motion = event.toMotionEvent(down) ?: continue
            if (onEvent(motion)) event.changes.forEach { it.consume() }
        }
    }
}

/** One Compose pointer event as Android would report it, or null for kinds Android has no action for. */
fun PointerEvent.toMotionEvent(downTime: Long): MotionEvent? {
    val c = changes
    if (c.isEmpty()) return null
    val pressed = c.count { it.pressed }
    val action = when (type) {
        PointerEventType.Press -> if (pressed <= 1) MotionEvents.ACTION_DOWN else MotionEvents.ACTION_POINTER_DOWN
        PointerEventType.Release -> if (pressed == 0) MotionEvents.ACTION_UP else MotionEvents.ACTION_POINTER_UP
        PointerEventType.Move -> if (pressed > 0) MotionEvents.ACTION_MOVE else MotionEvents.ACTION_HOVER_MOVE
        PointerEventType.Enter -> MotionEvents.ACTION_HOVER_ENTER
        PointerEventType.Exit -> MotionEvents.ACTION_HOVER_EXIT
        else -> return null
    }
    val tool = { t: PointerType ->
        when (t) {
            PointerType.Stylus -> MotionEvents.TOOL_TYPE_STYLUS
            PointerType.Eraser -> MotionEvents.TOOL_TYPE_ERASER
            PointerType.Mouse -> MotionEvents.TOOL_TYPE_MOUSE
            PointerType.Touch -> MotionEvents.TOOL_TYPE_FINGER
            else -> MotionEvents.TOOL_TYPE_UNKNOWN
        }
    }
    val pointerAction = if (action == MotionEvents.ACTION_POINTER_DOWN || action == MotionEvents.ACTION_POINTER_UP) {
        val i = c.indexOfFirst { it.pressed != it.previousPressed }.coerceAtLeast(0)
        action or (i shl MotionEvents.ACTION_POINTER_INDEX_SHIFT)
    } else action
    val mouse = c[0].type == PointerType.Mouse
    return MotionEvent(
        act = pointerAction,
        time = c[0].uptimeMillis,
        down = downTime,
        ids = IntArray(c.size) { c[it].id.value.toInt() },
        xs = FloatArray(c.size) { c[it].position.x },
        ys = FloatArray(c.size) { c[it].position.y },
        pressures = FloatArray(c.size) { if (c[it].pressed || c[it].previousPressed) c[it].pressure.takeIf { p -> p > 0f } ?: 1f else 0f },
        tools = IntArray(c.size) { tool(c[it].type) },
        buttons = if (mouse) (if (buttons.isPrimaryPressed) MotionEvents.BUTTON_PRIMARY else 0) or
            (if (buttons.isSecondaryPressed) MotionEvents.BUTTON_SECONDARY else 0) or
            (if (buttons.isTertiaryPressed) MotionEvents.BUTTON_TERTIARY else 0) else 0,
        src = if (mouse) InputDevices.SOURCE_MOUSE else if (c[0].type == PointerType.Touch) InputDevices.SOURCE_TOUCHSCREEN else InputDevices.SOURCE_STYLUS,
    )
}
