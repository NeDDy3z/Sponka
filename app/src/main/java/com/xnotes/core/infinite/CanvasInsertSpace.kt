package com.xnotes.core.infinite

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect

/**
 * Insert space on the canvas: a drag from [from] to [to] opens that much room, and what lies wholly
 * past the press in the drag's direction moves away by it, across, down or both. What the press
 * line crosses stays.
 */
object CanvasInsertSpace {

    fun shift(b: Rect, from: Pt, to: Pt): Pt {
        val w = to.x - from.x
        val h = to.y - from.y
        val dx = if ((w > 0 && b.left >= from.x) || (w < 0 && b.right <= from.x)) w else 0.0
        val dy = if ((h > 0 && b.top >= from.y) || (h < 0 && b.bottom <= from.y)) h else 0.0
        return Pt(dx, dy)
    }
}
