package com.neddy.nnotes.core.model

import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.history.EraseItems
import com.neddy.nnotes.core.history.TransferItems
import com.neddy.nnotes.core.infinite.InfiniteDocument
import com.neddy.nnotes.core.room.RoomCut
import com.neddy.nnotes.core.search.TypedTexts
import com.neddy.nnotes.core.shapes.ShapeKind
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.text.TextFlow
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Edits that used to put things on the wrong layer, out of layer order, or let hidden ones through. */
class LayerBugsTest {
    private val measurer = FakeTextMeasurer()

    private fun ink(layer: Int, from: Double = 0.0, to: Double = 10.0) =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), List(21) { Sample(5.0, from + (to - from) * it / 20.0, 1.0) }).also { it.layer = layer }

    private fun paper() = ImageItem(ImageData(java.io.File("p"), 10, 10), Rect(0.0, 0.0, 100.0, 100.0)).also { it.paper = true }

    private fun stack(n: Int = 3) = LayerStack(List(n) { Layer(it) })
    private fun page(vararg items: CanvasItem) = Page(100.0, 100.0).also { it.items.addAll(items) }

    @Test fun aPainterReadingTheLayersOutlivesAnEdit() {
        val live = stack()
        val seen = ArrayList<Int>()
        for (layer in live.layers) {
            seen += layer.id
            live.restore(stack(5))
        }
        assertEquals(listOf(0, 1, 2), seen)
        assertEquals(5, live.layers.size)
    }

    @Test fun undoingAnEraseKeepsTheOrder() {
        val (a, b, c) = listOf(ink(0), ink(1), ink(2))
        val page = page(a, b, c)
        val erase = EraseItems(listOf(page to b, page to a)).also { it.redo() }
        assertEquals(listOf<CanvasItem>(c), page.items)
        erase.undo()
        assertEquals(listOf<CanvasItem>(a, b, c), page.items)
    }

    @Test fun anItemMovedToAnotherPageStaysOnItsLayer() {
        val (a, b, c) = listOf(ink(0), ink(0), ink(2))
        val from = page(a, b)
        val to = page(c)
        val move = TransferItems(listOf(TransferItems.Transfer(from, to, a, 0.0, 0.0)), stack())
        move.redo()
        assertEquals(listOf<CanvasItem>(a, c), to.items)
        move.undo()
        assertEquals(listOf<CanvasItem>(a, b), from.items)
    }

    @Test fun insertedSpaceKeepsBothHalvesOnTheirLayer() {
        val line = ink(2, 10.0, 90.0)
        val page = page(ink(0), line)
        RoomCut.open(page, 50.0, 20.0)
        assertEquals(listOf(0, 2, 2), page.items.map { it.layer })
    }

    @Test fun insertedThingsAvoidAHiddenOrLockedLayer() {
        val s = stack()
        s.active = 2
        s.layers[2] = s.layers[2].copy(locked = true)
        val page = page(ink(0), ink(2))
        val new = ink(0)
        page.addOnLayer(s, new)
        assertEquals(1, new.layer)
        assertEquals(1, page.items.indexOf(new))
    }

    @Test fun copiesStayOnTheirLayersOnlyWithinTheirOwnNote() {
        val s = stack()
        s.active = 1
        val doc = InfiniteDocument().also { it.layers.restore(s) }
        doc.addAllOnLayer(listOf(ink(2), ink(0)), keep = true)
        assertEquals(listOf(0, 2), doc.items.map { it.layer })
        doc.addAllOnLayer(listOf(ink(2), ink(0)))
        assertEquals(listOf(0, 1, 1, 2), doc.items.map { it.layer })
    }

    @Test fun thePagesOwnPictureStaysUnderAndOutsideTheLayers() {
        val s = LayerStack(listOf(Layer(1), Layer(0, visible = false)))
        val paper = paper()
        val over = ink(1)
        assertTrue(s.shows(paper))
        assertTrue(s.inOrder(listOf(paper, over)))
        assertEquals(listOf(paper, over), s.sorted(listOf(paper, over)))
        assertEquals(1, s.insertIndex(listOf(paper), 1))
        assertEquals(1, s.bottomIndex(listOf(paper, over), 1))
        // Brought forward by hand, it is a picture like any other.
        assertEquals(listOf(over, paper), s.sorted(listOf(over, paper)))
    }

    @Test fun aDroppedFillGoesOnALayerThatTakesIt() {
        val s = stack()
        val items = listOf(ink(0), ink(1), ink(2))
        assertEquals(1 to 2, s.fillSlot(items, items[1]))
        s.layers[0] = s.layers[0].copy(visible = false)
        assertEquals(1 to 1, s.fillSlot(items, null))
        s.layers[1] = s.layers[1].copy(locked = true)
        assertEquals(2 to 2, s.fillSlot(items, items[1]))
        s.layers[2] = s.layers[2].copy(locked = true)
        assertNull(s.fillSlot(items, null))
    }

    @Test fun pastedPagesFindOrBringTheirLayers() {
        fun note(name: String?, vararg l: Layer) = Document(pages = mutableListOf(Page(100.0, 100.0)), dpi = 150).also { it.displayName = name; it.layers.restore(LayerStack(l.toList())) }
        val src = note("a.spkn", Layer(0), Layer(1, "Notes"), Layer(2, "Answers", visible = false))
        src.pages[0].items.addAll(listOf(ink(0), ink(1), ink(2)))
        val cargo = PageCargo.pack(src, listOf(0), measurer)

        val target = note("b.spkn", Layer(5, "Notes"), Layer(0))
        val items = cargo.unpack(target, null, measurer).single().items
        assertTrue(target.layers.inOrder(items))
        assertEquals(setOf("Notes", "", "Answers"), items.map { target.layers.byId(it.layer)!!.name }.toSet())
        assertEquals(1, items.count { !target.layers.shows(it) })

        // An old file cannot hold layers, so everything lands on its one.
        val old = note("b.xnote", Layer(0))
        assertEquals(listOf(0, 0, 0), cargo.unpack(old, null, measurer).single().items.map { it.layer })
        assertTrue(old.layers.isDefault)
    }

    @Test fun hiddenTextIsNotFoundAndHiddenItemsDoNotFrameACanvas() {
        val s = stack(2)
        s.layers[1] = s.layers[1].copy(visible = false)
        val box = TextItem(Pt(0.0, 0.0), 50.0, "secret", measurer = measurer).also { it.layer = 1 }
        assertEquals(0, TypedTexts.of(listOf(page(box)), TextFlow(), null, s).size)
        assertEquals(1, TypedTexts.of(listOf(page(box)), TextFlow(), null).size)

        val doc = InfiniteDocument().also { it.layers.restore(stack(2)) }
        doc.add(ShapeItem(ShapeKind.RECTANGLE, Pt(0.0, 0.0), Pt(10.0, 10.0), Rgba(0, 0, 0, 255)))
        doc.add(ShapeItem(ShapeKind.RECTANGLE, Pt(500.0, 0.0), Pt(510.0, 10.0), Rgba(0, 0, 0, 255)).also { it.layer = 1 })
        assertTrue(doc.contentBounds()!!.right > 500)
        doc.layers.restore(s)
        assertTrue(doc.contentBounds()!!.right < 50)
    }
}
