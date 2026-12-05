package com.neddy.nnotes.gl

import com.neddy.nnotes.core.audio.InkFade
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.infinite.CanvasBackground
import com.neddy.nnotes.core.infinite.CanvasViewport
import com.neddy.nnotes.core.infinite.InkPass
import com.neddy.nnotes.core.infinite.LiftTransform
import com.neddy.nnotes.core.infinite.MeshData
import com.neddy.nnotes.core.infinite.MeshPart
import com.neddy.nnotes.core.infinite.Minimap
import com.neddy.nnotes.core.infinite.PixelRect
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.ImageItem
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.TextItem
import com.neddy.nnotes.platform.Handler
import com.neddy.nnotes.platform.MotionEvent
import com.neddy.nnotes.platform.PlatformContext

// shortcut: the infinite canvas does not draw on desktop until the LWJGL renderer lands (M4).
actual class InfiniteCanvasView actual constructor(context: PlatformContext) {
    actual val viewport = CanvasViewport()
    actual var paperColor = Rgba(255, 255, 255, 255)
    actual var background = CanvasBackground()
    actual var input: ((MotionEvent) -> Boolean)? = null
    actual var hover: ((MotionEvent) -> Boolean)? = null
    actual var genericMotion: ((MotionEvent) -> Unit)? = null
    actual var afterLayout: (() -> Unit)? = null
    actual var onContextReady: ((Int) -> Unit)? = null
    actual val msaaSamples: Int = 0
    actual val stats: GlStats get() = GlStats()
    actual val failure: String? = "The infinite canvas is not available on desktop yet"
    actual var minimapVisible = false
    actual var minimapAt: Pt = Minimap.CORNER
    actual var contentBounds: Rect? = null
    actual var accent = Rgba(0, 230, 118, 255)
    actual var onTwoFingerTap: (() -> Unit)? = null
    actual var onThreeFingerTap: (() -> Unit)? = null
    actual var onFourFingerTap: (() -> Unit)? = null

    actual fun show(scene: CanvasScene) = Unit
    actual fun setEraserCursor(at: Pt?, radiusPx: Double) = Unit
    actual fun publish() = Unit
    actual fun publishThen(action: () -> Unit) = action()
    actual fun requestFrame() = Unit
    actual fun setInteractive(active: Boolean, linger: Boolean) = Unit
    actual fun setUnbufferedStylus(on: Boolean) = Unit
    actual fun longPressHaptic() = Unit
    actual fun inWindow(): androidx.compose.ui.geometry.Rect = androidx.compose.ui.geometry.Rect.Zero
}

actual class CanvasScene actual constructor() {
    actual var decodeOn: (Runnable) -> Unit = { it.run() }
    actual var fade: InkFade? = null
    actual var onOutOfMemory: ((Boolean) -> Unit)? = null

    actual fun upsert(item: CanvasItem, parts: List<MeshPart>, bounds: Rect, clearsWet: Boolean) = Unit
    actual fun upsertImage(item: ImageItem, bounds: Rect) = Unit
    actual fun upsertText(item: TextItem) = Unit
    actual fun remove(item: CanvasItem) = Unit
    actual fun setOrder(items: List<CanvasItem>) = Unit
    actual fun setWet(mesh: MeshData?, color: Rgba, pass: InkPass, bounds: Rect) = Unit
    actual fun setWetParts(parts: List<MeshPart>, bounds: Rect) = Unit
    actual fun appendWetRun(parts: List<MeshPart>, bounds: Rect) = Unit
    actual fun setWetTail(parts: List<MeshPart>, bounds: Rect) = Unit
    actual fun setLift(items: List<CanvasItem>, at: LiftTransform) = Unit
    actual fun reset() = Unit
    actual fun batch(block: () -> Unit) = block()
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

actual class InfiniteSurfaces actual constructor(context: PlatformContext, view: InfiniteCanvasView, pad: GlWetPad)
