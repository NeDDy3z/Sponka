package com.neddy.nnotes.gl

import com.neddy.nnotes.core.infinite.CanvasBackground
import com.neddy.nnotes.core.model.Rgba
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

class OffscreenGlTest {
    @Test
    fun drawsPaperAndPassesSelfCheck() {
        val renderer = GlRenderer()
        val frame = CompletableFuture<Image>()
        val gl = OffscreenGl(renderer) { frame.complete(it) }
        renderer.scene = CanvasScene()
        renderer.frame = FrameState(1.0, 0.0, 0.0, 64, 48, CanvasBackground(), Rgba(200, 40, 20, 255))
        gl.requestFrame()
        val image = runCatching { frame.get(10, TimeUnit.SECONDS) }.getOrNull()
        assumeTrue("no OpenGL 3.3 context here: ${gl.failure}", image != null)
        assertNull(renderer.failure)
        val bmp = Bitmap().apply { allocN32Pixels(64, 48) }
        image!!.readPixels(bmp)
        val c = bmp.getColor(32, 24)
        assertEquals(Triple(200, 40, 20), Triple((c shr 16) and 0xff, (c shr 8) and 0xff, c and 0xff))
    }
}
