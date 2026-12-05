package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.vector.PathFlattener
import com.neddy.nnotes.core.vector.VectorContour
import com.neddy.nnotes.core.vector.VectorSeg

/**
 * Glyph outlines read back out of a platform `Path`, which below API 34 cannot be read verb by
 * verb. So it is walked with a `PathMeasure` at a fine step and then decimated: the walk gives
 * exact contour boundaries, which triangulation needs to tell a counter from a bowl, and the
 * decimation puts the straight parts back to two points each.
 */
internal object GlyphPaths {

    /** A platform path measure, one contour at a time. */
    interface Walk {
        val length: Float

        /** Writes the point [d] along the current contour into [at]; false when it cannot. */
        fun pos(d: Float, at: FloatArray): Boolean

        /** Moves to the next contour; false after the last. */
        fun nextContour(): Boolean
    }

    /** Every contour [measure] walks, text [size] px tall, as a closed polyline. */
    fun contours(measure: Walk, size: Double): List<VectorContour> {
        val step = size / SAMPLES_PER_EM
        val tolerance = size / DECIMATE_DENOMINATOR
        val out = ArrayList<VectorContour>()
        val at = FloatArray(2)
        var guard = MAX_CONTOURS
        do {
            val length = measure.length
            if (length > 1e-4) {
                val count = kotlin.math.ceil(length / step).toInt().coerceIn(2, MAX_SAMPLES)
                val pts = ArrayList<Pt>(count + 1)
                for (i in 0..count) {
                    val d = length * i / count
                    if (measure.pos(d, at)) pts.add(Pt(at[0].toDouble(), at[1].toDouble()))
                }
                val thinned = PathFlattener.decimate(pts, tolerance)
                if (thinned.size >= 3) out.add(contourOf(thinned))
            }
        } while (measure.nextContour() && guard-- > 0)
        return out
    }

    private fun contourOf(points: List<Pt>): VectorContour {
        // A closed glyph contour comes back with its last point on its first; drop the repeat.
        val last = points.size - 1
        val ring = if (near(points[0], points[last])) points.subList(0, last) else points
        return VectorContour(ring[0], ring.drop(1).map { VectorSeg.Line(it) }, closed = true)
    }

    private fun near(a: Pt, b: Pt) = kotlin.math.abs(a.x - b.x) < 1e-4 && kotlin.math.abs(a.y - b.y) < 1e-4

    /** How finely a contour is walked, in samples per em of arc length. */
    private const val SAMPLES_PER_EM = 64.0

    /** Decimation tolerance as a fraction of the em: well under a pixel at any real zoom. */
    private const val DECIMATE_DENOMINATOR = 2000.0

    private const val MAX_SAMPLES = 4096
    private const val MAX_CONTOURS = 4096
}

/** Outlines text with the system's fonts, for vector templates and scenes. */
expect fun systemGlyphOutliner(): com.neddy.nnotes.core.vector.GlyphOutliner
