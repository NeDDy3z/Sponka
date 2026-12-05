package com.neddy.nnotes.platform

import com.neddy.nnotes.core.util.ThumbnailCacheFiles
import java.io.File
import java.io.FileOutputStream

// Notes and canvases share a bounded disk cache, invalidated by content or the rendered theme.
class NoteThumbnailCache(dir: File, maxFiles: Int = 256) {
    private val files = ThumbnailCacheFiles(dir, FORMAT, maxFiles)

    fun useTheme(theme: String): Long = files.useTheme(theme)

    fun isCurrent(generation: Long): Boolean = files.isCurrent(generation)

    fun load(uri: String, generation: Long): Bitmap? = files.load(uri, generation) { png ->
        val width = bitmapFileSize(png.path)?.width ?: 0
        decodeBitmapFile(png.path, sampleSize(width, DECODE_PX), BitmapConfig.RGB_565)
    }

    private fun sampleSize(srcPx: Int, reqPx: Int): Int {
        if (srcPx <= 0 || reqPx <= 0) return 1
        var s = 1
        while (srcPx / (s * 2) >= reqPx) s *= 2
        return s
    }

    fun store(uri: String, bitmap: Bitmap, generation: Long) = files.store(uri, generation) { png ->
        FileOutputStream(png).use { bitmap.compress(CompressFormat.PNG, 100, it) }
    }

    fun remove(uri: String) = files.remove(uri)

    fun prune(keep: Set<String>) = files.prune(keep)

    private companion object {
        const val DECODE_PX = 300
        const val FORMAT = 4
    }
}
