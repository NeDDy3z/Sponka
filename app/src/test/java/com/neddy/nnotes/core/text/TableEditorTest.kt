package com.neddy.nnotes.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TableEditorTest {

    private fun para(text: String) = Paragraph(if (text.isEmpty()) mutableListOf() else mutableListOf(Run(text)))

    /** "before", a rows x cols table whose cells read "r,c", "after". */
    private fun flowWithTable(rows: Int = 2, cols: Int = 3): Pair<TextFlow, FlowTable> {
        val table = FlowTable(FlowTable.even(cols), List(rows) { 0.0 })
        val flow = TextFlow()
        flow.paragraphs.add(para("before"))
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                flow.paragraphs.add(para("$r,$c").apply { this.table = table; cellStart = true })
            }
        }
        flow.paragraphs.add(para("after"))
        return flow to table
    }

    private fun cellTexts(flow: TextFlow, table: FlowTable): List<List<String>> {
        val b = CellIndex(flow.paragraphs).blockOf(table)!!
        return List(b.rows) { r ->
            List(b.cols) { c ->
                (b.cellFirstPara(r, c)..b.cellLastPara(r, c)).joinToString("|") { flow.paragraphs[it].plainText() }
            }
        }
    }

    @Test
    fun indexDerivesCellsFromTheFlatList() {
        val (flow, table) = flowWithTable()
        // A second paragraph in cell (0,1).
        flow.paragraphs.add(3, para("more").apply { this.table = table })
        val idx = CellIndex(flow.paragraphs)
        val b = idx.tables.single()
        assertEquals(1, b.first)
        assertEquals(7, b.last)
        assertEquals(2, b.rows)
        assertEquals(3, b.cols)
        assertEquals(2, b.cellFirstPara(0, 1))
        assertEquals(3, b.cellLastPara(0, 1))
        assertEquals(1, idx.colOf(3))
        assertEquals(1, idx.rowOf(6))
        assertFalse(idx.inTable(0))
        assertTrue(idx.sameContainer(2, 3))
        assertFalse(idx.sameContainer(3, 4))
    }

    @Test
    fun insertSplitsTheParagraphAroundTheTable() {
        val flow = TextFlow().apply { paragraphs.add(para("helloworld")) }
        val (cmd, caret) = TableEditor(flow).insertTable(FlowPos(0, 5), 2, 2, TableStyle())!!
        assertEquals(listOf("hello", "", "", "", "", "world"), flow.paragraphs.map { it.plainText() })
        assertEquals(FlowPos(1, 0), caret)
        val b = CellIndex(flow.paragraphs).tables.single()
        assertEquals(1, b.first)
        assertEquals(4, b.last)
        cmd.undo()
        assertEquals("helloworld", flow.plainText())
    }

    @Test
    fun insertOnAnEmptyLineReplacesItAndKeepsBodyOnBothSides() {
        val flow = TextFlow().apply { paragraphs.add(para("")) }
        TableEditor(flow).insertTable(FlowPos(0, 0), 1, 2, TableStyle())!!
        val ps = flow.paragraphs
        assertNull(ps.first().table)
        assertNull(ps.last().table)
        assertEquals(4, ps.size)
    }

    @Test
    fun insertIsRefusedInsideATable() {
        val (flow, _) = flowWithTable()
        assertNull(TableEditor(flow).insertTable(FlowPos(2, 0), 2, 2, TableStyle()))
    }

    @Test
    fun rowAndColumnOpsRebuildTheGridAndUndo() {
        val (flow, table) = flowWithTable()
        val ed = TableEditor(flow)
        val (ins, _) = ed.insertRow(table, 1)!!
        assertEquals(listOf(listOf("0,0", "0,1", "0,2"), listOf("", "", ""), listOf("1,0", "1,1", "1,2")), cellTexts(flow, table))
        assertEquals(3, table.minHeights.size)
        val (col, _) = ed.insertCol(table, 3)!!
        assertEquals(4, table.cols)
        assertEquals(1.0, table.widths.sum(), 1e-9)
        assertEquals(listOf("0,0", "0,1", "0,2", ""), cellTexts(flow, table)[0])
        val move = ed.moveCol(table, 0, 2)!!
        assertEquals(listOf("0,1", "0,2", "0,0", ""), cellTexts(flow, table)[0])
        val del = ed.deleteRow(table, 0)!!.first
        assertEquals(listOf("", "", "", ""), cellTexts(flow, table)[0])
        del.undo()
        move.undo()
        col.undo()
        ins.undo()
        assertEquals(listOf(listOf("0,0", "0,1", "0,2"), listOf("1,0", "1,1", "1,2")), cellTexts(flow, table))
        assertEquals(3, table.cols)
        assertEquals(2, table.minHeights.size)
    }

    @Test
    fun deletingTheLastColumnDeletesTheTable() {
        val (flow, table) = flowWithTable(rows = 2, cols = 1)
        val (cmd, caret) = TableEditor(flow).deleteCol(table, 0)!!
        assertEquals(listOf("before", "after"), flow.paragraphs.map { it.plainText() })
        assertEquals(FlowPos(1, 0), caret)
        cmd.undo()
        assertEquals(4, flow.paragraphs.size)
    }

    @Test
    fun aCellRectangleSelectionClearsOnlyItsCells() {
        val (flow, table) = flowWithTable(rows = 2, cols = 3)
        // From cell (0,2) to cell (1,1): the rectangle is rows 0..1, cols 1..2.
        val range = FlowRange(FlowPos(3, 1), FlowPos(5, 2))
        val shape = CellIndex(flow.paragraphs).shapeOf(range)
        assertTrue(shape is SelShape.Cells)
        val (cmd, caret) = FlowEditor(flow).replaceRange(range, "X")
        assertEquals(listOf(listOf("0,0", "X", ""), listOf("1,0", "", "")), cellTexts(flow, table))
        assertEquals(FlowPos(2, 1), caret)
        cmd!!.undo()
        assertEquals(listOf(listOf("0,0", "0,1", "0,2"), listOf("1,0", "1,1", "1,2")), cellTexts(flow, table))
    }

    @Test
    fun aMixedSelectionTakesWholeRowsAndKeepsTheRest() {
        val (flow, table) = flowWithTable(rows = 3, cols = 2)
        // From "be|fore" into cell (1,0): rows 0..1 go, row 2 stays.
        val (cmd, caret) = FlowEditor(flow).replaceRange(FlowRange(FlowPos(0, 2), FlowPos(3, 1)), "")
        assertEquals(listOf("be", "2,0", "2,1", "after"), flow.paragraphs.map { it.plainText() })
        assertEquals(FlowPos(0, 2), caret)
        assertEquals(listOf(0.0), table.minHeights)
        cmd!!.undo()
        assertEquals(8, flow.paragraphs.size)
        assertEquals(3, table.minHeights.size)
    }

    @Test
    fun aMixedSelectionKeepsTheHeadingLevelOfTheTextItCuts() {
        // A heading's level sizes its text, so dropping the level would shrink what is left.
        val (head, _) = flowWithTable(rows = 3, cols = 2)
        head.paragraphs.first().headingLevel = 1
        FlowEditor(head).replaceRange(FlowRange(FlowPos(0, 2), FlowPos(3, 1)), "")
        assertEquals(1, head.paragraphs.first().headingLevel)

        val (tail, _) = flowWithTable(rows = 3, cols = 2)
        tail.paragraphs.last().headingLevel = 2
        FlowEditor(tail).replaceRange(FlowRange(FlowPos(3, 1), FlowPos(7, 2)), "")
        assertEquals("ter", tail.paragraphs.last().plainText())
        assertEquals(2, tail.paragraphs.last().headingLevel)
    }

    @Test
    fun aSelectionSpanningAWholeTableMergesItsBodyEnds() {
        val (flow, _) = flowWithTable()
        FlowEditor(flow).replaceRange(FlowRange(FlowPos(0, 3), FlowPos(7, 2)), "")
        assertEquals(listOf("befter"), flow.paragraphs.map { it.plainText() })
    }

    @Test
    fun enterInsideACellAddsALineToThatCell() {
        val (flow, table) = flowWithTable(rows = 1, cols = 2)
        FlowEditor(flow).insertText(FlowPos(1, 3), "\n")
        val second = flow.paragraphs[2]
        assertSame(table, second.table)
        assertFalse(second.cellStart)
        assertEquals(listOf(listOf("0,0|", "0,1")), cellTexts(flow, table))
    }

    @Test
    fun cellParagraphsRefuseListsAndCode() {
        val (flow, _) = flowWithTable(rows = 1, cols = 1)
        FlowEditor(flow).setParaStyle(FlowRange.caret(FlowPos(1, 0))) {
            it.list = ListKind.BULLET
            it.codeLang = ""
            it.align = ParaAlign.CENTER
        }
        val cell = flow.paragraphs[1]
        assertEquals(ListKind.NONE, cell.list)
        assertNull(cell.codeLang)
        assertEquals(ParaAlign.CENTER, cell.align)
    }

    @Test
    fun charStyleOverACellRectangleSkipsCellsOutsideIt() {
        val (flow, _) = flowWithTable(rows = 2, cols = 3)
        FlowEditor(flow).setCharStyle(FlowRange(FlowPos(3, 0), FlowPos(5, 1))) { it.copy(bold = true) }
        val bold = flow.paragraphs.map { p -> p.runs.any { it.style.bold } }
        // Cells (0,1),(0,2),(1,1),(1,2) are bold; (0,0),(1,0) are not.
        assertEquals(listOf(false, false, true, true, false, true, true, false), bold)
    }

    @Test
    fun clipboardTextIsTabSeparatedPerRow() {
        val (flow, _) = flowWithTable(rows = 2, cols = 3)
        val idx = CellIndex(flow.paragraphs)
        assertEquals("0,1\t0,2\n1,1\t1,2", idx.textOf(flow.paragraphs, FlowRange(FlowPos(3, 0), FlowPos(5, 1))))
        assertEquals("ore\n0,0\t0,1\t0,2\n1,0\t1,1\t1,2\naf", idx.textOf(flow.paragraphs, FlowRange(FlowPos(0, 3), FlowPos(7, 2))))
    }

    @Test
    fun copiedCellsKeepTheirTableLookCutToTheSelection() {
        val (flow, _) = flowWithTable(rows = 2, cols = 3)
        val source = CellIndex(flow.paragraphs).tables.first().table
        val paras = CellIndex(flow.paragraphs).paragraphsOf(flow.paragraphs, FlowRange(FlowPos(3, 0), FlowPos(5, 1)))!!
        assertEquals(listOf("0,1", "0,2", "1,1", "1,2"), paras.map { it.plainText() })
        val table = paras.first().table!!
        assertTrue(paras.all { it.table === table } && table !== source)
        assertEquals(2, table.cols)
        assertEquals(source.style, table.style)
        assertEquals(null, CellIndex(flow.paragraphs).paragraphsOf(flow.paragraphs, FlowRange(FlowPos(3, 0), FlowPos(3, 1))))
    }

    @Test
    fun clipboardHtmlKeepsTableAndPastesBackAsOne() {
        val (flow, _) = flowWithTable(rows = 2, cols = 3)
        val idx = CellIndex(flow.paragraphs)
        assertEquals(null, idx.htmlOf(flow.paragraphs, FlowRange(FlowPos(3, 0), FlowPos(3, 1))))
        val html = idx.htmlOf(flow.paragraphs, FlowRange(FlowPos(3, 0), FlowPos(5, 1)))
        assertEquals("<table><tr><td>0,1</td><td>0,2</td></tr><tr><td>1,1</td><td>1,2</td></tr></table>", html)
        val pasted = RichPaste.fromHtml(html!!).flatMap { MarkdownParser.parse(it, TableStyle()) }
        assertEquals(4, pasted.count { it.table != null })
    }

    @Test
    fun normalizeRepairsRowsSeparatorsAndSharedTables() {
        val table = FlowTable(listOf(0.0, 3.0))
        val flow = TextFlow()
        repeat(3) { i -> flow.paragraphs.add(para("x").apply { this.table = table; cellStart = i > 0; list = ListKind.BULLET }) }
        val other = FlowTable(listOf(1.0))
        repeat(2) { flow.paragraphs.add(para("y").apply { this.table = other; cellStart = true }) }
        assertTrue(normalizeTables(flow))
        val idx = CellIndex(flow.paragraphs)
        assertEquals(2, idx.tables.size)
        val first = idx.tables[0]
        assertEquals(2, first.rows)
        assertEquals(2, first.table.minHeights.size)
        assertEquals(1.0, first.table.widths.sum(), 1e-9)
        assertTrue(first.table.widths[0] > 0.0)
        assertNull(flow.paragraphs.first().table)
        assertNull(flow.paragraphs.last().table)
        assertNull(flow.paragraphs[first.last + 1].table)
        assertEquals(ListKind.NONE, flow.paragraphs[first.first].list)
        assertFalse(normalizeTables(flow))
    }

    @Test
    fun deepCopyGivesTheCopyItsOwnTables() {
        val (flow, table) = flowWithTable()
        val copy = flow.deepCopy()
        val copied = copy.paragraphs[1].table
        assertNotNull(copied)
        assertTrue(copied !== table)
        assertSame(copied, copy.paragraphs[6].table)
        assertEquals(table.widths, copied!!.widths)
    }

    /** The range from cell ([r0], [c0]) to ([r1], [c1]) of the table that follows one body line. */
    private fun cells(flow: TextFlow, r0: Int, c0: Int, r1: Int, c1: Int): FlowRange {
        val b = CellIndex(flow.paragraphs).tables.single()
        return FlowRange(FlowPos(b.cellFirstPara(r0, c0), 0), FlowPos(b.cellFirstPara(r1, c1), 0))
    }

    private fun span(r0: Int, c0: Int, r1: Int, c1: Int) = CellSpan(r0..r1, c0..c1)

    @Test
    fun mergeJoinsTheTextInReadingOrderAndUndoes() {
        val (flow, table) = flowWithTable(rows = 2, cols = 3)
        flow.paragraphs[1].align = ParaAlign.CENTER
        flow.paragraphs[2].runs.clear()
        val ed = TableEditor(flow)
        val (cmd, caret) = ed.mergeCells(cells(flow, 1, 1, 0, 0))!!
        val merged = listOf(listOf("0,0|1,0|1,1", "", "0,2"), listOf("", "", "1,2"))
        assertEquals(merged, cellTexts(flow, table))
        assertEquals(listOf(span(0, 0, 1, 1)), table.merges)
        assertEquals(FlowPos(1, 0), caret)
        assertTrue((1..3).all { flow.paragraphs[it].align == ParaAlign.CENTER })
        cmd.undo()
        assertEquals(listOf(listOf("0,0", "", "0,2"), listOf("1,0", "1,1", "1,2")), cellTexts(flow, table))
        assertTrue(table.merges.isEmpty())
        assertEquals(ParaAlign.LEFT, flow.paragraphs[4].align)
        assertTrue(flow.paragraphs[4].cellStart)
        cmd.redo()
        assertEquals(merged, cellTexts(flow, table))
    }

    @Test
    fun mergeAndSplitAreOfferedOnlyWhereTheyChangeSomething() {
        val (flow, table) = flowWithTable(rows = 3, cols = 3)
        val ed = TableEditor(flow)
        assertFalse(ed.canMerge(FlowRange(FlowPos(1, 0), FlowPos(1, 2))))
        assertFalse(ed.canMerge(FlowRange(FlowPos(0, 0), FlowPos(3, 0))))
        assertFalse(ed.canSplit(cells(flow, 0, 0, 2, 2)))
        ed.mergeCells(cells(flow, 0, 0, 0, 1))
        assertFalse(ed.canMerge(cells(flow, 0, 0, 0, 0)))
        assertTrue(ed.canSplit(cells(flow, 0, 0, 0, 0)))
        // Cutting through the merged cell takes all of it.
        ed.mergeCells(cells(flow, 0, 0, 1, 0))
        assertEquals(listOf(span(0, 0, 1, 1)), table.merges)
        val split = ed.splitCells(cells(flow, 0, 0, 0, 0))!!
        assertTrue(table.merges.isEmpty())
        assertEquals(listOf("0,0|0,1|1,0|1,1", "", "0,2"), cellTexts(flow, table)[0])
        split.undo()
        assertEquals(listOf(span(0, 0, 1, 1)), table.merges)
    }

    @Test
    fun splittingACellLeavesTheRestOfTheTableAsItWas() {
        val (flow, table) = flowWithTable(rows = 2, cols = 2)
        table.minHeights = listOf(40.0, 0.0)
        val ed = TableEditor(flow)
        val before = cellTexts(flow, table)
        val (cmd, caret) = ed.splitCell(cells(flow, 0, 1, 0, 1), rows = 2, cols = 2)!!
        val split = listOf(listOf("0,0", "0,1", ""), listOf("", "", ""), listOf("1,0", "1,1", ""))
        assertEquals(split, cellTexts(flow, table))
        assertEquals(listOf(0.5, 0.25, 0.25), table.widths)
        assertEquals(listOf(20.0, 20.0, 0.0), table.minHeights)
        assertEquals(listOf(span(0, 0, 1, 0), span(2, 1, 2, 2)), table.merges)
        assertEquals(ed.cellPos(table, 0, 1), caret)
        cmd.undo()
        assertEquals(before, cellTexts(flow, table))
        assertEquals(listOf(0.5, 0.5), table.widths)
        assertTrue(table.merges.isEmpty())
        cmd.redo()
        assertEquals(split, cellTexts(flow, table))
    }

    @Test
    fun aMergedCellSplitsIntoAnyNumberOfParts() {
        val (flow, table) = flowWithTable(rows = 2, cols = 3)
        val ed = TableEditor(flow)
        ed.mergeCells(cells(flow, 0, 0, 1, 1))
        val merged = cells(flow, 0, 0, 0, 0)
        assertEquals(span(0, 0, 1, 1), ed.cellToSplit(merged))
        assertNull(ed.splitCell(merged, rows = 1, cols = 1))

        val apart = ed.splitCell(merged, rows = 2, cols = 2)!!.first
        assertTrue(table.merges.isEmpty())
        assertEquals(2 to 3, cellTexts(flow, table).let { it.size to it[0].size })
        apart.undo()

        val thirds = ed.splitCell(merged, rows = 1, cols = 3)!!.first
        // Cut at 2/9 and 4/9 beside the old line at 3/9, which the row below no longer needs but the middle part keeps.
        assertEquals(listOf(span(0, 0, 1, 0), span(0, 1, 1, 2), span(0, 3, 1, 3)), table.merges)
        assertEquals(listOf(2 / 9.0, 1 / 9.0, 1 / 9.0, 2 / 9.0, 3 / 9.0).map { "%.6f".format(it) }, table.widths.map { "%.6f".format(it) })
        thirds.undo()
        assertEquals(listOf(span(0, 0, 1, 1)), table.merges)
    }

    @Test
    fun randomSplitsKeepTheTextAndAWholeGrid() {
        val rnd = java.util.Random(7)
        repeat(300) { round ->
            val (flow, table) = flowWithTable(rows = 1 + rnd.nextInt(3), cols = 1 + rnd.nextInt(3))
            val ed = TableEditor(flow)
            val undo = mutableListOf<com.neddy.nnotes.core.history.Command>()
            fun text() = flow.paragraphs.map { it.plainText() }.filter { it.isNotEmpty() }.sorted()
            fun state() = Triple(cellTexts(flow, table), table.snapshot(), flow.paragraphs.toList())
            val words = text()
            val states = mutableListOf(state())
            repeat(5) {
                val b = CellIndex(flow.paragraphs).tables.single()
                fun cell() = ed.cellPos(table, rnd.nextInt(b.rows), rnd.nextInt(b.cols))
                val cmd = if (rnd.nextInt(3) == 0) ed.mergeCells(FlowRange(cell(), cell()))?.first
                else ed.splitCell(FlowRange.caret(cell()), 1 + rnd.nextInt(3), 1 + rnd.nextInt(3))?.first
                if (cmd != null) { undo += cmd; states += state() }
                val now = CellIndex(flow.paragraphs).blockOf(table)!!
                assertEquals("round $round", words, text())
                assertEquals(now.rows * now.cols, now.cellCount)
                assertEquals(now.rows, table.minHeights.size)
                assertEquals(1.0, table.widths.sum(), 1e-6)
                for (m in table.merges) {
                    assertTrue(m.rows.last < now.rows && m.cols.last < now.cols && !m.isSingle)
                    assertTrue(table.merges.none { it !== m && it.overlaps(m) })
                }
                for (i in 0 until now.cellCount) if (now.covered(i)) {
                    assertTrue((now.cellFirstPara(i)..now.cellLastPara(i)).all { flow.paragraphs[it].length == 0 })
                }
            }
            while (undo.isNotEmpty()) {
                undo.removeAt(undo.size - 1).undo()
                states.removeAt(states.size - 1)
                assertEquals("undo in round $round", states.last(), state())
            }
        }
    }

    @Test
    fun rowsAndColumnsInsertedThroughAMergeWidenIt() {
        val (flow, table) = flowWithTable(rows = 3, cols = 3)
        val ed = TableEditor(flow)
        ed.mergeCells(cells(flow, 1, 1, 2, 2))
        val (row, caret) = ed.insertRow(table, 2)!!
        assertEquals(listOf(span(1, 1, 3, 2)), table.merges)
        assertEquals(ed.cellPos(table, 2, 0), caret)
        assertEquals(ed.cellPos(table, 1, 1), ed.cellPos(table, 3, 2))
        val col = ed.insertCol(table, 1)!!.first
        assertEquals(listOf(span(1, 2, 3, 3)), table.merges)
        assertEquals(listOf("1,0", "", "1,1|1,2|2,1|2,2", ""), cellTexts(flow, table)[1])
        ed.insertRow(table, 4)
        assertEquals(listOf(span(1, 2, 3, 3)), table.merges)
        ed.deleteRow(table, 4)
        col.undo()
        row.undo()
        assertEquals(listOf(span(1, 1, 2, 2)), table.merges)
    }

    @Test
    fun deletingThroughAMergeShrinksItAndKeepsItsText() {
        val (flow, table) = flowWithTable(rows = 3, cols = 3)
        val ed = TableEditor(flow)
        ed.mergeCells(cells(flow, 0, 0, 1, 1))
        val row = ed.deleteRow(table, 0)!!.first
        assertEquals(listOf(span(0, 0, 0, 1)), table.merges)
        assertEquals(listOf(listOf("0,0|0,1|1,0|1,1", "", "1,2"), listOf("2,0", "2,1", "2,2")), cellTexts(flow, table))
        val col = ed.deleteCol(table, 0)!!.first
        assertTrue(table.merges.isEmpty())
        assertEquals(listOf(listOf("0,0|0,1|1,0|1,1", "1,2"), listOf("2,1", "2,2")), cellTexts(flow, table))
        col.undo()
        row.undo()
        assertEquals(listOf(span(0, 0, 1, 1)), table.merges)
        assertEquals(listOf("0,0|0,1|1,0|1,1", "", "0,2"), cellTexts(flow, table)[0])
    }

    @Test
    fun aMoveCarriesMergesButNeverTearsOne() {
        val (flow, table) = flowWithTable(rows = 4, cols = 2)
        val ed = TableEditor(flow)
        ed.mergeCells(cells(flow, 1, 0, 2, 0))
        ed.mergeCells(cells(flow, 0, 0, 0, 1))
        assertNull(ed.moveRow(table, 1, 3))
        assertNull(ed.moveRow(table, 3, 2))
        assertNull(ed.moveCol(table, 0, 1))
        ed.moveRow(table, 0, 3)!!
        assertEquals(setOf(span(0, 0, 1, 0), span(3, 0, 3, 1)), table.merges.toSet())
        assertEquals(listOf("1,0|2,0", "1,1"), cellTexts(flow, table)[0])
        assertEquals(listOf("0,0|0,1", ""), cellTexts(flow, table)[3])
    }

    @Test
    fun aSelectionRunningIntoAMergedCellTakesItWhole() {
        val (flow, table) = flowWithTable(rows = 3, cols = 2)
        val ed = TableEditor(flow)
        ed.mergeCells(cells(flow, 0, 0, 1, 0))
        // "before" into the first row: the merged cell's second row goes too.
        val end = cells(flow, 0, 0, 0, 1).end
        val (cmd, _) = FlowEditor(flow).replaceRange(FlowRange(FlowPos(0, 2), end), "")
        assertEquals(listOf(listOf("2,0", "2,1")), cellTexts(flow, table))
        assertTrue(table.merges.isEmpty())
        cmd!!.undo()
        assertEquals(listOf(span(0, 0, 1, 0)), table.merges)
        ed.splitCells(cells(flow, 0, 0, 0, 0))
        ed.mergeCells(cells(flow, 1, 0, 2, 1))
        FlowEditor(flow).replaceRange(FlowRange(FlowPos(0, 2), cells(flow, 0, 0, 0, 1).end), "")
        assertEquals(listOf(span(0, 0, 1, 1)), table.merges)
    }

    @Test
    fun copiesOfMergedCellsStayMerged() {
        val (flow, _) = flowWithTable(rows = 3, cols = 3)
        TableEditor(flow).mergeCells(cells(flow, 1, 1, 2, 2))
        val idx = CellIndex(flow.paragraphs)
        val range = cells(flow, 1, 0, 1, 1)
        assertEquals(listOf(span(0, 1, 1, 2)), idx.paragraphsOf(flow.paragraphs, range)!!.first().table!!.merges)
        assertEquals(
            "<table><tr><td>1,0</td><td colspan=\"2\" rowspan=\"2\">1,1 1,2 2,1 2,2</td></tr><tr><td>2,0</td></tr></table>",
            idx.htmlOf(flow.paragraphs, range),
        )
        assertEquals(listOf(span(1, 1, 2, 2)), flow.deepCopy().paragraphs[1].table!!.merges)
    }

    @Test
    fun aCaretNeverStaysInACoveredCell() {
        val (flow, _) = flowWithTable(rows = 2, cols = 3)
        TableEditor(flow).mergeCells(cells(flow, 0, 0, 0, 1))
        val idx = CellIndex(flow.paragraphs)
        val hidden = FlowPos(idx.tables.single().cellFirstPara(0, 1), 0)
        assertEquals(FlowPos(hidden.para + 1, 0), idx.outOfCovered(flow.paragraphs, hidden, forward = true))
        assertEquals(FlowPos(hidden.para - 1, 3), idx.outOfCovered(flow.paragraphs, hidden, forward = false))
        assertEquals(FlowPos(1, 2), idx.outOfCovered(flow.paragraphs, FlowPos(1, 2), forward = true))
    }

    @Test
    fun normalizeUndoesMergesThatAreBrokenOrHideText() {
        val (flow, table) = flowWithTable(rows = 2, cols = 3)
        for (p in listOf(2, 5)) flow.paragraphs[p].runs.clear()
        val good = span(0, 0, 0, 1)
        table.merges = listOf(good, span(0, 1, 1, 1), span(1, 1, 1, 2), span(1, 0, 5, 0), span(1, 0, 1, 0), span(-1, 2, 0, 2))
        assertTrue(normalizeTables(flow))
        assertEquals(listOf(good), table.merges)
        assertFalse(normalizeTables(flow))
    }
}
