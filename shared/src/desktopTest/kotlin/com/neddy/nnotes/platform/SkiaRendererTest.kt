package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.FontSpec
import com.neddy.nnotes.core.pal.Pen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class SkiaRendererTest {
    private val red = Rgba(255, 0, 0, 255)

    @Test fun drawsShapesIntoBitmap() {
        val bmp = createBitmap(40, 40)
        val r = bmp.renderer()
        r.fillRect(Rect(0.0, 0.0, 20.0, 20.0), red)
        r.save()
        r.translate(20.0, 20.0)
        r.fillCircle(Pt(10.0, 10.0), 5.0, red)
        r.restore()
        assertEquals(0xFFFF0000.toInt(), bmp.getPixel(5, 5))
        assertEquals(0xFFFF0000.toInt(), bmp.getPixel(30, 30))
        assertEquals(0, bmp.getPixel(30, 5))
    }

    @Test fun strokesAndDrawsText() {
        val bmp = createBitmap(200, 60)
        bmp.eraseColor(-1)
        val r = bmp.renderer()
        r.strokePolyline(listOf(Pt(0.0, 50.0), Pt(200.0, 50.0)), Pen(red, width = 4.0))
        r.drawText("Sponka", Rect(0.0, 0.0, 200.0, 40.0), FontSpec(14.0), Rgba(0, 0, 0, 255))
        assertEquals(0xFFFF0000.toInt(), bmp.getPixel(100, 50))
        assertTrue((0 until 200).any { x -> (0 until 40).any { y -> bmp.getPixel(x, y) != -1 } })
        assertTrue(SystemTextMeasurer().measure("Sponka", FontSpec(14.0), 200.0).h > 0)
    }

    @Test fun bitmapRoundTripsThroughPng() {
        val bmp = createBitmap(8, 4).apply { eraseColor(0xFF00FF00.toInt()) }
        val png = ByteArrayOutputStream().also { assertTrue(bmp.compress(CompressFormat.PNG, 100, it)) }.toByteArray()
        assertEquals(8, bitmapSize(png)?.width)
        val back = decodeBitmap(png)!!
        assertEquals(0xFF00FF00.toInt(), back.getPixel(3, 2))
        val turned = back.transformed(90)
        assertEquals(4, turned.width)
        assertEquals(8, turned.height)
    }
}
