package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.FakeSurfaceFactory
import com.neddy.nnotes.core.FakeTextMeasurer
import com.neddy.nnotes.core.history.History
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.Document
import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.LayerStack
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import com.neddy.nnotes.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Test

class LayerReachTest {
    private fun ink(layer: Int) = Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), mutableListOf(Sample(1.0, 2.0, 1.0))).also { it.layer = layer }
    private val items = listOf<CanvasItem>(ink(0), ink(1), ink(2))
    private val state = CanvasState(Document(mutableListOf(Page(800.0, 800.0, items.toMutableList()))), FakeSurfaceFactory(), Palette.DEFAULT).apply {
        viewportW = 800
        viewportH = 1000
        document.layers.restore(LayerStack(listOf(Layer(0), Layer(1), Layer(2, locked = true))).also { it.active = 1 })
        relayout()
    }
    private val controller = InteractionController(state, History(), FakeTextMeasurer(), requestRender = {})

    @Test fun selectingReachesOpenLayersOrOnlyTheActiveOne() {
        controller.selectAll()
        assertEquals(listOf(items[0], items[1]), controller.selectedItems())
        controller.clearSelection()
        controller.setToolConfig(Tool.SELECT, controller.configFor(Tool.SELECT).copy(allLayers = false))
        controller.selectAll()
        assertEquals(listOf(items[1]), controller.selectedItems())
    }
}
