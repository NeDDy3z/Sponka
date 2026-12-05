package com.neddy.nnotes.platform

import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint

/**
 * A pointer event as Android reports it, built by the desktop canvas host from Compose pointer
 * events: one sample per pointer, [ids], [xs], [ys], [pressures] and [tools] indexed alike.
 */
// shortcut: no historical samples; batch Compose's historical changes in once wet ink needs them.
actual class MotionEvent(
    private val act: Int,
    private val time: Long,
    private val down: Long,
    private val ids: IntArray,
    private val xs: FloatArray,
    private val ys: FloatArray,
    private val pressures: FloatArray,
    private val tools: IntArray,
    private val tilts: FloatArray = FloatArray(ids.size),
    private val buttons: Int = 0,
    private val meta: Int = 0,
    private val src: Int = InputDevices.SOURCE_TOUCHSCREEN,
) {
    actual fun getX(): Float = xs[0]
    actual fun getY(): Float = ys[0]
    actual fun getX(pointerIndex: Int): Float = xs[pointerIndex]
    actual fun getY(pointerIndex: Int): Float = ys[pointerIndex]
    actual fun getPressure(): Float = pressures[0]
    actual fun getPressure(pointerIndex: Int): Float = pressures[pointerIndex]
    actual fun getToolType(pointerIndex: Int): Int = tools[pointerIndex]
    actual fun getPointerId(pointerIndex: Int): Int = ids[pointerIndex]
    actual fun findPointerIndex(pointerId: Int): Int = ids.indexOf(pointerId)
    actual fun getHistoricalX(pos: Int): Float = throw IndexOutOfBoundsException()
    actual fun getHistoricalY(pos: Int): Float = throw IndexOutOfBoundsException()
    actual fun getHistoricalX(pointerIndex: Int, pos: Int): Float = throw IndexOutOfBoundsException()
    actual fun getHistoricalY(pointerIndex: Int, pos: Int): Float = throw IndexOutOfBoundsException()
    actual fun getHistoricalPressure(pointerIndex: Int, pos: Int): Float = throw IndexOutOfBoundsException()
    actual fun getHistoricalEventTime(pos: Int): Long = throw IndexOutOfBoundsException()
    actual fun getAxisValue(axis: Int): Float = getAxisValue(axis, 0)
    actual fun getAxisValue(axis: Int, pointerIndex: Int): Float =
        if (axis == MotionEvents.AXIS_TILT) tilts[pointerIndex] else 0f
    actual fun getEventTime(): Long = time
    actual fun getDownTime(): Long = down
    actual fun getPointerCount(): Int = ids.size
    actual fun getActionMasked(): Int = act and MotionEvents.ACTION_MASK
    actual fun getAction(): Int = act
    actual fun getActionIndex(): Int = (act and MotionEvents.ACTION_POINTER_INDEX_MASK) shr MotionEvents.ACTION_POINTER_INDEX_SHIFT
    actual fun getHistorySize(): Int = 0
    actual fun getSource(): Int = src
    actual fun getButtonState(): Int = buttons
    actual fun getFlags(): Int = 0
    actual fun getMetaState(): Int = meta
    actual fun getEdgeFlags(): Int = 0
    actual fun getDeviceId(): Int = 0
    actual fun isFromSource(source: Int): Boolean = (src and source) == source
    actual fun recycle() {}
}

/** A key event as Android reports it, with Android key codes ([KeyEvents]). */
actual class KeyEvent(
    private val act: Int,
    private val code: Int,
    private val meta: Int = 0,
    private val char: Int = 0,
    private val time: Long = System.currentTimeMillis(),
    private val repeat: Int = 0,
) {
    actual fun getKeyCode(): Int = code
    actual fun getAction(): Int = act
    actual fun isShiftPressed(): Boolean = meta and KeyEvents.META_SHIFT_ON != 0
    actual fun isCtrlPressed(): Boolean = meta and KeyEvents.META_CTRL_ON != 0
    actual fun isAltPressed(): Boolean = meta and KeyEvents.META_ALT_ON != 0
    actual fun getUnicodeChar(): Int = char
    actual fun getDownTime(): Long = time
    actual fun getEventTime(): Long = time
    actual fun getRepeatCount(): Int = repeat
    actual fun getFlags(): Int = 0
    actual fun getMetaState(): Int = meta
    actual fun isCanceled(): Boolean = false
    actual fun getDeviceId(): Int = 0
    actual fun getSource(): Int = 0
}

