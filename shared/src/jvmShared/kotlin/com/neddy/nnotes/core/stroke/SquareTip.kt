package com.neddy.nnotes.core.stroke

import com.neddy.nnotes.core.geometry.Pt

/** A square highlighter tip swept down a ribbon: each segment is the convex hull of its two end squares, wound the same way so they union under NONZERO. */
object SquareTip {

    fun hulls(g: RibbonPoints): List<List<Pt>> {
        val n = g.pointCount
        if (n == 0) return emptyList()
        if (n == 1) return listOf(hull(corners(g, 0)))
        return (0 until n - 1).map { hull(corners(g, it) + corners(g, it + 1)) }
    }

    private fun corners(g: RibbonPoints, i: Int): List<Pt> {
        val x = g.cx(i)
        val y = g.cy(i)
        val h = g.hw(i)
        return listOf(Pt(x - h, y - h), Pt(x + h, y - h), Pt(x + h, y + h), Pt(x - h, y + h))
    }

    /** Andrew's monotone chain; always the same winding. */
    internal fun hull(points: List<Pt>): List<Pt> {
        val p = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
        if (p.size < 3) return p
        fun cross(o: Pt, a: Pt, b: Pt) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
        val out = ArrayList<Pt>()
        for (pass in 0..1) {
            val start = out.size
            for (pt in if (pass == 0) p else p.asReversed()) {
                while (out.size >= start + 2 && cross(out[out.size - 2], out[out.size - 1], pt) <= 0) out.removeAt(out.size - 1)
                out.add(pt)
            }
            out.removeAt(out.size - 1)
        }
        return out
    }
}
