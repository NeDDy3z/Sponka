package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Test

class SnappedShapeWidthTest {

    private fun stroke(width: Double) = Stroke(
        Tool.PEN,
        ToolDefaults.configFor(Tool.PEN).copy(baseWidth = width, pressureEnabled = false),
        mutableListOf(Sample(0.0, 0.0, 1.0), Sample(10.0, 0.0, 1.0)),
    )

    @Test fun aScaleOffStrokeKeepsItsOnScreenWidthWhenZoomedIn() {
        // A 2 wide pen drawn at 4x zoom is baked as 0.5; the shape must stay 0.5, not grow to 1.
        assertEquals(0.5, InteractionController.snappedShapeWidth(stroke(0.5), zoom = 4.0), 1e-9)
    }

    @Test fun atNoZoomItRoundsToWholeSteps() {
        assertEquals(3.0, InteractionController.snappedShapeWidth(stroke(2.6)), 1e-9)
    }

    @Test fun anExpandedPenKeepsItsHalfStep() {
        val pen = stroke(2.5)
        pen.config = pen.config.copy(expandRange = true)
        assertEquals(2.5, InteractionController.snappedShapeWidth(pen), 1e-9)
    }
}
