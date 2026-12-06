package com.neddy.nnotes.platform

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentsTest {
    private val resolver = DesktopContentResolver

    private fun children(tree: Uri, parentId: String): List<Pair<String, String>> =
        resolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )!!.use { c -> buildList { while (c.moveToNext()) add(c.getString(0)!! to c.getString(1)!!) } }

    @Test
    fun createsRenamesMovesCopiesAndDeletesInAPickedFolder() {
        val root = Files.createTempDirectory("sponka docs ž").toFile()
        try {
            val tree = parseUri(root.toDocumentUri().toString())
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val rootDoc = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)

            val note = DocumentsContract.createDocument(resolver, rootDoc, "application/octet-stream", "Poznámka 1.xnote")
            assertNotNull(note)
            assertEquals("$rootId/Poznámka 1.xnote", DocumentsContract.getDocumentId(note!!))
            resolver.openOutputStream(note, "wt")!!.use { it.write(byteArrayOf(1, 2, 3)) }

            val folder = DocumentsContract.createDocument(resolver, rootDoc, DocumentsContract.Document.MIME_TYPE_DIR, "Sub folder")!!
            val folderId = DocumentsContract.getDocumentId(folder)
            assertEquals("$rootId/Sub folder", folderId)
            assertEquals(listOf("Poznámka 1.xnote", "Sub folder"), children(tree, rootId).map { it.second })

            val renamed = DocumentsContract.renameDocument(resolver, note, "Renamed.xnote")!!
            val moved = DocumentsContract.moveDocument(resolver, renamed, rootDoc, folder)!!
            assertEquals("$folderId/Renamed.xnote", DocumentsContract.getDocumentId(moved))
            val copied = DocumentsContract.copyDocument(resolver, moved, rootDoc)!!
            assertEquals(3, resolver.openInputStream(copied)!!.use { it.readBytes().size })

            assertTrue(DocumentsContract.deleteDocument(resolver, folder))
            assertEquals(listOf("Renamed.xnote"), children(tree, rootId).map { it.second })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun documentIdsUseForwardSlashes() {
        val id = DocumentsContract.getDocumentId(File("some", "dir").toDocumentUri())
        assertTrue(id, '\\' !in id)
    }
}
