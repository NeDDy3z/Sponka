package com.xnotes.format

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class PaintCodecTest {

    @Test
    fun roundTripKeepsLayersAndPixels() {
        val file = PaintFile(
            width = 640,
            height = 480,
            layers = listOf(
                PaintLayer(1, "Background", true, 1.0, "normal", byteArrayOf(1, 2, 3)),
                PaintLayer(7, "Ink \"top\"", false, 0.5, "multiply", byteArrayOf(9, 8), alphaLock = true, clipped = true),
            ),
            thumbnail = byteArrayOf(42),
        )
        val bytes = ByteArrayOutputStream().also { PaintCodec.write(file, it) }.toByteArray()

        val back = PaintCodec.read(bytes.inputStream())
        assertEquals(640, back.width)
        assertEquals(480, back.height)
        assertEquals(2, back.layers.size)
        val top = back.layers[1]
        assertEquals(7, top.id)
        assertEquals("Ink \"top\"", top.name)
        assertFalse(top.visible)
        assertEquals(0.5, top.opacity, 0.0)
        assertEquals("multiply", top.blend)
        assertArrayEquals(byteArrayOf(9, 8), top.png)
        assertTrue(top.alphaLock)
        assertTrue(top.clipped)
        assertFalse(back.layers[0].alphaLock)
        assertFalse(back.layers[0].clipped)
        assertArrayEquals(byteArrayOf(42), back.thumbnail)
        assertArrayEquals(byteArrayOf(42), PaintCodec.readThumbnail(bytes.inputStream()))
    }

    @Test
    fun refusesToWriteALayerWithoutPixels() {
        val out = ByteArrayOutputStream()
        val file = PaintFile(4, 4, listOf(PaintLayer(1, "Background", true, 1.0, "normal", ByteArray(0))), byteArrayOf(1))
        assertTrue(runCatching { PaintCodec.write(file, out) }.exceptionOrNull() is SpkpFormatException)
        assertEquals(0, out.size())
    }

    @Test(expected = SpkpFormatException::class)
    fun rejectsAHugeCanvas() {
        val file = PaintFile(PaintCodec.MAX_SIDE + 1, 4, listOf(PaintLayer(1, "Background", true, 1.0, "normal", byteArrayOf(1))), null)
        val bytes = ByteArrayOutputStream().also { PaintCodec.write(file, it) }.toByteArray()
        PaintCodec.read(bytes.inputStream())
    }

    @Test(expected = SpkpFormatException::class)
    fun rejectsZipWithoutManifest() {
        val bytes = ByteArrayOutputStream().also { java.util.zip.ZipOutputStream(it).close() }.toByteArray()
        PaintCodec.read(bytes.inputStream())
    }
}
