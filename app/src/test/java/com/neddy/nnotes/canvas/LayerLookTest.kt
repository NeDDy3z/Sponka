package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.FakeRenderer
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Document
import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.LayerStack
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.PageLayers
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.pal.BlendMode
import com.neddy.nnotes.core.pal.RasterSurface
import com.neddy.nnotes.core.pal.Renderer
import com.neddy.nnotes.core.pal.SurfaceFactory
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolConfig
import com.neddy.nnotes.ui.theme.Palette
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** One pixel all ink covers: red, green, blue and alpha, premultiplied, blended by the W3C rules Android and PDF share. */
private class Pixel(vararg val c: Double = doubleArrayOf(0.0, 0.0, 0.0, 0.0)) {
    fun set(from: Rgba) {
        c[3] = from.a / 255.0
        listOf(from.r, from.g, from.b).forEachIndexed { i, v -> c[i] = v / 255.0 * c[3] }
    }

    fun take(s: Pixel, alpha: Double, blend: BlendMode, shade: Boolean = false) {
        val sa = s.c[3] * alpha
        val da = c[3]
        for (i in 0..2) {
            val v = if (shade) 0.0 else s.c[i] * alpha
            c[i] = when (blend) {
                BlendMode.MULTIPLY -> v * c[i] + v * (1 - da) + c[i] * (1 - sa)
                BlendMode.PLUS -> v + c[i]
                else -> v + c[i] * (1 - sa)
            }
        }
        c[3] = if (blend == BlendMode.PLUS) minOf(1.0, sa + da) else sa + da * (1 - sa)
    }
}

private class PixelSurface(override val width: Int, override val height: Int, val pixel: Pixel = Pixel()) : RasterSurface {
    override val devicePixelRatio = 1.0
    override fun fill(color: Rgba) = pixel.set(color)
    override fun renderer(): Renderer = PixelRenderer(pixel)
}

private class PixelRenderer(base: Pixel, private val rest: FakeRenderer = FakeRenderer()) : Renderer by rest {
    private val open = ArrayList<Pair<Pixel, (Pixel, Pixel) -> Unit>>().apply { add(base to { _, _ -> }) }
    private val now get() = open.last().first

    override fun save() { open.add(now to { _, _ -> }) }
    override fun restore() {
        val (layer, land) = open.removeAt(open.lastIndex)
        land(now, layer)
    }
    override fun saveLayerAlpha(bounds: Rect, alpha: Double) = saveLayerBlended(bounds, alpha, BlendMode.SRC_OVER)
    override fun saveLayerBlended(bounds: Rect, alpha: Double, blend: BlendMode) {
        open.add(Pixel() to { under, layer -> under.take(layer, alpha, blend) })
    }
    override fun saveLayerShade(bounds: Rect, alpha: Double) {
        open.add(Pixel() to { under, layer -> under.take(layer, alpha, BlendMode.SRC_OVER, shade = true) })
    }
    override fun clear() = now.c.fill(0.0)
    override fun fillRect(rect: Rect, color: Rgba) = cover(color)
    override fun fillDiskRibbon(centers: FloatArray, radii: FloatArray, color: Rgba) = cover(color)
    override fun fillDiskRibbon(centers: FloatArray, radii: FloatArray, from: Int, count: Int, color: Rgba) = cover(color)
    override fun drawRaster(raster: RasterSurface, dest: Rect, src: Rect?) = now.take((raster as PixelSurface).pixel, 1.0, BlendMode.SRC_OVER)
    override fun drawRasterBlended(raster: RasterSurface, dest: Rect, alpha: Double, blend: BlendMode, src: Rect?) =
        now.take((raster as PixelSurface).pixel, alpha, blend)

    private fun cover(color: Rgba) = now.take(Pixel().also { it.set(color) }, 1.0, BlendMode.SRC_OVER)
}

/** Layers that fade or multiply: the page caches have to show what painting straight onto the page gives. */
class LayerLookTest {
    private val paper = Rgba(230, 200, 120, 255)
    private val factory = object : SurfaceFactory {
        override fun create(widthPx: Int, heightPx: Int, devicePixelRatio: Double) = PixelSurface(widthPx, heightPx)
    }

