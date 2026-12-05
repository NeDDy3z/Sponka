package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Flip
import com.neddy.nnotes.core.geometry.Geometry
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.ImageData
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.BlendMode
import com.neddy.nnotes.core.pal.FillRule
import com.neddy.nnotes.core.pal.FontSpec
import com.neddy.nnotes.core.pal.Pen
import com.neddy.nnotes.core.pal.RasterSurface
import com.neddy.nnotes.core.pal.Renderer
import com.neddy.nnotes.core.pal.TextFlags
import com.neddy.nnotes.core.vector.VectorContour
import com.neddy.nnotes.core.vector.VectorSeg
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ClipMode
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.PathDirection
import org.jetbrains.skia.PathEffect
import org.jetbrains.skia.PathFillMode
import org.jetbrains.skia.SamplingMode
import kotlin.math.atan2
import org.jetbrains.skia.BlendMode as SkBlendMode
import org.jetbrains.skia.Rect as SkRect

/**
 * A [Renderer] over a Skia [Canvas]: the desktop twin of AndroidRenderer, drawing the screen, page
 * caches and thumbnails.
 */
class SkiaRenderer(private val canvas: Canvas) : Renderer, MathPacing {

    private val fillPaint = Paint().apply { isAntiAlias = true; mode = PaintMode.FILL }
    private val strokePaint = Paint().apply {
        isAntiAlias = true
        mode = PaintMode.STROKE
        strokeJoin = PaintStrokeJoin.ROUND
        strokeCap = PaintStrokeCap.ROUND
    }
    private val bitmapPaint = Paint()

    private val scaleStack = ArrayDeque<Float>()
    private var scaleX = 1f
    private var scaleY = 1f
    private val avgScale get() = ((scaleX + scaleY) / 2f).coerceAtLeast(1e-4f)

    private fun nativeBlend(blend: BlendMode): SkBlendMode? = when (blend) {
        BlendMode.MULTIPLY -> SkBlendMode.MULTIPLY
        BlendMode.SCREEN -> SkBlendMode.SCREEN
        BlendMode.SRC_OVER -> null
    }

    private fun pushScale() {
        scaleStack.addLast(scaleX)
        scaleStack.addLast(scaleY)
    }

    override fun save() {
        canvas.save()
        pushScale()
    }

    override fun restore() {
        canvas.restore()
        if (scaleStack.isNotEmpty()) {
            scaleY = scaleStack.removeLast()
            scaleX = scaleStack.removeLast()
        }
    }

