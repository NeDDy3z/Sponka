package com.xnotes.core.shapes

import com.xnotes.core.geometry.Pt
import com.xnotes.core.geometry.Rect
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.model.ShapeLabel
import com.xnotes.core.model.TextStyle
import com.xnotes.core.FakeTextMeasurer
import com.xnotes.core.pal.FontFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test fun theUmlPageNamesEveryChip() {
        val keys = ShapePresets.uml.presets.map { it.key }
        assertTrue(keys.all { it.startsWith("uml_") })
        assertEquals(UmlKinds.CLASS, ShapePresets.byKey("uml_class")!!.kind)
        assertEquals(CountKind.ROWS, UmlKinds.CLASS.countKind)
    }
}
