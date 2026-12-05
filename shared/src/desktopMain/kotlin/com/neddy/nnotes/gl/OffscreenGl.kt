package com.neddy.nnotes.gl

import com.neddy.nnotes.platform.Log
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11C
import org.lwjgl.opengl.GL12C
import org.lwjgl.opengl.GL30C
import org.lwjgl.system.MemoryUtil

/**
 * Runs [renderer] on its own thread in a hidden GLFW context, into a multisampled framebuffer
 * that is read back after each frame and handed to [onFrame] as a Skia image.
 *
 * Offscreen rather than a GL canvas in the window, so Compose can draw menus and toolbars over it.
 * shortcut: one readback per frame (about 8 MB at 1080p); move to a shared Skia GL context if it shows in profiles.
 */
internal class OffscreenGl(private val renderer: GlRenderer, private val onFrame: (Image) -> Unit) {
    @Volatile var failure: String? = null
        private set

    @Volatile var samples = 0
        private set

    /** Keeps drawing about once a refresh while set, as Android's continuous render mode does. */
    @Volatile var continuous = false
        set(value) {
            field = value
            if (value) requestFrame()
        }

    private val queue = LinkedBlockingQueue<Runnable>()
    private val framePending = AtomicBoolean(false)
    private val frame = Runnable { framePending.set(false); drawFrame() }
    private var window = 0L
    private var drawFbo = 0
    private var colorRb = 0
    private var depthRb = 0
    private var readFbo = 0
    private var readRb = 0
    private var width = 0
    private var height = 0
    private val buffers = arrayOfNulls<ByteBuffer>(BUFFERS)
    private var next = 0
    private var lastFrameNs = 0L

    // The pixels belong to [buffers], which outlive every image; Skia only wants something to hold.
    private val owner = Data.makeEmpty()

    init {
        Thread({ while (true) runCatching { queue.take().run() }.onFailure { Log.e(TAG, "gl task failed", it) } }, "sponka-gl").apply {
            isDaemon = true
            start()
        }
    }

    fun requestFrame() {
        if (framePending.compareAndSet(false, true)) queue.add(frame)
    }

    /** Runs [work] on the GL thread, after anything already queued. */
    fun post(work: () -> Unit) {
        queue.add(Runnable(work))
    }

    private fun drawFrame() {
        val f = renderer.frame
        if (f.widthPx <= 0 || f.heightPx <= 0) return
        if (!ensureContext(f.widthPx, f.heightPx)) return
        val wait = lastFrameNs + FRAME_NS - System.nanoTime()
        if (wait > 0) Thread.sleep(wait / 1_000_000, (wait % 1_000_000).toInt())
        lastFrameNs = System.nanoTime()
        if (f.widthPx != width || f.heightPx != height) resize(f.widthPx, f.heightPx)
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, drawFbo)
        renderer.onDrawFrame()
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, drawFbo)
        GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, readFbo)
        GL30C.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11C.GL_COLOR_BUFFER_BIT, GL11C.GL_NEAREST)
        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, readFbo)
        val bytes = width * height * 4
        val buffer = buffers[next]?.takeIf { it.capacity() == bytes } ?: run {
            buffers[next]?.let { MemoryUtil.memFree(it) }
            MemoryUtil.memAlloc(bytes).also { buffers[next] = it }
        }
        next = (next + 1) % BUFFERS
        GL11C.glReadPixels(0, 0, width, height, GL12C.GL_BGRA, GL11C.GL_UNSIGNED_BYTE, buffer)
        // Rows come bottom-up; the host flips the image as it draws it.
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
        onFrame(Image.makeRaster(info, Data.makeWithoutCopy(MemoryUtil.memAddress(buffer), bytes, owner), width * 4))
        if (continuous) requestFrame()
    }

    /** Makes the context and a [w] x [h] target, then lets the renderer build on it. */
    private fun ensureContext(w: Int, h: Int): Boolean {
        if (window != 0L) return true
        if (failure != null) return false
        if (!GLFW.glfwInit()) return fail("GLFW could not start")
        GLFW.glfwDefaultWindowHints()
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3)
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE)
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE)
        window = GLFW.glfwCreateWindow(16, 16, "sponka-gl", 0L, 0L)
        if (window == 0L) return fail("No OpenGL 3.3 context on this system")
        GLFW.glfwMakeContextCurrent(window)
        GL.createCapabilities()
        // Core profile draws nothing without a vertex array bound; the renderer never binds its own.
        GL30C.glBindVertexArray(GL30C.glGenVertexArrays())
        samples = minOf(WANTED_SAMPLES, GL11C.glGetInteger(GL30C.GL_MAX_SAMPLES))
        drawFbo = GL30C.glGenFramebuffers()
        readFbo = GL30C.glGenFramebuffers()
        Gl.screenFramebuffer = drawFbo
        resize(w, h)
        renderer.onSurfaceCreated()
        // The self-check above draws into its own small target and leaves the viewport there.
        Gl.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        renderer.onSurfaceChanged(w, h)
        return true
    }

    private fun resize(w: Int, h: Int) {
        width = w
        height = h
        listOf(colorRb, depthRb, readRb).filter { it != 0 }.forEach { GL30C.glDeleteRenderbuffers(it) }
        colorRb = GL30C.glGenRenderbuffers()
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, colorRb)
        GL30C.glRenderbufferStorageMultisample(GL30C.GL_RENDERBUFFER, samples, GL11C.GL_RGBA8, w, h)
        depthRb = GL30C.glGenRenderbuffers()
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, depthRb)
        GL30C.glRenderbufferStorageMultisample(GL30C.GL_RENDERBUFFER, samples, GL30C.GL_DEPTH24_STENCIL8, w, h)
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, drawFbo)
        GL30C.glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL30C.GL_RENDERBUFFER, colorRb)
        GL30C.glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_DEPTH_STENCIL_ATTACHMENT, GL30C.GL_RENDERBUFFER, depthRb)
        readRb = GL30C.glGenRenderbuffers()
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, readRb)
        GL30C.glRenderbufferStorage(GL30C.GL_RENDERBUFFER, GL11C.GL_RGBA8, w, h)
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, readFbo)
        GL30C.glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL30C.GL_RENDERBUFFER, readRb)
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, drawFbo)
        renderer.onSurfaceChanged(w, h)
    }

    private fun fail(why: String): Boolean {
        failure = why
        Log.e(TAG, why)
        return false
    }

    private companion object {
        const val TAG = "nnotes.gl"
        const val WANTED_SAMPLES = 4
        const val FRAME_NS = 16_000_000L

        // Frames in flight: the one being read back, the one on screen, and one Compose may still hold.
        const val BUFFERS = 3
    }
}
