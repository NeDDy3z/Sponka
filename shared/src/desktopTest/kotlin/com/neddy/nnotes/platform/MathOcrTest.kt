package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class MathOcrTest {
    private fun line(x0: Double, y0: Double, x1: Double, y1: Double) =
        Stroke(Tool.PEN, ToolDefaults.configFor(Tool.PEN), MutableList(20) { i -> Sample(x0 + (x1 - x0) * i / 19, y0 + (y1 - y0) * i / 19, 1.0) })

    /** "1+1" as three pen strokes. */
    private val strokes = listOf(line(10.0, 0.0, 10.0, 60.0), line(40.0, 30.0, 80.0, 30.0), line(60.0, 10.0, 60.0, 50.0), line(110.0, 0.0, 110.0, 60.0))

    @Test fun inkFillsTheModelInputAsAndroidDoes() {
        val input = MathModel.Input(64, 32, 1, floatArrayOf(0.5f), floatArrayOf(0.5f), keepAspect = true)
        val px = MathOcr.render(strokes, Rect(0.0, 0.0, 110.0, 60.0), input)
        assertEquals(64 * 32, px.size)
        // White paper normalizes to 1, ink pulls some pixels well below it.
        assertTrue(px.count { it > 0.9f } > px.size / 2)
        assertTrue(px.any { it < 0f })
    }

    // Downloads ONNX Runtime (55 MB) and pix2text-mfr (120 MB), so it runs only when asked to.
    @Test fun downloadsTheRuntimeAndReadsHandwriting() = runBlocking {
        assumeTrue(System.getenv("SPONKA_MATH_E2E") == "1")
        assumeTrue(MathOcr.supported)
        val context = DesktopContext
        MathOcr.refresh(context)
        val model = MathOcr.catalog.value.first { it.id == MathOcr.DEFAULT_MODEL }
        if (!MathOcr.isInstalled(context, model.id)) {
            MathOcr.startDownload(context, model)
            val end = withTimeout(30 * 60_000) { MathOcr.states.first { it[model.id] is MathOcr.State.Installed || it[model.id] is MathOcr.State.Failed } }
            assertTrue("${end[model.id]}", end[model.id] is MathOcr.State.Installed)
        }
        val read = MathOcr.recognize(context, model.id, strokes, Rect(0.0, 0.0, 110.0, 60.0))
        println("read: $read")
        assertTrue(read.isNotEmpty())
    }
}