    override fun saveLayerAlpha(bounds: Rect, alpha: Double) {
        val p = Paint().apply { this.alpha = (alpha.coerceIn(0.0, 1.0) * 255).toInt() }
        canvas.saveLayer(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), p)
        pushScale()
    }

    override fun saveLayerBlended(bounds: Rect, alpha: Double, blend: BlendMode) {
        val native = nativeBlend(blend) ?: return saveLayerAlpha(bounds, alpha)
        val p = Paint().apply {
            this.alpha = (alpha.coerceIn(0.0, 1.0) * 255).toInt()
            blendMode = native
        }
        canvas.saveLayer(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), p)
        pushScale()
    }

    override fun translate(dx: Double, dy: Double) {
        canvas.translate(dx.toFloat(), dy.toFloat())
    }

    override fun rotate(degrees: Double) {
        canvas.rotate(degrees.toFloat())
        val d = ((degrees % 360.0) + 360.0) % 360.0
        if (d == 90.0 || d == 270.0) {
            val t = scaleX
            scaleX = scaleY
            scaleY = t
        }
    }

    override fun scale(sx: Double, sy: Double) {
        canvas.scale(sx.toFloat(), sy.toFloat())
        scaleX *= sx.toFloat()
        scaleY *= sy.toFloat()
    }

    override fun clipRect(rect: Rect) {
        canvas.clipRect(rect.sk(), ClipMode.INTERSECT, true)
    }

    override fun clipPolygon(points: List<Pt>) {
        if (points.size >= 3) canvas.clipPath(buildPath(points, close = true, FillRule.NONZERO), ClipMode.INTERSECT, true)
    }

    override fun clear() {
        canvas.clear(0)
    }

    /** Take each of [polygons] out of the clip, so what is drawn next leaves them alone. */
    override fun clipOutPolygons(polygons: List<List<Pt>>) {
        for (poly in polygons) if (poly.size >= 3) canvas.clipPath(buildPath(poly, close = true, FillRule.NONZERO), ClipMode.DIFFERENCE, true)
    }

    override fun fillBackground(rect: Rect, color: Rgba) = fillRect(rect, color)

    override fun fillRect(rect: Rect, color: Rgba) {
        fillPaint.color = color.toArgb()
        canvas.drawRect(rect.sk(), fillPaint)
    }

    override fun fillPolygon(points: List<Pt>, color: Rgba, rule: FillRule) {
        if (points.size < 3) return
        fillPaint.color = color.toArgb()
        canvas.drawPath(buildPath(points, close = true, rule), fillPaint)
    }

    override fun fillCircle(center: Pt, radius: Double, color: Rgba) {
        fillPaint.color = color.toArgb()
        canvas.drawCircle(center.x.toFloat(), center.y.toFloat(), radius.toFloat(), fillPaint)
    }

    override fun fillDiskRibbon(centers: FloatArray, radii: FloatArray, color: Rgba) =
        fillDiskRibbon(centers, radii, 0, minOf(centers.size / 2, radii.size), color)

    // The same capsule ribbon as AndroidRenderer: one WINDING path, so overlaps union.
    override fun fillDiskRibbon(centers: FloatArray, radii: FloatArray, from: Int, count: Int, color: Rgba) {
        if (count <= 0) return
        fillPaint.color = color.toArgb()
        val path = PathBuilder(PathFillMode.WINDING)
        if (count == 1 && radii[from] > 0f) path.addCircle(centers[2 * from], centers[2 * from + 1], radii[from], PathDirection.CLOCKWISE)
        for (i in from until from + count - 1) {
            addCapsule(path, centers[2 * i], centers[2 * i + 1], radii[i], centers[2 * i + 2], centers[2 * i + 3], radii[i + 1])
        }
        canvas.drawPath(path.detach(), fillPaint)
    }

    private val tangents = DoubleArray(4)

    private fun addCapsule(path: PathBuilder, x0: Float, y0: Float, r0: Float, x1: Float, y1: Float, r1: Float) {
        val front = Geometry.capsule(x0.toDouble(), y0.toDouble(), r0.toDouble(), x1.toDouble(), y1.toDouble(), r1.toDouble(), tangents)
        if (front == Geometry.SWALLOWED) {
            if (r0 >= r1) {
                if (r0 > 0f) path.addCircle(x0, y0, r0, PathDirection.CLOCKWISE)
            } else {
                path.addCircle(x1, y1, r1, PathDirection.CLOCKWISE)
            }
            return
        }
        val n = tangents
        path.moveTo((x0 + r0 * n[0]).toFloat(), (y0 + r0 * n[1]).toFloat())
        path.lineTo((x1 + r1 * n[0]).toFloat(), (y1 + r1 * n[1]).toFloat())
        addRim(path, x1, y1, r1, n[0], n[1], front)
        path.lineTo((x0 + r0 * n[2]).toFloat(), (y0 + r0 * n[3]).toFloat())
        addRim(path, x0, y0, r0, n[2], n[3], 360.0 - front)
        path.closePath()
    }

    private fun addRim(path: PathBuilder, cx: Float, cy: Float, r: Float, nx: Double, ny: Double, sweep: Double) {
        if (r <= 0f) return
        path.arcTo(SkRect(cx - r, cy - r, cx + r, cy + r), Math.toDegrees(atan2(ny, nx)).toFloat(), sweep.toFloat(), false)
    }

    // Android's blur radius to Skia's sigma, as the framework converts it.
    private fun blur(radius: Double, inner: Boolean): MaskFilter =
        MaskFilter.makeBlur(if (inner) FilterBlurMode.INNER else FilterBlurMode.NORMAL, radius.toFloat().coerceAtLeast(0.1f) * 0.57735f + 0.5f, true)

    override fun fillPolygonGlow(pts: FloatArray, color: Rgba, rule: FillRule, blurRadius: Double, inner: Boolean) {
        if (pts.size < 6) return
        val path = buildPath(pts, close = true, rule)
        val p = Paint().apply { isAntiAlias = true; this.color = color.toArgb() }
        if (blurRadius > 0.0) p.maskFilter = blur(blurRadius, inner)
        canvas.drawPath(path, p)
    }

    override fun fillCircleGlow(center: Pt, radius: Double, color: Rgba, blurRadius: Double, inner: Boolean) {
        if (blurRadius <= 0.0) return fillCircle(center, radius, color)
        val p = Paint().apply { isAntiAlias = true; this.color = color.toArgb(); maskFilter = blur(blurRadius, inner) }
        canvas.drawCircle(center.x.toFloat(), center.y.toFloat(), radius.toFloat(), p)
    }

    override fun fillEllipse(center: Pt, rx: Double, ry: Double, color: Rgba) {
        fillPaint.color = color.toArgb()
        canvas.drawOval(oval(center, rx, ry), fillPaint)
    }

    override fun strokeRect(rect: Rect, pen: Pen) {
        applyPen(pen)
        canvas.drawRect(rect.sk(), strokePaint)
    }

    override fun strokePolyline(points: List<Pt>, pen: Pen) {
        if (points.size < 2) return
        applyPen(pen)
        canvas.drawPath(buildPath(points, close = false, FillRule.NONZERO), strokePaint)
    }

    override fun strokePolyline(pts: FloatArray, pen: Pen) = strokePolyline(pts, 0, pts.size / 2, pen)

    override fun strokePolyline(pts: FloatArray, from: Int, count: Int, pen: Pen) {
        if (count < 2) return
        applyPen(pen)
        val path = PathBuilder()
        path.moveTo(pts[2 * from], pts[2 * from + 1])
        for (i in 1 until count) path.lineTo(pts[2 * (from + i)], pts[2 * (from + i) + 1])
        canvas.drawPath(path.detach(), strokePaint)
    }

    override fun strokePolygon(points: List<Pt>, pen: Pen) {
        if (points.size < 2) return
        applyPen(pen)
        canvas.drawPath(buildPath(points, close = true, FillRule.NONZERO), strokePaint)
    }

    override fun strokeEllipse(center: Pt, rx: Double, ry: Double, pen: Pen) {
        applyPen(pen)
        canvas.drawOval(oval(center, rx, ry), strokePaint)
    }

    override fun fillPath(contours: List<VectorContour>, color: Rgba, rule: FillRule) {
        if (contours.isEmpty()) return
        fillPaint.color = color.toArgb()
        canvas.drawPath(buildPath(contours, rule), fillPaint)
    }

    override fun strokePath(contours: List<VectorContour>, pen: Pen) {
        if (contours.isEmpty()) return
        applyPen(pen)
        canvas.drawPath(buildPath(contours, FillRule.NONZERO), strokePaint)
    }

    private fun blit(bmp: Bitmap, src: Rect?, dest: Rect, paint: Paint) {
        if (bmp.isRecycled()) return
        val s = src?.let { SkRect(it.left.toInt().toFloat(), it.top.toInt().toFloat(), it.right.toInt().toFloat(), it.bottom.toInt().toFloat()) }
            ?: SkRect.makeWH(bmp.width.toFloat(), bmp.height.toFloat())
        canvas.drawImageRect(bmp.image(), s, dest.sk(), SamplingMode.LINEAR, paint, true)
    }

    override fun drawRaster(raster: RasterSurface, dest: Rect, src: Rect?) {
        val bmp = (raster as? BitmapSurface)?.bitmap ?: return
        blit(bmp, src, dest, bitmapPaint)
    }

    override fun drawRasterBlended(raster: RasterSurface, dest: Rect, alpha: Double, blend: BlendMode, src: Rect?) {
        val bmp = (raster as? BitmapSurface)?.bitmap ?: return
        val p = Paint().apply {
            this.alpha = (alpha.coerceIn(0.0, 1.0) * 255).toInt()
            nativeBlend(blend)?.let { blendMode = it }
        }
        blit(bmp, src, dest, p)
    }

    /** Fills [dest] with [argb] through the alpha of [mask], an ALPHA_8 bitmap. */
    fun drawMask(mask: Bitmap, dest: Rect, argb: Int) = blit(mask, null, dest, Paint().apply { color = argb })

    /** Draws [bmp] into [dest], scaled; for callers holding a bitmap rather than a surface. */
    fun drawBitmap(bmp: Bitmap, dest: Rect) = blit(bmp, null, dest, bitmapPaint)

    override fun drawImage(image: ImageData, dest: Rect, orientation: Int, angle: Double, flip: Flip, part: Rect?) {
        if (dest.w <= 0.0 || dest.h <= 0.0) return
        val p = part?.takeIf { it.w > 0.0 && it.h > 0.0 && !com.neddy.nnotes.core.model.ImageCrop.isWhole(it) }
        val devW = (dest.w * scaleX).toInt()
        val devH = (dest.h * scaleY).toInt()
        val o = ((orientation % 360) + 360) % 360
        val turned = o == 90 || o == 270
        val pw = p?.w ?: 1.0
        val ph = p?.h ?: 1.0
        val reqW = ((if (turned) devH else devW) / pw).toInt().coerceIn(1, DECODE_CAP_PX)
        val reqH = ((if (turned) devW else devH) / ph).toInt().coerceIn(1, DECODE_CAP_PX)
        val bmp = ImageDecoder.cachedSampledFile(image.file.path, reqW, reqH) ?: return
        val uw = if (turned) dest.h else dest.w
        val uh = if (turned) dest.w else dest.h
        canvas.save()
        canvas.translate(((dest.left + dest.right) / 2.0).toFloat(), ((dest.top + dest.bottom) / 2.0).toFloat())
        if (angle != 0.0) canvas.rotate(Math.toDegrees(angle).toFloat())
        if (p != null) canvas.clipRect(SkRect((-dest.w / 2.0).toFloat(), (-dest.h / 2.0).toFloat(), (dest.w / 2.0).toFloat(), (dest.h / 2.0).toFloat()), ClipMode.INTERSECT, true)
        if (flip != Flip.NONE) canvas.scale(if (flip.x) -1f else 1f, if (flip.y) -1f else 1f)
        if (o != 0) canvas.rotate(o.toFloat())
        if (p == null) {
            blit(bmp, null, Rect(-uw / 2, -uh / 2, uw / 2, uh / 2), bitmapPaint)
        } else {
            val w = uw / p.w
            val h = uh / p.h
            val cx = (0.5 - p.centerX) * w
            val cy = (0.5 - p.centerY) * h
            blit(bmp, null, Rect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), bitmapPaint)
        }
        canvas.restore()
    }

    override fun drawText(text: String, rect: Rect, font: FontSpec, color: Rgba, flags: TextFlags) {
        if (text.isEmpty()) return
        SkiaText.layout(text, rect.w.toInt(), font, color.toArgb(), flags).paint(canvas, rect.left.toFloat(), rect.top.toFloat())
    }

    override fun drawTextTurned(text: String, rect: Rect, font: FontSpec, color: Rgba, flags: TextFlags, angle: Double) {
        if (angle == 0.0) return drawText(text, rect, font, color, flags)
        canvas.save()
        canvas.rotate(Math.toDegrees(angle).toFloat(), rect.centerX.toFloat(), rect.centerY.toFloat())
        drawText(text, rect, font, color, flags)
        canvas.restore()
    }

    override fun drawTextRun(text: String, x: Double, baseline: Double, font: FontSpec, color: Rgba) {
        if (text.isEmpty()) return
        val p = Paint().apply { isAntiAlias = true; this.color = color.toArgb() }
        canvas.drawString(text, x.toFloat(), baseline.toFloat(), SkiaText.font(font), p)
    }

    /** What drawing a formula that is not set yet does; the live canvas queues it rather than waits. */
    override var mathPace = MathRendering.Pace.WAIT

    /** How many stand-ins were drawn for formulas still being set. */
    override var standIns = 0
        private set

    override fun drawMath(latex: String, x: Double, baseline: Double, sizePt: Double, color: Rgba, display: Boolean): Boolean =
        MathRendering.draw({ bmp, box ->
            // An alpha-only raster is tinted by the paint; a coloured one carries its own colours.
            val p = Paint().apply { this.color = if (bmp.config == BitmapConfig.ALPHA_8) color.toArgb() else -0x1000000 }
            blit(bmp, null, Rect(x, baseline - box.ascent, x + box.width, baseline + box.descent), p)
        }, latex, sizePt, color, display, avgScale, mathPace)

    // shortcut: the stand-in is a flat tint, without Android's sweeping sheen.
    override fun drawMathPending(latex: String, sizePt: Double, display: Boolean, box: Rect, color: Rgba) {
        if (mathPace != MathRendering.Pace.WAIT) MathRendering.want(latex, sizePt, display, color, avgScale)
        val radius = (minOf(box.w, box.h) * MathRendering.CORNER).toFloat()
        val p = Paint().apply { isAntiAlias = true; this.color = MathRendering.tint(color, MathRendering.STAND_IN_ALPHA) }
        canvas.drawRRect(org.jetbrains.skia.RRect.makeLTRB(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), radius), p)
        standIns++
    }

    private fun applyPen(pen: Pen) {
        strokePaint.color = pen.color.toArgb()
        val width = if (pen.cosmetic) (pen.width / avgScale) else pen.width
        strokePaint.strokeWidth = width.toFloat()
        strokePaint.maskFilter = if (pen.glowRadius > 0.0) blur(pen.glowRadius, inner = false) else null
        strokePaint.pathEffect = if (pen.dashed) {
            val s = if (pen.cosmetic) 1.0 / avgScale else 1.0
            val on = (pen.dashOn * s).toFloat().coerceAtLeast(0.1f)
            val off = (pen.dashGap * s).toFloat().coerceAtLeast(0.1f)
            PathEffect.makeDash(floatArrayOf(on, off), (pen.dashPhase * s).toFloat())
        } else {
            null
        }
    }

    private fun fillType(rule: FillRule) = if (rule == FillRule.EVEN_ODD) PathFillMode.EVEN_ODD else PathFillMode.WINDING

    private fun buildPath(points: List<Pt>, close: Boolean, rule: FillRule): Path {
        val path = PathBuilder(fillType(rule))
        path.moveTo(points[0].x.toFloat(), points[0].y.toFloat())
        for (i in 1 until points.size) path.lineTo(points[i].x.toFloat(), points[i].y.toFloat())
        if (close) path.closePath()
        return path.detach()
    }

    private fun buildPath(contours: List<VectorContour>, rule: FillRule): Path {
        val path = PathBuilder(fillType(rule))
        for (c in contours) {
            path.moveTo(c.start.x.toFloat(), c.start.y.toFloat())
            for (seg in c.segments) when (seg) {
                is VectorSeg.Line -> path.lineTo(seg.end.x.toFloat(), seg.end.y.toFloat())
                is VectorSeg.Cubic -> path.cubicTo(
                    seg.c1.x.toFloat(), seg.c1.y.toFloat(), seg.c2.x.toFloat(), seg.c2.y.toFloat(),
                    seg.end.x.toFloat(), seg.end.y.toFloat(),
                )
            }
            if (c.closed) path.closePath()
        }
        return path.detach()
    }

    private fun buildPath(pts: FloatArray, close: Boolean, rule: FillRule): Path {
        val path = PathBuilder(fillType(rule))
        path.moveTo(pts[0], pts[1])
        for (i in 1 until pts.size / 2) path.lineTo(pts[2 * i], pts[2 * i + 1])
        if (close) path.closePath()
        return path.detach()
    }

    private fun Rect.sk() = SkRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

    private fun oval(c: Pt, rx: Double, ry: Double) =
        SkRect((c.x - rx).toFloat(), (c.y - ry).toFloat(), (c.x + rx).toFloat(), (c.y + ry).toFloat())

    companion object {
        private const val DECODE_CAP_PX = 4096
    }
}
