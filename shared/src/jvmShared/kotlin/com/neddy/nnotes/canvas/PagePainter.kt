package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.model.TapeItem
import com.neddy.nnotes.core.pal.Renderer

/** The highlighters of [pages], composited over the finished pages so their blend darkens what is under them. */
internal fun drawHighlighters(r: Renderer, st: CanvasState, pages: IntRange, origin: Pt, visible: Rect, room: RoomView?, z: Double = st.zoom) {
    r.withSave {
        r.translate(origin.x, origin.y)
        r.scale(z, z)
        for (i in pages) {
            val pr = st.pageRects.getOrNull(i) ?: continue
            if (!pr.intersects(visible)) continue
            val page = st.document.pages[i]
            // Page-space visible rect, so off-band highlighters on a tall page skip the composite.
            val visLocal = st.displayRectToPage(page, visible.translate(-pr.left, -pr.top))
            if (room != null && room.live && room.page === page) {
                drawRoomHighlighters(r, st, page, pr, room)
                continue
            }
            r.withSave {
                r.clipRect(pr)
                r.translate(pr.left, pr.top)
                st.applyPageTransform(r, page)
                for ((k, item) in page.items.withIndex()) {
                    if (item is Stroke && item.isHighlighterInk() && !st.isLiftedItem(item) &&
                        item.bounds().intersects(visLocal)
                    ) {
                        // Blit the pre-rendered opaque ribbon at the ink's alpha and blend,
                        // instead of re-tessellating the ribbon every frame.
                        val hc = st.highlighterCacheFor(item, page)
                        val faint = if (st.fade?.fades(item) == true) com.neddy.nnotes.core.audio.InkFade.ALPHA else 1.0
                        // Composited over the finished page, so tape laid over it has to be cut out by hand.
                        val covers = coveringTapes(st, page.items, k, item.bounds())
                        r.withSave {
                            if (covers != null) r.clipOutPolygons(covers)
                            r.drawRasterBlended(hc.surface, hc.cover, item.renderColor.a / 255.0 * faint, item.blendMode)
                        }
                    }
                }
            }
        }
    }
}

/**
 * One page as its caches hold it: paper, the background bands, what goes live under the ink, then
 * the ink bands. Bands missing where the page shows in [visible] (content space) are asked for.
 */
internal fun drawPage(r: Renderer, st: CanvasState, page: Page, pr: Rect, visible: Rect) {
    st.fillPaper(r, page, pr)
    val seen = st.displayRectToPage(page, visible.translate(-pr.left, -pr.top))
    r.withSave {
        r.clipRect(pr)
        r.translate(pr.left, pr.top)
        st.applyPageTransform(r, page)
        st.drawBackground(r, page, seen)
    }
    // A live caret session lifts the flow out of the ink cache; paint it
    // immediate-mode here (under the ink, over the background) so every
    // keystroke shows without waiting for a cache rebuild. Formulas are
    // never cached, so one that finishes setting shows on the next frame.
    r.withSave {
        r.clipRect(pr)
        r.translate(pr.left, pr.top)
        paintUnderInk(r, st, page, seen)
    }
    r.withSave {
        r.clipRect(pr)
        r.translate(pr.left, pr.top)
        st.applyPageTransform(r, page)
        st.drawInk(r, page, seen)
    }
}

/**
 * The page room is being drawn through ([CanvasState.roomView]): its old layers cut at the room,
 * the near part where it was and the far part moved on, with paper ruled where room opens. What
 * the cut cannot split is drawn live where it stays. A layer rebuilt since is drawn as it is.
 */
