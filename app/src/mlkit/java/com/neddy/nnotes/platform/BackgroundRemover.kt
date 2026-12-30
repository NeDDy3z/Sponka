package com.neddy.nnotes.platform

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions

/** Finds what a picture is of, on the device, by the ML Kit model Play Services keeps. */
object BackgroundRemover {
    /** A mask of [picture] (see [com.neddy.nnotes.core.model.BackgroundCut]) with its background clear. */
    suspend fun mask(context: Context, picture: Bitmap): ByteArray {
        val options = SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
        return SubjectSegmentation.getClient(options).use { client ->
            PlayModules.ensure(context, client)
            val sure = checkNotNull(client.process(InputImage.fromBitmap(picture, 0)).awaitResult().foregroundConfidenceMask)
            sure.rewind()
            ByteArray(picture.width * picture.height) { (sure.get() * 255).toInt().coerceIn(0, 255).toByte() }
        }
    }
}
