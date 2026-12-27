package com.neddy.nnotes.ui

import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.history.AddItems
import com.neddy.nnotes.core.history.Command
import com.neddy.nnotes.core.history.EraseItems
import com.neddy.nnotes.core.history.History
import com.neddy.nnotes.core.history.ReorderItems
import com.neddy.nnotes.core.history.SetItemLayer
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.LayerStack
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerActionsTest {
    private val sheet = Page(100.0, 100.0)
    private val history = History()
    private var picked = emptyList<CanvasItem>()
    private val repainted = ArrayList<Set<Int>>()
    private var last: Command? = null

    private val actions = object : LayerActions() {
        override val stack = LayerStack(listOf(Layer(0), Layer(1), Layer(2)))
        override fun selected() = picked
        override fun itemsOn(layer: Int) = sheet.items.filter { it.layer == layer }
        override fun regroup(onTop: Set<CanvasItem>): List<Command> {
            val old = sheet.items.toList()
            val new = ordered(old, onTop)
            return if (new == old) emptyList() else listOf(ReorderItems(sheet, old, new).also { it.redo() })
        }
        override fun removeItemsOn(layer: Int) = itemsOn(layer).takeIf { it.isNotEmpty() }?.let { gone -> EraseItems(gone.map { sheet to it }).also { it.redo() } }
        override fun relayer(items: List<CanvasItem>, layer: Int) = SetItemLayer(items, layer).also { it.redo() }
        override val home = sheet
        override val holdsLayers = true
        override val dpi = 72
        override val paged = true
        override val measurer = FakeTextMeasurer()
        override val page = sheet
        override val pages = listOf(sheet)
        override fun pagesOf(layer: Int) = listOf(itemsOn(layer))
        override fun put(pages: List<List<CanvasItem>>, to: Int, moves: Boolean): List<Command> {
            val items = pages.flatten().onEach { it.layer = to }
            sheet.items.addAll(stack.insertIndex(sheet.items, to), items)
            return listOf(AddItems(sheet, items))
        }
        override fun commit(build: () -> Command?) { last = build()?.also(history::push) }
        override fun repaint(toggled: Set<Int>) { repainted += toggled }
        override fun touched() = Unit
    }

    private fun ink(layer: Int) = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(1.0, 2.0, 1.0))).also { it.layer = layer }
    private val items = listOf<CanvasItem>(ink(0), ink(1), ink(1), ink(2)).also { sheet.items.addAll(it) }
    private val stack get() = actions.stack

    /** Undoes the edit, checks nothing of it is left, and does it again. */
    private fun undoesCleanly(order: List<Int>) {
        history.undo()
        assertEquals(items, sheet.items)
        assertEquals(listOf(0, 1, 1, 2), sheet.items.map { it.layer })
        assertEquals(listOf(0, 1, 2), stack.layers.map { it.id })
        history.redo()
        assertEquals(order, stack.layers.map { it.id })
        assertEquals(true, stack.inOrder(sheet.items))
    }

    @Test fun mergingKeepsWhatWasAboveAbove() {
        stack.active = 2
        actions.merge(2, 0)
        assertEquals(listOf(items[0], items[3], items[1], items[2]), sheet.items)
        assertEquals(listOf(0, 0, 1, 1), sheet.items.map { it.layer })
        assertEquals(0, stack.active)
        undoesCleanly(listOf(0, 1))
    }

    @Test fun mergingUpwardsGoesUnderWhatIsThere() {
        actions.merge(0, 2)
        assertEquals(listOf(items[1], items[2], items[0], items[3]), sheet.items)
        assertEquals(listOf(1, 1, 2, 2), sheet.items.map { it.layer })
        undoesCleanly(listOf(1, 2))
    }

    @Test fun mergingIsOffWhereItWouldShowOrHideSomething() {
        assertFalse(actions.canMerge(1, 1))
        actions.setVisible(1, false)
        assertFalse(actions.canMerge(2, 1))
        assertFalse(actions.canMerge(1, 0))
        assertTrue(actions.canMerge(2, 0))
        actions.setLocked(0, true)
        assertFalse(actions.canMerge(2, 0))
    }

    @Test fun aCutLayerPastesOnceUnderItsOwnNumber() {
        actions.copyLayer(0, cut = true)
        assertEquals(listOf(1, 1, 2), sheet.items.map { it.layer })
        actions.pasteLayer(2)
        assertEquals(listOf(1, 1, 2, 0), sheet.items.map { it.layer })
        assertEquals(listOf(1, 2, 0), stack.layers.map { it.id })
        assertFalse(actions.canPasteLayer)
        history.undo()
        undoesCleanly(listOf(1, 2))
    }

    @Test fun aCopiedLayerPastesAgainAndAgain() {
        actions.copyLayer(1)
        actions.pasteLayer(0)
        actions.pasteLayer(0)
        assertEquals(listOf(0, 4, 3, 1, 2), stack.layers.map { it.id })
        assertEquals(listOf(0, 4, 4, 3, 3, 1, 1, 2), sheet.items.map { it.layer })
    }

    @Test fun duplicatingCopiesRightAbove() {
        actions.duplicate(1)
        assertEquals(listOf(0, 1, 1, 3, 3, 2), sheet.items.map { it.layer })
        assertEquals(3, stack.active)
        undoesCleanly(listOf(0, 1, 3, 2))
    }

    @Test fun movingALayerTakesItsItems() {
        actions.moveTo(0, 2)
        assertEquals(listOf(1, 1, 2, 0), sheet.items.map { it.layer })
        undoesCleanly(listOf(1, 2, 0))
    }

    @Test fun aMovedSelectionLandsOnTopFromEitherSide() {
        picked = listOf(items[0])
        actions.moveSelection(1)
        assertEquals(items[0], sheet.items[2])
        undoesCleanly(listOf(0, 1, 2))
        picked = listOf(items[3])
        actions.moveSelection(1)
        assertEquals(items[3], sheet.items.last { it.layer == 1 })
    }

    @Test fun aSelectionGoesOnlyWhereItIsNotYetAndCanBeSeen() {
        assertFalse(actions.canTakeSelection(1))
        picked = listOf(items[1])
        assertFalse(actions.canTakeSelection(1))
        assertTrue(actions.canTakeSelection(2))
        actions.setLocked(2, true)
        assertFalse(actions.canTakeSelection(2))
    }

    @Test fun aLayerHiddenOnThisPageTakesNothingThereAndComesBack() {
        actions.setHiddenHere(1, true)
        assertEquals(setOf(1), sheet.hiddenLayers)
        assertFalse(stack.shows(items[1], sheet))
        assertTrue(stack.shows(items[1]))
        picked = listOf(items[0])
        assertFalse(actions.canTakeSelection(1))
        assertFalse(actions.canMerge(1, 0))
        history.undo()
        assertTrue(sheet.hiddenLayers.isEmpty())
    }

    @Test fun aDeletedLayerIsNoLongerHiddenOnAnyPage() {
        actions.setHiddenHere(1, true)
        actions.duplicate(1)
        assertEquals(setOf(1, 3), sheet.hiddenLayers)
        actions.delete(1)
        assertEquals(setOf(3), sheet.hiddenLayers)
        history.undo()
        history.undo()
        assertEquals(setOf(1), sheet.hiddenLayers)
    }

    @Test fun aDragOfTheOpacityIsOneStep() {
        for (o in listOf(80, 55, 40)) actions.fade(1, o)
        assertEquals(40, stack.byId(1)!!.opacity)
        assertFalse(history.canUndo)
        actions.endFade()
        actions.endFade()
        assertEquals(40, stack.byId(1)!!.opacity)
        history.undo()
        assertEquals(100, stack.byId(1)!!.opacity)
        assertFalse(history.canUndo)
        history.redo()
        assertEquals(40, stack.byId(1)!!.opacity)
    }

    @Test fun hidingThePdfIsUndoneAndRepaintsIt() {
        actions.setPdfVisible(false)
        assertFalse(stack.showsPdf(sheet))
        history.undo()
        assertTrue(stack.showsPdf(sheet))
        assertEquals(listOf(setOf(LayerStack.PDF), setOf(LayerStack.PDF)), repainted)
    }

    @Test fun deletingTakesTheItemsAndUndoReturnsThem() {
        actions.delete(1)
        assertEquals(listOf(0, 2), sheet.items.map { it.layer })
        undoesCleanly(listOf(0, 2))
    }

    @Test fun onlyShowingOrHidingRepaints() {
        actions.rename(1, "Ink"); assertEquals(emptyList<Any>(), last!!.touched { sheet })
        actions.setLocked(1, true); assertEquals(emptyList<Any>(), last!!.touched { sheet })
        actions.add(); assertEquals(emptyList<Any>(), last!!.touched { sheet })
        assertEquals(0, repainted.size)
        actions.setVisible(1, false); assertNull(last!!.touched { sheet })
        assertEquals(listOf(setOf(1)), repainted)
    }
}
