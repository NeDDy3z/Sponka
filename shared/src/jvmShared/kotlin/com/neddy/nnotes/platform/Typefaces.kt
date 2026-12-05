package com.neddy.nnotes.platform

import com.neddy.nnotes.core.pal.FontFace
import java.io.File

/** android.graphics.Typeface on Android, a Skia typeface on desktop. */
expect class Typeface {
    fun isBold(): Boolean
    fun isItalic(): Boolean
}

/** The system face for one of the generic [FontFace] tokens, or null for any other face. */
internal expect fun genericTypeface(face: FontFace, bold: Boolean, italic: Boolean): Typeface?

/** The bundled font at [path], at weight [wght] on its variation axis when given; null when it cannot be read. */
internal expect fun assetTypeface(context: PlatformContext, path: String, wght: Int? = null): Typeface?

internal expect fun fileTypeface(file: File): Typeface?

/** Whether every probe character of [tf] is as wide as the others. */
internal expect fun looksMonospace(tf: Typeface): Boolean

/** A one-file font as a Compose family; Compose synthesizes its bold and italic. */
expect fun composeFontFamily(file: java.io.File): androidx.compose.ui.text.font.FontFamily

/** [typeface] as a Compose family. */
expect fun composeFontFamily(typeface: Typeface): androidx.compose.ui.text.font.FontFamily
