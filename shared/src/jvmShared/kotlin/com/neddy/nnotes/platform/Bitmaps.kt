package com.neddy.nnotes.platform

import androidx.compose.ui.graphics.ImageBitmap
import com.neddy.nnotes.core.pal.ImageSize
import com.neddy.nnotes.core.pal.Renderer
import java.io.OutputStream

// android.graphics.Bitmap on Android, a Skia bitmap on desktop. The members are the Java
// methods, so the typealias matches them; the properties below give shared code the usual syntax.

expect class Bitmap {
    fun getWidth(): Int
    fun getHeight(): Int
    fun getByteCount(): Int
    fun getConfig(): BitmapConfig?
    fun isRecycled(): Boolean
    fun recycle()
    fun hasAlpha(): Boolean
    fun eraseColor(color: Int)
    fun getPixel(x: Int, y: Int): Int
    fun compress(format: CompressFormat, quality: Int, stream: OutputStream): Boolean
}

val Bitmap.width: Int get() = getWidth()
val Bitmap.height: Int get() = getHeight()
val Bitmap.byteCount: Int get() = getByteCount()
val Bitmap.config: BitmapConfig? get() = getConfig()
val Bitmap.isRecycled: Boolean get() = isRecycled()

/** android.graphics.Bitmap.Config. */
expect enum class BitmapConfig { ALPHA_8, RGB_565, ARGB_8888 }

/** android.graphics.Bitmap.CompressFormat. */
expect enum class CompressFormat { JPEG, PNG }

/** A new bitmap, cleared to transparent. */
expect fun createBitmap(width: Int, height: Int, config: BitmapConfig = BitmapConfig.ARGB_8888): Bitmap

/** The pixels of the rectangle at ([x], [y]), as a bitmap of their own. */
expect fun Bitmap.cropped(x: Int, y: Int, width: Int, height: Int): Bitmap

/** Resized to [width] x [height], filtered. */
expect fun Bitmap.scaled(width: Int, height: Int): Bitmap

/** Turned [degrees] clockwise (a multiple of 90) and then mirrored, filtered. */
expect fun Bitmap.transformed(degrees: Int, flipX: Boolean = false, flipY: Boolean = false): Bitmap

expect fun Bitmap.asImageBitmap(): ImageBitmap

/** A [Renderer] that draws into this bitmap. */
expect fun Bitmap.renderer(): Renderer

/** Draws [src] unscaled with its top-left at ([left], [top]). */
expect fun Bitmap.drawBitmap(src: Bitmap, left: Float, top: Float)

/** [bytes] decoded, every [sample]-th pixel each way, or null when they are no picture. */
expect fun decodeBitmap(bytes: ByteArray, sample: Int = 1, config: BitmapConfig = BitmapConfig.ARGB_8888): Bitmap?

/** The picture file at [path] decoded as [decodeBitmap] does. */
expect fun decodeBitmapFile(path: String, sample: Int = 1, config: BitmapConfig = BitmapConfig.ARGB_8888): Bitmap?

/** The pixel size of the encoded picture, without decoding its pixels. */
expect fun bitmapSize(bytes: ByteArray): ImageSize?

expect fun bitmapFileSize(path: String): ImageSize?

/** Draws [src] through the 4x5 colour matrix [m] (Android's ColorMatrix layout, offsets in 0..255) into a new bitmap. */
expect fun Bitmap.colorFiltered(m: FloatArray): Bitmap

/** Copies the pixels of [src] inside ([left], [top], [right], [bottom]) onto the same place in this bitmap. */
expect fun Bitmap.copyRect(src: Bitmap, left: Int, top: Int, right: Int, bottom: Int)

/** A [Renderer] over a Compose canvas, as a DrawScope hands it out. */
expect fun androidx.compose.ui.graphics.Canvas.renderer(): Renderer

/** Renders the part of a PDF page at ([left], [top]) of a [fullW] x [fullH] raster into [bitmap], on white. */
internal expect fun pdfiumRender(
    doc: Long, index: Int, turn: Int, bitmap: Bitmap, fullW: Int, fullH: Int, left: Int, top: Int,
    lifetime: CancelToken, token: CancelToken?,
): Boolean

/** An ALPHA_8 bitmap from [alpha], rows [width] bytes apart. */
expect fun alphaBitmap(width: Int, height: Int, alpha: ByteArray): Bitmap

/** Fills [dest] with [argb] through the alpha of [mask]. */
expect fun Renderer.drawMask(mask: Bitmap, dest: com.neddy.nnotes.core.geometry.Rect, argb: Int)

/** [bmp] as a lossless (Flate) PDF image of [doc]. */
expect fun losslessImage(doc: com.tom_roush.pdfbox.pdmodel.PDDocument, bmp: Bitmap): com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
