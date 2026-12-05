package com.neddy.nnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingImportKeepTest {
    private fun keepExt(name: String, markdown: Boolean = false, title: String? = null) =
        PendingImport(ImportKind.classify(name, null), "x", "uri", name, title = title, markdown = markdown).keepExt

    @Test fun officeImageAndPdfCanBeKept() {
        assertEquals("XLSX", keepExt("sheet.xlsx"))
        assertEquals("PNG", keepExt("pic.png"))
        assertEquals("PDF", keepExt("doc.pdf"))
        assertEquals("MD", keepExt("readme.md", markdown = true))
    }

    @Test fun nativeFilesBooksAndConversionsAreNotAsked() {
        assertNull(keepExt("a.xnote"))
        assertNull(keepExt("a.xcanvas"))
        assertNull(keepExt("a.epub"))
        assertNull(keepExt("a.docx", title = "Convert to note"))
    }
}
