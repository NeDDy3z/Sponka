package com.neddy.nnotes.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentKindTest {

    @Test fun aNameIsTheKindItsExtensionSays() {
        assertEquals(DocumentKind.NOTE, DocumentKind.ofName("Lecture 3.xnote"))
        assertEquals(DocumentKind.CANVAS, DocumentKind.ofName("Board.XCANVAS"))
        assertEquals(DocumentKind.PDF, DocumentKind.ofName("Lecture 3.pdf"))
        assertEquals(DocumentKind.PDF, DocumentKind.ofName("scan.PDF"))
        assertNull(DocumentKind.ofName("photo.png"))
        assertNull(DocumentKind.ofName("pdf"))
    }

    @Test fun aPdfIsADocumentTheExplorerLists() {
        assertTrue(DocumentKind.isDocument("Lecture 3.pdf"))
        assertFalse(DocumentKind.isDocument("Lecture 3.pdf.bak"))
    }

    @Test fun theExtensionComesOffAndGoesOnOnce() {
        assertEquals("Lecture 3", DocumentKind.stripSuffix("Lecture 3.pdf"))
        assertEquals("Lecture 3.pdf", DocumentKind.withSuffix("Lecture 3", DocumentKind.PDF))
        assertEquals("Lecture 3.pdf", DocumentKind.withSuffix("Lecture 3.pdf", DocumentKind.PDF))
        // A PDF renamed with a note's extension typed in still ends up a PDF.
        assertEquals("Lecture 3.pdf", DocumentKind.withSuffix(DocumentKind.stripSuffix("Lecture 3.xnote"), DocumentKind.PDF))
    }

    @Test fun oldExtensionsStillReadAsTheirKindAndNewOnesAreWritten() {
        assertEquals(DocumentKind.NOTE, DocumentKind.ofName("Lecture 3.spkn"))
        assertEquals(DocumentKind.CANVAS, DocumentKind.ofName("Board.SPKC"))
        assertTrue(DocumentKind.isLegacy("Lecture 3.xnote"))
        assertFalse(DocumentKind.isLegacy("Lecture 3.spkn"))
        assertFalse(DocumentKind.isLegacy("Lecture 3.pdf"))
        assertEquals("Board", DocumentKind.stripSuffix("Board.xcanvas"))
        assertEquals("Board", DocumentKind.stripSuffix("Board.spkc"))
        assertEquals("Lecture 3.spkn", DocumentKind.withSuffix("Lecture 3", DocumentKind.NOTE))
        assertEquals("Lecture 3.spkn", DocumentKind.withSuffix("Lecture 3.xnote", DocumentKind.NOTE))
        assertEquals(".spkn", DocumentKind.NOTE.suffixOf("a.spkn"))
        assertEquals(".xnote", DocumentKind.NOTE.suffixOf("a.XNOTE"))
        assertNull(DocumentKind.NOTE.suffixOf("a.xcanvas"))
    }
}
