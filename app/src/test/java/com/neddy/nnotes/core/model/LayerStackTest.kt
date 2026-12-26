package com.neddy.nnotes.core.model

import com.neddy.nnotes.core.history.EditLayers
import com.neddy.nnotes.core.history.SetItemLayer
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerStackTest {

    private fun ink(layer: Int) = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(1.0, 2.0, 1.0))).also { it.layer = layer }

    private val stack = LayerStack(listOf(Layer(0), Layer(1), Layer(2)))

    @Test fun aNewItemGoesOnTopOfItsLayerNotOnTopOfThePage() {
        val items = listOf(ink(0), ink(0), ink(2))
        assertEquals(2, stack.insertIndex(items, 0))
        assertEquals(2, stack.insertIndex(items, 1))
        assertEquals(3, stack.insertIndex(items, 2))
        assertEquals(0, stack.insertIndex(listOf(ink(2)), 0))
    }

    @Test fun sortingKeepsTheOrderWithinALayer() {
        val a = ink(2)
        val b = ink(0)
        val c = ink(2)
        val d = ink(1)
        assertFalse(stack.inOrder(listOf(a, b, c, d)))
        val sorted = stack.sorted(listOf(a, b, c, d))
        assertEquals(listOf(b, d, a, c), sorted)
        assertTrue(stack.inOrder(sorted))
    }

    @Test fun hiddenOrLockedLayersAreNotEditableAndHiddenOnesDoNotShow() {
        stack.layers[1] = stack.layers[1].copy(visible = false)
        stack.layers[2] = stack.layers[2].copy(locked = true)
        assertTrue(stack.editable(ink(0)))
        assertFalse(stack.editable(ink(1)))
        assertFalse(stack.editable(ink(2)))
        assertFalse(stack.shows(ink(1)))
        assertTrue(stack.shows(ink(2)))
        assertFalse(stack.editable(ink(0).also { it.locked = true }))
    }

    @Test fun anUnknownLayerIsAdoptedOntoTheBottom() {
        val stray = ink(42)
        stack.adopt(listOf(stray))
        assertEquals(0, stray.layer)
    }

    @Test fun theActiveLayerFallsBackToTheTopWhenItIsGone() {
        stack.active = 7
        assertEquals(2, stack.active)
    }

    @Test fun layerEditsAndMovesUndo() {
        val before = stack.copy()
        stack.layers.add(Layer(stack.nextId(), "New"))
        val add = EditLayers(stack, before, stack.copy())
        assertEquals(4, stack.layers.size)
        add.undo()
        assertEquals(3, stack.layers.size)
        add.redo()
        assertEquals("New", stack.layers.last().name)

        val item = ink(0)
        val move = SetItemLayer(listOf(item), 3)
        move.redo()
        assertEquals(3, item.layer)
        move.undo()
        assertEquals(0, item.layer)
    }
}
