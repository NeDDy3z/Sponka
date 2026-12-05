package com.neddy.nnotes.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.neddy.nnotes.core.pal.ImageSize
import com.neddy.nnotes.core.pal.Renderer
import androidx.compose.ui.graphics.nativeCanvas
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ColorMatrix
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

actual fun Bitmap.colorFiltered(m: FloatArray): Bitmap {
    // Skia takes the offsets in 0..1, Android in 0..255.
    val sk = m.copyOf().also { for (i in 4 until 20 step 5) it[i] /= 255f }
    val out = createBitmap(width, height)
    out.canvas().drawImage(image(), 0f, 0f, Paint().apply { colorFilter = ColorFilter.makeMatrix(ColorMatrix(sk)) })
    return out
}

actual fun Bitmap.copyRect(src: Bitmap, left: Int, top: Int, right: Int, bottom: Int) {
    val r = Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
    canvas().drawImageRect(src.image(), r, r, SamplingMode.DEFAULT, Paint().apply { blendMode = org.jetbrains.skia.BlendMode.SRC }, true)
}

actual fun androidx.compose.ui.graphics.Canvas.renderer(): Renderer = SkiaRenderer(nativeCanvas)

internal actual fun pdfiumRender(
    doc: Long, index: Int, turn: Int, bitmap: Bitmap, fullW: Int, fullH: Int, left: Int, top: Int,
    lifetime: CancelToken, token: CancelToken?,
): Boolean {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = java.nio.ByteBuffer.allocateDirect(w * h * 4)
    if (!PdfiumNative.nativeRenderBuffer(doc, index, turn, pixels, w, h, w * 4, fullW, fullH, left, top, lifetime, token)) return false
    val bytes = ByteArray(w * h * 4).also { pixels.get(it) }
    val info = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
    bitmap.canvas().writePixels(org.jetbrains.skia.Bitmap().apply { installPixels(info, bytes, w * 4) }, 0, 0)
    bitmap.skia.notifyPixelsChanged()
    return true
}

actual fun alphaBitmap(width: Int, height: Int, alpha: ByteArray): Bitmap {
    val skia = org.jetbrains.skia.Bitmap()
    check(skia.installPixels(ImageInfo(width, height, ColorType.ALPHA_8, ColorAlphaType.PREMUL), alpha.copyOf(), width))
    return Bitmap(skia, BitmapConfig.ALPHA_8)
}

actual fun Renderer.drawMask(mask: Bitmap, dest: com.neddy.nnotes.core.geometry.Rect, argb: Int) =
    (this as SkiaRenderer).drawMask(mask, dest, argb)

actual fun losslessImage(doc: com.tom_roush.pdfbox.pdmodel.PDDocument, bmp: Bitmap): com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject {
    val png = java.io.ByteArrayOutputStream().also { bmp.compress(CompressFormat.PNG, 100, it) }.toByteArray()
    return com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(png)))
}
