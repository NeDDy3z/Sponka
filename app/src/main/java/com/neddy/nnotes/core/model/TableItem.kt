package com.neddy.nnotes.core.model

import com.neddy.nnotes.core.geometry.Affine
import com.neddy.nnotes.core.geometry.Geometry
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.pal.Pen
import com.neddy.nnotes.core.pal.Renderer
import com.neddy.nnotes.core.shapes.PathRole
import com.neddy.nnotes.core.shapes.ShapePainter
import com.neddy.nnotes.core.shapes.ShapePath
import kotlin.math.max

/** What the table tool and a table's Change style both set, colour aside. */
data class TableLook(val width: Double, val box: BoxStyle, val lines: TableLines) {
    fun applyTo(t: TableItem) {
        t.strokeWidth = width
        t.box = box
        t.lines = lines
    }

    companion object {
        fun of(t: TableItem) = TableLook(t.strokeWidth, t.box, t.lines)
    }
}

/** How a table's lines look beyond colour and thickness: dashes and glow. */
data class TableLines(
    val dashed: Boolean = false,
    val dashLength: Double = 10.0,
    val dashGap: Double = 8.0,
    val neon: Boolean = false,
    val neonStrength: Double = 0.6,
)

/** A cell's own fill and border, drawn over the table's. */
data class CellStyle(val fill: Rgba? = null, val border: Rgba? = null, val borderWidth: Double = 0.0) {
    val isEmpty: Boolean get() = fill == null && border == null
}

/** The block of cells where [rows] and [cols] cross. */
data class CellRange(val rows: IntRange, val cols: IntRange) {
    val isSingle: Boolean get() = rows.first == rows.last && cols.first == cols.last
    val anchor: Pair<Int, Int> get() = rows.first to cols.first

    fun contains(row: Int, col: Int) = row in rows && col in cols
    fun overlaps(o: CellRange) = rows.first <= o.rows.last && o.rows.first <= rows.last && cols.first <= o.cols.last && o.cols.first <= cols.last
    fun union(o: CellRange) = CellRange(
        minOf(rows.first, o.rows.first)..maxOf(rows.last, o.rows.last),
        minOf(cols.first, o.cols.first)..maxOf(cols.last, o.cols.last),
    )
}

