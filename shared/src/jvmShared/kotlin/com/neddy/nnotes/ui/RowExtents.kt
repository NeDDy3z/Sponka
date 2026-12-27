package com.neddy.nnotes.ui

/** Where each row of a list starts, for rows of the given [heights] with [gap] between them, in px. */
class RowExtents(heights: IntArray, gap: Int) {
    private val tops = IntArray(heights.size + 1).also { for (i in heights.indices) it[i + 1] = it[i] + heights[i] + gap }

    val total = (tops.last() - gap).coerceAtLeast(0)

    fun top(index: Int): Int = tops[index.coerceIn(0, tops.lastIndex)]

    /** The row at [y] (its gap below included) and how far into it [y] lies. */
    fun at(y: Int): Pair<Int, Int> {
        val found = tops.binarySearch(y, 0, tops.lastIndex)
        val index = if (found >= 0) found else -found - 2
        return index to y - tops[index]
    }
}
