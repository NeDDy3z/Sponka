package com.neddy.nnotes.core.infinite

/**
 * Insert space on the canvas, one axis at a time: a drag of [d] from the press line opens that much
 * room, and what lies wholly past the line in the drag's direction moves away by it. What the line
 * crosses is cut in two when [split] allows and it can be, else it goes with the side its middle is on.
 */
object CanvasInsertSpace {

    enum class Fate { STAYS, MOVES, CUT }

    /** Past the line by less than this, in content px, is not past it. */
    private const val EPS = 0.05

    /** What a drag of [d] from the line at [at] does to an item reaching from [lo] to [hi] along the axis. */
    fun fate(lo: Double, hi: Double, at: Double, d: Double, cuttable: Boolean, split: Boolean): Fate = when {
        d == 0.0 -> Fate.STAYS
        if (d > 0) lo >= at - EPS else hi <= at + EPS -> Fate.MOVES
        if (d > 0) hi <= at + EPS else lo >= at - EPS -> Fate.STAYS
        split && cuttable -> Fate.CUT
        ((lo + hi) / 2 - at) * d >= 0 -> Fate.MOVES
        else -> Fate.STAYS
    }
}
