package com.neddy.nnotes.canvas

import com.neddy.nnotes.platform.PlatformContext

/** [view] and whatever front buffer the platform layers over it for wet ink. */
expect class CanvasSurfaces(context: PlatformContext, view: CanvasView) {
    /** Whether wet ink may go to the front buffer, a user setting. */
    var frontBuffering: Boolean
    var onSurfaceLost: (() -> Unit)?

    /** The front buffer's state for the debug HUD. */
    val hud: String

    /** Front ink over [state], or null where the platform has no front buffer. */
    fun frontInk(state: CanvasState, canvasBusy: () -> Boolean): FrontInk?

    /** Whether the canvas itself is taking typing. */
    fun hasFocus(): Boolean

    /** Recomposite every surface on the next frame. */
    fun invalidate()
}
