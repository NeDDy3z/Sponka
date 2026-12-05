package com.neddy.nnotes.core.infinite

import com.neddy.nnotes.core.infinite.CanvasInsertSpace.Fate
import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasInsertSpaceTest {

    private val at = 100.0

    @Test fun whatLiesPastTheLineMovesAndWhatLiesBeforeStays() {
        assertEquals(Fate.MOVES, CanvasInsertSpace.fate(110.0, 120.0, at, 30.0, cuttable = true, split = true))
        assertEquals(Fate.STAYS, CanvasInsertSpace.fate(80.0, 90.0, at, 30.0, cuttable = true, split = true))
    }

    @Test fun draggingBackMovesWhatLiesBeforeTheLine() {
        assertEquals(Fate.MOVES, CanvasInsertSpace.fate(80.0, 90.0, at, -30.0, cuttable = true, split = true))
        assertEquals(Fate.STAYS, CanvasInsertSpace.fate(110.0, 120.0, at, -30.0, cuttable = true, split = true))
    }

    @Test fun whatTheLineCrossesIsCutWhenItCanBe() {
        assertEquals(Fate.CUT, CanvasInsertSpace.fate(90.0, 130.0, at, 30.0, cuttable = true, split = true))
    }

    @Test fun otherwiseItGoesWithTheSideItsMiddleIsOn() {
        assertEquals(Fate.MOVES, CanvasInsertSpace.fate(90.0, 130.0, at, 30.0, cuttable = true, split = false))
        assertEquals(Fate.STAYS, CanvasInsertSpace.fate(60.0, 110.0, at, 30.0, cuttable = false, split = true))
        assertEquals(Fate.MOVES, CanvasInsertSpace.fate(60.0, 110.0, at, -30.0, cuttable = false, split = true))
    }

    @Test fun noDragAlongTheAxisLeavesEverything() {
        assertEquals(Fate.STAYS, CanvasInsertSpace.fate(110.0, 120.0, at, 0.0, cuttable = true, split = true))
    }
}
