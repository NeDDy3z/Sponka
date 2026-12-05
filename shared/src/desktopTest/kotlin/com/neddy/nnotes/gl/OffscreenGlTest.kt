package com.neddy.nnotes.gl

import com.neddy.nnotes.core.infinite.CanvasBackground
import com.neddy.nnotes.core.model.Rgba
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import org.jetbrains.skia.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

class OffscreenGlTest {
    private val renderer = GlRenderer()
    private val frames = Semaphore(0)
    private val gl = OffscreenGl(renderer) { frames.release() }

    @Test
    fun drawsPaperAndRebuildsAfterTheContextIsDropped() {
        renderer.scene = CanvasScene()
        renderer.frame = FrameState(1.0, 0.0, 0.0, 64, 48, CanvasBackground(), Rgba(200, 40, 20, 255))
        gl.requestFrame()
        assumeTrue("no OpenGL 3.3 context here: ${gl.failure}", frames.tryAcquire(10, TimeUnit.SECONDS))
        assertNull(renderer.failure)
        assertEquals(Triple(200, 40, 20), centre())

        gl.dropContext()
        renderer.frame = renderer.frame.copy(paper = Rgba(20, 90, 200, 255))
        gl.requestFrame()
        assertEquals(true, frames.tryAcquire(10, TimeUnit.SECONDS))
        assertEquals(2, renderer.contextGen)
        assertEquals(Triple(20, 90, 200), centre())
    }

    private fun centre(): Triple<Int, Int, Int> {
        val bmp = Bitmap().apply { allocN32Pixels(64, 48) }
        gl.latest()!!.readPixels(bmp)
        val c = bmp.getColor(32, 24)
        return Triple((c shr 16) and 0xff, (c shr 8) and 0xff, c and 0xff)
    }
}
