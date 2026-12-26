package com.neddy.nnotes.core.shapes

import org.junit.Assert.assertEquals
import org.junit.Test

class ShapeOrderTest {
    @Test
    fun movedKeyLandsInTheSlot() {
        val keys = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "a", "c", "d"), reorderedKeys(emptyList(), keys, "a", 2))
        assertEquals(listOf("b", "c", "d", "a"), reorderedKeys(emptyList(), keys, "a", 4))
        assertEquals(listOf("d", "a", "b", "c"), reorderedKeys(emptyList(), keys, "d", 0))
        assertEquals(keys, reorderedKeys(emptyList(), keys, "b", 2))
    }

    @Test
    fun reorderingOneListKeepsTheOthers() {
        val order = reorderedKeys(listOf("x", "y"), listOf("a", "b"), "b", 0)
        assertEquals(listOf("b", "a", "x", "y"), order)
        assertEquals(listOf("y", "x", "z"), listOf("x", "y", "z").inOrder(listOf("y", "x")) { it })
    }

    @Test
    fun orderedPagesFollowTheOrderAndKeepEveryChip() {
        val last = ShapePresets.pages.last()
        val pages = ShapePresets.ordered(listOf(last.key, last.presets.last().key))
        assertEquals(last.key, pages.first().key)
        assertEquals(last.presets.last().key, pages.first().presets.first().key)
        assertEquals(ShapePresets.all.size, pages.sumOf { it.presets.size })
    }

    @Test
    fun keysAreDistinctAcrossShapesAndConnectors() {
        val keys = ShapePresets.pages.map { it.key } + ShapePresets.all.map { it.key } +
            ConnectorPresets.pages.map { it.key } + ConnectorPresets.all.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun aChipMovedToAnotherPageShowsThereUntilMovedBack() {
        val circuits = ShapePresets.circuits.presets.map { it.key }
        val order = ShapePresets.movedToPage(emptyList(), circuits, "logic_and", "circuits", 1)
        val pages = ShapePresets.ordered(order).associateBy { it.key }
        assertEquals("logic_and", pages.getValue("circuits").presets[1].key)
        assertEquals(false, pages.getValue("logic").presets.any { it.key == "logic_and" })
        assertEquals(ShapePresets.all.size, pages.values.sumOf { it.presets.size })
        val logic = pages.getValue("logic").presets.map { it.key }
        val back = ShapePresets.movedToPage(order, logic, "logic_and", "logic", 0)
        assertEquals(false, back.any { it.startsWith(ShapePresets.HOME_PREFIX) })
        assertEquals("logic_and", ShapePresets.ordered(back).first { it.key == "logic" }.presets.first().key)
    }

    @Test
    fun functionsFollowMath() {
        val keys = ShapePresets.pages.map { it.key }
        assertEquals(keys.indexOf("solids_math") + 1, keys.indexOf("functions"))
    }
}
