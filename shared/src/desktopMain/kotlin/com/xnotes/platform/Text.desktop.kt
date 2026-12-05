package com.xnotes.platform

import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Rgba
import com.xnotes.core.pal.BoxTextHost
import com.xnotes.core.pal.FontSpec
import com.xnotes.core.pal.LineMetrics
import com.xnotes.core.pal.TextFlags
import com.xnotes.core.pal.TextMeasurer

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
