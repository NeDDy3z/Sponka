package com.neddy.nnotes.platform

import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.BoxTextHost
import com.neddy.nnotes.core.pal.FontSpec
import com.neddy.nnotes.core.pal.TextFlags
import com.neddy.nnotes.core.pal.TextMeasurer

/** points -> page pixels at 150 DPI (1pt = 1/72 inch). */
const val POINTS_TO_PX = 150f / 72f

/** Measures text with the same layout pipeline the platform's renderer draws with. */
expect class SystemTextMeasurer() : TextMeasurer, BoxTextHost {
    /** The colour text following the theme takes in a box, installed by the editor. */
    var autoTextColor: () -> Rgba?
}

/** Wrapped text laid out as the platform draws it, so hit tests and PDF text land on the screen's glyphs. */
interface TextLines {
    val lineCount: Int
    val height: Int
    fun lineStart(line: Int): Int
    fun lineEnd(line: Int): Int
    fun lineForOffset(offset: Int): Int

    /** Where the caret before [offset] sits, from the layout's left edge. */
    fun horizontal(offset: Int): Float
    fun lineRight(line: Int): Float
    fun lineTop(line: Int): Int
    fun lineBottom(line: Int): Int
    fun lineBaseline(line: Int): Int
}

expect fun layoutText(text: String, widthPx: Int, font: FontSpec, flags: TextFlags = TextFlags()): TextLines
