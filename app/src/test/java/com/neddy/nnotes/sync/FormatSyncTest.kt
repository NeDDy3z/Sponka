package com.neddy.nnotes.sync

import com.neddy.nnotes.core.FakeImageCodec
import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.model.Document
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolConfig
import com.neddy.nnotes.format.DocumentCodec
import com.neddy.nnotes.sync.merge.SpknBundle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Whole sync runs between devices, over a cloud and folders in memory, while notes change from .xnote to .spkn. */
class FormatSyncTest {
    private class Cloud : CloudStorage {
        class Item(override val id: String, override val name: String, override val lastModified: Long, val bytes: ByteArray) : CloudStorage.RemoteFile {
            override val size get() = bytes.size.toLong()
            override val hash: String? = null
        }

        val files = LinkedHashMap<String, Item>()
        var failUploads = false
        var failTrash = false
        var beforeUpload: () -> Unit = {}
        private var next = 0

        fun put(name: String, bytes: ByteArray) {
            files.values.removeAll { it.name == name }
            next++
            files["id$next"] = Item("id$next", name, next.toLong(), bytes)
        }

        fun names() = files.values.map { it.name }.sorted()
        fun bytes(name: String) = files.values.single { it.name == name }.bytes

        override fun list(folderId: String) = CloudStorage.Listing(emptyList(), files.values.toList())
        override fun createFolder(parentId: String, name: String) = error("no folders here")
        override fun ensureFolderPath(parentId: String, segments: List<String>) = "sidecar"
        override fun upload(parentId: String, name: String, file: File, lastModified: Long, replacing: CloudStorage.RemoteFile?, onlyIfNew: Boolean): CloudStorage.Uploaded {
            if (failUploads) throw IOException("offline")
            if (parentId != "root") return CloudStorage.Uploaded("side", 0)
            beforeUpload()
            if (onlyIfNew && files.values.any { it.name == name }) throw IOException("changed")
            if (replacing != null && replacing.id !in files) throw IOException("changed")
            put(name, file.readBytes())
            return CloudStorage.Uploaded("id$next", next.toLong())
        }

        override fun download(file: CloudStorage.RemoteFile, to: File) = to.writeBytes(files.getValue(file.id).bytes)
        override fun trashFile(id: String) {
            if (failTrash) throw IOException("offline")
            files.remove(id)
        }
        override fun trashFolder(id: String) = Unit
        override fun hash(file: File) = error("no hashes here")
    }

    private class Device(private val cloud: Cloud) : LocalFiles {
        class Local(val bytes: ByteArray, val modified: Long)

        val files = LinkedHashMap<String, Local>()
        val state = SyncState()
        val open = HashSet<String>()
        val renamed = ArrayList<String>()
        private var clock = 1000L

        fun save(name: String, bytes: ByteArray) { files[name] = Local(bytes, ++clock) }
        fun convert(name: String) { rename(name, name.replace(".xnote", ".spkn").replace(".xcanvas", ".spkc")) }
        fun names() = files.keys.filterNot { it.startsWith(".xnote/") }.sorted()

        fun sync(up: Boolean = true, down: Boolean = true, first: String? = null): SyncEngine.Summary {
            var waiting = first
            return SyncEngine(this, cloud, "root", up, down, takePriority = { waiting.also { waiting = null } }, onConverted = { m -> renamed += m.map { it.newName } }).sync(state)
        }

        override val tmpDir: File = Files.createTempDirectory("sync").toFile()
        override val deviceName = "Tablet"
        override fun listTree() = LocalNoteStore.LocalTree(files.keys.map { entryAt(it)!! }, emptySet())
        override fun entryAt(path: String) = files[path]?.let { LocalNoteStore.LocalEntry(path, path, it.bytes.size.toLong(), it.modified) }
        override fun modifiedOf(uri: String) = files[uri]?.modified ?: 0L
        override fun copyTo(uri: String, to: File) = files[uri]?.let { to.writeBytes(it.bytes) } != null
        override fun fingerprintsOf(uri: String) = File.createTempFile("note", null).let { f -> f.writeBytes(files.getValue(uri).bytes); SpknBundle.fingerprintsOf(f).also { f.delete() } }
        override fun writeNote(path: String, from: File) = path.also { save(it, from.readBytes()) }
        // As some providers do, a rename touches the file's time.
        override fun rename(uri: String, name: String) = name.also { save(it, files.remove(uri)!!.bytes) }
        override fun delete(path: String) = files.remove(path) != null
        override fun ensureDir(path: String) = true
        override fun deleteDirIfEmpty(path: String) = false
        override fun isOpen(uri: String) = uri in open
        override fun withPdf(uri: String, block: () -> Unit) = true.also { block() }
    }

