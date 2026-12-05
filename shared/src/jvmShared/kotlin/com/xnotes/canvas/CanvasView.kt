package com.xnotes.canvas

import com.xnotes.core.pal.Renderer
import com.xnotes.platform.KeyEvent
import com.xnotes.platform.MotionEvent
import com.xnotes.platform.PlatformContext

/** The paged canvas's surface: draws [state] and hands its input to the controller. */
expect class CanvasView(context: PlatformContext) {
    var state: CanvasState?

    /** Drawn over the canvas each frame, in viewport pixels. */
    var drawOverlay: ((Renderer) -> Unit)?
    var input: ((MotionEvent) -> Boolean)?
    var onTwoFingerTap: (() -> Unit)?
    var onThreeFingerTap: (() -> Unit)?
    var onFourFingerTap: (() -> Unit)?
    var afterLayout: (() -> Unit)?

    /** True while a stroke is going down, so the view skips work that would slow the pen. */
    var inking: (() -> Boolean)?
    var hover: ((MotionEvent) -> Boolean)?
    var genericMotion: ((MotionEvent) -> Unit)?
    var flowInput: FlowInput?
    var onKey: ((KeyEvent) -> Boolean)?
    val debugOverlay: DebugOverlay
    var scrollbarEnabled: Boolean
    var onScrollbarScrolled: (() -> Unit)?

    /** Pages turn sideways with a curl, so the side edges are kept from the system back swipe. */
    var curlEdges: Boolean

    fun toggleDebug()

    /** Repaint on the next frame. */
    fun requestRender()

    /** Repaint, and run [action] once that frame is on screen. */
    fun publishThen(action: () -> Unit)

    /** Take pen samples as they come rather than batched per frame; only while a front buffer draws the stroke. */
    fun setUnbufferedStylus(on: Boolean)
    fun longPressHaptic()

    /** Keep the display on while [on], as during auto-scroll. */
    fun keepAwake(on: Boolean)

    /** Where the view sits in its window, in pixels. */
    fun inWindow(): androidx.compose.ui.geometry.Rect
}
