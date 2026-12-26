package com.neddy.nnotes.core.stroke

import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import kotlin.math.abs

/** Circle to select: tells a pen loop drawn around something from ink, so what it holds can be selected. */
object CircleLasso {
    /** The loop's narrower side, in dp, below which it is a letter rather than a ring. */
    private const val MIN_SIDE_DP = 24.0

    /** How far apart its ends may be, as a share of its length. */
    private const val GAP_SHARE = 0.2

    /** Share of its box it has to enclose: a circle holds about 0.79, a back and forth line almost none. */
    private const val AREA_SHARE = 0.35

    /** [path] as a ring when it closes on itself, or null when it is ink. */
    fun loop(path: List<Pt>, dpPerUnit: Double): List<Pt>? {
        if (path.size < 8) return null
        val box = Rect.bounding(path)
        if (minOf(box.w, box.h) * dpPerUnit < MIN_SIDE_DP) return null
        val length = path.zipWithNext { a, b -> a.distanceTo(b) }.sum()
        if (path.first().distanceTo(path.last()) > GAP_SHARE * length) return null
        val area = abs(path.indices.sumOf { val a = path[it]; val b = path[(it + 1) % path.size]; a.x * b.y - b.x * a.y }) / 2
        return path.takeIf { area >= AREA_SHARE * box.w * box.h }
    }
}
