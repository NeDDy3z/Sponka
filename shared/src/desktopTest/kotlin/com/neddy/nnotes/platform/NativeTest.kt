package com.neddy.nnotes.platform

import com.neddy.nnotes.res.Res
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/** The bundled JNI libraries load from the classpath and work on desktop. */
class NativeTest {
    @Test fun rendersPdfPageIntoBuffer() {
        assertTrue(PdfiumNative.loaded)
        PdfiumNative.nativeInit()
        val pdf = File.createTempFile("square", ".pdf").apply { deleteOnExit(); writeBytes(squarePdf()) }
        val out = IntArray(2)
        val doc = PdfiumNative.nativeOpen(pdf.path, out)
        assertNotEquals(0L, doc)
        assertEquals(1, out[1])
        val (w, h) = 100 to 100
        val pixels = ByteBuffer.allocateDirect(w * h * 4)
        try {
            assertTrue(PdfiumNative.nativeRenderBuffer(doc, 0, 0, pixels, w, h, w * 4, w, h, 0, 0, CancelToken(), null))
        } finally {
            PdfiumNative.nativeClose(doc)
        }
        // The black square spans (10, 10) to (60, 60) in PDF space, y up: pixel (30, 60) is inside, (90, 10) outside.
        assertEquals(0, pixels.get((60 * w + 30) * 4).toInt() and 0xFF)
        assertEquals(0xFF, pixels.get((10 * w + 90) * 4).toInt() and 0xFF)
    }

    @Test fun highlightsKotlin() = runBlocking {
        assertTrue(TreeSitterNative.loaded)
        val scm = Res.readBytes("files/scm/kotlin.scm")
        val names = TreeSitterNative.nativeCaptureNames("kotlin", scm)!!
        val spans = TreeSitterNative.nativeHighlight("kotlin", "fun main() = 42".toByteArray(), scm)!!
        assertTrue(spans.isNotEmpty())
        assertTrue(spans.toList().chunked(3).any { names[it[2]].startsWith("keyword") })
    }

    /** One 100 x 100 pt page with a black square; PDFium rebuilds the missing xref table. */
    private fun squarePdf(): ByteArray {
        val content = "0 0 0 rg 10 10 50 50 re f"
        return """%PDF-1.4
1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 100 100] /Contents 4 0 R >> endobj
4 0 obj << /Length ${content.length} >> stream
$content
endstream endobj
trailer << /Root 1 0 R >>
%%EOF
""".toByteArray()
    }
}
