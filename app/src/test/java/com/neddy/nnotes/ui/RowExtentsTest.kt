package com.neddy.nnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RowExtentsTest {
    private val rows = RowExtents(intArrayOf(200, 90, 200, 44), gap = 10)

    @Test
    fun gapsLieBetweenRowsOnly() {
        assertEquals(564, rows.total)
        assertEquals(0, rows.top(0))
        assertEquals(210, rows.top(1))
        assertEquals(310, rows.top(2))
        assertEquals(520, rows.top(3))
    }

    @Test
    fun findsTheRowAndTheOffsetIntoIt() {
        assertEquals(0 to 0, rows.at(0))
        assertEquals(0 to 209, rows.at(209))
        assertEquals(1 to 0, rows.at(210))
        assertEquals(2 to 5, rows.at(315))
        assertEquals(3 to 43, rows.at(563))
    }

    @Test
    fun everyPositionMapsBackToItself() {
        for (y in 0 until rows.total) {
            val (index, offset) = rows.at(y)
            assertEquals(y, rows.top(index) + offset)
        }
    }
}
