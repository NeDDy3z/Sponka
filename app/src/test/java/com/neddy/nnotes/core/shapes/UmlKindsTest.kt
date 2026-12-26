package com.neddy.nnotes.core.shapes

import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.ShapeItem
import com.neddy.nnotes.core.model.ShapeLabel
import com.neddy.nnotes.core.model.TextStyle
import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.pal.FontFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.neddy.nnotes.core.vector.PathFlattener
import org.junit.Test

class UmlKindsTest {

    private val box = Rect(0.0, 0.0, 120.0, 160.0)

    private fun classBox(n: Int, text: String): ShapeItem {
        val s = ShapeItem(UmlKinds.CLASS, box.topLeft, Pt(box.right, box.bottom), Rgba(0, 0, 0), 2.0)
        s.n = n
        s.label = ShapeLabel(text, TextStyle(Rgba(0, 0, 0), 10.0, FontFace.SANS), FakeTextMeasurer())
        return s
    }

    @Test fun aClassHasAHeaderAndItsRows() {
        val g = UmlKinds.CLASS.build(box, ShapeParams(n = 3))
        assertEquals(4, g.rows.size)
        assertEquals(40.0, g.rows[0].h, 1e-9)
        assertEquals(box.top, g.rows[0].top, 1e-9)
        assertEquals(3, g.paths[1].contours.size)
    }

    @Test fun eachLineSetsInItsOwnRow() {
        val rows = classBox(2, "User\n+ name\n+ login()").labelRows()!!
        assertEquals(listOf("User", "+ name", "+ login()"), rows.map { it.first.text })
        val g = UmlKinds.CLASS.build(box, ShapeParams(n = 2))
        rows.forEachIndexed { i, (_, at) -> assertEquals(g.rows[i].centerY, at.centerY, 1e-9) }
    }

    @Test fun linesPastTheLastRowStayInIt() {
        val rows = classBox(1, "User\n+ a\n+ b").labelRows()!!
        assertEquals(listOf("User", "+ a\n+ b"), rows.map { it.first.text })
    }

    @Test fun otherKindsSetTheLabelAsOneBlock() {
        val s = ShapeItem(ShapeKind.RECTANGLE, box.topLeft, Pt(box.right, box.bottom), Rgba(0, 0, 0), 2.0)
        s.label = ShapeLabel("a\nb", TextStyle(Rgba(0, 0, 0), 10.0, FontFace.SANS), FakeTextMeasurer())
        assertNull(s.labelRows())
    }

    @Test fun theUmlPageKeepsItsOrder() {
        assertEquals(
            listOf("uml_class", "uml_object", "uml_package", "uml_module", "uml_actor", "uml_use_case", "uml_lifeline", "uml_activation", "uml_frame", "uml_note"),
            ShapePresets.uml.presets.map { it.key },
        )
        assertEquals(CountKind.ROWS, UmlKinds.CLASS.countKind)
    }

    @Test fun knobsGiveBackTheirOwnValue() {
        for (k in listOf(UmlKinds.MODULE, UmlKinds.PACKAGE, UmlKinds.LIFELINE, UmlKinds.FRAME)) {
            val knob = k.knobs.single()
            val adj = doubleArrayOf(k.defaultAdj[0] * 0.8)
            assertEquals("$k", adj[0], knob.drag(knob.position(box, adj, 0), box, adj, 0)[0], 1e-9)
        }
    }

    @Test fun widerModuleKeepsItsTabs() {
        fun tab(b: Rect) = UmlKinds.MODULE.build(b, ShapeParams(UmlKinds.MODULE.defaultAdj)).paths[1].contours.single().let { c ->
            Rect.bounding(PathFlattener.flatten(c, 0.1)).w
        }
        assertEquals(tab(box), tab(Rect(box.x, box.y, box.w * 2.0, box.h)), 1e-9)
    }

    @Test fun lifelineKnobShortensTheDashedLine() {
        val line = UmlKinds.LIFELINE.build(box, ShapeParams(doubleArrayOf(0.6))).paths[1]
        assertEquals(PathRole.HIDDEN, line.role)
        assertEquals(box.top + 0.6 * box.h, Rect.bounding(PathFlattener.flatten(line.contours.single(), 0.1)).bottom, 1e-9)
    }

    @Test fun perfectKeepsTheirShapes() {
        assertTrue(UmlKinds.ACTOR.perfectAspect(0) < 1.0)
        assertTrue(UmlKinds.USE_CASE.perfectAspect(0) > 1.0)
        assertTrue(UmlKinds.ACTIVATION.perfectAspect(0) < 0.5)
    }
}
