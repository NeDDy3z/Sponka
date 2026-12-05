package com.neddy.nnotes.platform

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.FontSpec
import com.neddy.nnotes.core.pal.MathBox
import com.neddy.nnotes.core.pdf.PdfNumbers
import com.neddy.nnotes.core.pdf.ToUnicode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Real, selectable text for PDF export, set in Type 3 fonts built from the outlines the platform
 * draws on screen, with every glyph's ToUnicode entry written from our own strings.
 */
internal expect class PdfText(doc: PDDocument) {

    /** One glyph in one of the export's fonts: its code there and its advance in glyph units. */
    class Glyph(font: Type3Font, code: Int, width: Double) {
        val font: Type3Font
        val code: Int
        val width: Double
    }

    /** A run set as glyphs, each at its px offset from the run's origin. */
    class Run(glyphs: List<Glyph>, offsets: DoubleArray) {
        val glyphs: List<Glyph>
        val offsets: DoubleArray
    }

    /** Set [text] in [font]: the glyphs to show and where each sits, in content px from the start. */
    fun shape(text: String, font: FontSpec): Run

    /** A glyph drawing [body] (glyph space, 1000 units per em) that reads as [text]; [key] names its geometry. */
    fun markGlyph(key: String, text: String, width: Double, bbox: DoubleArray, body: () -> String): Glyph

    /** A formula as one glyph that reads as its LaTeX; null when the LaTeX does not set. */
    fun formulaGlyph(latex: String, sizePt: Double, color: Rgba, display: Boolean): Glyph?

    /** Write every font's glyph programs, widths and character map. Call once, before saving. */
    fun finish()
}

/**
 * What one glyph is before its font is written: the text it reads as, its advance and box in
 * glyph units, and the drawing after its `d0`/`d1` line. A [colored] glyph sets its own colours
 * (an image, a formula in several colours); any other takes the colour the text is shown in.
 */
internal class GlyphDef(
    val text: String,
    val width: Double,
    val bbox: DoubleArray?,
    val body: String,
    val image: PDImageXObject?,
    val colored: Boolean = image != null,
)

/**
 * One Type 3 font of the export: up to 255 glyphs under codes 1..255, glyph space at 1000 units
 * per em. The dictionary exists from the start so pages can name it in their resources; its glyph
 * programs, widths and character map are filled in by [finish], just before the file is saved.
 */
internal class Type3Font(private val name: String, private val ascent: Double, private val descent: Double) {
    private val dict = COSDictionary()
    private val differences = COSArray()
    private val defs = mutableListOf<GlyphDef>()

    val pd: PDType3Font

    init {
        dict.setItem(COSName.TYPE, COSName.FONT)
        dict.setItem(COSName.SUBTYPE, COSName.TYPE3)
        differences.add(COSInteger.ONE)
        dict.setItem(
            COSName.ENCODING,
            COSDictionary().apply {
                setItem(COSName.TYPE, COSName.ENCODING)
                setItem(COSName.DIFFERENCES, differences)
            },
        )
        dict.setItem(COSName.FONT_MATRIX, numbers(0.001, 0.0, 0.0, 0.001, 0.0, 0.0))
        dict.setItem(COSName.FONT_BBOX, numbers(0.0, 0.0, 0.0, 0.0))
        pd = PDType3Font(dict)
    }

    val isFull: Boolean get() = defs.size >= MAX_GLYPHS

    /** Add [def] and return its code. */
    fun add(def: GlyphDef): Int {
        defs += def
        return defs.size
    }

    fun finish(doc: PDDocument) {
        if (defs.isEmpty()) return
        val procs = COSDictionary()
        val widths = COSArray()
        val images = COSDictionary()
        var llx = Double.MAX_VALUE
        var lly = -descent
        var urx = -Double.MAX_VALUE
        var ury = ascent
        for ((i, def) in defs.withIndex()) {
            val code = i + 1
            val glyphName = "g$code"
            differences.add(COSName.getPDFName(glyphName))
            val proc = StringBuilder(def.body.length + 48)
            PdfNumbers.append(proc, def.width, 2)
            if (def.colored) {
                proc.append(" 0 d0\n")
                if (def.image != null) {
                    images.setItem(COSName.getPDFName("${PDF_TEXT_IMAGE_NAME}$code"), def.image)
                    proc.append(def.body.replace("/${PDF_TEXT_IMAGE_NAME} Do", "/${PDF_TEXT_IMAGE_NAME}$code Do"))
                } else {
                    proc.append(def.body)
                }
            } else {
                val b = def.bbox ?: doubleArrayOf(0.0, 0.0, 0.0, 0.0)
                proc.append(" 0")
                for (v in b) {
                    proc.append(' ')
                    PdfNumbers.append(proc, v, 1)
                }
                proc.append(" d1\n").append(def.body)
            }
            procs.setItem(glyphName, stream(doc, proc.toString()))
            widths.add(COSFloat(PdfNumbers.format(def.width, 2)))
            val b = def.bbox
            if (b != null && b[2] > b[0]) {
                llx = min(llx, b[0])
                lly = min(lly, b[1])
                urx = max(urx, b[2])
                ury = max(ury, b[3])
            } else {
                llx = min(llx, 0.0)
                urx = max(urx, def.width)
            }
        }
        val bbox = numbers(llx, lly, urx, ury)
        dict.setItem(COSName.CHAR_PROCS, procs)
        dict.setInt(COSName.FIRST_CHAR, 1)
        dict.setInt(COSName.LAST_CHAR, defs.size)
        dict.setItem(COSName.WIDTHS, widths)
        dict.setItem(COSName.FONT_BBOX, bbox)
        if (images.size() > 0) dict.setItem(COSName.RESOURCES, COSDictionary().apply { setItem(COSName.XOBJECT, images) })
        dict.setItem(COSName.TO_UNICODE, stream(doc, ToUnicode.cmap(defs.mapIndexed { i, d -> (i + 1) to d.text })))
        dict.setItem(
            COSName.FONT_DESC,
            COSDictionary().apply {
                setItem(COSName.TYPE, COSName.FONT_DESC)
                setName(COSName.FONT_NAME, name)
                setInt(COSName.FLAGS, SYMBOLIC)
                setInt(COSName.ITALIC_ANGLE, 0)
                setItem(COSName.ASCENT, COSFloat(PdfNumbers.format(ascent, 1)))
                setItem(COSName.DESCENT, COSFloat(PdfNumbers.format(-descent, 1)))
                setItem(COSName.FONT_BBOX, bbox)
            },
        )
    }

    private fun stream(doc: PDDocument, text: String): COSStream {
        val s = doc.document.createCOSStream()
        s.createOutputStream(COSName.FLATE_DECODE).use { it.write(text.toByteArray(Charsets.ISO_8859_1)) }
        return s
    }

    private fun numbers(vararg v: Double): COSArray = COSArray().apply { for (x in v) add(COSFloat(PdfNumbers.format(x, 3))) }

    companion object {
        const val MAX_GLYPHS = 255

        /** FontDescriptor flag: the glyphs fall outside the standard Latin set (true of a custom encoding). */
        private const val SYMBOLIC = 4
    }
}


/** The name a colour glyph's image goes by in its glyph program, numbered per glyph when written. */
internal const val PDF_TEXT_IMAGE_NAME = "Im"
