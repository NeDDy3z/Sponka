package com.neddy.nnotes.core.model

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.pal.Renderer

/**
 * A note page's items either side of its typed text. The run of fills and paper images at the very bottom
 * of the page paints under the text, like colour on the paper; everything else paints over it in z-order. Every
 * painter of a note page splits its items here, so the screen, thumbnails and exports agree.
 */
object PageLayers {

    /** How many of [items] are the fills and paper images at the very bottom, which paint under typed text. */
    fun underText(items: List<CanvasItem>): Int {
        var n = 0
        while (n < items.size && ((items[n] as? ShapeItem)?.isFill == true || (items[n] as? ImageItem)?.paper == true)) n++
        return n
    }

    /** Paint [items] through [each] with [text] in its place: after the fills under it, before the rest. Layers of [looks] that fade or blend do so on [r], over [area]. */
    inline fun paint(items: List<CanvasItem>, r: Renderer, looks: LayerStack?, area: Rect, text: () -> Unit, each: (CanvasItem) -> Unit) {
        val n = underText(items)
        for (half in 0..1) {
            if (half == 1) text()
            (if (half == 0) items.subList(0, n) else items.subList(n, items.size)).byLook(looks) { run, look ->
                look.composite(r, area) { for (item in run) each(item) }
            }
        }
    }
}
