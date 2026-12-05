package com.neddy.nnotes.platform

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.ui.graphics.nativeCanvas
import android.graphics.Matrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap as composeImageBitmap
import com.neddy.nnotes.core.pal.ImageSize
import com.neddy.nnotes.core.pal.Renderer

actual typealias Bitmap = android.graphics.Bitmap

actual typealias BitmapConfig = android.graphics.Bitmap.Config

actual typealias CompressFormat = android.graphics.Bitmap.CompressFormat

actual fun createBitmap(width: Int, height: Int, config: BitmapConfig): Bitmap = Bitmap.createBitmap(width, height, config)

actual fun Bitmap.cropped(x: Int, y: Int, width: Int, height: Int): Bitmap = Bitmap.createBitmap(this, x, y, width, height)

actual fun Bitmap.scaled(width: Int, height: Int): Bitmap = Bitmap.createScaledBitmap(this, width, height, true)

actual fun Bitmap.transformed(degrees: Int, flipX: Boolean, flipY: Boolean): Bitmap {
    val m = Matrix().apply {
        postRotate(degrees.toFloat())
        postScale(if (flipX) -1f else 1f, if (flipY) -1f else 1f)
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, m, true)
}

actual fun Bitmap.asImageBitmap(): ImageBitmap = composeImageBitmap()

actual fun Bitmap.renderer(): Renderer = AndroidRenderer(Canvas(this))

actual fun Bitmap.drawBitmap(src: Bitmap, left: Float, top: Float) = Canvas(this).drawBitmap(src, left, top, null)

private fun options(sample: Int, config: BitmapConfig) =
    BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = config }

actual fun decodeBitmap(bytes: ByteArray, sample: Int, config: BitmapConfig): Bitmap? =
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options(sample, config))

actual fun decodeBitmapFile(path: String, sample: Int, config: BitmapConfig): Bitmap? =
    BitmapFactory.decodeFile(path, options(sample, config))

private fun BitmapFactory.Options.size() = if (outWidth > 0 && outHeight > 0) ImageSize(outWidth, outHeight) else null

actual fun bitmapSize(bytes: ByteArray): ImageSize? =
    BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }.size()

actual fun bitmapFileSize(path: String): ImageSize? =
    BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }.size()

actual fun Bitmap.colorFiltered(m: FloatArray): Bitmap {
    val out = Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
    Canvas(out).drawBitmap(this, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(m)) })
    return out
}

actual fun Bitmap.copyRect(src: Bitmap, left: Int, top: Int, right: Int, bottom: Int) {
    val rect = android.graphics.Rect(left, top, right, bottom)
    Canvas(this).drawBitmap(src, rect, rect, null)
}

actual fun androidx.compose.ui.graphics.Canvas.renderer(): Renderer = AndroidRenderer(nativeCanvas)

internal actual fun pdfiumRender(
    doc: Long, index: Int, turn: Int, bitmap: Bitmap, fullW: Int, fullH: Int, left: Int, top: Int,
    lifetime: CancelToken, token: CancelToken?,
): Boolean = PdfiumNative.nativeRender(doc, index, turn, bitmap, fullW, fullH, left, top, lifetime, token)

actual fun alphaBitmap(width: Int, height: Int, alpha: ByteArray): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ALPHA_8)
    val stride = bmp.rowBytes
    val px = if (stride == width) alpha else ByteArray(stride * height).also { for (y in 0 until height) System.arraycopy(alpha, y * width, it, y * stride, width) }
    bmp.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(px))
    return bmp
}

actual fun Renderer.drawMask(mask: Bitmap, dest: com.neddy.nnotes.core.geometry.Rect, argb: Int) = (this as AndroidRenderer).drawMask(mask, dest, argb)

actual fun losslessImage(doc: com.tom_roush.pdfbox.pdmodel.PDDocument, bmp: Bitmap): com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject =
    com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, bmp)
