package com.neddy.nnotes.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCurlGeometryTest {
    private val w = 400.0
    private val h = 600.0

    private fun at(p: Double, u: Double, v: Double, grab: Double = 0.5, lift: Double = 0.0, front: Boolean = true): Pair<Double, Double> {
        val g = PageCurl.Geometry(w, h, p, grab, lift)
        g.place(u, v, front, -0.34)
        return g.x to g.y
    }

    @Test fun atRestTheSheetLiesFlat() {
        val (x, y) = at(0.0, 100.0, 250.0)
        assertEquals(100.0, x, 0.5)
        assertEquals(250.0, y, 0.5)
    }

    @Test fun turnedOverTheSheetLiesMirroredPastItsBinding() {
        val (x, y) = at(1.0, 300.0, 200.0, front = false)
        assertEquals(-300.0, x, 2.0)
        assertEquals(200.0, y, 2.0)
    }

    @Test fun theBindingNeverLiftsHoweverTheCornerIsHeld() {
        for (p in listOf(0.1, 0.3, 0.5, 0.7, 0.9)) for (grab in listOf(0.0, 1.0)) for (lift in listOf(-0.5, 0.5)) {
            for (v in listOf(0.0, h)) {
                val (x, y) = at(p, 0.0, v, grab, lift)
                assertEquals(0.0, x, 1.0)
                assertEquals(v, y, 1.0)
            }
        }
    }

    @Test fun midTurnTheFreeEdgeHasMovedTowardTheBinding() {
        val (x, _) = at(0.5, w, h / 2, front = false)
        assertTrue("free edge at $x", x < w * 0.25)
    }

    @Test fun theHeldEdgeTipsTheWayTheFingerMoves() {
        for (grab in listOf(0.3, 0.5, 0.7)) for (p in listOf(0.2, 0.4, 0.6)) {
            val level = at(p, w, h * grab, grab, front = false).second
            assertTrue("up at $grab, $p", at(p, w, h * grab, grab, lift = -0.2, front = false).second < level)
            assertTrue("down at $grab, $p", at(p, w, h * grab, grab, lift = 0.2, front = false).second > level)
        }
    }

    @Test fun aHeldBottomCornerTurnsAheadOfTheTop() {
        assertTrue(at(0.3, w, h, grab = 1.0, front = false).first < at(0.3, w, 0.0, grab = 1.0, front = false).first)
    }

    @Test fun theFreeEdgeLiesUnderTheFinger() {
        val left = 40f
        val right = left + w.toFloat()
        for (x in listOf(left + 60f, left + 200f, left + 380f)) {
            val on = PageCurl.progressAt(x, left, right, spread = false, forward = true)
            assertEquals(x - left, (w - 2 * w * on).toFloat(), 0.01f)
            // Turning back, the sheet unrolls: it is drawn at what is left of the turn.
            val back = 1 - PageCurl.progressAt(x, left, right, spread = false, forward = false)
            assertEquals(x - left, (w - 2 * w * back).toFloat(), 0.01f)
        }
    }
}
