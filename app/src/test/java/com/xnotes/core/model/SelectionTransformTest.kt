package com.xnotes.core.model

import com.xnotes.core.geometry.Affine
import com.xnotes.core.geometry.Pt
import com.xnotes.core.shapes.ShapeKind
import com.xnotes.core.stroke.Sample
import com.xnotes.core.tools.Tool
import com.xnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTransformTest {

    private val ink = Rgba(1, 2, 3, 255)
    private val double = Affine.scaleAbout(Pt(0.0, 0.0), 2.0, 2.0)

    private fun arc() = ShapeItem(ShapeKind.RECTANGLE, Pt(0.0, 0.0), Pt(10.0, 10.0), ink).apply { strokeWidth = 3.0 }
    private fun line() = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(0.0, 0.0, 1.0), Sample(5.0, 0.0, 1.0)))

    @Test fun onlyAMixOfShapesAndOtherItemsCountsAsMixed() {
        assertFalse(isMixedSelection(listOf(arc(), arc())))
        assertTrue(isMixedSelection(listOf(arc(), line())))
    }

    @Test fun aShapeScalesItsWidthOnlyInAMixedSelection() {
        val alone = arc().apply { applySelectionTransform(double, mixed = false) }
        assertEquals(3.0, alone.strokeWidth, 1e-9)
        val mixed = arc().apply { applySelectionTransform(double, mixed = true) }
        assertEquals(6.0, mixed.strokeWidth, 1e-9)
    }

    @Test fun restoringTheSnapshotBringsTheWidthBack() {
        val shape = arc()
        val before = shape.snapshotGeometry()
        shape.applySelectionTransform(double, mixed = true)
        shape.restoreGeometry(before)
        assertEquals(3.0, shape.strokeWidth, 1e-9)
    }
}
