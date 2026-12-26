package com.neddy.nnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EvenColumnsTest {
    @Test fun allInOneRowWhenTheyFit() = assertEquals(5, evenColumns(5, 5))

    @Test fun rowsAreFilledEvenly() {
        assertEquals(3, evenColumns(6, 5))
        assertEquals(4, evenColumns(7, 5))
        assertEquals(3, evenColumns(5, 4))
        assertEquals(4, evenColumns(8, 5))
    }

    @Test fun aNarrowRowStillHoldsOne() = assertEquals(1, evenColumns(3, 0))
}
