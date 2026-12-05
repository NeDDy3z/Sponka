package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.BoxTextHost
import com.neddy.nnotes.core.pal.FontSpec
import com.neddy.nnotes.core.pal.LineMetrics
import com.neddy.nnotes.core.pal.TextFlags
import com.neddy.nnotes.core.pal.TextMeasurer

actual class SystemTextMeasurer actual constructor() : TextMeasurer, BoxTextHost {
    actual var autoTextColor: () -> Rgba? = { null }

    override fun autoColor(): Rgba? = autoTextColor()

    override fun measure(text: String, font: FontSpec, wrapWidth: Double, flags: TextFlags): Rect {
        val layout = SkiaText.layout(text.ifEmpty { " " }, wrapWidth.toInt(), font, flags = flags)
        return Rect(0.0, 0.0, wrapWidth, layout.height.toDouble())
    }

    override fun lineHeight(font: FontSpec): Double = SkiaText.lineHeight(font)

    override fun metrics(font: FontSpec): LineMetrics {
        val m = SkiaText.font(font).metrics
        return LineMetrics(ascent = -m.ascent.toDouble(), descent = m.descent.toDouble())
    }

    override fun advances(text: String, font: FontSpec): DoubleArray {
        if (text.isEmpty()) return DoubleArray(0)
        val f = SkiaText.font(font)
        // One advance per char, as Android's getTextWidths gives: a surrogate pair's second half is 0.
        val out = DoubleArray(text.length)
        var i = 0
        while (i < text.length) {
            val n = Character.charCount(text.codePointAt(i))
            out[i] = f.measureTextWidth(text.substring(i, i + n)).toDouble()
            i += n
        }
        return out
    }

    // shortcut: no glyph outlines on desktop yet, so infinite-canvas shape labels are not drawn.
    // shortcut: formulas in text boxes are not typeset on desktop until MathRendering has a Skia backend.
}

actual fun layoutText(text: String, widthPx: Int, font: FontSpec, flags: TextFlags): TextLines =
    ParagraphLines(text, SkiaText.layout(text, widthPx, font, flags = flags))

private class ParagraphLines(private val text: String, private val p: org.jetbrains.skia.paragraph.Paragraph) : TextLines {
    private val lines = p.lineMetrics

    override val lineCount get() = lines.size
    override val height get() = p.height.toInt()
    override fun lineStart(line: Int) = lines[line].startIndex
    override fun lineEnd(line: Int) = lines[line].endIncludingNewline
    override fun lineForOffset(offset: Int) =
        lines.indexOfFirst { offset < it.endIncludingNewline }.let { if (it < 0) lines.lastIndex.coerceAtLeast(0) else it }

    override fun horizontal(offset: Int): Float {
        val line = lines.getOrNull(lineForOffset(offset)) ?: return 0f
        if (offset >= line.endExcludingWhitespaces) {
            val box = p.getRectsForRange(line.startIndex, offset.coerceAtMost(text.length),
                org.jetbrains.skia.paragraph.RectHeightMode.TIGHT, org.jetbrains.skia.paragraph.RectWidthMode.TIGHT)
            return box.maxOfOrNull { it.rect.right } ?: line.left.toFloat()
        }
        val box = p.getRectsForRange(offset, offset + 1,
            org.jetbrains.skia.paragraph.RectHeightMode.TIGHT, org.jetbrains.skia.paragraph.RectWidthMode.TIGHT)
        return box.firstOrNull()?.rect?.left ?: line.left.toFloat()
    }

    override fun lineRight(line: Int) = (lines[line].left + lines[line].width).toFloat()
    override fun lineTop(line: Int) = (lines[line].baseline - lines[line].ascent).toInt()
    override fun lineBottom(line: Int) = (lines[line].baseline + lines[line].descent).toInt()
    override fun lineBaseline(line: Int) = lines[line].baseline.toInt()
}
