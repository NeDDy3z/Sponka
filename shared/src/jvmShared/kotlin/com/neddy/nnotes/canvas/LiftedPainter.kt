package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.TapeItem
import com.neddy.nnotes.core.pal.Renderer
import java.util.IdentityHashMap

/** Paints items held out of a page's ink cache over that cache, as if they were still in their place in the stack. */
internal object LiftedPainter {

    /**
     * [live] holds the lifted items of [items] and how far each is moved, in page space. What lies over
     * them is already on screen in the cache, so it is painted again only where they cover it.
     */
    fun paint(
        r: Renderer,
        items: List<CanvasItem>,
        live: IdentityHashMap<CanvasItem, Pt>,
        isLifted: (CanvasItem) -> Boolean,
        paintItem: (CanvasItem, Renderer) -> Unit,
    ) {
        val stack = items.filter { live[it] != null && !it.isHighlighterInk() }
        val area = stack.map { it.movedBounds(live) }.reduceOrNull(Rect::union)
        if (area != null) {
            val tape = stack.any { it is TapeItem && !it.peeled }
            val bottom = items.indexOfFirst { it === stack.first() }
            val order = ArrayList<CanvasItem>()
            val marks = ArrayList<CanvasItem>()
            items.forEachIndexed { i, item ->
                when {
                    live[item] != null -> if (!item.isHighlighterInk()) order.add(item)
                    !item.paintBounds().intersects(area) || isLifted(item) -> Unit
                    // Highlights blend over all the ink, whatever their place, but never over tape.
                    item.isHighlighterInk() -> if (!tape) marks.add(item)
                    i > bottom -> order.add(item)
                }
            }
            fun paintOrder() {
                var atop = false
                for (item in order) {
                    val over = live[item] == null
                    if (over != atop) if (over) r.saveLayerAtop(area) else r.restore()
                    atop = over
                    if (over) paintItem(item, r) else paintMoved(item, r, live, paintItem)
                }
                if (atop) r.restore()
            }
            if (order.size == stack.size && marks.isEmpty()) {
                paintOrder()
            } else {
                r.saveLayerAlpha(area, 1.0)
                paintOrder()
                if (marks.isNotEmpty()) {
                    // The blend needs the ink under it, so it is worked out on a copy that then lands only on the ink.
                    r.saveLayerAtop(area)
                    paintOrder()
                    for (mark in marks) paintItem(mark, r)
                    r.restore()
                }
                r.restore()
            }
        }
        for (item in items) if (live[item] != null && item.isHighlighterInk()) paintMoved(item, r, live, paintItem)
    }

    private fun paintMoved(item: CanvasItem, r: Renderer, live: IdentityHashMap<CanvasItem, Pt>, paintItem: (CanvasItem, Renderer) -> Unit) {
        val by = live.getValue(item)
        r.withSave {
            r.translate(by.x, by.y)
            paintItem(item, r)
        }
    }

    private fun CanvasItem.movedBounds(live: IdentityHashMap<CanvasItem, Pt>): Rect = live.getValue(this).let { paintBounds().translate(it.x, it.y) }
}
