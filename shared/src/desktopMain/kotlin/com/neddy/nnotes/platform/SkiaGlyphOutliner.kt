package com.neddy.nnotes.platform

import com.neddy.nnotes.core.vector.GlyphOutliner
import com.neddy.nnotes.core.vector.GlyphRun
import com.neddy.nnotes.core.vector.GlyphStyle
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.PathMeasure
import org.jetbrains.skia.TextLine

actual fun systemGlyphOutliner(): GlyphOutliner = SkiaGlyphOutliner()

class SkiaGlyphOutliner : GlyphOutliner {
    @Synchronized
    override fun outline(text: String, style: GlyphStyle): GlyphRun? {
        if (text.isEmpty() || style.size <= 0.0) return null
        val font = font(style)
        val line = TextLine.make(text, font)
        val glyphs = line.glyphs
        val positions = line.positions
        val paths = font.getPaths(glyphs)
        val spacing = style.letterSpacing.toFloat()
        val all = org.jetbrains.skia.PathBuilder()
        for (i in glyphs.indices) {
            val p = paths.getOrNull(i) ?: continue
            all.addPath(p, positions[2 * i] + spacing * i, positions[2 * i + 1])
        }
        val m = PathMeasure(all.detach(), false)
        val contours = GlyphPaths.contours(object : GlyphPaths.Walk {
            override val length: Float get() = m.length
            override fun pos(d: Float, at: FloatArray): Boolean {
                val p = m.getPosition(d) ?: return false
                at[0] = p.x
                at[1] = p.y
                return true
            }
            override fun nextContour() = m.nextContour()
        }, style.size)
        return GlyphRun(contours, width(line, spacing, glyphs.size))
    }

    @Synchronized
    override fun measure(text: String, style: GlyphStyle): Double {
        if (text.isEmpty() || style.size <= 0.0) return 0.0
        val line = TextLine.make(text, font(style))
        return width(line, style.letterSpacing.toFloat(), line.glyphs.size)
    }

    private fun width(line: TextLine, spacing: Float, count: Int) = (line.width + spacing * count).toDouble()

    private fun font(style: GlyphStyle): Font {
        val face = when {
            style.bold && style.italic -> FontStyle.BOLD_ITALIC
            style.bold -> FontStyle.BOLD
            style.italic -> FontStyle.ITALIC
            else -> FontStyle.NORMAL
        }
        val tf = FontMgr.default.matchFamilyStyle(style.family ?: "sans-serif", face) ?: FontMgr.default.legacyMakeTypeface("", face)
        return Font(tf, style.size.toFloat())
    }
}
