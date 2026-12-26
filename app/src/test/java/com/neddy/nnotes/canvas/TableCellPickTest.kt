package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.FakeSurfaceFactory
import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.history.History
import com.neddy.nnotes.core.model.CellRange
import com.neddy.nnotes.core.model.Document
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.TableItem
import com.neddy.nnotes.core.tools.SelectionAction
import com.neddy.nnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableCellPickTest {

    private val table = TableItem.create(Rect(100.0, 100.0, 400.0, 400.0), 4, 4, Rgba(0, 0, 0))
    private val state = CanvasState(Document(mutableListOf(Page(800.0, 800.0, mutableListOf(table)))), FakeSurfaceFactory(), Palette.DEFAULT).apply {
        viewportW = 800
        viewportH = 1000
        relayout()
    }
    private val history = History()
    private val controller = InteractionController(state, history, FakeTextMeasurer(), requestRender = {}).apply { selectPlaced(0, listOf(table)) }

    private fun content(p: Pt) = state.fromPageSpace(0, p)
    private fun cell(row: Int, col: Int) = content(table.cellRect(row, col).center)
    private fun picked() = controller.pickedCells(table)

    private fun drag(from: Pt, to: Pt) {
        assertTrue(controller.beginTableChrome(from))
        controller.extendTablePick(to)
        controller.endTablePick()
    }

    private fun pickTopRow() {
        controller.pickTappedCell(cell(0, 0))
        drag(cell(0, 0), cell(0, 3))
    }

    private fun pressColumnMinus() = controller.beginTableChrome(content(controller.tableChrome(table).colMinus.center))

    @Test fun aPressOnCellsPicksOnlyOnceSomethingIsPicked() {
        assertFalse(controller.beginTableChrome(cell(1, 1)))
        controller.pickTappedCell(cell(1, 1))
        assertEquals(CellRange(1..1, 1..1), picked())
        drag(cell(1, 1), cell(2, 3))
        assertEquals(CellRange(1..2, 1..3), picked())
    }

    @Test fun tappingTheLonePickedCellClearsThePick() {
        controller.pickTappedCell(cell(1, 1))
        drag(cell(1, 1), cell(1, 1))
        assertNull(picked())
    }

    @Test fun afterMergingAWholeRowTheFirstMinusTakesTheLastColumn() {
        pickTopRow()
        controller.runTableEdit(SelectionAction.MERGE_CELLS)
        assertEquals(setOf(CellRange(0..0, 0..3)), table.merges)
        pressColumnMinus()
        assertEquals(3, table.cols)
        assertEquals(setOf(CellRange(0..0, 0..2)), table.merges)
        history.undo()
        history.undo()
        assertTrue(table.merges.isEmpty())
    }

    @Test fun withTheWholeTablePickedTheFirstMinusTakesTheLastColumn() {
        controller.pickTappedCell(cell(0, 0))
        drag(cell(0, 0), cell(3, 3))
        assertNotNull(controller.tableEdit(SelectionAction.MERGE_CELLS))
        pressColumnMinus()
        assertEquals(3, table.cols)
    }

    @Test fun anAbandonedDragKeepsTheEarlierPick() {
        pickTopRow()
        controller.beginTableChrome(cell(2, 2))
        controller.extendTablePick(cell(3, 3))
        controller.abandonCellPick()
        assertEquals(CellRange(0..0, 0..3), picked())
    }
}