    private val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    /** A note with one stroke per page, at the given places. */
    private fun note(vararg xs: Double, name: String = "a.xnote"): ByteArray {
        val doc = Document(dpi = 150).apply { displayName = name }
        for (x in xs) doc.pages.add(Page(100.0, 100.0).apply { items.add(Stroke(Tool.PEN, ToolConfig(2.0, false, 0.4, 0.6, Rgba(0, 0, 0, 255)), mutableListOf(Sample(x, 10.0, 0.5), Sample(x + 5, 20.0, 0.5)))) })
        return ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()
    }

    private fun pages(bytes: ByteArray) = File.createTempFile("note", null).let { f -> f.writeBytes(bytes); SpknBundle.fingerprintsOf(f)!!.pages.also { f.delete() } }

    private val cloud = Cloud()
    private val a = Device(cloud)
    private val b = Device(cloud)

    /** Both devices and the cloud hold the same a.xnote. */
    private fun shared(bytes: ByteArray = note(1.0, 2.0)): ByteArray {
        a.save("a.xnote", bytes)
        a.sync()
        b.sync()
        assertEquals(listOf("a.xnote"), b.names())
        return bytes
    }

    private fun settled(vararg names: String) {
        for (device in listOf(a, b, a, b)) assertEquals(emptyList<String>(), device.sync().errors)
        assertEquals(names.toList(), cloud.names())
        assertEquals(names.toList(), a.names())
        assertEquals(names.toList(), b.names())
        for (n in names) { assertArrayEquals(cloud.bytes(n), a.files.getValue(n).bytes); assertArrayEquals(cloud.bytes(n), b.files.getValue(n).bytes) }
    }

    @Test fun aConvertedNoteReplacesTheOldOneEverywhere() {
        val bytes = shared()
        a.convert("a.xnote")
        val s = a.sync()
        assertEquals(0, s.conflicts)
        assertEquals(listOf("a.spkn"), cloud.names())
        b.sync()
        assertEquals(listOf("a.spkn"), b.renamed)
        settled("a.spkn")
        assertArrayEquals(bytes, b.files.getValue("a.spkn").bytes)
    }

    @Test fun aFailedUploadLeavesTheOldFileInTheCloud() {
        shared()
        a.convert("a.xnote")
        cloud.failUploads = true
        assertTrue(a.sync().errors.isNotEmpty())
        assertEquals(listOf("a.xnote"), cloud.names())
        assertEquals(listOf("a.spkn"), a.names())
        b.sync()
        assertEquals(listOf("a.xnote"), b.names())
        cloud.failUploads = false
        settled("a.spkn")
    }

    @Test fun aTrashThatFailsIsFinishedLaterWithoutACopy() {
        shared()
        a.convert("a.xnote")
        cloud.failTrash = true
        a.sync()
        assertEquals(listOf("a.spkn", "a.xnote"), cloud.names())
        cloud.failTrash = false
        a.sync()
        settled("a.spkn")
    }

    @Test fun anEditElsewhereBeforeTheConversionSyncedComesAlong() {
        shared()
        val edited = note(1.0, 2.0, 3.0)
        b.save("a.xnote", edited)
        b.sync()
        a.convert("a.xnote")
        settled("a.spkn")
        assertArrayEquals(edited, a.files.getValue("a.spkn").bytes)
    }

    @Test fun editsOnBothSidesOfAConversionAreMerged() {
        shared()
        b.save("a.xnote", note(1.0, 9.0))
        b.sync()
        a.convert("a.xnote")
        a.save("a.spkn", note(8.0, 2.0, name = "a.spkn"))
        settled("a.spkn")
        assertEquals(pages(note(8.0, 9.0)), pages(cloud.bytes("a.spkn")))
    }

    @Test fun aLocalEditMeetsANoteConvertedElsewhere() {
        shared()
        a.convert("a.xnote")
        a.save("a.spkn", note(8.0, 2.0, name = "a.spkn"))
        a.sync()
        b.save("a.xnote", note(1.0, 9.0))
        settled("a.spkn")
        assertEquals(pages(note(8.0, 9.0)), pages(cloud.bytes("a.spkn")))
    }

