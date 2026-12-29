package com.neddy.nnotes.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.ImageData
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Writes a picture again as just part of itself, in a new file, keeping its kind: a JPEG stays a
 * JPEG, a PNG or WebP stays lossless, and an SVG keeps its drawing behind a narrower viewBox.
 * Cut to an outline it is always a PNG, clear outside it.
 */
object ImageCropper {

    /** A crop's longest side and pixel count at most; a bigger part is read at a power-of-two reduction. */
    private const val MAX_SIDE = 8192
    private const val MAX_PIXELS = 48_000_000L

    /** The same for a part cut to an outline, which may need a second copy in memory. */
    private const val MAX_SHAPED_PIXELS = 24_000_000L

    /** The longest side an SVG is drawn at to be cut to an outline. */
    private const val SVG_SIDE = 4096

    /** The JPEG quality a cropped photo is saved at. */
    private const val JPEG_QUALITY = 95

    /** The part [part] (whole pixels of its [w] by [h]) of the picture in [file], cut to [outline] in the same pixels if given, as a new file in [dir]; null when it failed. IO. */
    fun crop(file: File, w: Int, h: Int, part: Rect, dir: File, outline: List<Pt>? = null): ImageData? = runCatching {
        if (part.w < 1.0 || part.h < 1.0) return@runCatching null
        when {
            !ImageDecoder.isVector(file.path) -> cropRaster(file, part, dir, outline)
            outline == null -> cropSvg(file, w, h, part, dir)
            else -> cutSvg(file, w, h, part, dir, outline)
        }
    }.getOrNull()

