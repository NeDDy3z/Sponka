package com.neddy.nnotes.platform

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

/** The relocated PDFBox finds its own resources (fonts, glyph lists) under the new package. */
class PdfBoxTest {
    @Test fun writesAndReadsText() {
        val bytes = ByteArrayOutputStream()
        PDDocument().use { doc ->
            val page = PDPage().also(doc::addPage)
            PDPageContentStream(doc, page).use {
                it.beginText()
                it.setFont(PDType1Font.HELVETICA, 12f)
                it.newLineAtOffset(50f, 700f)
                it.showText("Sponka")
                it.endText()
            }
            doc.save(bytes)
        }
        PDDocument.load(bytes.toByteArray()).use {
            assertEquals("Sponka", PDFTextStripper().getText(it).trim())
        }
    }
}
