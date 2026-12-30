package com.neddy.nnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SweepRangeTest {
    private val list = listOf("a", "b", "c", "d", "e")
    private fun sweep(base: List<String>, from: Int) = SweepRange(base, list, from) { it }

    @Test fun picksBothWaysFromTheStart() {
        val s = sweep(emptyList(), 2)
        assertEquals(listOf("c"), s.over(2))
        assertEquals(listOf("c", "d", "e"), s.over(4))
        assertEquals(listOf("a", "b", "c"), s.over(0))
    }

    @Test fun keepsEarlierPicksWithoutDoubles() {
        val s = sweep(listOf("a", "d"), 2)
        assertEquals(listOf("a", "c", "d"), s.over(3))
        assertEquals(listOf("a", "d", "c"), s.over(2))
    }

    @Test fun sameTileOrNoneChangesNothing() {
        val s = sweep(emptyList(), 1)
        s.over(1)
        assertNull(s.over(1))
        assertNull(s.over(-1))
    }
}
