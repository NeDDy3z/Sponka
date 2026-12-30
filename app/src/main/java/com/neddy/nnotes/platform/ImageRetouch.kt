package com.neddy.nnotes.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import com.neddy.nnotes.canvas.PdfColorFilter
import com.neddy.nnotes.core.model.ImageData
import java.io.File
import java.io.FileOutputStream
import kotlin.math.sqrt

/** How a picture is changed: its colours, how see-through it is, and what of it is cleared. Percentages throughout. */
data class ImageLook(
    val grey: Boolean = false,
    val invert: Boolean = false,
    val sepia: Boolean = false,
    val brightness: Int = 100,
    val contrast: Int = 100,
    val transparency: Int = 0,
) {
    fun paint(): Paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        val m = ColorMatrix(PdfColorFilter.matrix(contrast, if (invert) 100 else 0, brightness, if (sepia) 100 else 0))
        if (grey) m.preConcat(ColorMatrix().apply { setSaturation(0f) })
        colorFilter = ColorMatrixColorFilter(m)
        alpha = 255 * (100 - transparency) / 100
    }
}

object ImageRetouch {
    private const val MAX_PIXELS = 24_000_000.0
    private const val SVG_SIDE = 4096
    private const val JPEG_QUALITY = 95

    /** A mask (see [com.neddy.nnotes.core.model.BackgroundCut]) as a picture whose alpha is the mask. */
    fun maskBitmap(mask: ByteArray, w: Int, h: Int): Bitmap =
        Bitmap.createBitmap(IntArray(mask.size) { mask[it].toInt() shl 24 }, w, h, Bitmap.Config.ARGB_8888)

    /** [picture] under [mask], which is stretched over it. */
    fun masked(picture: Bitmap, mask: Bitmap): Bitmap = drawn(picture, Paint(), mask)

    /** [image] with [look] and [mask] put into it, as a new file in [dir]; null when it failed. IO. */
    fun write(image: ImageData, look: ImageLook, mask: Bitmap?, dir: File): ImageData? {
        var out: File? = null
        return runCatching {
            val path = image.file.path
            val vector = ImageDecoder.isVector(path)
            val k = if (vector) SVG_SIDE.toDouble() / maxOf(image.width, image.height)
            else sqrt(MAX_PIXELS / (image.width.toDouble() * image.height)).coerceAtMost(1.0)
            val source = ImageDecoder.decodeSampledFile(path, (image.width * k).toInt(), (image.height * k).toInt()) ?: return null
            val done = drawn(source, look.paint(), mask)
            // An SVG's picture belongs to the decoder's cache.
            if (!vector) source.recycle()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val opaque = bounds.outMimeType in setOf("image/jpeg", "image/heif", "image/heic") && mask == null && look.transparency == 0
            val file = File.createTempFile("img", null, dir).also { out = it }
            val written = FileOutputStream(file).use { done.compress(if (opaque) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, JPEG_QUALITY, it) }
            check(written)
            ImageData(file, done.width, done.height).also { done.recycle() }
        }.onFailure { out?.delete() }.getOrNull()
    }

    private fun drawn(picture: Bitmap, paint: Paint, mask: Bitmap?): Bitmap {
        val out = Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(picture, 0f, 0f, paint)
        if (mask != null) canvas.drawBitmap(mask, null, Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return out
    }
}
