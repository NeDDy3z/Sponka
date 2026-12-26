package com.neddy.nnotes.platform

import com.neddy.nnotes.canvas.NoteViewOverrides
import com.neddy.nnotes.canvas.ViewOverrides
import com.neddy.nnotes.canvas.ViewingMode
import com.neddy.nnotes.core.FakeImageCodec
import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.model.Document
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.format.DocumentCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SessionStoreTest {

    private fun codec() = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())
    private fun tempDir(): File = Files.createTempDirectory("nnotes-session").toFile()
    private fun pdfDir(): File = Files.createTempDirectory("nnotes-pdfsrc").toFile()
    private fun imageDir(): File = Files.createTempDirectory("nnotes-img").toFile()

    @Test fun roundTripsDocumentIdentityAndViewState() {
        val dir = tempDir()
        val doc = Document.blank(2).apply {
            path = "content://com.android.externalstorage.documents/document/primary%3ADocs%2FNotes.xnote"
            displayName = "Notes.xnote"
            dirty = true
        }
        SessionStore(dir, codec(), pdfDir(), imageDir()).save(doc, zoom = 2.04, scrollX = 120.0, scrollY = 340.0, zoomLocked = true, viewOverrides = NoteViewOverrides(), reader = true, writeDocument = true)

        val snap = SessionStore(dir, codec(), pdfDir(), imageDir()).load()!!
        assertEquals(2, snap.document.pages.size)
        assertEquals(doc.path, snap.document.path)
        assertEquals("Notes.xnote", snap.document.displayName)
        assertTrue(snap.document.dirty)
        assertEquals(2.04, snap.zoom, 1e-9)
        assertEquals(120.0, snap.scrollX, 1e-9)
        assertEquals(340.0, snap.scrollY, 1e-9)
        assertTrue(snap.zoomLocked)
        assertTrue(snap.reader)
        assertEquals(NoteViewOverrides(), snap.viewOverrides)
    }

    @Test fun loadReturnsNullWhenNoSession() {
        assertNull(SessionStore(tempDir(), codec(), pdfDir(), imageDir()).load())
    }

    @Test fun viewStateRefreshKeepsExistingDocument() {
        val dir = tempDir()
        SessionStore(dir, codec(), pdfDir(), imageDir()).save(Document.blank(3), zoom = 1.0, scrollX = 0.0, scrollY = 0.0, zoomLocked = false, viewOverrides = NoteViewOverrides(), reader = false, writeDocument = true)
        // A metadata-only update (writeDocument = false) must not lose the document.
        SessionStore(dir, codec(), pdfDir(), imageDir()).save(Document.blank(9), zoom = 1.5, scrollX = 10.0, scrollY = 20.0, zoomLocked = false, viewOverrides = NoteViewOverrides(), reader = false, writeDocument = false)

        val snap = SessionStore(dir, codec(), pdfDir(), imageDir()).load()!!
        assertEquals(3, snap.document.pages.size) // the original document, not the 9-page one
        assertEquals(1.5, snap.zoom, 1e-9) // but the refreshed view state
    }

    @Test fun roundTripsViewOverrides() {
        val dir = tempDir()
        val vo = ViewOverrides(
            mode = ViewingMode.COVER,
            verticalScroll = false,
            contrast = 130,
            invert = 40,
            brightness = 85,
            sepia = 25,
            multiply = Rgba(200, 255, 200),
            screen = Rgba(90, 0, 30),
            keepImages = true,
            rotation = 270,
            scrollbar = true,
            freeMovement = true,
        )
        val note = NoteViewOverrides().with(dark = true, vo).with(dark = false, vo.copy(invert = null, sepia = 60, multiply = null))
        SessionStore(dir, codec(), pdfDir(), imageDir()).save(Document.blank(1), zoom = 1.0, scrollX = 0.0, scrollY = 0.0, zoomLocked = false, viewOverrides = note, reader = false, writeDocument = true)

        assertEquals(note, SessionStore(dir, codec(), pdfDir(), imageDir()).load()!!.viewOverrides)
    }
}
