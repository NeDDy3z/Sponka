package com.neddy.nnotes.core.shapes

import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.vector.PathFlattener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CircuitKindsTest {

    private val box = Rect(10.0, 20.0, 140.0, 100.0)

    private fun onEdge(r: Rect, x: Double, y: Double) =
        kotlin.math.abs(x - r.left) < 1e-9 || kotlin.math.abs(x - r.right) < 1e-9 ||
            kotlin.math.abs(y - r.top) < 1e-9 || kotlin.math.abs(y - r.bottom) < 1e-9

    @Test fun everySymbolDrawsInsideItsBoxWithLeadsOnTheEdge() {
        for (k in CircuitKinds.all) {
            val g = k.build(box, ShapeParams())
            val pts = g.paths.flatMap { p -> p.contours.flatMap { PathFlattener.flatten(it, 0.05) } }
            assertTrue("$k draws nothing", pts.isNotEmpty())
            val b = Rect.bounding(pts)
            assertTrue("$k leaves its box: $b", b.left >= box.left - 1e-6 && b.right <= box.right + 1e-6 && b.top >= box.top - 1e-6 && b.bottom <= box.bottom + 1e-6)
            assertTrue("$k has no terminals", g.connections.isNotEmpty())
            for (c in g.connections) {
                assertTrue("$k terminal off the edge: ${c.at}", onEdge(box, c.at.x, c.at.y))
                assertTrue("$k terminal not at a lead end", pts.any { it.distanceTo(c.at) < 1e-6 })
            }
        }
    }

    @Test fun gatesTakeTwoInputsAndNotTakesOne() {
        for (k in listOf(CircuitKinds.AND, CircuitKinds.NAND, CircuitKinds.OR, CircuitKinds.NOR, CircuitKinds.XOR)) {
            assertEquals("$k", 3, k.build(box, ShapeParams()).connections.size)
        }
        assertEquals(2, CircuitKinds.NOT.build(box, ShapeParams()).connections.size)
    }

    @Test fun groundHangsFromOneWireAndSourcesSitInLine() {
        val ground = CircuitKinds.GROUND.build(box, ShapeParams()).connections.single()
        assertEquals(Pt(box.centerX, box.top), ground.at)
        assertEquals(listOf(Pt(0.0, -1.0)), ground.normals)
        val sources = listOf(CircuitKinds.VOLTAGE_SOURCE, CircuitKinds.CURRENT_SOURCE, CircuitKinds.CONTROLLED_VOLTAGE_SOURCE, CircuitKinds.CONTROLLED_CURRENT_SOURCE)
        for (k in sources + CircuitKinds.IMPEDANCE) {
            assertEquals("$k", listOf(Pt(box.left, box.centerY), Pt(box.right, box.centerY)), k.build(box, ShapeParams()).connections.map { it.at })
        }
    }

    @Test fun sourcesKeepTheirLeadsInASquare() {
        val square = Rect(0.0, 0.0, 100.0, 100.0)
        for (k in listOf(CircuitKinds.VOLTAGE_SOURCE, CircuitKinds.CONTROLLED_VOLTAGE_SOURCE)) {
            val body = k.build(square, ShapeParams()).paths.first().contours.flatMap { PathFlattener.flatten(it, 0.05) }
            assertEquals("$k", 10.0, body.minOf { it.x }, 0.1)
            assertEquals("$k", 90.0, body.maxOf { it.x }, 0.1)
        }
    }

    @Test fun theCircuitsAndLogicPagesHoldEverySymbol() {
        assertEquals(CircuitKinds.all, (ShapePresets.circuits.presets + ShapePresets.logic.presets).map { it.kind })
        assertTrue(ShapePresets.logic.presets.all { it.key.startsWith("logic_") })
    }
}
