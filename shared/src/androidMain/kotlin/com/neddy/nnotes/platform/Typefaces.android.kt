package com.neddy.nnotes.platform

import android.graphics.Paint
import com.neddy.nnotes.core.pal.FontFace
import java.io.File

actual typealias Typeface = android.graphics.Typeface

private val hand: Typeface by lazy { Typeface.create("cursive", Typeface.NORMAL) }

internal actual fun genericTypeface(face: FontFace, bold: Boolean, italic: Boolean): Typeface? {
    val family = when (face) {
        FontFace.SANS -> Typeface.SANS_SERIF
        FontFace.SERIF -> Typeface.SERIF
        FontFace.MONO -> Typeface.MONOSPACE
        FontFace.HAND -> hand
        else -> return null
    }
    val style = when {
        bold && italic -> Typeface.BOLD_ITALIC
        bold -> Typeface.BOLD
        italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }
    return Typeface.create(family, style)
}

internal actual fun assetTypeface(context: PlatformContext, path: String, wght: Int?): Typeface? {
    val am = context.applicationContext.assets
    val builder = android.graphics.Typeface.Builder(am, path)
    if (wght != null) return builder.setFontVariationSettings("'wght' $wght").build()
    return builder.build() ?: Typeface.createFromAsset(am, path)
}

internal actual fun fileTypeface(file: File): Typeface? = android.graphics.Typeface.Builder(file).build()

internal actual fun looksMonospace(tf: Typeface): Boolean {
    val paint = Paint().apply { typeface = tf; textSize = 100f }
    val widths = "ilWM. ".map { paint.measureText(it.toString()) }
    return widths.all { kotlin.math.abs(it - widths[0]) < 0.5f }
}

actual fun composeFontFamily(file: java.io.File): androidx.compose.ui.text.font.FontFamily =
    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(file))

actual fun composeFontFamily(typeface: Typeface): androidx.compose.ui.text.font.FontFamily =
    androidx.compose.ui.text.font.FontFamily(typeface)
