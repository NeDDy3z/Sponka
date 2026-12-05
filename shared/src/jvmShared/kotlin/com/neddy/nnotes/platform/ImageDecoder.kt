package com.neddy.nnotes.platform

import com.neddy.nnotes.core.pal.ImageSize

/**
 * Decodes image files (rasters and SVG) only as large as their destination needs, with bounded
 * caches for what is drawn every frame. Safe to call from any thread.
 */
expect object ImageDecoder {
    /** Native pixel size of the image at [path], or null if unreadable. */
    fun probeFile(path: String): ImageSize?

    /** The clockwise quarter turn (0, 90, 180 or 270) a camera's EXIF data asks for the picture at [path]. */
    fun exifTurn(path: String): Int

    /** The image at [path] for a [maxWidth] x [maxHeight] box (aspect kept), or null. */
    fun decodeSampledFile(path: String, maxWidth: Int, maxHeight: Int): Bitmap?

    /** [decodeSampledFile] from the cache; never recycle it. */
    fun cachedSampledFile(path: String, maxWidth: Int, maxHeight: Int): Bitmap?

    /** Drops the decoded and parsed images. */
    fun trim()

    /** True when [path] holds a vector (SVG) source. */
    fun isVector(path: String): Boolean

    /** [bitmap] covers the fraction ([u0], [v0]) to ([u1], [v1]) of the vector document's box. */
    class VectorSlice(bitmap: Bitmap, u0: Double, v0: Double, u1: Double, v1: Double) {
        val bitmap: Bitmap
        val u0: Double
        val v0: Double
        val u1: Double
        val v1: Double
    }

    /** Rasterizes the asked fraction of the vector at [path], for a [devW] x [devH] box for the whole document. */
    fun renderVectorSlice(path: String, u0: Double, v0: Double, u1: Double, v1: Double, devW: Int, devH: Int): VectorSlice?
}

/** Largest power-of-two sample step that keeps the decode at or above the box; top level for JVM tests. */
internal fun sampleSize(w: Int, h: Int, reqW: Int, reqH: Int): Int {
    var ss = 1
    while (w / (ss * 2) >= reqW && h / (ss * 2) >= reqH) ss *= 2
    return ss
}

/** The MIME type of a PNG, JPEG or WebP file by its leading bytes, or null for anything else. */
internal fun imageMime(file: java.io.File): String? {
    val b = runCatching { file.inputStream().use { it.readNBytes(12) } }.getOrNull() ?: return null
    fun at(i: Int, vararg v: Int) = b.size >= i + v.size && v.indices.all { b[i + it].toInt() and 0xFF == v[it] }
    return when {
        at(0, 0x89, 0x50, 0x4E, 0x47) -> "image/png"
        at(0, 0xFF, 0xD8, 0xFF) -> "image/jpeg"
        at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp"
        else -> null
    }
}
