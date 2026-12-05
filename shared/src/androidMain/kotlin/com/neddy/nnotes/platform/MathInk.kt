package com.neddy.nnotes.platform

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.MathBox
import kotlin.math.max
import kotlin.math.min

/**
 * What a drawing thread paints [MathRendering]'s formulas with. Each renderer keeps its own, so the
 * colour a mask is tinted with is never set by two threads at once.
 */
class MathInk {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val standIn = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val matrix = Matrix()
    private var sheen: LinearGradient? = null
    private var sheenOf = 0

    /** A band from [base] to [light] and back, one unit wide, for the stand-in's sweep. */
    private fun sheen(base: Int, light: Int): LinearGradient {
        sheen?.let { if (sheenOf == base) return it }
        return LinearGradient(0f, 0f, 1f, 0f, intArrayOf(base, light, base), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            .also {
                sheen = it
                sheenOf = base
            }
    }

    /** [bmp] filling [box] with its left edge at [x] on [baseline]; a mask takes [color]. */
    fun blit(canvas: Canvas, bmp: Bitmap, x: Double, baseline: Double, box: MathBox, color: Rgba) {
        // A mask takes the text colour from the paint; a coloured raster already carries it.
        paint.color = if (bmp.config == BitmapConfig.ALPHA_8) color.toArgb() else android.graphics.Color.BLACK
        rect.set(x.toFloat(), (baseline - box.ascent).toFloat(), (x + box.width).toFloat(), (baseline + box.descent).toFloat())
        canvas.drawBitmap(bmp, null, rect, paint)
    }

    /** A stand-in at [left]..[bottom] for a formula not drawn yet, in a tint of [color]; it sweeps unless [still]. */
    fun drawStandIn(canvas: Canvas, left: Double, top: Double, right: Double, bottom: Double, color: Rgba, still: Boolean) {
        val w = (right - left).toFloat()
        val h = (bottom - top).toFloat()
        if (w <= 0f || h <= 0f) return
        rect.set(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        val radius = min(w, h) * MathRendering.CORNER
        val base = MathRendering.tint(color, MathRendering.STAND_IN_ALPHA)
        if (still) {
            standIn.shader = null
            standIn.color = base
        } else {
            val band = max(h * 2.5f, w * 0.3f)
            val phase = (SystemClock.uptimeMillis() % MathRendering.SHEEN_MS) / MathRendering.SHEEN_MS.toFloat()
            matrix.setScale(band, 1f)
            matrix.postTranslate(left.toFloat() - band + phase * (w + band), 0f)
            val sheen = sheen(base, MathRendering.tint(color, MathRendering.SHEEN_ALPHA))
            sheen.setLocalMatrix(matrix)
            standIn.shader = sheen
            standIn.color = android.graphics.Color.BLACK
        }
        canvas.drawRoundRect(rect, radius, radius, standIn)
    }
}