internal fun drawRoomPage(r: Renderer, st: CanvasState, page: Page, pr: Rect, v: RoomView, visible: Rect) {
    st.fillPaper(r, page, pr)
    val seen = st.displayRectToPage(page, visible.translate(-pr.left, -pr.top))
    // Asked for so a settled room's changed footprint schedules the rebuilds that end it.
    st.askFor(page, seen)
    val bg = st.roomBackground(page, v, seen)
    val ink = st.roomInk(page, v, seen)
    r.withSave {
        r.clipRect(pr)
        r.translate(pr.left, pr.top)
        st.applyPageTransform(r, page)
        when {
            bg == null -> st.drawBackground(r, page, seen)
            // A plain page's ruling is laid for the page, not carried by what is on it.
            page.pdfPage == null -> st.drawBands(r, bg)
            else -> drawCut(r, v) { st.drawBands(r, bg) }
        }
        if (bg != null || !st.hasBackgroundBuilt(page)) st.paintRoomPaper?.invoke(v, r)
    }
    r.withSave {
        r.clipRect(pr)
        r.translate(pr.left, pr.top)
        paintUnderInk(r, st, page, seen)
    }
    r.withSave {
        r.clipRect(pr)
        r.translate(pr.left, pr.top)
        st.applyPageTransform(r, page)
        // What stays put is out of the old ink layer, so it is drawn here until a layer that holds it lands.
        val old = ink != null || !st.hasInkBuilt(page)
        if (old) for (item in v.fills) st.paintItem(item, r)
        if (ink != null) drawCut(r, v) { st.drawBands(r, ink) } else st.drawInk(r, page, seen)
        if (old) for (item in v.over) st.paintItem(item, r)
    }
}

/** A page layer built before [v]'s room, drawn cut at it: what lay before the room in place, what lay past it moved on. */
private fun drawCut(r: Renderer, v: RoomView, draw: () -> Unit) {
    val far = 1e9
    r.withSave {
        r.clipRect(if (v.sideways) Rect.ltrb(-far, -far, v.split, far) else Rect.ltrb(-far, -far, far, v.split))
        draw()
    }
    r.withSave {
        if (v.sideways) r.translate(v.shift, 0.0) else r.translate(0.0, v.shift)
        r.clipRect(if (v.sideways) Rect.ltrb(v.resume, -far, far, far) else Rect.ltrb(-far, v.resume, far, far))
        draw()
    }
}

/** The room page's highlights while the pen drags: each cut at the room like the layers under it. */
private fun drawRoomHighlighters(r: Renderer, st: CanvasState, page: Page, pr: Rect, v: RoomView) {
    val far = 1e9
    r.withSave {
        r.clipRect(pr)
        r.translate(pr.left, pr.top)
        st.applyPageTransform(r, page)
        for (item in page.items) {
            if (item !is Stroke || !item.isHighlighterInk() || st.isLiftedItem(item)) continue
            val hc = st.highlighterCacheFor(item, page)
            val faint = if (st.fade?.fades(item) == true) com.neddy.nnotes.core.audio.InkFade.ALPHA else 1.0
            val alpha = item.renderColor.a / 255.0 * faint
            r.withSave {
                r.clipRect(if (v.sideways) Rect.ltrb(-far, -far, v.split, far) else Rect.ltrb(-far, -far, far, v.split))
                r.drawRasterBlended(hc.surface, hc.cover, alpha, item.blendMode)
            }
            r.withSave {
                if (v.sideways) r.translate(v.shift, 0.0) else r.translate(0.0, v.shift)
                r.clipRect(if (v.sideways) Rect.ltrb(v.resume, -far, far, far) else Rect.ltrb(-far, v.resume, far, far))
                r.drawRasterBlended(hc.surface, hc.cover, alpha, item.blendMode)
            }
        }
    }
}

/**
 * The bodies of the covered tapes laid after item [index] of [items] over [bounds], or null for
 * none. A lifted tape is drawn over everything with the selection, so it needs no cut.
 */
private fun coveringTapes(st: CanvasState, items: List<com.neddy.nnotes.core.model.CanvasItem>, index: Int, bounds: Rect): List<List<Pt>>? {
    var out: ArrayList<List<Pt>>? = null
    for (k in index + 1 until items.size) {
        val t = items[k] as? TapeItem ?: continue
        if (t.peeled || st.isLiftedItem(t) || !t.bounds().intersects(bounds)) continue
        (out ?: ArrayList<List<Pt>>().also { out = it }).addAll(t.shape.body)
    }
    return out
}

/**
 * What goes live between a page's background and its ink cache: the fills under its typed text
 * that the cache leaves out, a lifted flow, and the formulas. [r] stands at the page's display origin.
 */
internal fun paintUnderInk(r: Renderer, st: CanvasState, page: Page, region: Rect) {
    r.withSave {
        st.applyPageTransform(r, page)
        st.paintUnderText(page, r, region)
    }
    st.paintLiftedUnderText?.invoke(page, r)
    r.withSave {
        st.applyPageTransform(r, page)
        if (st.flowLifted) st.paintFlow?.invoke(page, r, region)
        st.paintMath?.invoke(page, r, region)
    }
}
