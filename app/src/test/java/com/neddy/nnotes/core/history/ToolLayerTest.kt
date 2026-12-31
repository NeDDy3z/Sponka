package com.neddy.nnotes.core.history

import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.LayerStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolLayerTest {
    private val stack = LayerStack(listOf(Layer(0), Layer(1, "Sketch"), Layer(2))).also { it.active = 2 }
    private fun layerFor(key: String?, holds: Boolean = true) = stack.layerFor(key, holds) {}

    @Test fun aToolFindsItsLayerByNameOrByNumber() {
        assertEquals(2 to null, layerFor(null))
        assertEquals(1 to null, layerFor("Sketch"))
        assertEquals(0 to null, layerFor("#1"))
    }

    @Test fun aLayerRenamedSinceIsStillFoundByItsNumber() {
        assertEquals(1 to null, layerFor("#2"))
    }

    @Test fun aMissingLayerIsMadeOnTopAndUndone() {
        val (id, made) = layerFor("Ink")
        assertEquals(3, id)
        assertEquals("Ink", stack.layers.last().name)
        assertEquals(2, stack.active)
        made!!.undo()
        assertNull(stack.keyed("Ink"))
        made.redo()
        assertEquals(3 to null, layerFor("Ink"))
    }

    @Test fun aMissingNumberIsMadeAsThatNumber() {
        assertEquals(6, layerFor("#7").first)
        assertEquals("", stack.byId(6)!!.name)
        assertEquals(6 to null, layerFor("#7"))
    }

    @Test fun anOldFileGetsNoNewLayer() {
        assertEquals(2 to null, layerFor("Ink", holds = false))
        assertEquals(3, stack.layers.size)
    }

    @Test fun aToolIsHeldBackOnlyByItsOwnLayer() {
        stack.layers[1] = stack.layers[1].copy(locked = true)
        assertFalse(stack.takes("Sketch", holdsLayers = true))
        assertTrue(stack.takes(null, holdsLayers = true))
        stack.layers[2] = stack.layers[2].copy(visible = false)
        assertFalse(stack.takes(null, holdsLayers = true))
        assertTrue(stack.takes("#1", holdsLayers = true))
        assertTrue(stack.takes("Ink", holdsLayers = true))
        assertFalse(stack.takes("Ink", holdsLayers = false))
    }
}
