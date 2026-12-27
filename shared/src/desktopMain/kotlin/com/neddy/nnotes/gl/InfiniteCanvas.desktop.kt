package com.neddy.nnotes.gl

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.infinite.CanvasBackground
import com.neddy.nnotes.core.infinite.CanvasViewport
import com.neddy.nnotes.core.infinite.MeshPart
import com.neddy.nnotes.core.infinite.Minimap
import com.neddy.nnotes.core.infinite.PixelRect
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.platform.Handler
import com.neddy.nnotes.platform.MotionEvent
import com.neddy.nnotes.platform.MotionEvents
import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.mainLooper
import com.neddy.nnotes.platform.motionEvents

/** The infinite canvas on desktop: [GlRenderer] drawn offscreen by [OffscreenGl], shown by [Host]. */
actual class InfiniteCanvasView actual constructor(context: PlatformContext) {
    private val renderer = GlRenderer()
    private val frames = mutableIntStateOf(0)
    private val gl = OffscreenGl(renderer) { frames.intValue++ }
    private val mainHandler = Handler(mainLooper())
    private var bounds = androidx.compose.ui.geometry.Rect.Zero

    actual val viewport = CanvasViewport()
    actual var paperColor = Rgba(255, 255, 255, 255)
        set(value) {
            field = value
            publish()
        }
    actual var background = CanvasBackground()
        set(value) {
            field = value
            publish()
        }
    actual var input: ((MotionEvent) -> Boolean)? = null
    actual var hover: ((MotionEvent) -> Boolean)? = null
    actual var genericMotion: ((MotionEvent) -> Unit)? = null
    actual var onWheel: ((dx: Double, dy: Double, at: Pt, zoom: Boolean) -> Unit)? = null
    actual var afterLayout: (() -> Unit)? = null
    actual var onContextReady: ((Int) -> Unit)?
        get() = renderer.onContextReady
        set(value) {
            renderer.onContextReady = value
        }
    actual val msaaSamples: Int get() = gl.samples
    actual val stats: GlStats get() = renderer.stats
    actual val failure: String? get() = gl.failure ?: renderer.failure
    actual var minimapVisible = false
        set(value) {
            field = value
            publish()
        }
    actual var minimapAt: Pt = Minimap.CORNER
        set(value) {
            field = value
            publish()
        }
    actual var minimapScale: Double = 1.0
        set(value) {
            field = value
            publish()
        }
    actual var contentBounds: Rect? = null
        set(value) {
            field = value
            publish()
        }
    actual var accent = Rgba(0, 230, 118, 255)
        set(value) {
            field = value
            publish()
        }

    // shortcut: no multi-finger taps on desktop; wire MultiFingerTap here if touch screens need them.
    actual var onTwoFingerTap: (() -> Unit)? = null
    actual var onThreeFingerTap: (() -> Unit)? = null
    actual var onFourFingerTap: (() -> Unit)? = null

    private var cursorAt: Pt? = null
    private var cursorRadius = 0.0
    private var interactive = false
    private val idle = Runnable { stopInteractive() }

    actual fun show(scene: CanvasScene) {
        renderer.scene = scene
        gl.requestFrame()
    }

    actual fun setEraserCursor(at: Pt?, radiusPx: Double) {
        cursorAt = at
        cursorRadius = radiusPx
        publish()
    }

    actual fun publish() {
        renderer.frame = FrameState(
            zoom = viewport.zoom,
            scrollX = viewport.scrollX,
            scrollY = viewport.scrollY,
            widthPx = viewport.widthPx,
            heightPx = viewport.heightPx,
            background = background,
            paper = paperColor,
            cursorX = cursorAt?.x ?: 0.0,
            cursorY = cursorAt?.y ?: 0.0,
            cursorRadius = cursorRadius,
            cursorVisible = cursorAt != null && cursorRadius > 0.0,
            minimapVisible = minimapVisible,
            contentBounds = contentBounds,
            accent = accent,
            insetRight = viewport.insetRight,
            insetBottom = viewport.insetBottom,
            minimapAt = minimapAt,
            minimapScale = minimapScale,
        )
        gl.requestFrame()
    }

    // Runs on the GL thread once the frame is read back, as Android's queueEvent after the frame does.
    actual fun publishThen(action: () -> Unit) {
        // With no context no frame ever comes, so there is nothing to wait for.
        if (gl.failure != null) return action()
        renderer.runAfterFrame { gl.post(action) }
        publish()
    }

    actual fun requestFrame() = gl.requestFrame()

    actual fun setInteractive(active: Boolean, linger: Boolean) {
        mainHandler.removeCallbacks(idle)
        if (active) {
            if (!interactive) {
                interactive = true
                gl.continuous = true
            }
            return
        }
        if (linger) mainHandler.postDelayed(idle, IDLE_LINGER_MS) else stopInteractive()
    }

    private fun stopInteractive() {
        if (!interactive) return
        interactive = false
        gl.continuous = false
        gl.requestFrame()
    }

    actual fun setUnbufferedStylus(on: Boolean) = Unit

    actual fun longPressHaptic() = Unit

    actual fun inWindow(): androidx.compose.ui.geometry.Rect = bounds

    private fun dispatch(e: MotionEvent): Boolean {
        val action = e.getActionMasked()
        if (action == MotionEvents.ACTION_HOVER_MOVE || action == MotionEvents.ACTION_HOVER_ENTER || action == MotionEvents.ACTION_HOVER_EXIT) {
            return hover?.invoke(e) == true
        }
        return input?.invoke(e) == true
    }

    /** The canvas as a composable; [modifier] sizes it. */
    @Composable
    fun Host(modifier: Modifier = Modifier) {
        DisposableEffect(Unit) { onDispose { gl.dropContext() } }
        Canvas(
            modifier
                .onSizeChanged {
                    viewport.widthPx = it.width
                    viewport.heightPx = it.height
                    afterLayout?.invoke()
                    publish()
                }
                .onGloballyPositioned { bounds = it.boundsInWindow() }
                .motionEvents { dispatch(it) }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.type != PointerEventType.Scroll) continue
                            val c = e.changes.firstOrNull() ?: continue
                            val sideways = e.keyboardModifiers.isShiftPressed && !e.keyboardModifiers.isCtrlPressed
                            val dx = if (sideways) c.scrollDelta.y + c.scrollDelta.x else c.scrollDelta.x
                            val dy = if (sideways) 0f else c.scrollDelta.y
                            onWheel?.invoke(dx.toDouble(), dy.toDouble(), Pt(c.position.x.toDouble(), c.position.y.toDouble()), e.keyboardModifiers.isCtrlPressed)
                            c.consume()
                        }
                    }
                }
                .focusable(),
        ) {
            frames.intValue
            val image = gl.latest() ?: return@Canvas
            drawIntoCanvas { canvas ->
                val c = canvas.nativeCanvas
                c.save()
                c.translate(0f, image.height.toFloat())
                c.scale(1f, -1f)
                c.drawImage(image, 0f, 0f)
                c.restore()
            }
        }
    }

    private companion object {
        const val IDLE_LINGER_MS = 250L
    }
}

