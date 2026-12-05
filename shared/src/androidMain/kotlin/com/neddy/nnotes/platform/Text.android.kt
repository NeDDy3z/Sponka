package com.neddy.nnotes.platform

import android.text.StaticLayout
import com.neddy.nnotes.core.pal.FontSpec
import com.neddy.nnotes.core.pal.TextFlags

actual typealias SystemTextMeasurer = AndroidTextMeasurer

actual fun layoutText(text: String, widthPx: Int, font: FontSpec, flags: TextFlags): TextLines =
    StaticLines(AndroidText.layout(text, widthPx, AndroidText.textPaint(font), flags))

private class StaticLines(private val l: StaticLayout) : TextLines {
    override val lineCount get() = l.lineCount
    override val height get() = l.height
    override fun lineStart(line: Int) = l.getLineStart(line)
    override fun lineEnd(line: Int) = l.getLineEnd(line)
    override fun lineForOffset(offset: Int) = l.getLineForOffset(offset)
    override fun horizontal(offset: Int) = l.getPrimaryHorizontal(offset)
    override fun lineRight(line: Int) = l.getLineRight(line)
    override fun lineTop(line: Int) = l.getLineTop(line)
    override fun lineBottom(line: Int) = l.getLineBottom(line)
    override fun lineBaseline(line: Int) = l.getLineBaseline(line)
}
