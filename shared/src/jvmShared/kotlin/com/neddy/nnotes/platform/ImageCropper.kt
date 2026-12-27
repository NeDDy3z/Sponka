package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.ImageData
import java.io.File
import java.util.Locale

/**
 * Writes a picture again as just part of itself, in a new file, keeping its kind: a JPEG stays a
 * JPEG, a PNG or WebP stays lossless, and an SVG keeps its drawing behind a narrower viewBox.
 */
object ImageCropper {

    /** The part [part] (whole pixels of its [w] by [h]) of the picture in [file], as a new file in [dir]; null when it failed. IO. */
    fun crop(file: File, w: Int, h: Int, part: Rect, dir: File): ImageData? = runCatching {
        if (part.w < 1.0 || part.h < 1.0) return@runCatching null
        if (ImageDecoder.isVector(file.path)) cropSvg(file, w, h, part, dir) else cropRasterFile(file, part, dir)
    }.getOrNull()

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

/** A crop's longest side and pixel count at most; a bigger part is read at a power-of-two reduction. */
internal const val CROP_MAX_SIDE = 8192
internal const val CROP_MAX_PIXELS = 48_000_000L

/** The JPEG quality a cropped photo is saved at. */
internal const val CROP_JPEG_QUALITY = 95

/** The raster part [part] of the picture in [file], written in its own kind as a new file in [dir]. */
internal expect fun cropRasterFile(file: File, part: Rect, dir: File): ImageData?

/** Whether [image] is a GIF that moves, which a crop must leave whole. */
internal expect fun isAnimatedGif(image: ImageData): Boolean
