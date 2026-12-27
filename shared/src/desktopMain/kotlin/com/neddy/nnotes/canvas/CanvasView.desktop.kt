package com.neddy.nnotes.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.pal.Renderer
import com.neddy.nnotes.platform.Handler
import com.neddy.nnotes.platform.KeyEvent
import com.neddy.nnotes.platform.MathRendering
import com.neddy.nnotes.platform.MotionEvent
import com.neddy.nnotes.platform.MotionEvents
import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.SkiaRenderer
import com.neddy.nnotes.platform.displayInfo
import com.neddy.nnotes.platform.mainLooper
import com.neddy.nnotes.platform.motionEvents
import androidx.compose.ui.graphics.nativeCanvas
import java.util.concurrent.Executors

/**
 * The paged canvas on desktop: a Compose [Host] that draws the document through the shared page
 * painter each frame and hands pointer input to the controller, as the Android view does.
 */
actual class CanvasView actual constructor(private val context: PlatformContext) {

    private val mainHandler = Handler(mainLooper())
    private val cacheExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "nnotes-cache").apply { isDaemon = true } }

    /** Bumped to repaint: the draw block reads it, so Compose redraws on change. */
    private val frame = mutableIntStateOf(0)
    private var bounds = androidx.compose.ui.geometry.Rect.Zero
    private var frameActions = ArrayList<() -> Unit>()

    actual var state: CanvasState? = null
        set(value) {
            field = value
            value?.let { st ->
                st.devicePxPerDp = displayInfo(context).density
                st.runAsync = { work -> if (!cacheExecutor.isShutdown) cacheExecutor.execute(work) else work() }
                st.postToMain = { work -> mainHandler.post(work) }
                st.onCacheReady = { requestRender() }
                resize(st.viewportW, st.viewportH, force = true)
            }
            requestRender()
        }

    actual var drawOverlay: ((Renderer) -> Unit)? = null
    actual var input: ((MotionEvent) -> Boolean)? = null
    actual var onTwoFingerTap: (() -> Unit)? = null
    actual var onThreeFingerTap: (() -> Unit)? = null
    actual var onFourFingerTap: (() -> Unit)? = null
    actual var afterLayout: (() -> Unit)? = null
    actual var inking: (() -> Boolean)? = null
    actual var hover: ((MotionEvent) -> Boolean)? = null
    actual var genericMotion: ((MotionEvent) -> Unit)? = null
    actual var flowInput: FlowInput? = null
    actual var onKey: ((KeyEvent) -> Boolean)? = null
    actual val debugOverlay = DebugOverlay()

    // shortcut: no drawn scrollbar on desktop yet; the wheel scrolls. Draw one if users ask.
    actual var scrollbarEnabled = false
    actual var onScrollbarScrolled: (() -> Unit)? = null

    // shortcut: desktop turns pages with the slide, not the curl; port PageCurl to Skia for parity.
    actual var curlEdges = false
    actual var pageNumbers = true

    private val sharpDebounce = Runnable { state?.requestSharpViewport() }
    private var width = 0
    private var height = 0

    actual fun toggleDebug() {
        debugOverlay.toggle()
        requestRender()
    }

    actual fun requestRender() {
        frame.intValue++
    }

    /** Runs [action] after the next frame, or after [FRAME_COMMIT_TIMEOUT_MS] when no frame comes. */
    actual fun publishThen(action: () -> Unit) {
        var done = false
        val once = Runnable { if (!done) { done = true; action() } }
        frameActions.add { once.run() }
        mainHandler.postDelayed(once, FRAME_COMMIT_TIMEOUT_MS)
        requestRender()
    }

    actual fun setUnbufferedStylus(on: Boolean) = Unit

    actual fun longPressHaptic() = Unit

    // shortcut: the screen saver is not held off during auto-scroll; needs a per-OS inhibit call.
    actual fun keepAwake(on: Boolean) = Unit

    actual fun inWindow(): androidx.compose.ui.geometry.Rect = bounds

    private fun resize(w: Int, h: Int, force: Boolean = false) {
        val st = state
        val oldW = width
        val oldH = height
        if (!force && w == oldW && h == oldH) return
        width = w
        height = h
        if (st == null || w <= 0 || h <= 0) return
        st.viewportW = w
        st.viewportH = h
        st.relayout()
        st.followEdgeMove(oldW, oldH)
        if (!st.didInitialFit) st.establishInitialView() else if (w != oldW) st.reflowFitWidthForResize()
        st.clampScroll()
        afterLayout?.invoke()
        requestRender()
    }

    private fun dispatch(e: MotionEvent): Boolean {
        val action = e.getActionMasked()
        if (action == MotionEvents.ACTION_HOVER_MOVE || action == MotionEvents.ACTION_HOVER_ENTER || action == MotionEvents.ACTION_HOVER_EXIT) {
            return hover?.invoke(e) == true
        }
        return input?.invoke(e) == true
    }

    /** A wheel notch scrolls [WHEEL_STEP_PX]; with Ctrl it zooms about the pointer, with Shift it scrolls sideways. */
    private fun wheel(dx: Double, dy: Double, at: Pt, zoom: Boolean, sideways: Boolean) {
        val st = state ?: return
        if (zoom) {
            st.setZoomAnchored(at, st.zoom * Math.pow(WHEEL_ZOOM, -dy))
        } else if (sideways) {
            st.scrollBy((dy + dx) * WHEEL_STEP_PX, 0.0)
        } else {
            st.scrollBy(dx * WHEEL_STEP_PX, dy * WHEEL_STEP_PX)
        }
        onScrollbarScrolled?.invoke()
        requestRender()
    }

    /** The canvas as a composable; [modifier] sizes it. */
    @Composable
    fun Host(modifier: Modifier = Modifier) {
        Canvas(
            modifier
                .onSizeChanged { resize(it.width, it.height) }
                .onGloballyPositioned { bounds = it.boundsInWindow() }
                .motionEvents { dispatch(it) }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.type != PointerEventType.Scroll) continue
                            val c = e.changes.firstOrNull() ?: continue
                            wheel(c.scrollDelta.x.toDouble(), c.scrollDelta.y.toDouble(), Pt(c.position.x.toDouble(), c.position.y.toDouble()), e.keyboardModifiers.isCtrlPressed, e.keyboardModifiers.isShiftPressed)
                            c.consume()
                        }
                    }
                }
                .focusable(),
        ) {
            frame.intValue
            drawIntoCanvas { draw(SkiaRenderer(it.nativeCanvas).apply { mathPace = MathRendering.Pace.LIVE }) }
            if (frameActions.isNotEmpty()) {
                val due = frameActions
                frameActions = ArrayList()
                mainHandler.post { due.forEach { it() } }
            }
        }
    }

    private fun draw(r: SkiaRenderer) {
        val st = state ?: return
        r.fillRect(Rect(0.0, 0.0, st.viewportW.toDouble(), st.viewportH.toDouble()), st.palette.desk)
        st.roomView?.let { v -> if (!v.live && st.roomSettled(v.page)) st.roomView = null }
        val room = st.roomView
        val origin = st.origin()
        val visible = st.visibleContentRect()
        val drawable = st.drawablePageRange()
        r.withSave {
            r.translate(origin.x, origin.y)
            r.scale(st.zoom, st.zoom)
            for (i in drawable) {
                val pr = st.pageRects.getOrNull(i) ?: continue
                if (!pr.intersects(visible)) continue
                val page = st.document.pages[i]
                if (room != null && room.page === page) drawRoomPage(r, st, page, pr, room, visible) else drawPage(r, st, page, pr, visible)
            }
        }
        st.linkedNeighbourRow()?.let { row -> drawNeighbour(r, st, row, origin) }
        drawSharp(r, st, room, origin, visible, drawable)
        drawHighlighters(r, st, drawable, origin, visible, room)
        if (st.pageBorders) {
            for (i in drawable) {
                val pr = st.pageRects.getOrNull(i) ?: continue
                if (pr.intersects(visible)) drawBorder(r, st, pr, origin)
            }
        }
        drawOverlay?.invoke(r)
        st.prefetchAndPrune()
        debugOverlay.sampleFrame(System.nanoTime())
        debugOverlay.draw(r, st)
        if (r.standIns > 0 || debugOverlay.enabled) mainHandler.postDelayed({ requestRender() }, SHIMMER_FRAME_MS)
    }

    /** The row sliding in during a paginated turn, at its landing zoom. */
    private fun drawNeighbour(r: Renderer, st: CanvasState, row: Int, origin: Pt) {
        val z = st.flipLandingZoom(row)
        val at = if (z == st.zoom) {
            origin + st.linkedNeighbourOffset(row)
        } else {
            val landing = st.flipLandingScroll(row)
            val left = st.linkedPageTravel(row) - kotlin.math.abs(st.flipOffsetX)
            val dir = if (row > st.currentRow) 1.0 else -1.0
            Pt(-landing.x + dir * left, -landing.y)
        }
        val seen = Rect.fromPoints(Pt(-at.x / z, -at.y / z), Pt((st.viewportW - at.x) / z, (st.viewportH - at.y) / z))
        r.withSave {
            r.clipRect(Rect(0.0, 0.0, st.viewportW.toDouble(), st.viewportH.toDouble()))
            r.translate(at.x, at.y)
            r.scale(z, z)
            for (i in st.rowRanges()[row]) {
                val pr = st.pageRects.getOrNull(i) ?: continue
                if (pr.intersects(seen)) drawPage(r, st, st.document.pages[i], pr, seen)
            }
        }
    }

    /** Past the resolution cap, a full-resolution render of the viewport covers the soft caches once the view settles. */
    private fun drawSharp(r: Renderer, st: CanvasState, room: RoomView?, origin: Pt, visible: Rect, drawable: IntRange) {
        mainHandler.removeCallbacks(sharpDebounce)
        if (room != null || !st.isPastResolutionCap() || st.pageFlipAnimating || st.flipOffsetX != 0.0) {
            if (!st.pageFlipAnimating && st.flipOffsetX == 0.0) st.clearSharpViewport()
            return
        }
        val blit = st.sharpViewportBlit()
        if (blit == null) {
            mainHandler.postDelayed(sharpDebounce, SHARP_SETTLE_MS)
            return
        }
        val dest = Rect(blit.dx, blit.dy, blit.base.width * blit.scale, blit.base.height * blit.scale)
        r.drawRaster(blit.base, dest)
        if (st.flowLifted || st.paintMath != null || st.paintLiftedUnderText != null) {
            r.withSave {
                r.clipRect(dest)
                r.translate(origin.x, origin.y)
                r.scale(st.zoom, st.zoom)
                for (i in drawable) {
                    val pr = st.pageRects.getOrNull(i) ?: continue
                    if (!pr.intersects(visible)) continue
                    val page = st.document.pages[i]
                    r.withSave {
                        r.clipRect(pr)
                        r.translate(pr.left, pr.top)
                        paintUnderInk(r, st, page, st.displayRectToPage(page, visible.translate(-pr.left, -pr.top)))
                    }
                }
            }
        }
        r.drawRaster(blit.ink, dest)
        if (blit.scale != 1.0 || blit.dx != 0.0 || blit.dy != 0.0) mainHandler.postDelayed(sharpDebounce, SHARP_SETTLE_MS)
    }

    /** The page outline on whole device pixels. */
    private fun drawBorder(r: Renderer, st: CanvasState, pr: Rect, origin: Pt) {
        val l = kotlin.math.floor(pr.left * st.zoom + origin.x)
        val t = kotlin.math.floor(pr.top * st.zoom + origin.y)
        val rt = kotlin.math.floor(pr.right * st.zoom + origin.x)
        val b = kotlin.math.floor(pr.bottom * st.zoom + origin.y)
        val c = st.palette.paperBorder
        r.fillRect(Rect.ltrb(l, t, rt + 1, t + 1), c)
        r.fillRect(Rect.ltrb(l, b, rt + 1, b + 1), c)
        r.fillRect(Rect.ltrb(l, t + 1, l + 1, b), c)
        r.fillRect(Rect.ltrb(rt, t + 1, rt + 1, b), c)
    }

    private companion object {
        const val SHARP_SETTLE_MS = 90L
        const val SHIMMER_FRAME_MS = 33L
        const val FRAME_COMMIT_TIMEOUT_MS = 120L
        const val WHEEL_STEP_PX = 48.0
        const val WHEEL_ZOOM = 1.1
    }
}
