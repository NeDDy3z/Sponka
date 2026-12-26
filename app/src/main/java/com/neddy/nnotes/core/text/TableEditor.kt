package com.neddy.nnotes.core.text

import com.neddy.nnotes.core.history.Command
import com.neddy.nnotes.core.history.CompositeCommand
import com.neddy.nnotes.core.history.FlowSplice
import com.neddy.nnotes.core.history.FlowTableEdit
import kotlin.math.abs

/**
 * Structural table edits on a [TextFlow], push-after-apply like [FlowEditor]:
 * each op applies itself and returns the [Command] (plus where the caret should
 * go). Row and column changes rebuild the table's paragraph block in one
 * [FlowSplice], reusing the cell paragraphs, alongside a [FlowTableEdit] for the
 * widths and row heights. Every op keeps the invariants [normalizeTables]
 * repairs: whole rows, and body paragraphs on both sides of a table.
 */
class TableEditor(private val flow: TextFlow) {

    private val paras: MutableList<Paragraph> get() = flow.paragraphs

    /**
     * Insert an empty [rows] x [cols] table at [pos] (splitting its paragraph; an
     * empty plain line is replaced). Null when [pos] is inside a table.
     */
    fun insertTable(pos: FlowPos, rows: Int, cols: Int, style: TableStyle): Pair<Command, FlowPos>? {
        val table = FlowTable(FlowTable.even(cols), List(rows) { 0.0 }, style)
        val cells = List(rows * cols) { Paragraph(table = table, cellStart = true) }
        if (paras.isEmpty()) {
            val list = listOf(Paragraph()) + cells + Paragraph()
            return FlowSplice(flow, 0, emptyList(), list).also { it.redo() } to FlowPos(1, 0)
        }
        if (CellIndex(paras).inTable(pos.para)) return null
        val cmds = mutableListOf<Command>()
        var at = pos.para.coerceIn(0, paras.size - 1)
        val para = paras[at]
        val offset = pos.offset.coerceIn(0, para.length)
        var remove = 0
        when {
            para.length == 0 && para.isDefaultStyle() -> remove = 1
            offset == 0 -> Unit
            offset == para.length -> at++
            else -> {
                FlowEditor(flow).replaceRange(FlowRange.caret(FlowPos(at, offset)), "\n").first?.let(cmds::add)
                at++
            }
        }
        val before = paras.getOrNull(at - 1)
        val after = paras.getOrNull(at + remove)
        val list = mutableListOf<Paragraph>()
        if (before == null || before.table != null) list.add(Paragraph())
        list.addAll(cells)
        if (after == null || after.table != null) list.add(Paragraph())
        cmds += FlowSplice(flow, at, paras.subList(at, at + remove).toList(), list).also { it.redo() }
        val firstCell = at + if (list.first().table == null) 1 else 0
        return (if (cmds.size == 1) cmds[0] else CompositeCommand(cmds)) to FlowPos(firstCell, 0)
    }

    /**
     * Replace a selection that crosses cells or tables with [text]: a cell
     * rectangle has its cells emptied (the grid stays) and the text lands in its
     * top-left cell; a mixed selection deletes the covered body text and whole
     * table rows (a fully covered table goes), merging the body ends when no
     * table is left between them.
     */
    fun replaceSelection(
        range: FlowRange,
        text: String,
        style: CharStyle?,
        cells: CellIndex = CellIndex(paras),
    ): Pair<Command?, FlowPos> {
        val r = range.normalized()
        val (cmd, caret) = when (val shape = cells.shapeOf(r)) {
            is SelShape.Cells -> clearCells(shape)
            SelShape.Mixed -> deleteMixed(r, cells)
            SelShape.Text -> FlowEditor(flow).replaceRange(r, "")
        }
        if (text.isEmpty()) return cmd to caret
        val (ins, end) = FlowEditor(flow).replaceRange(FlowRange.caret(caret), text, style)
        return combined(listOfNotNull(cmd, ins)) to end
    }

    /** Empty every cell of [shape]'s rectangle; the caret goes to its top-left cell. */
    fun clearCells(shape: SelShape.Cells): Pair<Command?, FlowPos> {
        val b = shape.block
        val cmds = mutableListOf<Command>()
        val ed = FlowEditor(flow)
        for (row in shape.rows.reversed()) {
            for (col in shape.cols.reversed()) {
                if (!b.hasCell(row, col)) continue
                val f = b.cellFirstPara(row, col)
                val l = b.cellLastPara(row, col)
                ed.replaceRange(FlowRange(FlowPos(f, 0), FlowPos(l, paras[l].length)), "").first?.let(cmds::add)
            }
        }
        return combined(cmds) to FlowPos(b.cellFirstPara(shape.rows.first, shape.cols.first), 0)
    }

