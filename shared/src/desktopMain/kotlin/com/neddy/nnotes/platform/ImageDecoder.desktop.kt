package com.neddy.nnotes.platform

import com.neddy.nnotes.core.pal.ImageSize
import com.neddy.nnotes.core.util.Svg
import org.jetbrains.skia.Data
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGLengthContext
import java.io.File

actual object ImageDecoder {
    private const val CACHE_BYTES = 128L shl 20
    private const val RASTER_CAP_PX = 4096

    private val bitmaps = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        var bytes = 0L
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>): Boolean {
            if (bytes <= CACHE_BYTES) return false
            bytes -= eldest.value.byteCount
            return true
        }
    }
    private val vectors = HashMap<String, Boolean>()

    actual fun probeFile(path: String): ImageSize? =
        if (isVector(path)) svg(path)?.let(::svgSize) else bitmapFileSize(path)

    // shortcut: EXIF orientation is not read on desktop, photos from cameras may show turned.
    actual fun exifTurn(path: String): Int = 0

    actual fun decodeSampledFile(path: String, maxWidth: Int, maxHeight: Int): Bitmap? {
        val mw = maxWidth.coerceAtLeast(1)
        val mh = maxHeight.coerceAtLeast(1)
        if (isVector(path)) return renderSvg(path, mw, mh)
        val size = bitmapFileSize(path) ?: return null
        val bmp = decodeBitmapFile(path, sampleSize(size.width, size.height, mw, mh)) ?: return null
        val scale = minOf(mw.toDouble() / bmp.width, mh.toDouble() / bmp.height, 1.0)
        if (scale >= 1.0) return bmp
        return bmp.scaled((bmp.width * scale).toInt(), (bmp.height * scale).toInt()).also { bmp.recycle() }
    }

    actual fun cachedSampledFile(path: String, maxWidth: Int, maxHeight: Int): Bitmap? {
        val mw = maxWidth.coerceAtLeast(1)
        val mh = maxHeight.coerceAtLeast(1)
        if (isVector(path)) return renderSvg(path, mw, mh)
        val size = bitmapFileSize(path) ?: return null
        val ss = sampleSize(size.width, size.height, mw, mh)
        val key = "$path@$ss"
        synchronized(bitmaps) { bitmaps[key]?.let { return it } }
        var bmp = decodeBitmapFile(path, ss) ?: return null
        if (bmp.width > RASTER_CAP_PX || bmp.height > RASTER_CAP_PX) {
            val s = RASTER_CAP_PX.toDouble() / maxOf(bmp.width, bmp.height)
            bmp = bmp.scaled((bmp.width * s).toInt(), (bmp.height * s).toInt())
        }
        synchronized(bitmaps) {
            bitmaps[key] = bmp
            bitmaps.bytes += bmp.byteCount
        }
        return bmp
    }

    actual fun trim() {
        synchronized(bitmaps) {
            bitmaps.clear()
            bitmaps.bytes = 0
        }
    }

    actual fun isVector(path: String): Boolean =
        synchronized(vectors) { vectors.getOrPut(path) { Svg.isSvgFile(File(path)) } }

    actual class VectorSlice actual constructor(
        actual val bitmap: Bitmap,
        actual val u0: Double,
        actual val v0: Double,
        actual val u1: Double,
        actual val v1: Double,
    )

    // shortcut: the whole document is rasterized at the asked size (capped), not just the slice; fine
    // for ordinary SVGs, slow for huge ones at deep zoom.
    actual fun renderVectorSlice(path: String, u0: Double, v0: Double, u1: Double, v1: Double, devW: Int, devH: Int): VectorSlice? {
        val bmp = renderSvg(path, devW.coerceIn(1, RASTER_CAP_PX), devH.coerceIn(1, RASTER_CAP_PX)) ?: return null
        return VectorSlice(bmp, 0.0, 0.0, 1.0, 1.0)
    }

    private fun svg(path: String): SVGDOM? = runCatching { SVGDOM(Data.makeFromBytes(File(path).readBytes())) }.getOrNull()

    private fun svgSize(dom: SVGDOM): ImageSize? {
        val box = dom.root?.viewBox
        val size = dom.root?.getIntrinsicSize(SVGLengthContext(100f, 100f))
        val w = size?.x?.takeIf { it > 0f } ?: box?.width ?: return null
        val h = size?.y?.takeIf { it > 0f } ?: box?.height ?: return null
        return ImageSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
    }

    private fun renderSvg(path: String, w: Int, h: Int): Bitmap? {
        val key = "$path#svg@${w}x$h"
        synchronized(bitmaps) { bitmaps[key]?.let { return it } }
        val dom = svg(path) ?: return null
        val size = svgSize(dom) ?: return null
        val out = createBitmap(w, h)
        // Laid out at its own size, then stretched to the bitmap, as Android draws it.
        val canvas = out.canvas().apply { scale(w.toFloat() / size.width, h.toFloat() / size.height) }
        dom.setContainerSize(size.width.toFloat(), size.height.toFloat())
        dom.render(canvas)
        synchronized(bitmaps) {
            bitmaps[key] = out
            bitmaps.bytes += out.byteCount
        }
        return out
    }
}
