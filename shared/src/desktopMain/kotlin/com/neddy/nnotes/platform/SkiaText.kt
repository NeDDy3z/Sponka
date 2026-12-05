package com.neddy.nnotes.platform

import com.neddy.nnotes.core.pal.FontSpec
import com.neddy.nnotes.core.pal.HAlign
import com.neddy.nnotes.core.pal.TextFlags
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.paragraph.Alignment
import org.jetbrains.skia.paragraph.FontCollection
import org.jetbrains.skia.paragraph.Paragraph
import org.jetbrains.skia.paragraph.ParagraphBuilder
import org.jetbrains.skia.paragraph.ParagraphStyle
import org.jetbrains.skia.paragraph.TextStyle

/** The desktop twin of AndroidText: one layout for measuring and drawing, at 150 DPI page pixels. */
object SkiaText {
    const val POINTS_TO_PX = com.neddy.nnotes.platform.POINTS_TO_PX

    private val fonts = FontCollection().setDefaultFontManager(FontMgr.default)

    /** A Skia font for single runs, with the catalog's faked bold and slant. */
    fun font(spec: FontSpec): Font {
        val r = FontCatalog.resolve(spec.face, spec.bold, spec.italic)
        return Font(r.typeface.skia, (spec.pointSize * POINTS_TO_PX).toFloat()).apply {
            isEmboldened = r.fakeBold
            if (r.fakeItalic) skewX = -0.25f
        }
    }

    // shortcut: fake bold and slant are not applied to wrapped paragraphs, only to single runs.
    fun layout(text: String, widthPx: Int, spec: FontSpec, argb: Int = 0xFF000000.toInt(), flags: TextFlags = TextFlags()): Paragraph {
        val style = TextStyle()
            .setTypeface(FontCatalog.resolve(spec.face, spec.bold, spec.italic).typeface.skia)
            .setFontSize((spec.pointSize * POINTS_TO_PX).toFloat())
            .setColor(argb)
        val para = ParagraphStyle().apply {
            alignment = when {
                !flags.alignLeft || flags.hAlign == HAlign.CENTER -> Alignment.CENTER
                flags.hAlign == HAlign.RIGHT -> Alignment.RIGHT
                else -> Alignment.LEFT
            }
            textStyle = style
        }
        return ParagraphBuilder(para, fonts).addText(text).build().layout(widthPx.coerceAtLeast(1).toFloat())
    }

    fun blockHeight(text: String, widthPx: Int, spec: FontSpec): Double = layout(text, widthPx, spec).height.toDouble()

    fun lineHeight(spec: FontSpec): Double = font(spec).metrics.let { (it.descent - it.ascent).toDouble() }
}
