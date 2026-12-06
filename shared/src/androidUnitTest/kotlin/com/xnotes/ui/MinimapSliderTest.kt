package com.xnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MinimapSliderTest {

    @Test fun theDefaultSitsInTheExactMiddleBetweenTheEnds() {
        assertEquals(0.1, minimapSize(0f), 1e-9)
        assertEquals(1.0, minimapSize(0.5f), 1e-9)
        assertEquals(2.0, minimapSize(1f), 1e-9)
        assertEquals(0.5f, minimapSlider(1.0), 1e-6f)
    }

    @Test fun aSizeComesBackToItsOwnPlace() {
        for (s in listOf(0.1, 0.55, 1.0, 1.5, 2.0)) assertEquals(s, minimapSize(minimapSlider(s)), 1e-9)
    }
}
