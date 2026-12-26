package com.neddy.nnotes.core.model

import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TableRangeTest {

    private fun table() = TableItem.create(Rect(0.0, 0.0, 300.0, 200.0), 3, 2, Rgba(0, 0, 0, 255))

    @Test fun wholeWidthResizeScalesEveryColumn() {
        val t = table()
        t.resizeColumnRange(0, 2, 600.0, atEnd = true)
        assertEquals(600.0, t.rect.w, 1e-9)
        assertEquals(0.0, t.rect.left, 1e-9)
        for (f in t.colFractions) assertEquals(1.0 / 3, f, 1e-9)
    }

    @Test fun rangeResizeKeepsOtherColumnsWidths() {
        val t = table()
        t.resizeColumnRange(1, 1, 250.0, atEnd = true)
        assertEquals(350.0, t.rect.w, 1e-9)
        assertEquals(100.0, t.colX(1), 1e-9)
        assertEquals(250.0, t.colX(2), 1e-9)
        assertEquals(350.0, t.colX(3), 1e-9)
    }

    @Test fun nearEdgeResizeMovesTheTableEdge() {
        val t = table()
        t.resizeColumnRange(0, 0, 50.0, atEnd = false)
        assertEquals(50.0, t.rect.left, 1e-9)
        assertEquals(250.0, t.rect.w, 1e-9)
        assertEquals(100.0, t.colX(1), 1e-9)
    }

    @Test fun rangeNeverShrinksBelowMinCell() {
        val t = table()
        t.resizeRowRange(0, 0, -500.0, atEnd = true)
        assertEquals(TableItem.MIN_CELL, t.rowY(1) - t.rowY(0), 1e-9)
    }

    @Test fun insertAndRemoveInTheMiddle() {
        val t = table()
        t.insertColumn(1)
        assertEquals(4, t.cols)
        assertEquals(300.0, t.rect.w, 1e-9)
        assertEquals(1.0, t.colFractions.sum(), 1e-9)
        t.removeColumns(1..2)
        assertEquals(2, t.cols)
        t.removeColumns(0..1)
        assertEquals(2, t.cols)
    }

    private fun grid4() = TableItem.create(Rect(0.0, 0.0, 400.0, 400.0), 4, 4, Rgba(0, 0, 0, 255))
    private val red = CellStyle(fill = Rgba(255, 0, 0))

    @Test fun aMergeTakesInTheBlocksItCutsAndKeepsTheTopLeftStyle() {
        val t = grid4()
        t.setCell(0, 0, red)
        t.setCell(1, 1, CellStyle(fill = Rgba(0, 255, 0)))
        t.merge(CellRange(1..2, 1..2))
        t.merge(CellRange(0..1, 0..1))
        assertEquals(setOf(CellRange(0..2, 0..2)), t.merges)
        assertEquals(mapOf((0 to 0) to red), t.cells)
        assertEquals(Rect(0.0, 0.0, 300.0, 300.0), t.cellRect(2, 1))
        assertFalse(t.canMerge(CellRange(1..1, 1..1)))
        t.merge(CellRange(3..3, 3..3))
        assertEquals(1, t.merges.size)
    }

    @Test fun splitBringsTheLinesBack() {
        val t = grid4()
        val lines = t.innerLines()
        assertFalse(t.canSplit(CellRange(0..3, 0..3)))
        t.merge(CellRange(1..1, 1..2))
        assertTrue(t.canSplit(CellRange(0..1, 2..3)))
        t.split(CellRange(0..1, 2..3))
        assertEquals(emptySet<CellRange>(), t.merges)
        assertEquals(lines, t.innerLines())
    }

    @Test fun linesInsideAMergeAreNeitherDrawnNorHit() {
        val t = grid4()
        t.merge(CellRange(1..2, 1..2))
        assertTrue((Pt(200.0, 0.0) to Pt(200.0, 100.0)) in t.innerLines())
        assertTrue((Pt(200.0, 300.0) to Pt(200.0, 400.0)) in t.innerLines())
        assertTrue((Pt(100.0, 0.0) to Pt(100.0, 400.0)) in t.innerLines())
        assertFalse(t.intersectsCircle(200.0, 150.0, 5.0))
        assertTrue(t.intersectsCircle(200.0, 50.0, 5.0))
        assertTrue(t.intersectsCircle(400.0, 50.0, 5.0))
    }

    @Test fun insertingInsideAMergeGrowsItAndBeforeItMovesIt() {
        val t = grid4()
        t.merge(CellRange(1..2, 1..2))
        t.insertColumn(2)
        t.insertRow(1)
        assertEquals(setOf(CellRange(2..3, 1..3)), t.merges)
        t.insertColumn(4)
        assertEquals(setOf(CellRange(2..3, 1..3)), t.merges)
    }

    @Test fun removingLinesShrinksAMergeUntilItIsOneCell() {
        val t = grid4()
        t.setCell(1, 1, red)
        t.merge(CellRange(1..2, 1..2))
        t.removeRows(1..1)
        assertEquals(setOf(CellRange(1..1, 1..2)), t.merges)
        assertEquals("the style moves to the block's new first cell", mapOf((1 to 1) to red), t.cells)
        t.removeColumns(0..1)
        assertEquals(emptySet<CellRange>(), t.merges)
        assertEquals(mapOf((1 to 0) to red), t.cells)
    }

    @Test fun undoAndCloneKeepMerges() {
        val t = grid4()
        t.setCell(1, 1, red)
        val before = t.snapshotGeometry()
        t.merge(CellRange(0..1, 0..1))
        val after = t.snapshotGeometry()
        val copy = t.deepCopy(FakeTextMeasurer()) as TableItem
        t.restoreGeometry(before)
        assertEquals(emptySet<CellRange>(), t.merges)
        assertEquals(mapOf((1 to 1) to red), t.cells)
        t.restoreGeometry(after)
        assertEquals(setOf(CellRange(0..1, 0..1)), t.merges)
        assertEquals(t.merges, copy.merges)
    }

    @Test fun pickedLinesShareTheirSizeEvenly() {
        val t = TableItem(Rect(0.0, 0.0, 100.0, 100.0), listOf(0.1, 0.3, 0.6), listOf(1.0), Rgba(0, 0, 0))
        t.evenColumns(0..1)
        assertEquals(20.0, t.colX(1), 1e-9)
        assertEquals(40.0, t.colX(2), 1e-9)
        assertFalse(TableItem.uneven(t.colFractions, 0..1))
        assertTrue(TableItem.uneven(t.colFractions, 0..2))
    }
}