/** Grid table in [rect]. Column and row sizes are fractions that sum to 1, so it scales. Only lines are drawn. */
class TableItem(
    var rect: Rect,
    colFractions: List<Double>,
    rowFractions: List<Double>,
    var strokeRgba: Rgba,
    var strokeWidth: Double = 2.0,
) : CanvasItem, Resizable {

    override val kind = KIND
    override val resizable = true
    override var locked = false
    override var layer = 0
    override var link: String? = null

    /** The frame around the grid: its fill, an outline of its own and rounded corners. */
    var box: BoxStyle = BoxStyle.NONE

    /** Dashes and glow on every line, the frame's included. */
    var lines: TableLines = TableLines()

    /** Cells styled on their own, keyed by (row, column). */
    val cells: MutableMap<Pair<Int, Int>, CellStyle> = mutableMapOf()

    /** Blocks drawn as one cell, never overlapping. Only a block's top-left cell has a style. */
    val merges: MutableSet<CellRange> = mutableSetOf()

    val colFractions: MutableList<Double> = colFractions.toMutableList()
    val rowFractions: MutableList<Double> = rowFractions.toMutableList()

    val cols: Int get() = colFractions.size
    val rows: Int get() = rowFractions.size

    /** The cell at ([row], [col]), or the whole merged block it belongs to. */
    fun blockAt(row: Int, col: Int): CellRange = merges.firstOrNull { it.contains(row, col) } ?: CellRange(row..row, col..col)

    fun cellRect(row: Int, col: Int): Rect {
        val b = blockAt(row, col)
        val left = colX(b.cols.first)
        val top = rowY(b.rows.first)
        return Rect(left, top, colX(b.cols.last + 1) - left, rowY(b.rows.last + 1) - top)
    }

    /** [range] grown until no merged block is cut by its edge. */
    fun grown(range: CellRange): CellRange {
        val next = merges.filter { it.overlaps(range) }.fold(range) { a, b -> a.union(b) }
        return if (next == range) range else grown(next)
    }

    fun canMerge(range: CellRange): Boolean = grown(range).let { !it.isSingle && it !in merges }

    /** Joins [range], grown over any block it cuts, into one cell styled as its top-left one. */
    fun merge(range: CellRange) {
        if (!canMerge(range)) return
        val block = grown(range)
        split(block)
        merges += block
        cells.keys.removeAll { it != block.anchor && block.contains(it.first, it.second) }
    }

    fun canSplit(range: CellRange): Boolean = merges.any { it.overlaps(range) }

    /** Takes apart every merged block touching [range]. */
    fun split(range: CellRange) {
        merges.removeAll { it.overlaps(range) }
    }

    fun setCell(row: Int, col: Int, style: CellStyle) {
        if (style.isEmpty) cells.remove(row to col) else cells[row to col] = style
    }

    /** Absolute x of the [i]-th vertical line (0 = left edge, [cols] = right edge). */
    fun colX(i: Int): Double {
        var f = 0.0
        for (k in 0 until i.coerceIn(0, cols)) f += colFractions[k]
        return rect.left + f * rect.w
    }

    /** Absolute y of the [j]-th horizontal line (0 = top edge, [rows] = bottom edge). */
    fun rowY(j: Int): Double {
        var f = 0.0
        for (k in 0 until j.coerceIn(0, rows)) f += rowFractions[k]
        return rect.top + f * rect.h
    }

    /** The lines between cells, broken where a merged block covers them. */
    fun innerLines(): List<Pair<Pt, Pt>> =
        (1 until cols).flatMap { i ->
            openRuns(rows, merges.filter { i > it.cols.first && i <= it.cols.last }.map { it.rows })
                .map { Pt(colX(i), rowY(it.first)) to Pt(colX(i), if (it.last == rows - 1) rect.bottom else rowY(it.last + 1)) }
        } + (1 until rows).flatMap { j ->
            openRuns(cols, merges.filter { j > it.rows.first && j <= it.rows.last }.map { it.cols })
                .map { Pt(colX(it.first), rowY(j)) to Pt(if (it.last == cols - 1) rect.right else colX(it.last + 1), rowY(j)) }
        }

    override fun paint(r: Renderer) {
        val pen = Pen(color = strokeRgba, width = strokeWidth, cosmetic = false, dashed = lines.dashed, dashOn = lines.dashLength, dashGap = lines.dashGap)
        val frame = box.border?.takeIf { box.outlined }?.let { pen.copy(color = it, width = box.borderWidth) } ?: pen
        // No rounder than the outer cells, so no inner line pokes out past a corner.
        val corner = listOf(box.corner, colFractions.first() * rect.w, colFractions.last() * rect.w, rowFractions.first() * rect.h, rowFractions.last() * rect.h)
            .min().coerceAtLeast(0.0)
        val ring = if (corner > 0.0) TextItem.roundedRect(rect, corner) else null
        box.fill?.let { if (ring != null) r.fillPolygon(ring, it) else r.fillRect(rect, it) }
        val inner = innerLines().map { (a, b) -> ShapePath.lines(listOf(a, b), closed = false) }
        val edge = ShapePath.lines(ring ?: listOf(Pt(rect.left, rect.top), Pt(rect.right, rect.top), Pt(rect.right, rect.bottom), Pt(rect.left, rect.bottom)), closed = true)
        val shown = cells.filterKeys { (row, col) -> row < rows && col < cols }
        shown.forEach { (at, c) -> c.fill?.let { r.fillRect(cellRect(at.first, at.second), it) } }
        if (inner.isNotEmpty()) strokeLines(r, ShapePath(inner, PathRole.STROKE_ONLY), pen)
        strokeLines(r, ShapePath(listOf(edge), PathRole.STROKE_ONLY), frame)
        shown.forEach { (at, c) ->
            val b = c.border ?: return@forEach
            val cell = cellRect(at.first, at.second)
            val outline = ShapePath.lines(listOf(Pt(cell.left, cell.top), Pt(cell.right, cell.top), Pt(cell.right, cell.bottom), Pt(cell.left, cell.bottom)), closed = true)
            strokeLines(r, ShapePath(listOf(outline), PathRole.STROKE_ONLY), pen.copy(color = b, width = c.borderWidth))
        }
    }

    private fun strokeLines(r: Renderer, path: ShapePath, pen: Pen) {
        if (lines.neon) Outline.paintNeon(r, listOf(path), null, pen, lines.neonStrength, paintBounds())
        else ShapePainter.stroke(r, listOf(path), pen)
    }

    private val widest: Double get() = maxOf(strokeWidth, if (box.outlined) box.borderWidth else 0.0, cells.values.maxOfOrNull { it.borderWidth } ?: 0.0)

    override fun bounds(): Rect = rect.outset(widest / 2.0 + 1.0)

    override fun paintBounds(): Rect =
        if (lines.neon) bounds().outset(Outline.glowRadius(widest, lines.neonStrength) * 2.0 + 4.0) else bounds()

    override fun translate(dx: Double, dy: Double) { rect = rect.translate(dx, dy) }

    override fun contains(p: Pt): Boolean = rect.contains(p)

    override fun centroid(): Pt = rect.center

    override fun intersectsCircle(cx: Double, cy: Double, radius: Double): Boolean {
        val p = Pt(cx, cy)
        if (bounds().distanceTo(p) > radius) return false
        val tol = radius + strokeWidth / 2.0
        // Any of the four borders or interior lines within tolerance counts as a hit.
        val corners = listOf(Pt(rect.left, rect.top), Pt(rect.right, rect.top), Pt(rect.right, rect.bottom), Pt(rect.left, rect.bottom))
        return Outline.nearPolyline(corners, p, tol, closed = true) ||
            innerLines().any { (a, b) -> Geometry.distancePointToSegment(p, a, b) <= tol }
    }

    override fun geometry(): GeoHandle = RectHandle(rect)

    override fun setGeometry(handle: GeoHandle) {
        if (handle is RectHandle) rect = handle.rect
    }

    override fun snapshotGeometry(): GeometrySnapshot =
        TableSnapshot(rect, colFractions.toList(), rowFractions.toList(), strokeWidth, cells.toMap(), merges.toSet())

    override fun restoreGeometry(snap: GeometrySnapshot) {
        if (snap !is TableSnapshot) return
        rect = snap.rect
        colFractions.clear(); colFractions.addAll(snap.cols)
        rowFractions.clear(); rowFractions.addAll(snap.rows)
        strokeWidth = snap.strokeWidth
        cells.clear(); cells.putAll(snap.cells)
        merges.clear(); merges.addAll(snap.merges)
    }

    /** Scale (and, for a rotation, re-fit upright) the box; fractions are relative, so they follow. */
    override fun applyTransform(t: Affine) {
        strokeWidth *= t.linearScale
        val corners = listOf(
            t.apply(Pt(rect.left, rect.top)), t.apply(Pt(rect.right, rect.top)),
            t.apply(Pt(rect.right, rect.bottom)), t.apply(Pt(rect.left, rect.bottom)),
        )
        rect = Rect.bounding(corners)
    }

    // --- structure edits ---

    /** Insert a column of average width before column [at] (0..cols), keeping the others' proportions. */
    fun insertColumn(at: Int) {
        if (cols >= MAX_LINES) return
        insertLine(colFractions, at)
        moveCells { (r, c) -> r to if (c >= at) c + 1 else c }
        moveMerges { it.copy(cols = widened(it.cols, at)) }
    }

    /** Insert a row of average height before row [at] (0..rows), keeping the others' proportions. */
    fun insertRow(at: Int) {
        if (rows >= MAX_LINES) return
        insertLine(rowFractions, at)
        moveCells { (r, c) -> (if (r >= at) r + 1 else r) to c }
        moveMerges { it.copy(rows = widened(it.rows, at)) }
    }

    /** Remove columns [range] (at least one column always stays), renormalizing the rest. */
    fun removeColumns(range: IntRange) {
        val n = cols
        removeLines(colFractions, range)
        if (cols == n) return
        moveCells { (r, c) -> blockAt(r, c).cols.firstOrNull { it !in range }?.let { kept -> r to kept - range.count { it < kept } } }
        moveMerges { it.copy(cols = narrowed(it.cols, range)) }
    }

    /** Remove rows [range] (at least one row always stays), renormalizing the rest. */
    fun removeRows(range: IntRange) {
        val n = rows
        removeLines(rowFractions, range)
        if (rows == n) return
        moveCells { (r, c) -> blockAt(r, c).rows.firstOrNull { it !in range }?.let { kept -> kept - range.count { it < kept } to c } }
        moveMerges { it.copy(rows = narrowed(it.rows, range)) }
    }

    /** Gives columns [range] the same width, together as wide as before. */
    fun evenColumns(range: IntRange) = evenOut(colFractions, range)

    /** Gives rows [range] the same height, together as tall as before. */
    fun evenRows(range: IntRange) = evenOut(rowFractions, range)

    /** Re-place every merged block by [to]; one left empty or with a single cell goes. */
    private fun moveMerges(to: (CellRange) -> CellRange) {
        val moved = merges.map(to).filter { !it.rows.isEmpty() && !it.cols.isEmpty() && !it.isSingle }
        merges.clear()
        merges.addAll(moved)
    }

    /** Re-key every styled cell by [to]; a null key drops it. */
    private fun moveCells(to: (Pair<Int, Int>) -> Pair<Int, Int>?) {
        val moved = cells.mapNotNull { (k, v) -> to(k)?.let { it to v } }
        cells.clear()
        cells.putAll(moved)
    }

    /** Moves the far ([atEnd]) or near edge of columns [first]..[last] to [x]. The table grows or shrinks on that side. */
    fun resizeColumnRange(first: Int, last: Int, x: Double, atEnd: Boolean) {
        val (origin, size) = resizeRange(colFractions, rect.left, rect.w, first, last, x, atEnd) ?: return
        rect = Rect(origin, rect.y, size, rect.h)
    }

    /** [resizeColumnRange] for rows [first]..[last], moving their bottom ([atEnd]) or top edge to [y]. */
    fun resizeRowRange(first: Int, last: Int, y: Double, atEnd: Boolean) {
        val (origin, size) = resizeRange(rowFractions, rect.top, rect.h, first, last, y, atEnd) ?: return
        rect = Rect(rect.x, origin, rect.w, size)
    }

    /** Move interior vertical line [i] (1..cols-1) to absolute x, resizing its two neighbour columns. */
    fun moveColumnLine(i: Int, x: Double) {
        if (i < 1 || i >= cols) return
        val leftEdge = colX(i - 1)
        val rightEdge = colX(i + 1)
        val span = rightEdge - leftEdge
        if (span <= 0) return
        val minFrac = MIN_CELL / rect.w
        val spanFrac = span / rect.w
        // When the pair is too narrow for two min cells, split it evenly instead of clamping to an inverted range.
        val newLeft = if (spanFrac <= 2 * minFrac) spanFrac / 2
            else ((x - leftEdge) / rect.w).coerceIn(minFrac, spanFrac - minFrac)
        val pairTotal = colFractions[i - 1] + colFractions[i]
        colFractions[i - 1] = newLeft
        colFractions[i] = pairTotal - newLeft
    }

    /** Move interior horizontal line [j] (1..rows-1) to absolute y, resizing its two neighbour rows. */
    fun moveRowLine(j: Int, y: Double) {
        if (j < 1 || j >= rows) return
        val topEdge = rowY(j - 1)
        val bottomEdge = rowY(j + 1)
        val span = bottomEdge - topEdge
        if (span <= 0) return
        val minFrac = MIN_CELL / rect.h
        val spanFrac = span / rect.h
        // When the pair is too short for two min cells, split it evenly instead of clamping to an inverted range.
        val newTop = if (spanFrac <= 2 * minFrac) spanFrac / 2
            else ((y - topEdge) / rect.h).coerceIn(minFrac, spanFrac - minFrac)
        val pairTotal = rowFractions[j - 1] + rowFractions[j]
        rowFractions[j - 1] = newTop
        rowFractions[j] = pairTotal - newTop
    }

    /** The interior vertical line nearest [p] within [tol] (1..cols-1), or -1. */
    fun columnLineNear(p: Pt, tol: Double): Int {
        if (p.y < rect.top - tol || p.y > rect.bottom + tol) return -1
        for (i in 1 until cols) if (kotlin.math.abs(p.x - colX(i)) <= tol) return i
        return -1
    }

    /** The interior horizontal line nearest [p] within [tol] (1..rows-1), or -1. */
    fun rowLineNear(p: Pt, tol: Double): Int {
        if (p.x < rect.left - tol || p.x > rect.right + tol) return -1
        for (j in 1 until rows) if (kotlin.math.abs(p.y - rowY(j)) <= tol) return j
        return -1
    }

    companion object {
        const val KIND = "table"
        const val MIN_CELL = 12.0
        const val MAX_LINES = 64

        /** The stretches of 0 until [n] that none of [covered] holds. */
        private fun openRuns(n: Int, covered: List<IntRange>): List<IntRange> {
            val runs = ArrayList<IntRange>()
            var from = 0
            for (c in covered.sortedBy { it.first }) {
                if (c.first > from) runs += from until c.first
                from = c.last + 1
            }
            if (from < n) runs += from until n
            return runs
        }

        private fun widened(span: IntRange, at: Int) = (if (span.first >= at) span.first + 1 else span.first)..(if (span.last >= at) span.last + 1 else span.last)

        private fun narrowed(span: IntRange, gone: IntRange): IntRange {
            val first = span.first - gone.count { it < span.first }
            return first until first + span.count { it !in gone }
        }

        /** Whether lines [range] differ in size by more than rounding. */
        fun uneven(fr: List<Double>, range: IntRange): Boolean = fr.slice(range).let { it.max() - it.min() > 1e-6 }

        private fun evenOut(fr: MutableList<Double>, range: IntRange) {
            val each = fr.slice(range).average()
            for (i in range) fr[i] = each
        }

        private fun insertLine(fr: MutableList<Double>, at: Int) {
            if (fr.size >= MAX_LINES) return
            val k = fr.size.toDouble() / (fr.size + 1)
            for (i in fr.indices) fr[i] = fr[i] * k
            fr.add(at.coerceIn(0, fr.size), 1.0 / (fr.size + 1))
        }

        private fun removeLines(fr: MutableList<Double>, range: IntRange) {
            val drop = range.filter { it in fr.indices }
            if (drop.isEmpty() || drop.size >= fr.size) return
            for (i in drop.sortedDescending()) fr.removeAt(i)
            renormalize(fr)
        }

        /** Rescale lines [first]..[last] of a table side at [origin] spanning [size] so the dragged
         *  edge lands on [to]; returns the side's new origin and size, or null when out of range. */
        private fun resizeRange(
            fr: MutableList<Double>, origin: Double, size: Double,
            first: Int, last: Int, to: Double, atEnd: Boolean,
        ): Pair<Double, Double>? {
            if (first < 0 || last >= fr.size || first > last || size <= 0) return null
            val widths = fr.map { it * size }
            val a = origin + widths.take(first).sum()
            val b = a + widths.subList(first, last + 1).sum()
            val old = b - a
            if (old <= 0) return null
            val smallest = widths.subList(first, last + 1).min()
            val minSpan = old * (MIN_CELL / smallest).coerceAtMost(1.0)
            val span = (if (atEnd) to - a else b - to).coerceAtLeast(minSpan)
            val k = span / old
            val next = widths.mapIndexed { i, w -> if (i in first..last) w * k else w }
            val total = next.sum()
            for (i in fr.indices) fr[i] = next[i] / total
            return (if (atEnd) origin else origin + old - span) to total
        }

        internal fun renormalize(fr: MutableList<Double>) {
            val sum = fr.sum()
            if (sum <= 0) { val e = 1.0 / fr.size; for (i in fr.indices) fr[i] = e } else for (i in fr.indices) fr[i] = fr[i] / sum
        }

        /** A fresh table of [cols]×[rows] even cells filling [rect]. */
        fun create(rect: Rect, cols: Int, rows: Int, strokeRgba: Rgba, strokeWidth: Double = 2.0): TableItem {
            val c = cols.coerceIn(1, MAX_LINES)
            val r = rows.coerceIn(1, MAX_LINES)
            return TableItem(rect, List(c) { 1.0 / c }, List(r) { 1.0 / r }, strokeRgba, strokeWidth)
        }
    }
}

/** Snapshot of a table's geometry (box + line distribution + line width) for undo. */
private data class TableSnapshot(
    val rect: Rect,
    val cols: List<Double>,
    val rows: List<Double>,
    val strokeWidth: Double,
    val cells: Map<Pair<Int, Int>, CellStyle>,
    val merges: Set<CellRange>,
) : GeometrySnapshot