    private fun cropRaster(file: File, part: Rect, dir: File, outline: List<Pt>?): ImageData? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val region = android.graphics.Rect(part.left.toInt(), part.top.toInt(), part.right.toInt(), part.bottom.toInt())
        var sample = 1
        while (maxOf(region.width(), region.height()) / sample > MAX_SIDE ||
            region.width().toLong() * region.height() / (sample.toLong() * sample) > (if (outline == null) MAX_PIXELS else MAX_SHAPED_PIXELS)
        ) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = runCatching {
            val decoder = if (Build.VERSION.SDK_INT >= 31) {
                BitmapRegionDecoder.newInstance(file.path)
            } else {
                @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(file.path, false)
            }
            try { decoder.decodeRegion(region, opts) } finally { decoder.recycle() }
        }.getOrNull() ?: wholeThenCut(file, region, sample) ?: return null
        if (outline != null) return write(cutTo(bmp, part, outline), Bitmap.CompressFormat.PNG, 100, dir)
        val (format, quality) = when (bounds.outMimeType) {
            "image/jpeg", "image/heif", "image/heic" -> Bitmap.CompressFormat.JPEG to JPEG_QUALITY
            "image/webp" -> (if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP) to 100
            else -> Bitmap.CompressFormat.PNG to 100
        }
        return write(bmp, format, quality, dir)
    }

    private fun cutSvg(file: File, w: Int, h: Int, part: Rect, dir: File, outline: List<Pt>): ImageData? {
        val whole = ImageDecoder.decodeSampledFile(file.path, SVG_SIDE, SVG_SIDE) ?: return null
        val kx = whole.width.toDouble() / w
        val ky = whole.height.toDouble() / h
        val l = (part.left * kx).toInt()
        val t = (part.top * ky).toInt()
        // The decoder keeps the whole one, so what is cut and recycled is a copy.
        val bmp = Bitmap.createBitmap((part.w * kx).toInt().coerceIn(1, whole.width - l), (part.h * ky).toInt().coerceIn(1, whole.height - t), Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawBitmap(whole, -l.toFloat(), -t.toFloat(), null)
        return write(cutTo(bmp, part, outline), Bitmap.CompressFormat.PNG, 100, dir)
    }

    /** [bmp], which shows [part] of a picture, cleared outside [outline], both in the picture's pixels. */
    private fun cutTo(bmp: Bitmap, part: Rect, outline: List<Pt>): Bitmap {
        val cut = if (bmp.isMutable && bmp.config == Bitmap.Config.ARGB_8888) bmp
        else bmp.copy(Bitmap.Config.ARGB_8888, true).also { bmp.recycle() }
        cut.setHasAlpha(true)
        val path = Path().apply {
            outline.forEachIndexed { i, p ->
                val x = ((p.x - part.left) * cut.width / part.w).toFloat()
                val y = ((p.y - part.top) * cut.height / part.h).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
            fillType = Path.FillType.INVERSE_WINDING
        }
        // Drawn rather than clipped, for an antialiased edge.
        Canvas(cut).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        return cut
    }

    /** [bmp] written as a new file in [dir], and recycled. */
    private fun write(bmp: Bitmap, format: Bitmap.CompressFormat, quality: Int, dir: File): ImageData {
        val out = File.createTempFile("img", null, dir)
        try {
            FileOutputStream(out).use { if (!bmp.compress(format, quality, it)) error("not written") }
            return ImageData(out, bmp.width, bmp.height)
        } catch (e: Exception) {
            out.delete()
            throw e
        } finally {
            bmp.recycle()
        }
    }

    /** For kinds the region decoder cannot read: the whole picture at [sample], then the part cut out of it. */
    private fun wholeThenCut(file: File, region: android.graphics.Rect, sample: Int): Bitmap? {
        val full = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val l = (region.left / sample).coerceIn(0, full.width - 1)
        val t = (region.top / sample).coerceIn(0, full.height - 1)
        val w = (region.width() / sample).coerceIn(1, full.width - l)
        val h = (region.height() / sample).coerceIn(1, full.height - t)
        return Bitmap.createBitmap(full, l, t, w, h).also { if (it !== full) full.recycle() }
    }

    /** An SVG keeps all its drawing; its viewBox, and its width and height with it, close in on [part]. */
    private fun cropSvg(file: File, w: Int, h: Int, part: Rect, dir: File): ImageData? {
        val text = file.readText()
        val start = Regex("<svg[\\s>]").find(text)?.range?.first ?: return null
        val end = text.indexOf('>', start).takeIf { it > start } ?: return null
        var tag = text.substring(start, end)
        val fx = part.left / w
        val fy = part.top / h
        val fw = part.w / w
        val fh = part.h / h
        val viewBox = Regex("(?<=\\s)viewBox\\s*=\\s*([\"'])([^\"']*)\\1").find(tag)
        val box = viewBox?.groupValues?.get(2)?.trim()?.split(Regex("[\\s,]+"))?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 4 }
            ?: listOf(0.0, 0.0, w.toDouble(), h.toDouble())
        val next = listOf(box[0] + box[2] * fx, box[1] + box[3] * fy, box[2] * fw, box[3] * fh).joinToString(" ") { num(it) }
        tag = if (viewBox != null) tag.replaceRange(viewBox.range, "viewBox=\"$next\"") else "$tag viewBox=\"$next\""
        tag = scaled(tag, "width", fw)
        tag = scaled(tag, "height", fh)
        val out = File.createTempFile("img", null, dir)
        return try {
            out.writeText(text.substring(0, start) + tag + text.substring(end))
            val size = ImageDecoder.probeFile(out.path) ?: error("not an svg")
            ImageData(out, size.width, size.height)
        } catch (e: Exception) {
            out.delete()
            throw e
        }
    }

    /** [tag] with its [attr] length scaled by [k], its unit kept; left as it is when it has none or it is a percentage. */
    private fun scaled(tag: String, attr: String, k: Double): String {
        val m = Regex("(?<=\\s)$attr\\s*=\\s*([\"'])\\s*([0-9.+\\-eE]+)([a-z]*)\\s*\\1").find(tag) ?: return tag
        val v = m.groupValues[2].toDoubleOrNull() ?: return tag
        return tag.replaceRange(m.range, "$attr=\"${num(v * k)}${m.groupValues[3]}\"")
    }

    private fun num(v: Double): String = String.format(Locale.ROOT, "%.4f", v).trimEnd('0').trimEnd('.')
}
