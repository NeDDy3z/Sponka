package com.neddy.nnotes.platform

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.FontSpec
import com.neddy.nnotes.core.pdf.PdfNumbers
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.PathFillMode
import org.jetbrains.skia.PathVerb
import org.jetbrains.skia.TextLine

/**
 * Real, selectable text for PDF export from Skia's own outlines: each word is shaped as Skia
 * draws it on screen and goes in as one glyph that reads back as the word.
 *
 * shortcut: one glyph per word rather than per cluster, so files grow with distinct words, and
 * colour emoji come out blank; share clusters like the Android writer if export size matters.
 */
internal actual class PdfText actual constructor(private val doc: PDDocument) {

    actual class Glyph actual constructor(actual val font: Type3Font, actual val code: Int, actual val width: Double)

    actual class Run actual constructor(actual val glyphs: List<Glyph>, actual val offsets: DoubleArray)

    private val faces = HashMap<String, Face>()
    private val glyphs = HashMap<String, Glyph>()

    actual fun shape(text: String, font: FontSpec): Run {
        val skFont = SkiaText.font(font)
        val sizePx = skFont.size.toDouble()
        val face = faceFor(font, skFont)
        val out = ArrayList<Glyph>()
        val offsets = ArrayList<Double>()
        var x = 0.0
        var i = 0
        while (i < text.length) {
            var j = i
            val blank = text[i].isWhitespace()
            while (j < text.length && text[j].isWhitespace() == blank) j++
            val part = text.substring(i, j)
            val line = TextLine.make(part, skFont)
            val width = line.width.toDouble()
            val k = 1000.0 / sizePx
            val key = "${PdfNumbers.format(sizePx, 2)}\u0000$part"
            out += glyphs.getOrPut(face.key + '\u0000' + key) {
                face.add(if (blank) GlyphDef(part, width * k, doubleArrayOf(0.0, 0.0, 0.0, 0.0), "", image = null) else wordGlyph(part, line, skFont, k, width))
            }
            offsets += x
            x += width
            i = j
        }
        return Run(out, offsets.toDoubleArray())
    }

    private fun wordGlyph(word: String, line: TextLine, font: org.jetbrains.skia.Font, k: Double, widthPx: Double): GlyphDef {
        val all = PathBuilder()
        val paths = font.getPaths(line.glyphs)
        val positions = line.positions
        for (g in paths.indices) paths[g]?.let { all.addPath(it, positions[2 * g], positions[2 * g + 1]) }
        val path = all.detach()
        if (path.isEmpty) return GlyphDef(word, widthPx * k, doubleArrayOf(0.0, 0.0, 0.0, 0.0), "", image = null)
        val body = StringBuilder(256)
        append(body, path, k)
        body.append(if (path.fillMode == PathFillMode.EVEN_ODD) "f*\n" else "f\n")
        val b = path.bounds
        return GlyphDef(word, widthPx * k, doubleArrayOf(b.left * k, -b.bottom * k, b.right * k, -b.top * k), body.toString(), image = null)
    }

    actual fun markGlyph(key: String, text: String, width: Double, bbox: DoubleArray, body: () -> String): Glyph {
        val face = faces.getOrPut(MARKS) { Face(MARKS, "Marks", MARK_ASCENT, MARK_DESCENT) }
        return glyphs.getOrPut(face.key + "\u0000m\u0000" + key) { face.add(GlyphDef(text, width, bbox, body(), image = null)) }
    }

    actual fun formulaGlyph(latex: String, sizePt: Double, color: Rgba, display: Boolean): Glyph? {
        val box = MathRendering.measure(latex, sizePt, display) ?: return null
        val sizePx = sizePt * POINTS_TO_PX
        val face = faces.getOrPut(MATHS) { Face(MATHS, "Math", MARK_ASCENT, MARK_DESCENT) }
        val key = "$display ${PdfNumbers.format(sizePx, 2)} ${color.toArgb()} $latex"
        return glyphs.getOrPut(face.key + "\u0000f\u0000" + key) {
            val text = if (display) "\$\$$latex\$\$" else "\$$latex\$"
            val k = 1000.0 / sizePx
            val bmp = MathRendering.formulaBitmap(latex, sizePt, color, display)?.first
            val def = if (bmp == null) {
                GlyphDef(text, box.width * k, doubleArrayOf(0.0, 0.0, 0.0, 0.0), "", image = null)
            } else {
                val body = StringBuilder("q ")
                PdfNumbers.append(body, box.width * k, 2)
                body.append(" 0 0 ")
                PdfNumbers.append(body, box.height * k, 2)
                body.append(" 0 ")
                PdfNumbers.append(body, -box.descent * k, 2)
                body.append(" cm /").append(PDF_TEXT_IMAGE_NAME).append(" Do Q\n")
                GlyphDef(text, box.width * k, null, body.toString(), losslessImage(doc, bmp))
            }
            face.add(def)
        }
    }

    actual fun finish() {
        for (face in faces.values) for (font in face.fonts) font.finish(doc)
    }

    private fun faceFor(spec: FontSpec, font: org.jetbrains.skia.Font): Face = faces.getOrPut("${spec.face.id}\u0000${spec.bold}\u0000${spec.italic}") {
        val m = font.metrics
        val k = 1000.0 / font.size
        val style = when {
            spec.bold && spec.italic -> "BoldItalic"
            spec.bold -> "Bold"
            spec.italic -> "Italic"
            else -> "Regular"
        }
        val family = FontCatalog.label(spec.face).filter { it.isLetterOrDigit() }.ifEmpty { "Font" }
        Face("${spec.face.id}\u0000${spec.bold}\u0000${spec.italic}", "$family-$style", -m.ascent * k, m.descent * k)
    }

    /** One style's glyphs, spread over as many 255-glyph fonts as it needs. */
    private class Face(val key: String, private val name: String, private val ascent: Double, private val descent: Double) {
        val fonts = mutableListOf<Type3Font>()

        fun add(def: GlyphDef): Glyph {
            var font = fonts.lastOrNull()
            if (font == null || font.isFull) {
                font = Type3Font(if (fonts.isEmpty()) name else "${name}_${fonts.size + 1}", ascent, descent)
                fonts += font
            }
            return Glyph(font, font.add(def), def.width)
        }
    }

    private companion object {
        const val MARKS = "\u0000marks"
        const val MATHS = "\u0000maths"
        const val MARK_ASCENT = 800.0
        const val MARK_DESCENT = 200.0

        /** [path] as PDF path operators, scaled by [k] with y turned up; quads and conics go in as cubics. */
        fun append(sb: StringBuilder, path: Path, k: Double) {
            fun pt(x: Float, y: Float) {
                PdfNumbers.append(sb, x * k, 1)
                sb.append(' ')
                PdfNumbers.append(sb, -y * k, 1)
                sb.append(' ')
            }
            for (seg in path) {
                val s = seg ?: continue
                when (s.verb) {
                    PathVerb.MOVE -> { pt(s.p0!!.x, s.p0!!.y); sb.append("m\n") }
                    PathVerb.LINE -> { pt(s.p1!!.x, s.p1!!.y); sb.append("l\n") }
                    // shortcut: a conic is taken as its quad, close enough for glyph arcs; split it if a font shows the error.
                    PathVerb.QUAD, PathVerb.CONIC -> {
                        val c1x = s.p0!!.x + 2f / 3f * (s.p1!!.x - s.p0!!.x)
                        val c1y = s.p0!!.y + 2f / 3f * (s.p1!!.y - s.p0!!.y)
                        val c2x = s.p2!!.x + 2f / 3f * (s.p1!!.x - s.p2!!.x)
                        val c2y = s.p2!!.y + 2f / 3f * (s.p1!!.y - s.p2!!.y)
                        pt(c1x, c1y); pt(c2x, c2y); pt(s.p2!!.x, s.p2!!.y); sb.append("c\n")
                    }
                    PathVerb.CUBIC -> { pt(s.p1!!.x, s.p1!!.y); pt(s.p2!!.x, s.p2!!.y); pt(s.p3!!.x, s.p3!!.y); sb.append("c\n") }
                    PathVerb.CLOSE -> sb.append("h\n")
                    else -> Unit
                }
            }
        }
    }
}
