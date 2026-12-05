package com.xnotes.core.infinite

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasInsertSpaceTest {

    private val from = Pt(100.0, 100.0)

    @Test fun dragDownRightMovesWhatLiesPastEachLine() {
        val to = Pt(130.0, 150.0)
        assertEquals(Pt(30.0, 50.0), CanvasInsertSpace.shift(Rect(200.0, 200.0, 10.0, 10.0), from, to))
        assertEquals(Pt(30.0, 0.0), CanvasInsertSpace.shift(Rect(200.0, 0.0, 10.0, 10.0), from, to))
        assertEquals(Pt(0.0, 50.0), CanvasInsertSpace.shift(Rect(0.0, 200.0, 10.0, 10.0), from, to))
        assertEquals(Pt(0.0, 0.0), CanvasInsertSpace.shift(Rect(0.0, 0.0, 10.0, 10.0), from, to))
    }

    @Test fun whatTheLineCrossesStays() {
        assertEquals(Pt(0.0, 0.0), CanvasInsertSpace.shift(Rect(90.0, 90.0, 20.0, 20.0), from, Pt(130.0, 150.0)))
    }

    @Test fun dragUpLeftMovesWhatLiesBeforeTheLines() {
        assertEquals(Pt(-30.0, -50.0), CanvasInsertSpace.shift(Rect(0.0, 0.0, 10.0, 10.0), from, Pt(70.0, 50.0)))
        assertEquals(Pt(0.0, 0.0), CanvasInsertSpace.shift(Rect(200.0, 200.0, 10.0, 10.0), from, Pt(70.0, 50.0)))
    }
}
