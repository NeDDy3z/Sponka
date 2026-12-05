package com.neddy.nnotes.platform

import com.neddy.nnotes.core.pal.FontFace
import org.jetbrains.skia.Data
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.FontVariation
import java.io.File

actual class Typeface(val skia: org.jetbrains.skia.Typeface) {
    actual fun isBold(): Boolean = skia.isBold
    actual fun isItalic(): Boolean = skia.isItalic
}

internal actual fun genericTypeface(face: FontFace, bold: Boolean, italic: Boolean): Typeface? {
    val family = when (face) {
        FontFace.SANS -> "sans-serif"
        FontFace.SERIF -> "serif"
        FontFace.MONO -> "monospace"
        FontFace.HAND -> "cursive"
        else -> return null
    }
    val style = when {
        bold && italic -> FontStyle.BOLD_ITALIC
        bold -> FontStyle.BOLD
        italic -> FontStyle.ITALIC
        else -> FontStyle.NORMAL
    }
    val tf = FontMgr.default.matchFamilyStyle(family, style) ?: FontMgr.default.legacyMakeTypeface("", style)
    return tf?.let(::Typeface)
}

internal actual fun assetTypeface(context: PlatformContext, path: String, wght: Int?): Typeface? {
    val bytes = runCatching { context.openAsset(path).use { it.readBytes() } }.getOrNull() ?: return null
    val tf = FontMgr.default.makeFromData(Data.makeFromBytes(bytes)) ?: return null
    return Typeface(if (wght == null) tf else tf.makeClone(FontVariation("wght", wght.toFloat())))
}

internal actual fun fileTypeface(file: File): Typeface? = FontMgr.default.makeFromFile(file.path)?.let(::Typeface)

internal actual fun looksMonospace(tf: Typeface): Boolean {
    val font = Font(tf.skia, 100f)
    val widths = "ilWM. ".map { font.measureTextWidth(it.toString()) }
    return widths.all { kotlin.math.abs(it - widths[0]) < 0.5f }
}

actual fun composeFontFamily(file: java.io.File): androidx.compose.ui.text.font.FontFamily =
    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.platform.Font(file))

actual fun composeFontFamily(typeface: Typeface): androidx.compose.ui.text.font.FontFamily =
    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.platform.Typeface(typeface.skia))
