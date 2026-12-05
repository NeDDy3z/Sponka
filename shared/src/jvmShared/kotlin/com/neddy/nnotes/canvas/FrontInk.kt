package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Stroke

/** Wet ink drawn in a front buffer over the canvas, where the platform has one; see [CanvasSurfaces.frontInk]. */
expect class FrontInk {
    /** Whether the front buffer is painting the stroke under the pen. */
    var live: Boolean
        private set

    /** Whether [item]'s pixels are still the front buffer's. */
    fun holding(item: CanvasItem): Boolean

    /** What the front buffer is doing, for the debug HUD. */
    val hud: String?

    /** The stroke under the pen, or null once it ended. */
    fun wet(stroke: Stroke?, pageIndex: Int?)
    fun surfaceLost()
    fun abandon()

    /** Keeps [item] on the front buffer until [page]'s cache has it; false when there is nothing to hold it on. */
    fun hold(item: CanvasItem, page: Page): Boolean
    fun holdFading(stroke: Stroke): Boolean
}