    private fun deleteMixed(r: FlowRange, cells: CellIndex): Pair<Command?, FlowPos> {
        val s = r.start
        val e = r.end
        val firstPara = cells.blockAt(s.para)?.first ?: s.para
        val lastPara = cells.blockAt(e.para)?.last ?: e.para
        val ed = FlowEditor(flow)
        val out = mutableListOf<Paragraph>()
        val tableEdits = mutableListOf<Command>()
        var head: Paragraph? = null
        var caretPara: Paragraph? = null
        var caretOffset = 0
        var p = firstPara
        while (p <= lastPara) {
            val b = cells.blockAt(p)
            if (b == null) {
                val para = paras[p]
                if (p == s.para) {
                    head = Paragraph(
                        ed.copyRunsBefore(para, s.offset), para.align, para.indent, para.list, para.checked, para.codeLang,
                        headingLevel = para.headingLevel, quote = para.quote,
                    )
                    out.add(head)
                    caretPara = head
                    caretOffset = head.length
                } else if (p == e.para) {
                    val tail = ed.copyRunsAfter(para, e.offset)
                    if (head != null && out.last() === head) {
                        head.runs.addAll(tail)
                        ed.normalize(head)
                    } else {
                        out.add(
                            Paragraph(
                                tail, para.align, para.indent, para.list, para.checked, para.codeLang,
                                headingLevel = para.headingLevel, quote = para.quote,
                            ),
                        )
                        if (caretPara == null) caretPara = out.last()
                    }
                }
                p++
                continue
            }
            val covered = cells.mixedRows(b, r)
            val kept = (0 until b.rows).filter { it !in covered }
            if (kept.isNotEmpty()) {
                for (row in kept) for (q in b.rowFirstPara(row)..b.rowLastPara(row)) out.add(paras[q])
                val before = b.table.snapshot()
                tableEdits += FlowTableEdit(flow, b.table, before, before.copy(
                    minHeights = kept.map { b.table.minHeightPt(it) },
                    merges = covered.reversed().fold(b.merges) { left, row -> left.onRows { narrowed(it, row) } },
                ))
            }
            p = b.last + 1
        }
        if (out.isEmpty()) out.add(Paragraph())
        val padded = withTableSeparators(out, paras.getOrNull(firstPara - 1), paras.getOrNull(lastPara + 1))
        out.clear()
        out.addAll(padded)
        val splice = FlowSplice(flow, firstPara, paras.subList(firstPara, lastPara + 1).toList(), out).also { it.redo() }
        tableEdits.forEach { it.redo() }
        val target = caretPara ?: out.firstOrNull { it.table == null } ?: out.first()
        val caret = FlowPos(firstPara + out.indexOfFirst { it === target }, caretOffset.coerceAtMost(target.length))
        return combined(listOf(splice) + tableEdits) to caret
    }

    // --- structure (edit mode) ---

    /** Insert an empty row before row [at] (rows = append); cells copy the alignment of their neighbour. */
    fun insertRow(table: FlowTable, at: Int): Pair<Command, FlowPos>? {
        val b = CellIndex(paras).blockOf(table) ?: return null
        val grid = b.grid(paras)
        val row = at.coerceIn(0, grid.size)
        val like = grid.getOrNull(if (row < grid.size) row else row - 1)
        grid.add(row, MutableList(b.cols) { c -> mutableListOf(emptyCell(table, like?.getOrNull(c)?.firstOrNull())) })
        val heights = table.minHeights.toMutableList().apply { add(row.coerceAtMost(size), 0.0) }
        val cmd = rebuild(b, grid, table.snapshot().copy(minHeights = heights, merges = b.merges.onRows { widened(it, row) }))
        return cmd to cellPos(table, row, 0)
    }