private val awtKeys = mapOf(
    java.awt.event.KeyEvent.VK_ENTER to KeyEvents.KEYCODE_ENTER,
    java.awt.event.KeyEvent.VK_BACK_SPACE to KeyEvents.KEYCODE_DEL,
    java.awt.event.KeyEvent.VK_DELETE to KeyEvents.KEYCODE_FORWARD_DEL,
    java.awt.event.KeyEvent.VK_TAB to KeyEvents.KEYCODE_TAB,
    java.awt.event.KeyEvent.VK_ESCAPE to KeyEvents.KEYCODE_ESCAPE,
    java.awt.event.KeyEvent.VK_SPACE to KeyEvents.KEYCODE_SPACE,
    java.awt.event.KeyEvent.VK_LEFT to KeyEvents.KEYCODE_DPAD_LEFT,
    java.awt.event.KeyEvent.VK_RIGHT to KeyEvents.KEYCODE_DPAD_RIGHT,
    java.awt.event.KeyEvent.VK_UP to KeyEvents.KEYCODE_DPAD_UP,
    java.awt.event.KeyEvent.VK_DOWN to KeyEvents.KEYCODE_DPAD_DOWN,
    java.awt.event.KeyEvent.VK_HOME to KeyEvents.KEYCODE_MOVE_HOME,
    java.awt.event.KeyEvent.VK_END to KeyEvents.KEYCODE_MOVE_END,
    java.awt.event.KeyEvent.VK_PAGE_UP to KeyEvents.KEYCODE_PAGE_UP,
    java.awt.event.KeyEvent.VK_PAGE_DOWN to KeyEvents.KEYCODE_PAGE_DOWN,
    java.awt.event.KeyEvent.VK_COMMA to KeyEvents.KEYCODE_COMMA,
    java.awt.event.KeyEvent.VK_MINUS to KeyEvents.KEYCODE_MINUS,
    java.awt.event.KeyEvent.VK_EQUALS to KeyEvents.KEYCODE_EQUALS,
    java.awt.event.KeyEvent.VK_PLUS to KeyEvents.KEYCODE_PLUS,
    java.awt.event.KeyEvent.VK_OPEN_BRACKET to KeyEvents.KEYCODE_LEFT_BRACKET,
    java.awt.event.KeyEvent.VK_CLOSE_BRACKET to KeyEvents.KEYCODE_RIGHT_BRACKET,
    java.awt.event.KeyEvent.VK_F11 to KeyEvents.KEYCODE_F11,
)

/** An AWT key code as Android's: letters and digits by offset, the rest by table, 0 when Android has none. */
internal fun androidKeyCode(awt: Int): Int = when (awt) {
    in java.awt.event.KeyEvent.VK_A..java.awt.event.KeyEvent.VK_Z -> KeyEvents.KEYCODE_A + (awt - java.awt.event.KeyEvent.VK_A)
    in java.awt.event.KeyEvent.VK_0..java.awt.event.KeyEvent.VK_9 -> KeyEvents.KEYCODE_0 + (awt - java.awt.event.KeyEvent.VK_0)
    else -> awtKeys[awt] ?: 0
}

actual fun androidx.compose.ui.input.key.KeyEvent.platformKeyEvent(): KeyEvent {
    val e = this
    val down = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
    var meta = 0
    if (e.isShiftPressed) meta = meta or KeyEvents.META_SHIFT_ON
    if (e.isCtrlPressed) meta = meta or KeyEvents.META_CTRL_ON
    if (e.isAltPressed) meta = meta or KeyEvents.META_ALT_ON
    if (e.isMetaPressed) meta = meta or KeyEvents.META_META_ON
    return KeyEvent(if (down) KeyEvents.ACTION_DOWN else KeyEvents.ACTION_UP, androidKeyCode(e.key.nativeKeyCode), meta, e.utf16CodePoint.takeIf { it != java.awt.event.KeyEvent.CHAR_UNDEFINED.code } ?: 0)
}
