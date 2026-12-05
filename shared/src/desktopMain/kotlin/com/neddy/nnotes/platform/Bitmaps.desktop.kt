package com.neddy.nnotes.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.neddy.nnotes.core.pal.ImageSize
import com.neddy.nnotes.core.pal.Renderer
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import java.io.File
import java.io.OutputStream

/** A Skia raster bitmap: premultiplied N32, or alpha only for [BitmapConfig.ALPHA_8]. */
actual class Bitmap(val skia: org.jetbrains.skia.Bitmap, private val kind: BitmapConfig = BitmapConfig.ARGB_8888) {
    private var recycled = false

    actual fun getWidth(): Int = skia.width
    actual fun getHeight(): Int = skia.height
    actual fun getByteCount(): Int = skia.rowBytes * skia.height
    actual fun getConfig(): BitmapConfig? = kind
    actual fun isRecycled(): Boolean = recycled

    actual fun recycle() {
        if (recycled) return
        recycled = true
        skia.close()
    }

    actual fun hasAlpha(): Boolean = !skia.computeIsOpaque()

    actual fun eraseColor(color: Int) {
        skia.erase(color)
        skia.notifyPixelsChanged()
    }

    actual fun getPixel(x: Int, y: Int): Int = skia.getColor(x, y)

    actual fun compress(format: CompressFormat, quality: Int, stream: OutputStream): Boolean {
        val type = if (format == CompressFormat.PNG) EncodedImageFormat.PNG else EncodedImageFormat.JPEG
        val data = image().encodeToData(type, quality) ?: return false
        stream.write(data.bytes)
        return true
    }

    /** A snapshot of the pixels, for drawing or encoding. */
    fun image(): Image = Image.makeFromBitmap(skia)

    /** A canvas drawing into the pixels. */
    fun canvas(): Canvas = Canvas(skia)
}

private fun Bitmap.kindOf() = config ?: BitmapConfig.ARGB_8888

actual enum class BitmapConfig { ALPHA_8, RGB_565, ARGB_8888 }

actual enum class CompressFormat { JPEG, PNG }

actual fun createBitmap(width: Int, height: Int, config: BitmapConfig): Bitmap {
    val skia = org.jetbrains.skia.Bitmap()
    val info = when (config) {
        BitmapConfig.ALPHA_8 -> ImageInfo(width, height, ColorType.ALPHA_8, ColorAlphaType.PREMUL)
        // shortcut: 565 is kept as N32 (twice the memory), switch if thumbnail memory matters on desktop.
        else -> ImageInfo.makeN32Premul(width, height)
    }
    check(skia.allocPixels(info)) { "no memory for a ${width}x$height bitmap" }
    skia.erase(0)
    return Bitmap(skia, config)
}

actual fun Bitmap.cropped(x: Int, y: Int, width: Int, height: Int): Bitmap {
    val out = createBitmap(width, height, kindOf())
    out.canvas().drawImageRect(image(), Rect.makeXYWH(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat()),
        Rect.makeWH(width.toFloat(), height.toFloat()))
    return out
}

actual fun Bitmap.scaled(width: Int, height: Int): Bitmap {
    val out = createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), kindOf())
    out.canvas().drawImageRect(image(), Rect.makeWH(getWidth().toFloat(), getHeight().toFloat()),
        Rect.makeWH(out.width.toFloat(), out.height.toFloat()), SamplingMode.LINEAR, Paint(), true)
    return out
}

actual fun Bitmap.transformed(degrees: Int, flipX: Boolean, flipY: Boolean): Bitmap {
    val d = ((degrees % 360) + 360) % 360
    val turned = d == 90 || d == 270
    val w = if (turned) height else width
    val h = if (turned) width else height
    val out = createBitmap(w, h, kindOf())
    val c = out.canvas()
    c.translate(w / 2f, h / 2f)
    c.scale(if (flipX) -1f else 1f, if (flipY) -1f else 1f)
    c.rotate(d.toFloat())
    c.drawImageRect(image(), Rect.makeWH(width.toFloat(), height.toFloat()),
        Rect.makeXYWH(-width / 2f, -height / 2f, width.toFloat(), height.toFloat()), SamplingMode.LINEAR, Paint(), true)
    return out
}

actual fun Bitmap.asImageBitmap(): ImageBitmap = skia.asComposeImageBitmap()

actual fun Bitmap.renderer(): Renderer = SkiaRenderer(canvas())

actual fun Bitmap.drawBitmap(src: Bitmap, left: Float, top: Float) {
    canvas().drawImage(src.image(), left, top)
    skia.notifyPixelsChanged()
}

actual fun decodeBitmap(bytes: ByteArray, sample: Int, config: BitmapConfig): Bitmap? {
    val image = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
    return image.use {
        val s = sample.coerceAtLeast(1)
        val out = createBitmap((it.width / s).coerceAtLeast(1), (it.height / s).coerceAtLeast(1), config)
        out.canvas().drawImageRect(it, Rect.makeWH(it.width.toFloat(), it.height.toFloat()),
            Rect.makeWH(out.width.toFloat(), out.height.toFloat()), SamplingMode.LINEAR, Paint(), true)
        out
    }
}

actual fun decodeBitmapFile(path: String, sample: Int, config: BitmapConfig): Bitmap? =
    runCatching { File(path).readBytes() }.getOrNull()?.let { decodeBitmap(it, sample, config) }

actual fun bitmapSize(bytes: ByteArray): ImageSize? =
    runCatching { org.jetbrains.skia.Codec.makeFromData(org.jetbrains.skia.Data.makeFromBytes(bytes)) }.getOrNull()
        ?.use { ImageSize(it.width, it.height) }

actual fun bitmapFileSize(path: String): ImageSize? =
    runCatching { File(path).readBytes() }.getOrNull()?.let(::bitmapSize)