    private fun ink(layer: Int, r: Int, g: Int, b: Int) =
        Stroke(Tool.PEN, ToolConfig(rgba = Rgba(r, g, b, 255)), mutableListOf(Sample(20.0, 20.0, 1.0))).also { it.layer = layer }

    private fun state(layers: List<Layer>, vararg items: Stroke) =
        CanvasState(Document(mutableListOf(Page(200.0, 200.0, items.toMutableList()))).also { it.layers.restore(LayerStack(layers)) }, factory, Palette.DEFAULT).apply {
            viewportW = 800
            viewportH = 1000
            relayout()
        }

    private fun onPaper(paint: (Renderer) -> Unit) = Pixel().also { it.set(paper); paint(PixelRenderer(it)) }.c

    private fun CanvasState.direct() = document.pages[0].let { p ->
        onPaper { r -> PageLayers.paint(p.items, r, document.layers.looks(), Rect(0.0, 0.0, 200.0, 200.0), {}) { it.paint(r) } }
    }

    private fun CanvasState.cached() = cacheFor(document.pages[0]).let { layer -> onPaper { drawBands(it, layer) } }

    @Test fun aFadedLayerFadesAsOne() {
        val st = state(listOf(Layer(0, opacity = 50)), ink(0, 200, 0, 0), ink(0, 0, 0, 200))
        // Only the top stroke shows, half over the paper; the one under it does not shine through.
        assertArrayEquals(doubleArrayOf(115 / 255.0, 100 / 255.0, 160 / 255.0, 1.0), st.direct(), 0.005)
        assertArrayEquals(st.direct(), st.cached(), 1e-9)
        assertNull("one bitmap does", st.inkLayer(st.document.pages[0])!!.bands[0]!!.tint)
    }

    @Test fun aMultiplyingLayerDarkensThePaperThroughTheCache() {
        val st = state(
            listOf(Layer(0, opacity = 40), Layer(1, multiply = true, opacity = 70), Layer(2, opacity = 60), Layer(3, multiply = true)),
            ink(0, 10, 90, 200), ink(1, 250, 120, 40), ink(2, 90, 200, 30), ink(3, 240, 230, 90),
        )
        assertArrayEquals(st.direct(), st.cached(), 1e-9)
        assertNotNull(st.inkLayer(st.document.pages[0])!!.bands[0]!!.tint)
    }

    @Test fun anEditOnSuchAPageLeavesItAsPaintedAfresh() {
        val st = state(listOf(Layer(0), Layer(1, multiply = true), Layer(2, opacity = 50)), ink(0, 10, 90, 200), ink(1, 250, 120, 40))
        val page = st.document.pages[0]
        st.cached()
        val added = ink(2, 90, 200, 30)
        page.items.add(added)
        st.appendToCache(page, added)
        assertArrayEquals(st.direct(), st.cached(), 1e-9)
        page.items.removeAt(1)
        st.repairRegion(page, added.paintBounds())
        assertArrayEquals(st.direct(), st.cached(), 1e-9)
    }

    @Test fun aDragOfTheSliderShowsWhileBuildsAreSlowerThanIt() {
        val st = state(listOf(Layer(0)), ink(0, 10, 90, 200))
        val page = st.document.pages[0]
        st.cached()
        val jobs = ArrayDeque<() -> Unit>()
        st.runAsync = { jobs.addLast(it) }
        for (opacity in listOf(90, 60, 30)) {
            st.document.layers.layers[0] = Layer(0, opacity = opacity)
            st.previewInk()
            st.cacheForOrSchedule(page)
        }
        assertEquals("one build at a time", 1, jobs.size)
        val before = st.inkLayer(page)!!.bands[0]
        jobs.removeFirst().invoke()
        assertEquals("and it is shown, not thrown away", false, before === st.inkLayer(page)!!.bands[0])
        st.refreshAllInk()
        st.cacheForOrSchedule(page)
        while (jobs.isNotEmpty()) jobs.removeFirst().invoke()
        assertArrayEquals(st.direct(), onPaper { st.drawBands(it, st.inkLayer(page)!!) }, 1e-9)
    }
}
