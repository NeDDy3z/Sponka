package com.neddy.nnotes.platform

import android.content.Context
import android.graphics.Bitmap

/** F-Droid stand-in: ML Kit is non-free, so this build cannot read pictures and never calls this. */
@Suppress("UNUSED_PARAMETER")
object TextOcr {
    suspend fun recognize(context: Context, picture: Bitmap, language: String): String = throw UnsupportedOperationException()
}
