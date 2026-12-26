package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.FakeRenderer
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.ShapeItem
import com.neddy.nnotes.core.pal.Renderer
import com.neddy.nnotes.core.shapes.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.IdentityHashMap

class LiftedPainterTest {

    private fun box(x: Double) = ShapeItem(ShapeKind.RECTANGLE, Pt(x, 0.0), Pt(x + 50.0, 50.0), Rgba(0, 0, 0))

    /** What was painted, in order: names of items, and the layers they were painted in. */
    private fun painted(items: Map<String, CanvasItem>, lifted: Map<String, Pt>): String {
        val log = ArrayList<String>()
        val renderer = object : Renderer by FakeRenderer() {
            override fun saveLayerAlpha(bounds: Rect, alpha: Double) { log += "layer(" }
            override fun saveLayerAtop(bounds: Rect) { log += "atop(" }
            override fun restore() { log += ")" }
            override fun withSave(block: () -> Unit) = block()
        }
        val live = IdentityHashMap<CanvasItem, Pt>()
        lifted.forEach { (name, by) -> live[items.getValue(name)] = by }
        LiftedPainter.paint(renderer, items.values.toList(), live, { live[it] != null }) { item, _ -> log += items.entries.first { it.value === item }.key }
        return log.joinToString(" ")
    }

    @Test
    fun `an item at the back is covered by what is over it`() {
        val items = linkedMapOf("a" to box(0.0), "b" to box(20.0), "c" to box(30.0))
        assertEquals("layer( a atop( b c ) )", painted(items, mapOf("a" to Pt.ZERO)))
    }

    @Test
    fun `what it is dragged away from is left to the cache`() {
        val items = linkedMapOf("a" to box(0.0), "b" to box(20.0))
        assertEquals("a", painted(items, mapOf("a" to Pt(500.0, 0.0))))
    }

    @Test
    fun `an item at the front is painted alone`() {
        val items = linkedMapOf("a" to box(0.0), "b" to box(20.0))
        assertEquals("b", painted(items, mapOf("b" to Pt.ZERO)))
    }

    @Test
    fun `an item between two lifted ones stays between them`() {
        val items = linkedMapOf("a" to box(0.0), "b" to box(20.0), "c" to box(30.0))
        assertEquals("layer( a atop( b ) c )", painted(items, mapOf("a" to Pt.ZERO, "c" to Pt.ZERO)))
    }
}
