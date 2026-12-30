package com.neddy.nnotes.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BackgroundCutTest {
    private val white = 0xFFFFFFFF.toInt()
    private val cream = 0xFFF8F8F0.toInt()
    private val black = 0xFF000000.toInt()

    private fun clear(pixels: IntArray, w: Int, start: Int, tolerance: Int) =
        BackgroundCut.clear(pixels, w, pixels.size / w, listOf(start), tolerance, BackgroundCut.whole(pixels.size)).map { it.toInt() and 0xFF }

    @Test fun stopsAtAnotherColour() =
        assertEquals(listOf(0, 0, 255, 255, 0, 0, 255, 255), clear(intArrayOf(white, white, black, white, white, white, black, white), 4, 0, 0))

    @Test fun rowsDoNotWrapAround() =
        assertEquals(listOf(255, 255, 0, 255, 255, 255), clear(intArrayOf(black, black, white, white, black, black), 3, 2, 0))

    @Test fun toleranceTakesNearColours() {
        val row = intArrayOf(white, cream, black)
        assertEquals(listOf(0, 255, 255), clear(row, 3, 0, 5))
        assertEquals(listOf(0, 0, 255), clear(row, 3, 0, 20))
    }

    @Test fun keepsWhatWasClearedBefore() =
        assertEquals(listOf(0, 0), BackgroundCut.clear(intArrayOf(white, black), 2, 1, listOf(0), 0, byteArrayOf(-1, 0)).map { it.toInt() })
}
