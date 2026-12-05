package com.neddy.nnotes.platform

import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentsTest {
    @Test fun columnsMatchThePlatform() {
        assertEquals(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        assertEquals(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        assertEquals(android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_MIME_TYPE)
        assertEquals(android.provider.DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_SIZE)
        assertEquals(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        assertEquals(android.provider.DocumentsContract.Document.COLUMN_FLAGS, DocumentsContract.Document.COLUMN_FLAGS)
        assertEquals(android.provider.DocumentsContract.Document.MIME_TYPE_DIR, DocumentsContract.Document.MIME_TYPE_DIR)
        assertEquals(android.provider.DocumentsContract.Document.FLAG_SUPPORTS_RENAME, DocumentsContract.Document.FLAG_SUPPORTS_RENAME)
        assertEquals(android.provider.OpenableColumns.DISPLAY_NAME, OpenableColumns.DISPLAY_NAME)
        assertEquals(android.provider.OpenableColumns.SIZE, OpenableColumns.SIZE)
    }
}
