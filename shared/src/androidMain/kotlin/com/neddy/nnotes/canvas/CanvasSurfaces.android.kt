package com.neddy.nnotes.canvas

import android.widget.FrameLayout
import com.neddy.nnotes.gl.GlWetPad
import com.neddy.nnotes.platform.PlatformContext

/**
 * The two surfaces, in order. The pad is a sibling above the canvas rather than part of it: the
 * canvas paints into the window and the front buffer has to be a surface of its own.
 */
actual class CanvasSurfaces actual constructor(context: PlatformContext, private val view: CanvasView) {
    /** The front buffer wet ink goes into, above [view] and transparent whenever no pen is down. */
    val pad = GlWetPad(context, onTop = true)

    val root = FrameLayout(context).apply {
        addView(view, FrameLayout.LayoutParams(-1, -1))
        addView(pad, FrameLayout.LayoutParams(-1, -1))
    }

    actual var frontBuffering: Boolean
        get() = pad.frontBuffering
        set(v) { pad.frontBuffering = v }

    actual var onSurfaceLost: (() -> Unit)?
        get() = pad.onSurfaceLost
        set(v) { pad.onSurfaceLost = v }

    actual val hud: String get() = pad.hud

    actual fun frontInk(state: CanvasState, canvasBusy: () -> Boolean): FrontInk? = FrontInk(state, view, pad, canvasBusy)

    actual fun hasFocus(): Boolean = root.hasFocus()

    actual fun invalidate() = root.postInvalidateOnAnimation()
}
