package com.neddy.nnotes.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sign

class NaturalOrderTest {
    private val names = listOf(
        "३", "५ notes", "5", "z", "Z", "a", "-", "٣", "10", "02", "2", "Week ३", "Week 5", "Week z", "Week 10", "week 9", "",
        "é", "e", "E", "e\u0301", "e\u0301a", "ea", "\u0301", "Č", "c", "ł", "ß", "²", "й", "и",
    )

    @Test
    fun theOrderHoldsTogetherAcrossDigitScripts() {
        val c = NaturalOrder
        for (a in names) for (b in names) {
            assertEquals("$a vs $b", -c.compare(b, a).sign, c.compare(a, b).sign)
            for (d in names) {
                if (c.compare(a, b) < 0 && c.compare(b, d) < 0) assertTrue("$a < $b < $d", c.compare(a, d) < 0)
            }
        }
    }

    @Test
    fun aBigMixedFolderSortsWithoutComplaint() {
        val many = (0 until 40).flatMap { names }.shuffled(kotlin.random.Random(7))
        val sorted = many.sortedWith(NaturalOrder)
        for (i in 1 until sorted.size) assertTrue(NaturalOrder.compare(sorted[i - 1], sorted[i]) <= 0)
    }

    @Test
    fun accentsDoNotMoveALetter() {
        assertEquals(
            listOf("Eau", "Ecole", "École 2", "e\u0301cole 10", "Etude", "Zebra"),
            listOf("Zebra", "e\u0301cole 10", "Etude", "École 2", "Eau", "Ecole").sortedWith(NaturalOrder),
        )
        assertEquals(listOf("Čaj", "cibule", "čočka", "dort"), listOf("dort", "čočka", "cibule", "Čaj").sortedWith(NaturalOrder))
        assertTrue(NaturalOrder.compare("é", "e") != 0)
    }

    @Test
    fun numbersStillSortByValue() {
        assertEquals(listOf("Week 5", "week 9", "Week 10"), listOf("Week 10", "Week 5", "week 9").sortedWith(NaturalOrder))
        assertTrue(NaturalOrder.compare("Week ३", "Week 5") < 0)
    }
}
