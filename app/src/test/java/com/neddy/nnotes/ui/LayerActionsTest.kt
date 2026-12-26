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
import com.neddy.nnotes.core.model.deepCopyAll
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayerActionsTest {
    private val page = Page(100.0, 100.0)
    private val history = History()
    private var picked = emptyList<CanvasItem>()
    private val repainted = ArrayList<Set<Int>>()
    private var last: Command? = null

    private val actions = object : LayerActions() {
        override val stack = LayerStack(listOf(Layer(0), Layer(1), Layer(2)))
        override fun selected() = picked
        override fun itemsOn(layer: Int) = page.items.filter { it.layer == layer }
        override fun regroup(onTop: Set<CanvasItem>): List<Command> {
            val old = page.items.toList()
            val new = ordered(old, onTop)
            return if (new == old) emptyList() else listOf(ReorderItems(page, old, new).also { it.redo() })
        }
        override fun removeItemsOn(layer: Int) = itemsOn(layer).takeIf { it.isNotEmpty() }?.let { gone -> EraseItems(gone.map { page to it }).also { it.redo() } }
        override fun relayer(items: List<CanvasItem>, layer: Int) = SetItemLayer(items, layer).also { it.redo() }
        override fun copyItems(from: Int, to: Int): List<Command> {
            val copies = itemsOn(from).deepCopyAll(FakeTextMeasurer()).onEach { it.layer = to }
            page.items.addAll(stack.insertIndex(page.items, to), copies)
            return listOf(AddItems(page, copies))
        }
        override fun commit(build: () -> Command?) { last = build()?.also(history::push) }
        override fun repaint(toggled: Set<Int>) { repainted += toggled }
        override fun touched() = Unit
    }

    private fun ink(layer: Int) = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(1.0, 2.0, 1.0))).also { it.layer = layer }
    private val items = listOf<CanvasItem>(ink(0), ink(1), ink(1), ink(2)).also { page.items.addAll(it) }
    private val stack get() = actions.stack

    /** Undoes the edit, checks nothing of it is left, and does it again. */
    private fun undoesCleanly(order: List<Int>) {
        history.undo()
        assertEquals(items, page.items)
        assertEquals(listOf(0, 1, 1, 2), page.items.map { it.layer })
        assertEquals(listOf(0, 1, 2), stack.layers.map { it.id })
        history.redo()
        assertEquals(order, stack.layers.map { it.id })
        assertEquals(true, stack.inOrder(page.items))
    }

    @Test fun mergingDownPutsTheLayerOverTheOneBelow() {
        stack.active = 2
        actions.mergeDown(2)
        assertEquals(listOf(0, 1, 1, 1), page.items.map { it.layer })
        assertEquals(items, page.items)
        assertEquals(1, stack.active)
        undoesCleanly(listOf(0, 1))
    }

    @Test fun mergingIsOffWhereItWouldShowOrHideSomething() {
        assertNull(actions.mergeTarget(0))
        actions.setVisible(1, false)
        assertNull(actions.mergeTarget(2))
        assertNull(actions.mergeTarget(1))
    }

    @Test fun duplicatingCopiesRightAbove() {
        actions.duplicate(1)
        assertEquals(listOf(0, 1, 1, 3, 3, 2), page.items.map { it.layer })
        assertEquals(3, stack.active)
        undoesCleanly(listOf(0, 1, 3, 2))
    }

    @Test fun movingALayerTakesItsItems() {
        actions.moveTo(0, 2)
        assertEquals(listOf(1, 1, 2, 0), page.items.map { it.layer })
        undoesCleanly(listOf(1, 2, 0))
    }

    @Test fun aMovedSelectionLandsOnTopFromEitherSide() {
        picked = listOf(items[0])
        actions.moveSelection(1)
        assertEquals(items[0], page.items[2])
        undoesCleanly(listOf(0, 1, 2))
        picked = listOf(items[3])
        actions.moveSelection(1)
        assertEquals(items[3], page.items.last { it.layer == 1 })
    }

    @Test fun deletingTakesTheItemsAndUndoReturnsThem() {
        actions.delete(1)
        assertEquals(listOf(0, 2), page.items.map { it.layer })
        undoesCleanly(listOf(0, 2))
    }

    @Test fun onlyShowingOrHidingRepaints() {
        actions.rename(1, "Ink"); assertEquals(emptyList<Any>(), last!!.touched { page })
        actions.setLocked(1, true); assertEquals(emptyList<Any>(), last!!.touched { page })
        actions.add(); assertEquals(emptyList<Any>(), last!!.touched { page })
        assertEquals(0, repainted.size)
        actions.setVisible(1, false); assertNull(last!!.touched { page })
        assertEquals(listOf(setOf(1)), repainted)
    }
}
