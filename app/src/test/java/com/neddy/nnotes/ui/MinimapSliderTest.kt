package com.neddy.nnotes.ui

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

    @Test fun theButtonsMoveOneNotchFromEverySize() {
        for (i in 2..40) {
            val s = i / 20.0
            if (i < 40) assertEquals(s + 0.05, minimapSize((minimapSlider(s) + MINIMAP_BUTTON_STEP).coerceAtMost(1f)), 1e-9)
            if (i > 2) assertEquals(s - 0.05, minimapSize(minimapSlider(s) - MINIMAP_BUTTON_STEP), 1e-9)
        }
    }
}
