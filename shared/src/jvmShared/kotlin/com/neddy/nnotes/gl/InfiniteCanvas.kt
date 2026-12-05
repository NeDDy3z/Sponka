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
import com.neddy.nnotes.core.infinite.PixelRect
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.ImageItem
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.TextItem
import com.neddy.nnotes.platform.Handler
import com.neddy.nnotes.platform.MotionEvent
import com.neddy.nnotes.platform.PlatformContext

/** The infinite canvas's GPU surface: draws [CanvasScene] under the viewport, and hands pointer input on. */
expect class InfiniteCanvasView(context: PlatformContext) {
    val viewport: CanvasViewport
    var paperColor: Rgba
    var background: CanvasBackground
    var input: ((MotionEvent) -> Boolean)?
    var hover: ((MotionEvent) -> Boolean)?
    var genericMotion: ((MotionEvent) -> Unit)?
    var afterLayout: (() -> Unit)?
    var onContextReady: ((Int) -> Unit)?
    val msaaSamples: Int
    val stats: GlStats
    val failure: String?
    var minimapVisible: Boolean
    var minimapAt: Pt
    var contentBounds: Rect?
    var accent: Rgba
    var onTwoFingerTap: (() -> Unit)?
    var onThreeFingerTap: (() -> Unit)?
    var onFourFingerTap: (() -> Unit)?

    fun show(scene: CanvasScene)
    fun setEraserCursor(at: Pt?, radiusPx: Double)
    fun publish()
    fun publishThen(action: () -> Unit)
    fun requestFrame()
    fun setInteractive(active: Boolean, linger: Boolean = true)
    fun setUnbufferedStylus(on: Boolean)
    fun longPressHaptic()
    fun inWindow(): androidx.compose.ui.geometry.Rect
}

/** The canvas's retained GPU content: item meshes, images, text, and the wet stroke. */
expect class CanvasScene() {
    var decodeOn: (Runnable) -> Unit
    var fade: InkFade?
    var onOutOfMemory: ((Boolean) -> Unit)?

    fun upsert(item: CanvasItem, parts: List<MeshPart>, bounds: Rect, clearsWet: Boolean = false)
    fun upsertImage(item: ImageItem, bounds: Rect)
    fun upsertText(item: TextItem)
    fun remove(item: CanvasItem)
    fun setOrder(items: List<CanvasItem>)
    fun setWet(mesh: MeshData?, color: Rgba, pass: InkPass, bounds: Rect)
    fun setWetParts(parts: List<MeshPart>, bounds: Rect)
    fun appendWetRun(parts: List<MeshPart>, bounds: Rect)
    fun setWetTail(parts: List<MeshPart>, bounds: Rect)
    fun setLift(items: List<CanvasItem>, at: LiftTransform)
    fun reset()
    fun batch(block: () -> Unit)
}

/** A front buffer wet ink is drawn into straight away, above the canvas, while a pen is down. */
expect class GlWetPad(context: PlatformContext) {
    var onSurfaceLost: (() -> Unit)?
    val showing: Boolean
    var frontBuffering: Boolean
    val hud: String

    fun beginStroke(scrollX: Double, scrollY: Double, zoom: Double, samples: Int, clip: PixelRect? = null): Boolean
    fun extendStroke(scrollX: Double, scrollY: Double, zoom: Double, clip: PixelRect? = null): Boolean
    fun appendRun(parts: List<MeshPart>)
    fun setTail(parts: List<MeshPart>)
    fun freeze()

    /** Pixel area the held strokes cover on screen, or null with none held. */
    fun strokeArea(): Long?

    /**
     * Copies what [view] shows behind the held strokes onto the pad, so it can be hidden unseen,
     * then calls [handOff]; on failure or after [timeoutMs] calls it anyway. Nothing runs once
     * [current] turns false.
     */
    fun coverBehind(view: InfiniteCanvasView, handler: Handler, timeoutMs: Long, current: () -> Boolean, handOff: () -> Unit)
    fun release()
    fun standDown(then: () -> Unit)
    fun endStroke()
}

/** The canvas and the pad stacked as one platform view, the pad on top. */
expect class InfiniteSurfaces(context: PlatformContext, view: InfiniteCanvasView, pad: GlWetPad)
