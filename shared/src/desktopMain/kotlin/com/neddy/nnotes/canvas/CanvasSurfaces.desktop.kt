package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.platform.PlatformContext

/** Desktop has no front buffer: wet ink always goes through the canvas. */
actual class CanvasSurfaces actual constructor(context: PlatformContext, private val view: CanvasView) {
    actual var frontBuffering = false
    actual var onSurfaceLost: (() -> Unit)? = null
    actual val hud: String = "front buffer: none"
    actual fun frontInk(state: CanvasState, canvasBusy: () -> Boolean): FrontInk? = null
    actual fun hasFocus(): Boolean = false
    actual fun invalidate() = view.requestRender()
}

/** Never made on desktop; [CanvasSurfaces.frontInk] gives none. */
actual class FrontInk private constructor() {
    actual var live: Boolean = false
        private set
    actual fun holding(item: CanvasItem): Boolean = false
    actual val hud: String? = null
    actual fun wet(stroke: Stroke?, pageIndex: Int?) = Unit
    actual fun surfaceLost() = Unit
    actual fun abandon() = Unit
    actual fun hold(item: CanvasItem, page: Page): Boolean = false
    actual fun holdFading(stroke: Stroke): Boolean = false
}