    /** Insert an empty column before column [at] (cols = append); it takes an even share of the width. */
    fun insertCol(table: FlowTable, at: Int): Pair<Command, FlowPos>? {
        val b = CellIndex(paras).blockOf(table) ?: return null
        val grid = b.grid(paras)
        val col = at.coerceIn(0, b.cols)
        for (row in grid) {
            val like = row.getOrNull(if (col < row.size) col else col - 1)?.firstOrNull()
            row.add(col, mutableListOf(emptyCell(table, like)))
        }
        val n = b.cols + 1
        val widths = table.widths.map { it * (n - 1) / n }.toMutableList().apply { add(col, 1.0 / n) }
        val cmd = rebuild(b, grid, table.snapshot().copy(widths = FlowTable.normalized(widths), merges = b.merges.onCols { widened(it, col) }))
        return cmd to cellPos(table, 0, col)
    }

    /** Delete row [row]; deleting the last one deletes the table. A merged cell reaching past it shrinks and keeps its text. */
    fun deleteRow(table: FlowTable, row: Int): Pair<Command, FlowPos>? {
        val b = CellIndex(paras).blockOf(table) ?: return null
        if (b.rows <= 1) return deleteTable(table)
        val grid = b.grid(paras)
        if (row !in grid.indices) return null
        for (m in b.merges) if (m.rows.first == row && m.rows.last > row) grid[row + 1][m.cols.first] = grid[row][m.cols.first]
        grid.removeAt(row)
        val heights = table.minHeights.toMutableList().apply { if (row < size) removeAt(row) }
        val cmd = rebuild(b, grid, table.snapshot().copy(minHeights = heights, merges = b.merges.onRows { narrowed(it, row) }))
        return cmd to cellPos(table, (row - 1).coerceAtLeast(0), 0)
    }

    /** Delete column [col]; deleting the last one deletes the table. A merged cell reaching past it shrinks and keeps its text. */
    fun deleteCol(table: FlowTable, col: Int): Pair<Command, FlowPos>? {
        val b = CellIndex(paras).blockOf(table) ?: return null
        if (b.cols <= 1) return deleteTable(table)
        if (col !in 0 until b.cols) return null
        val grid = b.grid(paras)
        for (m in b.merges) if (m.cols.first == col && m.cols.last > col) grid[m.rows.first][col + 1] = grid[m.rows.first][col]
        for (row in grid) row.removeAt(col)
        val widths = table.widths.toMutableList().apply { removeAt(col) }
        val cmd = rebuild(b, grid, table.snapshot().copy(widths = FlowTable.normalized(widths), merges = b.merges.onCols { narrowed(it, col) }))
        return cmd to cellPos(table, 0, (col - 1).coerceAtLeast(0))
    }

    /** Move row [from] so it ends up at index [to]; null when that would tear a merged cell apart. */
    fun moveRow(table: FlowTable, from: Int, to: Int): Command? {
        val b = CellIndex(paras).blockOf(table) ?: return null
        if (from !in 0 until b.rows || to !in 0 until b.rows || from == to) return null
        val merges = b.merges.map { it.copy(rows = moved(it.rows, from, to) ?: return null) }
        val grid = b.grid(paras)
        grid.add(to, grid.removeAt(from))
        val heights = List(b.rows) { table.minHeightPt(it) }.toMutableList()
        heights.add(to, heights.removeAt(from))
        return rebuild(b, grid, table.snapshot().copy(minHeights = heights, merges = merges))
    }

    /** Move column [from] so it ends up at index [to], its width with it; null when that would tear a merged cell apart. */
    fun moveCol(table: FlowTable, from: Int, to: Int): Command? {
        val b = CellIndex(paras).blockOf(table) ?: return null
        if (from !in 0 until b.cols || to !in 0 until b.cols || from == to) return null
        val merges = b.merges.map { it.copy(cols = moved(it.cols, from, to) ?: return null) }
        val grid = b.grid(paras)
        for (row in grid) row.add(to, row.removeAt(from))
        val widths = table.widths.toMutableList()
        widths.add(to, widths.removeAt(from))
        return rebuild(b, grid, table.snapshot().copy(widths = widths, merges = merges))
    }

    /** Whether [range] covers cells that are not one merged cell already. */
    fun canMerge(range: FlowRange): Boolean {
        val (b, span) = CellIndex(paras).cellsIn(range) ?: return false
        return !span.isSingle && span !in b.merges
    }