    @Test fun convertingOnBothDevicesIsNoConflict() {
        shared()
        a.convert("a.xnote")
        b.convert("a.xnote")
        assertEquals(0, a.sync().conflicts + b.sync().conflicts)
        settled("a.spkn")
    }

    @Test fun convertedOnBothWithoutABaselineStillMatches() {
        val bytes = note(1.0)
        a.save("a.spkn", bytes)
        cloud.put("a.xnote", bytes)
        b.save("a.xnote", bytes)
        assertEquals(0, a.sync().conflicts + b.sync().conflicts)
        settled("a.spkn")
    }

    @Test fun anOldAppSendingItsEditAgainBecomesACopy() {
        shared()
        a.convert("a.xnote")
        settled("a.spkn")
        cloud.put("a.xnote", note(5.0, 6.0))
        assertEquals(1, a.sync().conflicts)
        assertEquals(2, a.names().size)
        assertTrue(a.names().any { SyncConflict.isCopy(it) && it.endsWith(".spkn") })
        a.sync()
        b.sync()
        assertEquals(a.names(), cloud.names())
        assertEquals(a.names(), b.names())
        assertEquals(0, a.sync().conflicts + b.sync().conflicts)
    }

    @Test fun anOldAppSendingTheSameNoteAgainIsDropped() {
        val bytes = shared()
        a.convert("a.xnote")
        settled("a.spkn")
        // Saved since in the new format, so only the content is the same.
        a.save("a.spkn", note(1.0, 2.0, name = "a.spkn"))
        a.sync()
        cloud.put("a.xnote", bytes)
        assertEquals(0, a.sync().conflicts)
        settled("a.spkn")
    }

    @Test fun anOpenNoteIsRenamedOnlyAfterItCloses() {
        shared()
        a.convert("a.xnote")
        a.sync()
        b.open.add("a.xnote")
        b.sync()
        assertEquals(listOf("a.xnote"), b.names())
        assertEquals(listOf("a.spkn"), cloud.names())
        b.open.clear()
        settled("a.spkn")
    }

    @Test fun aJustClosedNoteWaitsForTheFullPassToBePaired() {
        shared()
        a.convert("a.xnote")
        a.sync()
        b.save("a.xnote", note(1.0, 9.0))
        b.sync(first = "a.xnote")
        settled("a.spkn")
        a.save("b.xnote", note(1.0))
        settled("a.spkn", "b.xnote")
        a.convert("b.xnote")
        a.sync(first = "b.spkn")
        settled("a.spkn", "b.spkn")
    }

    @Test fun oneWaySyncNeitherDeletesNorDuplicates() {
        shared()
        a.convert("a.xnote")
        repeat(2) { a.sync(up = false) }
        assertEquals(listOf("a.xnote"), cloud.names())
        assertEquals(listOf("a.spkn"), a.names())
        a.sync()
        repeat(2) { b.sync(down = false) }
        assertEquals(listOf("a.xnote"), b.names())
        assertEquals(listOf("a.spkn"), cloud.names())
        settled("a.spkn")
    }

    @Test fun twoNotesThatOnlyShareANameStayTwo() {
        a.save("a.xnote", note(1.0))
        a.save("a.spkn", note(2.0, name = "a.spkn"))
        a.sync()
        settled("a.spkn", "a.xnote")
        a.files.remove("a.xnote")
        settled("a.spkn")
    }

    @Test fun aNoteDeletedElsewhereWhileConvertedHereIsKept() {
        shared()
        b.save("other.spkn", note(3.0))
        b.files.remove("a.xnote")
        b.sync()
        a.convert("a.xnote")
        settled("a.spkn", "other.spkn")
    }

    @Test fun aConversionThatLandsFirstIsNotOverwritten() {
        shared()
        a.convert("a.xnote")
        a.save("a.spkn", note(8.0, 2.0, name = "a.spkn"))
        val theirs = note(1.0, 9.0, name = "a.spkn")
        cloud.beforeUpload = { cloud.beforeUpload = {}; cloud.put("a.spkn", theirs) }
        a.sync()
        assertArrayEquals(theirs, cloud.bytes("a.spkn"))
        settled("a.spkn")
        assertEquals(pages(note(8.0, 9.0)), pages(cloud.bytes("a.spkn")))
    }

    @Test fun canvasesArePairedToo() {
        a.save("c.xcanvas", byteArrayOf(1, 2, 3))
        a.sync(); b.sync()
        a.convert("c.xcanvas")
        settled("c.spkc")
    }
}
