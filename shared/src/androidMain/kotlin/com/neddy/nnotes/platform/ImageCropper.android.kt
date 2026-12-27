package com.neddy.nnotes.platform

import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.ImageData
import java.io.File
import java.io.FileOutputStream

internal actual fun cropRasterFile(file: File, part: Rect, dir: File): ImageData? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val region = android.graphics.Rect(part.left.toInt(), part.top.toInt(), part.right.toInt(), part.bottom.toInt())
    var sample = 1
    while (maxOf(region.width(), region.height()) / sample > CROP_MAX_SIDE ||
        region.width().toLong() * region.height() / (sample.toLong() * sample) > CROP_MAX_PIXELS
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
    val (format, quality) = when (bounds.outMimeType) {
        "image/jpeg", "image/heif", "image/heic" -> Bitmap.CompressFormat.JPEG to CROP_JPEG_QUALITY
        "image/webp" -> (if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP) to 100
        else -> Bitmap.CompressFormat.PNG to 100
    }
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

internal actual fun isAnimatedGif(image: ImageData): Boolean = com.neddy.nnotes.canvas.AnimatedGifs.movieOf(image) != null
