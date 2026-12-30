package com.neddy.nnotes.platform

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** Printed text in a picture, read on the device by the ML Kit model Play Services keeps. */
object TextOcr {
    // shortcut: ML Kit reads no Cyrillic, Greek, Arabic, Hebrew or Thai print, swap the engine if users ask for those.
    suspend fun recognize(context: Context, picture: Bitmap, language: String): String {
        val options = when (language) {
            "ja" -> JapaneseTextRecognizerOptions.Builder().build()
            "ko" -> KoreanTextRecognizerOptions.Builder().build()
            else -> TextRecognizerOptions.DEFAULT_OPTIONS
        }
        return TextRecognition.getClient(options).use { client ->
            PlayModules.ensure(context, client)
            client.process(InputImage.fromBitmap(picture, 0)).awaitResult().text
        }
    }
}
