package com.neddy.nnotes.core.stroke

import com.neddy.nnotes.core.geometry.Pt
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class CircleLassoTest {

    private fun ring(r: Double, turn: Double) = List(40) { val a = turn * it / 39; Pt(100 + r * cos(a), 100 + r * sin(a)) }

    @Test fun aClosedCircleIsALoop() {
        assertNotNull(CircleLasso.loop(ring(50.0, 2 * Math.PI * 0.97), 1.0))
    }

    @Test fun anOpenArcIsInk() {
        assertNull(CircleLasso.loop(ring(50.0, Math.PI * 1.3), 1.0))
    }

    @Test fun aSmallLoopIsALetter() {
        assertNull(CircleLasso.loop(ring(5.0, 2 * Math.PI), 1.0))
    }

    @Test fun aLineBackAndForthIsInk() {
        assertNull(CircleLasso.loop(List(20) { Pt(if (it < 10) it * 10.0 else (19 - it) * 10.0, 50.0 + (it % 2)) }, 1.0))
    }
}
