package com.neddy.nnotes.platform

import android.graphics.Path
import android.graphics.PathMeasure
import com.neddy.nnotes.core.vector.VectorContour

/** Every contour of [source], text [size] px tall, as a closed polyline. */
internal fun GlyphPaths.contours(source: Path, size: Double): List<VectorContour> {
    val m = PathMeasure(source, false)
    return contours(object : GlyphPaths.Walk {
        override val length: Float get() = m.length
        override fun pos(d: Float, at: FloatArray) = m.getPosTan(d, at, null)
        override fun nextContour() = m.nextContour()
    }, size)
}

actual fun systemGlyphOutliner(): com.neddy.nnotes.core.vector.GlyphOutliner = AndroidGlyphOutliner()
