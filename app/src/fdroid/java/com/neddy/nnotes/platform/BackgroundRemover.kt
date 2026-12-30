package com.neddy.nnotes.platform

import android.content.Context
import android.graphics.Bitmap
import com.neddy.nnotes.core.model.BackgroundCut

/** F-Droid stand-in: ML Kit is non-free, so this build clears the plain colour around the corners instead. */
@Suppress("UNUSED_PARAMETER")
object BackgroundRemover {
    private const val TOLERANCE = 38

    suspend fun mask(context: Context, picture: Bitmap): ByteArray {
        val w = picture.width
        val h = picture.height
        val pixels = IntArray(w * h).also { picture.getPixels(it, 0, w, 0, 0, w, h) }
        return BackgroundCut.clear(pixels, w, h, listOf(0, w - 1, w * (h - 1), w * h - 1), TOLERANCE, BackgroundCut.whole(w * h))
    }
}