    /**
     * Merge the cells [range] covers into the top-left one, which keeps its alignment and takes
     * the text of the others in reading order.
     */
    fun mergeCells(range: FlowRange): Pair<Command, FlowPos>? {
        if (!canMerge(range)) return null
        val (b, span) = CellIndex(paras).cellsIn(range) ?: return null
        val grid = b.grid(paras)
        val row = span.rows.first
        val col = span.cols.first
        val top = grid[row][col]
        val align = top.first().align
        val filled = span.rows.flatMap { r -> span.cols.map { c -> grid[r][c] } }.filter { cell -> cell.any { it.length > 0 } }
        for (r in span.rows) for (c in span.cols) grid[r][c] = mutableListOf(emptyCell(b.table, grid[r][c].first()))
        // Copies: undo puts the original paragraphs back as they were.
        grid[row][col] = filled.ifEmpty { listOf(top) }.flatten()
            .mapIndexedTo(mutableListOf()) { i, p -> p.deepCopy().also { it.cellStart = i == 0; it.align = align } }
        val merges = b.merges.filterNot(span::overlaps) + span
        return rebuild(b, grid, b.table.snapshot().copy(merges = merges)) to cellPos(b.table, row, col)
    }

    /** Whether [range] is in one cell, or touches a merged one. */
    fun canSplit(range: FlowRange): Boolean =
        CellIndex(paras).cellsIn(range)?.let { (b, span) -> span.isSingle || b.merges.any(span::overlaps) } ?: false

    /** The one cell, merged or not, that [range] is in; null when it covers several. */
    fun cellToSplit(range: FlowRange): CellSpan? =
        CellIndex(paras).cellsIn(range)?.let { (b, span) -> span.takeIf { it.isSingle || it in b.merges } }

    /**
     * Cut the one cell [range] is in into [rows] x [cols], as Word does: the text stays in the first
     * part and the rest of the table keeps its look, its cells reaching over the lines added here.
     */
    fun splitCell(range: FlowRange, rows: Int, cols: Int): Pair<Command, FlowPos>? {
        val target = cellToSplit(range) ?: return null
        if (rows < 1 || cols < 1 || rows * cols == 1) return null
        val b = CellIndex(paras).cellsIn(range)?.first ?: return null
        val table = b.table
        val oldCols = table.widths.runningFold(0.0, Double::plus)
        val oldRows = List(b.rows + 1) { it.toDouble() }
        val colCuts = cuts(oldCols, target.cols, cols, FlowTable.MIN_FRACTION)
        val rowCuts = cuts(oldRows, target.rows, rows, 1e-6)
        val newCols = (oldCols + colCuts).distinct().sorted()
        val newRows = (oldRows + rowCuts).distinct().sorted()
        fun between(edges: List<Double>, from: Double, to: Double) = edges.indexOf(from) until edges.indexOf(to)

        val old = b.grid(paras)
        val grid = List(newRows.size - 1) { arrayOfNulls<List<Paragraph>>(newCols.size - 1) }
        val merges = mutableListOf<CellSpan>()
        fun put(span: CellSpan, text: List<Paragraph>) {
            for (r in span.rows) for (c in span.cols) grid[r][c] = listOf(emptyCell(table, text.first()))
            grid[span.rows.first][span.cols.first] = text
            if (!span.isSingle) merges += span
        }
        for (r in 0 until b.rows) for (c in 0 until b.cols) {
            val span = b.spanAt(r, c)
            if (span == target || span.rows.first != r || span.cols.first != c) continue
            put(
                CellSpan(
                    between(newRows, oldRows[r], oldRows[span.rows.last + 1]),
                    between(newCols, oldCols[c], oldCols[span.cols.last + 1]),
                ),
                old[r][c],
            )
        }
        val text = old[target.rows.first][target.cols.first]
        for (i in 0 until rows) for (j in 0 until cols) {
            put(
                CellSpan(between(newRows, rowCuts[i], rowCuts[i + 1]), between(newCols, colCuts[j], colCuts[j + 1])),
                if (i == 0 && j == 0) text else listOf(emptyCell(table, text.first())),
            )
        }
        val after = table.snapshot().copy(
            widths = FlowTable.normalized(newCols.zipWithNext { from, to -> to - from }),
            minHeights = newRows.zipWithNext { from, to -> table.minHeightPt(from.toInt()) * (to - from) },
            merges = merges,
        )
        val cmd = rebuild(b, grid.map { row -> row.map { it.orEmpty() } }, after)
        return cmd to cellPos(table, newRows.indexOf(rowCuts[0]), newCols.indexOf(colCuts[0]))
    }

