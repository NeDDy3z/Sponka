package com.neddy.nnotes.platform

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