/** Desktop has no front buffer: every stroke is refused, so it takes the canvas path. */
actual class GlWetPad actual constructor(context: PlatformContext) {
    actual var onSurfaceLost: (() -> Unit)? = null
    actual val showing: Boolean = false
    actual var frontBuffering = false
    actual val hud: String = "front buffer: none"

    actual fun beginStroke(scrollX: Double, scrollY: Double, zoom: Double, samples: Int, clip: PixelRect?): Boolean = false
    actual fun extendStroke(scrollX: Double, scrollY: Double, zoom: Double, clip: PixelRect?): Boolean = false
    actual fun appendRun(parts: List<MeshPart>) = Unit
    actual fun setTail(parts: List<MeshPart>) = Unit
    actual fun freeze() = Unit
    actual fun strokeArea(): Long? = null
    actual fun coverBehind(view: InfiniteCanvasView, handler: Handler, timeoutMs: Long, current: () -> Boolean, handOff: () -> Unit) = handOff()
    actual fun release() = Unit
    actual fun standDown(then: () -> Unit) = then()
    actual fun endStroke() = Unit
}

actual class InfiniteSurfaces actual constructor(context: PlatformContext, view: InfiniteCanvasView, pad: GlWetPad) {
    actual fun hasFocus(): Boolean = false
}
