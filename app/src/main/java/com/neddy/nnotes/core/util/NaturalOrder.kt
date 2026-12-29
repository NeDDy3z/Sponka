package com.neddy.nnotes.core.util

import com.neddy.nnotes.core.search.SearchFold

/** Orders names as people read them: case and accents aside ("é" sorts as "e"), with runs of digits compared as numbers ("Week 9" before "Week 10"). */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = letterFrom(a, 0)
        var j = letterFrom(b, 0)
        while (i < a.length && j < b.length) {
            if (a[i].isDigit() && b[j].isDigit()) {
                val endA = digitsEnd(a, i)
                val endB = digitsEnd(b, j)
                val byValue = compareNumbers(a, skipZeros(a, i, endA), endA, b, skipZeros(b, j, endB), endB)
                if (byValue != 0) return byValue
                i = letterFrom(a, endA)
                j = letterFrom(b, endB)
                continue
            }
            val byChar = rank(a[i]).compareTo(rank(b[j]))
            if (byChar != 0) return byChar
            i = letterFrom(a, i + 1)
            j = letterFrom(b, j + 1)
        }
        val byRest = (a.length - i).compareTo(b.length - j)
        return if (byRest != 0) byRest else a.compareTo(b)
    }

    // A number from any script sorts where ASCII digits do, or Hindi digits would sort by value against 5 but by code against letters.
    private fun rank(c: Char): Char = if (c.isDigit()) '0' else SearchFold.fold(c, matchCase = false)

    /** Past the accents written as characters of their own, as in names that come from a Mac. */
    private fun letterFrom(s: String, from: Int): Int {
        var k = from
        while (k < s.length && SearchFold.fold(s[k], matchCase = false) == SearchFold.IGNORE) k++
        return k
    }

    private fun digitsEnd(s: String, from: Int): Int {
        var k = from
        while (k < s.length && s[k].isDigit()) k++
        return k
    }

    private fun skipZeros(s: String, from: Int, end: Int): Int {
        var k = from
        while (k < end - 1 && s[k].digitToInt() == 0) k++
        return k
    }

    private fun compareNumbers(a: String, fromA: Int, endA: Int, b: String, fromB: Int, endB: Int): Int {
        val byLength = (endA - fromA).compareTo(endB - fromB)
        if (byLength != 0) return byLength
        for (k in 0 until endA - fromA) {
            val byDigit = a[fromA + k].digitToInt().compareTo(b[fromB + k].digitToInt())
            if (byDigit != 0) return byDigit
        }
        return 0
    }
}
