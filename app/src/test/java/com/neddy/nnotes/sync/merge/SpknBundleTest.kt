package com.neddy.nnotes.sync.merge

import com.neddy.nnotes.core.FakeImageCodec
import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Bookmark
import com.neddy.nnotes.core.model.Document
import com.neddy.nnotes.core.model.ImageData
import com.neddy.nnotes.core.model.ImageItem
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolConfig
import com.neddy.nnotes.format.DocumentCodec
import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.LayerStack
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class SpknBundleTest {
    private val codec = DocumentCodec(FakeImageCodec(), FakeTextMeasurer())

    private fun encode(doc: Document): ByteArray = ByteArrayOutputStream().also { codec.write(doc, it) }.toByteArray()

    private fun decode(bytes: ByteArray, withPdf: Boolean = false): Document =
        codec.read(
            ByteArrayInputStream(bytes),
            pdfDir = if (withPdf) Files.createTempDirectory("merge-pdf").toFile() else null,
            imageDir = Files.createTempDirectory("merge-img").toFile(),
        )

    private fun stroke(x: Double) = Stroke(
        Tool.PEN, ToolConfig(2.0, false, 0.4, 0.6, Rgba(0, 0, 0, 255)),
        mutableListOf(Sample(x, 10.0, 0.5), Sample(x + 5, 20.0, 0.5)),
    )

    private fun image(vararg bytes: Byte): ImageItem {
        val f = File.createTempFile("img", null).apply { writeBytes(bytes); deleteOnExit() }
        return ImageItem(ImageData(f, 8, 8), Rect(0.0, 0.0, 8.0, 8.0))
    }

    private fun page(vararg xs: Double) = Page(100.0, 100.0).apply { xs.forEach { items.add(stroke(it)) } }

    /** A note of [n] pages, each with one stroke at its own x so the pages differ. */
    private fun note(n: Int) = Document(dpi = 150).apply { repeat(n) { pages.add(page(it * 10.0)) } }

    private fun temp(bytes: ByteArray) = File.createTempFile("note", ".xnote").apply { writeBytes(bytes); deleteOnExit() }

    private fun fingerprints(bytes: ByteArray) = SpknBundle.fingerprintsOf(temp(bytes))!!

    private class Merged(val bytes: ByteArray, val fingerprints: SpknBundle.Fingerprints, val clashedPages: List<Int>)

    private fun merge(basePages: List<String>, baseDoc: String, local: ByteArray, remote: ByteArray): Merged? {
        val out = File.createTempFile("merged", ".xnote").apply { deleteOnExit() }
        val m = SpknBundle.merge(basePages, baseDoc, temp(local), temp(remote), out) as? SpknBundle.Merged ?: return null
        return Merged(out.readBytes(), m.fingerprints, m.clashedPages)
    }

    @Test fun unchangedPagesKeepTheirFingerprintThroughALoadAndSave() {
        val doc = note(3)
        doc.pages[1].items.add(image(1, 2, 3))
        val first = encode(doc)
        val second = encode(decode(first))
        assertEquals(fingerprints(first).pages, fingerprints(second).pages)
        assertEquals(fingerprints(first).doc, fingerprints(second).doc)
    }

    @Test fun convertingANoteOrSwitchingLayersIsNoChangeToSync() {
        val old = note(2).apply { displayName = "a.xnote" }
        val new = note(2).apply { displayName = "a.spkn" }
        assertEquals(fingerprints(encode(old)).doc, fingerprints(encode(new)).doc)
        new.layers.restore(LayerStack(listOf(Layer(0), Layer(1))))
        val layered = fingerprints(encode(new)).doc
        assertNotEquals(fingerprints(encode(old)).doc, layered)
        new.layers.active = 0
        assertEquals(layered, fingerprints(encode(new)).doc)
    }

    private fun layered(vararg layers: Layer) = note(3).apply { this.layers.restore(LayerStack(layers.toList())) }

    @Test fun aLayerDeletedHereComesBackWhenTheOtherDeviceDrewOnIt() {
        val base = encode(layered(Layer(0), Layer(1, "Harmony"), Layer(2)))
        val baseF = fingerprints(base)
        val deleted = encode(decode(base).apply { layers.restore(LayerStack(listOf(Layer(0), Layer(2)))) })
        val drawn = encode(decode(base).apply { pages[2].items.add(stroke(50.0).also { it.layer = 1 }) })
        for ((local, remote) in listOf(deleted to drawn, drawn to deleted)) {
            val doc = decode(merge(baseF.pages, baseF.doc, local, remote)!!.bytes)
            assertEquals(listOf(0, 1, 2), doc.layers.layers.map { it.id })
            assertEquals("Harmony", doc.layers.byId(1)!!.name)
            assertEquals(1, doc.pages[2].items.last().layer)
        }
    }

    @Test fun layersDeletedOnOneDeviceStayGoneWhenNothingIsOnThem() {
        val base = encode(layered(Layer(0), Layer(1)))
        val baseF = fingerprints(base)
        val local = decode(base).apply { layers.restore(LayerStack(listOf(Layer(0)))) }
        val remote = decode(base).apply { pages[2].items.add(stroke(50.0)) }
        val doc = decode(merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!.bytes)
        assertEquals(listOf(Layer(0)), doc.layers.layers.toList())
        assertEquals(2, doc.pages[2].items.size)
    }

    @Test fun hidingALayerOnAPageMergesWithDrawingOnAnother() {
        val base = encode(layered(Layer(0), Layer(1)))
        val baseF = fingerprints(base)
        val local = decode(base).apply { pages[0].hiddenLayers = setOf(1) }
        val remote = decode(base).apply { pages[2].items.add(stroke(50.0).also { it.layer = 1 }) }
        val doc = decode(merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!.bytes)
        assertEquals(setOf(1), doc.pages[0].hiddenLayers)
        assertEquals(1, doc.pages[2].items.last().layer)
    }

    @Test fun layersChangedOnBothDevicesAreLeftToAConflictCopy() {
        val base = encode(layered(Layer(0)))
        val baseF = fingerprints(base)
        val local = decode(base).apply { layers.restore(LayerStack(listOf(Layer(0), Layer(1, "Harmony")))) }
        val remote = decode(base).apply { layers.restore(LayerStack(listOf(Layer(0), Layer(1, "Doublings")))) }
        assertNull(merge(baseF.pages, baseF.doc, encode(local), encode(remote)))
    }

    @Test fun anImageAddedEarlierDoesNotChangeLaterPages() {
        val doc = note(3)
        doc.pages[2].items.add(image(7, 7))
        val before = fingerprints(encode(doc))
        doc.pages[0].items.add(image(9, 9, 9))
        val after = fingerprints(encode(doc))
        assertNotEquals(before.pages[0], after.pages[0])
        assertEquals(before.pages[1], after.pages[1])
        assertEquals(before.pages[2], after.pages[2])
    }

    @Test fun editsOnDifferentPagesAreMerged() {
        val base = encode(note(3))
        val baseF = fingerprints(base)
        val local = decode(base).apply { pages[0].items.add(stroke(50.0)) }
        val remote = decode(base).apply { pages[2].items.add(image(4, 5, 6)) }
        val merged = merge(baseF.pages, baseF.doc, encode(local), encode(remote))
        assertNotNull(merged)
        assertEquals(emptyList<Int>(), merged!!.clashedPages)
        assertEquals(fingerprints(merged.bytes).pages, merged.fingerprints.pages)
        assertEquals(fingerprints(merged.bytes).doc, merged.fingerprints.doc)
        val doc = decode(merged.bytes)
        assertEquals(3, doc.pages.size)
        assertEquals(2, doc.pages[0].items.size)
        assertEquals(1, doc.pages[1].items.size)
        val img = doc.pages[2].items.filterIsInstance<ImageItem>().single()
        assertArrayEquals(byteArrayOf(4, 5, 6), img.image.file.readBytes())
    }

    @Test fun aNoteWithALargePdfMergesAndKeepsThePdf() {
        val pdf = File.createTempFile("src", ".pdf").apply { writeBytes(ByteArray(3 * 1024 * 1024) { (it % 251).toByte() }); deleteOnExit() }
        val base = encode(note(2).apply { pdfFile = pdf; pages.forEachIndexed { i, p -> p.pdfPage = i } })
        val baseF = fingerprints(base)
        val local = decode(base, withPdf = true).apply { pages[0].items.add(stroke(50.0)) }
        val remote = decode(base, withPdf = true).apply { pages[1].items.add(stroke(60.0)) }
        val doc = decode(merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!.bytes, withPdf = true)
        assertEquals(listOf(2, 2), doc.pages.map { it.items.size })
        assertEquals(listOf(0, 1), doc.pages.map { it.pdfPage })
        assertArrayEquals(pdf.readBytes(), doc.pdfFile!!.readBytes())
    }

    @Test fun imagesFromBothSidesSurviveTheMerge() {
        val base = encode(note(2))
        val baseF = fingerprints(base)
        val local = decode(base).apply { pages[0].items.add(image(1)) }
        val remote = decode(base).apply { pages[1].items.add(image(2)) }
        val doc = decode(merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!.bytes)
        assertArrayEquals(byteArrayOf(1), doc.pages[0].items.filterIsInstance<ImageItem>().single().image.file.readBytes())
        assertArrayEquals(byteArrayOf(2), doc.pages[1].items.filterIsInstance<ImageItem>().single().image.file.readBytes())
    }

    @Test fun aPageChangedOnBothSidesKeepsThisSideAndIsReported() {
        val base = encode(note(2))
        val baseF = fingerprints(base)
        val local = decode(base).apply { pages[0].items.add(stroke(60.0)); pages[1].items.add(stroke(65.0)) }
        val remote = decode(base).apply { pages[0].items.add(stroke(70.0)) }
        val merged = merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!
        assertEquals(listOf(1), merged.clashedPages)
        val doc = decode(merged.bytes)
        assertEquals(2, doc.pages.size)
        assertEquals(60.0, (doc.pages[0].items[1] as Stroke).samples[0].x, 0.01)
        assertEquals(65.0, (doc.pages[1].items[1] as Stroke).samples[0].x, 0.01)
    }

    @Test fun pagesAddedOnBothSidesAreAllKept() {
        val base = encode(note(2))
        val baseF = fingerprints(base)
        val local = decode(base).apply { pages.add(0, page(500.0)) }
        val remote = decode(base).apply { pages.add(page(600.0)) }
        val doc = decode(merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!.bytes)
        assertEquals(listOf(500.0, 0.0, 10.0, 600.0), doc.pages.map { (it.items[0] as Stroke).samples[0].x })
    }

    @Test fun aPageDeletedOnOneSideAndUntouchedOnTheOtherIsDeleted() {
        val base = encode(note(3))
        val baseF = fingerprints(base)
        val local = decode(base).apply { pages.removeAt(1) }
        val remote = decode(base).apply { pages[2].items.add(stroke(80.0)) }
        val doc = decode(merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!.bytes)
        assertEquals(2, doc.pages.size)
        assertEquals(2, doc.pages[1].items.size)
    }

    /** Deletes page [index] the way the editor does with the note's trash on. */
    private fun Document.trash(index: Int) {
        val page = pages[index]
        com.neddy.nnotes.core.history.DeletePage(this, page, index, com.neddy.nnotes.core.model.DeletedPage(page, 1000L + index, index)).redo()
    }

    private fun xOf(page: Page) = (page.items[0] as Stroke).samples[0].x

    @Test fun aPageInTheTrashMergesWithEditsToOtherPages() {
        val base = encode(note(3).apply { pages[1].items.add(image(1, 1)) })
        val baseF = fingerprints(base)
        val local = decode(base).apply { trash(1) }
        val remote = decode(base).apply { pages[2].items.add(image(2)); pages.add(page(600.0)) }
        val merged = merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!
        assertEquals(emptyList<Int>(), merged.clashedPages)
        val doc = decode(merged.bytes)
        assertEquals(listOf(0.0, 20.0, 600.0), doc.pages.map(::xOf))
        assertArrayEquals(byteArrayOf(2), doc.pages[1].items.filterIsInstance<ImageItem>().single().image.file.readBytes())
        val gone = doc.deletedPages.single()
        assertEquals(1, gone.index)
        assertArrayEquals(byteArrayOf(1, 1), gone.page.items.filterIsInstance<ImageItem>().single().image.file.readBytes())
    }

    @Test fun anEditToAPageTheOtherSideTrashedIsKept() {
        val base = encode(note(3))
        val baseF = fingerprints(base)
        val local = decode(base).apply { trash(1) }
        val remote = decode(base).apply { pages[1].items.add(stroke(80.0)) }
        val doc = decode(merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!.bytes)
        assertEquals(listOf(1, 2, 1), doc.pages.map { it.items.size })
        assertEquals(10.0, xOf(doc.deletedPages.single().page), 0.01)
    }

    @Test fun differentPagesTrashedOnBothSidesBothWaitInTheTrash() {
        val base = encode(note(2))
        val baseF = fingerprints(base)
        val local = decode(base).apply { trash(0) }
        val remote = decode(base).apply { trash(1) }
        val doc = decode(merge(baseF.pages, baseF.doc, encode(local), encode(remote))!!.bytes)
        assertEquals(1, doc.pages.size) // a blank one: neither side kept a page the other did
        assertEquals(setOf(0.0, 10.0), doc.deletedPages.map { xOf(it.page) }.toSet())
    }

    @Test fun bookmarksMakeItFallBack() {
        val base = encode(note(2))
        val baseF = fingerprints(base)
        val local = decode(base).apply { pages[0].items.add(stroke(50.0)); bookmarks.add(Bookmark(1, "B")) }
        val remote = decode(base).apply { pages[1].items.add(stroke(60.0)) }
        val out = File.createTempFile("merged", ".xnote").apply { deleteOnExit() }
        val outcome = SpknBundle.merge(baseF.pages, baseF.doc, temp(encode(local)), temp(encode(remote)), out)
        assertEquals(com.neddy.nnotes.sync.SyncConflict.Reason.BOOKMARKS, (outcome as SpknBundle.Refused).reason)
    }

    @Test fun somethingThatIsNotANoteDoesNotParse() {
        assertNull(SpknBundle.fingerprintsOf(temp(byteArrayOf(1, 2, 3))))
    }
}
