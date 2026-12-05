package com.neddy.nnotes.platform

// android.view.MotionEvent and KeyEvent on Android. The members are the Java getters, so the
// typealias matches them; the extension properties below give shared code the usual property syntax.

expect class MotionEvent {
    fun getX(): Float
    fun getY(): Float
    fun getX(pointerIndex: Int): Float
    fun getY(pointerIndex: Int): Float
    fun getPressure(): Float
    fun getPressure(pointerIndex: Int): Float
    fun getToolType(pointerIndex: Int): Int
    fun getPointerId(pointerIndex: Int): Int
    fun findPointerIndex(pointerId: Int): Int
    fun getHistoricalX(pos: Int): Float
    fun getHistoricalY(pos: Int): Float
    fun getHistoricalX(pointerIndex: Int, pos: Int): Float
    fun getHistoricalY(pointerIndex: Int, pos: Int): Float
    fun getHistoricalPressure(pointerIndex: Int, pos: Int): Float
    fun getHistoricalEventTime(pos: Int): Long
    fun getAxisValue(axis: Int): Float
    fun getAxisValue(axis: Int, pointerIndex: Int): Float
    fun getEventTime(): Long
    fun getDownTime(): Long
    fun getPointerCount(): Int
    fun getActionMasked(): Int
    fun getAction(): Int
    fun getActionIndex(): Int
    fun getHistorySize(): Int
    fun getSource(): Int
    fun getButtonState(): Int
    fun getFlags(): Int
    fun getMetaState(): Int
    fun getEdgeFlags(): Int
    fun getDeviceId(): Int
    fun isFromSource(source: Int): Boolean
    fun recycle()
}

val MotionEvent.x: Float get() = getX()
val MotionEvent.y: Float get() = getY()
val MotionEvent.pressure: Float get() = getPressure()
val MotionEvent.eventTime: Long get() = getEventTime()
val MotionEvent.downTime: Long get() = getDownTime()
val MotionEvent.pointerCount: Int get() = getPointerCount()
val MotionEvent.actionMasked: Int get() = getActionMasked()
val MotionEvent.action: Int get() = getAction()
val MotionEvent.actionIndex: Int get() = getActionIndex()
val MotionEvent.historySize: Int get() = getHistorySize()
val MotionEvent.source: Int get() = getSource()
val MotionEvent.buttonState: Int get() = getButtonState()
val MotionEvent.flags: Int get() = getFlags()
val MotionEvent.metaState: Int get() = getMetaState()
val MotionEvent.edgeFlags: Int get() = getEdgeFlags()
val MotionEvent.deviceId: Int get() = getDeviceId()

expect class KeyEvent {
    fun getKeyCode(): Int
    fun getAction(): Int
    fun isShiftPressed(): Boolean
    fun isCtrlPressed(): Boolean
    fun isAltPressed(): Boolean
    fun getUnicodeChar(): Int
    fun getDownTime(): Long
    fun getEventTime(): Long
    fun getRepeatCount(): Int
    fun getFlags(): Int
    fun getMetaState(): Int
    fun isCanceled(): Boolean
    fun getDeviceId(): Int
    fun getSource(): Int
}

val KeyEvent.keyCode: Int get() = getKeyCode()
val KeyEvent.action: Int get() = getAction()
val KeyEvent.isShiftPressed: Boolean get() = isShiftPressed()
val KeyEvent.isCtrlPressed: Boolean get() = isCtrlPressed()
val KeyEvent.isAltPressed: Boolean get() = isAltPressed()
val KeyEvent.unicodeChar: Int get() = getUnicodeChar()
val KeyEvent.downTime: Long get() = getDownTime()
val KeyEvent.eventTime: Long get() = getEventTime()
val KeyEvent.repeatCount: Int get() = getRepeatCount()
val KeyEvent.flags: Int get() = getFlags()
val KeyEvent.metaState: Int get() = getMetaState()
val KeyEvent.isCanceled: Boolean get() = isCanceled()
val KeyEvent.deviceId: Int get() = getDeviceId()
val KeyEvent.source: Int get() = getSource()

/** This element's pointer input as platform motion events; taking a down keeps the gesture from scrolling parents. */
expect fun androidx.compose.ui.Modifier.motionEvents(onEvent: (MotionEvent) -> Boolean): androidx.compose.ui.Modifier

/** A Compose key event as the platform's [KeyEvent], with Android key codes. */
expect fun androidx.compose.ui.input.key.KeyEvent.platformKeyEvent(): KeyEvent
