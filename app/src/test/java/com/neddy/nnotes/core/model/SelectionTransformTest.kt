package com.neddy.nnotes.core.model

import com.neddy.nnotes.core.geometry.Affine
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.history.TransformItems
import com.neddy.nnotes.core.shapes.ShapeKind
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTransformTest {

    private val ink = Rgba(1, 2, 3, 255)
    private val double = Affine.scaleAbout(Pt(0.0, 0.0), 2.0, 2.0)

    private fun arc() = ShapeItem(ShapeKind.RECTANGLE, Pt(0.0, 0.0), Pt(10.0, 10.0), ink).apply { strokeWidth = 3.0 }
    private fun line() = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(0.0, 0.0, 1.0), Sample(5.0, 0.0, 1.0)))

    private fun connector() = ConnectorItem(Routing.STRAIGHT, ConnectorEnd(Pt(0.0, 0.0)), ConnectorEnd(Pt(10.0, 0.0)), ink, 3.0)

    @Test fun onlyAMixOfShapesAndOtherItemsCountsAsMixed() {
        assertFalse(isMixedSelection(listOf(arc(), arc())))
        assertFalse(isMixedSelection(listOf(arc(), connector())))
        assertTrue(isMixedSelection(listOf(arc(), line())))
        assertTrue(isMixedSelection(listOf(connector(), line())))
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

    @Test fun shapesAndConnectorsResizedTogetherKeepMatchingWidths() {
        for (others in listOf(emptyList(), listOf(line()))) {
            val shape = arc()
            val c = connector()
            val items = listOf(shape, c) + others
            for (item in items) item.applySelectionTransform(double, isMixedSelection(items))
            assertEquals(shape.strokeWidth, c.strokeWidth, 1e-9)
            assertEquals(if (others.isEmpty()) 3.0 else 6.0, c.strokeWidth, 1e-9)
        }
    }

    @Test fun undoAndRedoOfAMixedResizeRestoreAConnectorsWidth() {
        val c = connector()
        val before = c.snapshotGeometry()
        c.applySelectionTransform(double, mixed = true)
        val resize = TransformItems(listOf(c), listOf(before), listOf(c.snapshotGeometry()))
        resize.undo()
        assertEquals(3.0, c.strokeWidth, 1e-9)
        assertEquals(before, c.snapshotGeometry())
        resize.redo()
        assertEquals(6.0, c.strokeWidth, 1e-9)
    }

    @Test fun aSnapshotTellsAChangedConnectorWidth() {
        val c = connector()
        val before = c.snapshotGeometry()
        c.strokeWidth = 6.0
        assertNotEquals(before, c.snapshotGeometry())
    }
}
