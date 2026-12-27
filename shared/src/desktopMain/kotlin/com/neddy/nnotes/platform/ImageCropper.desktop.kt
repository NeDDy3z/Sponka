package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.ImageData
import java.io.File

internal actual fun cropRasterFile(file: File, part: Rect, dir: File): ImageData? {
    val l0 = part.left.toInt()
    val t0 = part.top.toInt()
    val w0 = part.right.toInt() - l0
    val h0 = part.bottom.toInt() - t0
    var sample = 1
    while (maxOf(w0, h0) / sample > CROP_MAX_SIDE || w0.toLong() * h0 / (sample.toLong() * sample) > CROP_MAX_PIXELS) sample *= 2
    val full = decodeBitmapFile(file.path, sample) ?: return null
    val l = (l0 / sample).coerceIn(0, full.width - 1)
    val t = (t0 / sample).coerceIn(0, full.height - 1)
    val bmp = full.cropped(l, t, (w0 / sample).coerceIn(1, full.width - l), (h0 / sample).coerceIn(1, full.height - t))
    if (bmp !== full) full.recycle()
    // shortcut: WebP and HEIF crops are written as PNG; Skia's encoders cover only what CompressFormat lists.
    val (format, quality) = if (imageMime(file) == "image/jpeg") CompressFormat.JPEG to CROP_JPEG_QUALITY else CompressFormat.PNG to 100
    val out = File.createTempFile("img", null, dir)
    try {
        out.outputStream().use { if (!bmp.compress(format, quality, it)) error("not written") }
        return ImageData(out, bmp.width, bmp.height)
    } catch (e: Exception) {
        out.delete()
        throw e
    } finally {
        bmp.recycle()
    }
}

// shortcut: any GIF counts as moving, so a still one is not cropped to a new file either; count its frames if that matters.
internal actual fun isAnimatedGif(image: ImageData): Boolean = imageMime(image.file) == "image/gif"