    /**
     * Where [span] of the lines at [edges] is cut into [parts]: along the lines it already has when
     * there are just as many, else evenly, moved to a line of its own when one is within [snap].
     */
    private fun cuts(edges: List<Double>, span: IntRange, parts: Int, snap: Double): List<Double> {
        val own = edges.subList(span.first, span.last + 2)
        if (parts == own.size - 1) return own
        val step = (own.last() - own.first()) / parts
        val inner = own.subList(1, own.size - 1)
        return List(parts + 1) { i ->
            val at = own.first() + step * i
            when (i) {
                0 -> own.first()
                parts -> own.last()
                else -> inner.minByOrNull { abs(it - at) }?.takeIf { abs(it - at) < minOf(snap, step / 2) } ?: at
            }
        }
    }

    /** Take apart every merged cell [range] touches: the text stays in its first cell, the others come back empty. */
    fun splitCells(range: FlowRange): Command? {
        val (b, span) = CellIndex(paras).cellsIn(range) ?: return null
        return setSnapshot(b.table, b.table.snapshot().copy(merges = b.merges.filterNot(span::overlaps)))
    }

    /** Remove the whole table; the caret lands on the paragraph that followed it. */
    fun deleteTable(table: FlowTable): Pair<Command, FlowPos>? {
        val b = CellIndex(paras).blockOf(table) ?: return null
        val removed = paras.subList(b.first, b.last + 1).toList()
        val cmd = FlowSplice(flow, b.first, removed, emptyList()).also { it.redo() }
        return cmd to FlowPos(b.first.coerceAtMost(paras.size - 1).coerceAtLeast(0), 0)
    }

    /** Replace the table's geometry/look wholesale (width drags, row heights, restyle, the magic wand). */
    fun setSnapshot(table: FlowTable, after: TableSnapshot): Command? {
        val before = table.snapshot()
        if (before == after) return null
        return FlowTableEdit(flow, table, before, after).also { it.redo() }
    }

    /** The caret position at the start of cell ([row], [col]) of [table], clamped into the grid. */
    fun cellPos(table: FlowTable, row: Int, col: Int): FlowPos {
        val b = CellIndex(paras).blockOf(table) ?: return FlowPos.START
        val r = row.coerceIn(0, b.rows - 1)
        val c = col.coerceIn(0, b.cols - 1)
        val span = b.spanAt(r, c)
        return FlowPos(if (b.hasCell(r, c)) b.cellFirstPara(span.rows.first, span.cols.first) else b.first, 0)
    }

    private fun List<CellSpan>.onRows(to: (IntRange) -> IntRange): List<CellSpan> =
        map { it.copy(rows = to(it.rows)) }.filter { !it.rows.isEmpty() && !it.isSingle }

    private fun List<CellSpan>.onCols(to: (IntRange) -> IntRange): List<CellSpan> =
        map { it.copy(cols = to(it.cols)) }.filter { !it.cols.isEmpty() && !it.isSingle }

    /** [span] once a line is inserted before line [at]. */
    private fun widened(span: IntRange, at: Int): IntRange =
        (if (span.first >= at) span.first + 1 else span.first)..(if (span.last >= at) span.last + 1 else span.last)

    /** [span] once line [gone] is deleted. */
    private fun narrowed(span: IntRange, gone: Int): IntRange =
        (if (span.first > gone) span.first - 1 else span.first)..(if (span.last >= gone) span.last - 1 else span.last)

    /** [span] once line [from] is moved to [to], or null when its lines no longer lie together with the first one first. */
    private fun moved(span: IntRange, from: Int, to: Int): IntRange? {
        val at = span.map { i ->
            when {
                i == from -> to
                from < to && i in from..to -> i - 1
                to < from && i in to..from -> i + 1
                else -> i
            }
        }
        return (at.min()..at.max()).takeIf { it.count() == at.size && it.first == at.first() }
    }

    private fun emptyCell(table: FlowTable, like: Paragraph?): Paragraph =
        Paragraph(align = like?.align ?: ParaAlign.LEFT, table = table, cellStart = true)

    private fun rebuild(b: TableBlock, grid: List<List<List<Paragraph>>>, after: TableSnapshot): Command {
        val old = paras.subList(b.first, b.last + 1).toList()
        val new = grid.flatMap { row -> row.flatten() }
        val splice = FlowSplice(flow, b.first, old, new).also { it.redo() }
        val edit = FlowTableEdit(flow, b.table, b.table.snapshot(), after).also { it.redo() }
        return CompositeCommand(listOf(splice, edit))
    }

    private fun combined(cmds: List<Command>): Command? = when {
        cmds.isEmpty() -> null
        cmds.size == 1 -> cmds[0]
        else -> CompositeCommand(cmds)
    }
}
