package com.neddy.nnotes.core.tabs

import org.junit.Assert.assertEquals
import org.junit.Test

class TabBudgetTest {

    private val mb = 1L shl 20

    @Test fun automaticIsAQuarterOfTheHeap() {
        assertEquals(128 * mb, TabBudget.automatic(512 * mb))
        assertEquals(256, TabBudget.maxMb(512 * mb))
        assertEquals(TabBudget.MIN_MB, TabBudget.maxMb(16 * mb))
    }

    @Test fun unloadsTheLeastRecentUntilTheRestFit() {
        val sizes = mapOf(1L to 60 * mb, 2L to 50 * mb, 3L to 40 * mb)
        fun unload(budget: Long) = TabBudget.unload(listOf(1L, 2L, 3L), sizes::getValue, budget)
        assertEquals(emptyList<Long>(), unload(150 * mb))
        assertEquals(listOf(1L), unload(100 * mb))
        assertEquals(listOf(1L, 2L, 3L), unload(0))
    }
}
