package com.xnotes.paint

import android.view.Surface

/** JNI surface of `libspkp.so` (native/spkp-core), the session around the ProCraft engine. Call only from [PaintSession]'s thread. */
internal object PaintNative {
    init { System.loadLibrary("spkp") }

    const val TOOL_BRUSH = 0
    const val TOOL_ERASER = 1
    const val TOOL_SMUDGE = 2

    external fun create(width: Int, height: Int): Long
    external fun destroy(h: Long)

    /** Adds a layer on top from [png] (as [encodeLayer] wrote it); false when the PNG is unreadable or the wrong size. */
    external fun loadLayer(h: Long, name: String, visible: Boolean, opacity: Float, blend: String, alphaLock: Boolean, clipped: Boolean, png: ByteArray): Boolean
    external fun clearHistory(h: Long)

    external fun setWindow(h: Long, surface: Surface?, width: Int, height: Int)
    /** screen = canvas * zoom + (panX, panY). */
    external fun setView(h: Long, panX: Float, panY: Float, zoom: Float)
    /** Draws a frame; true while the canvas wants more. */
    external fun render(h: Long): Boolean

    /** [brush] is a name from [brushes]; [stabilization] 0..1. */
    external fun setTool(h: Long, tool: Int, brush: String, argb: Int, size: Float, opacity: Float, stabilization: Float)
    /** One line per stock brush: `set\tname`. */
    external fun brushes(): String
    /** The brush's sample stroke as a PNG [width] x [height]. */
    external fun brushPreview(h: Long, brush: String, argb: Int, width: Int, height: Int): ByteArray
    /** Canvas coordinates, [timeMs] from the MotionEvent. */
    external fun strokeBegin(h: Long, x: Float, y: Float, pressure: Float, tilt: Float, timeMs: Long)
    external fun strokeMove(h: Long, x: Float, y: Float, pressure: Float, tilt: Float, timeMs: Long)
    external fun strokeEnd(h: Long)
    /** Redraws the open stroke as the shape it is closest to; false when it is like none. */
    external fun snapStroke(h: Long): Boolean
    /** [xy] holds canvas points as x, y pairs. */
    external fun strokePath(h: Long, xy: FloatArray)
    external fun fillPolygon(h: Long, xy: FloatArray, argb: Int)

    external fun selectRect(h: Long, x0: Float, y0: Float, x1: Float, y1: Float)
    external fun selectPolygon(h: Long, xy: FloatArray)
    external fun deselect(h: Long)
    external fun hasSelection(h: Long): Boolean
    external fun clearSelected(h: Long)
    /** Lifts the selection, or the whole selected layer, to move it with [transformSet]. */
    external fun transformBegin(h: Long): Boolean
    /** [m] maps canvas to canvas, row-major 3 x 3. */
    external fun transformSet(h: Long, m: FloatArray)
    external fun transformEnd(h: Long, commit: Boolean)

    external fun undo(h: Long): Boolean
    external fun redo(h: Long): Boolean
    external fun canUndo(h: Long): Boolean
    external fun canRedo(h: Long): Boolean

    external fun fill(h: Long, x: Float, y: Float, argb: Int)
    /** The composited colour at a canvas point, as ARGB. */
    external fun pick(h: Long, x: Float, y: Float): Int

    /** One line per layer, bottom first: `id\tname\tvisible(0|1)\topacity\tblend\talphaLock(0|1)\tclipped(0|1)`. */
    external fun layers(h: Long): String
    external fun selectedLayer(h: Long): Int
    external fun selectLayer(h: Long, id: Int)
    /** Adds an empty layer above the selected one and selects it; returns its id. */
    external fun addLayer(h: Long, name: String): Int
    external fun deleteLayer(h: Long, id: Int)
    external fun moveLayer(h: Long, id: Int, delta: Int)
    external fun setLayerVisible(h: Long, id: Int, visible: Boolean)
    external fun setLayerOpacity(h: Long, id: Int, opacity: Float)
    external fun setLayerBlend(h: Long, id: Int, blend: String)
    external fun setLayerAlphaLock(h: Long, id: Int, on: Boolean)
    external fun setLayerClipped(h: Long, id: Int, on: Boolean)
    external fun renameLayer(h: Long, id: Int, name: String)
    external fun duplicateLayer(h: Long, id: Int)
    external fun mergeDown(h: Long, id: Int)
    external fun clearLayer(h: Long, id: Int)
    external fun flipLayer(h: Long, id: Int, horizontal: Boolean)
    /** The layer as a PNG at most [maxSide] across. */
    external fun layerThumbnail(h: Long, id: Int, maxSide: Int): ByteArray

    /** The layer's pixels held natively; pass them to [encodeLayer] once, which frees them. 0 when they can't be read. */
    external fun readLayer(h: Long, id: Int): Long
    /** The pixels [readLayer] gave as a PNG, empty when it fails. Needs no session, so it runs off the paint thread. */
    external fun encodeLayer(pixels: Long, width: Int, height: Int): ByteArray
    external fun thumbnail(h: Long, maxSide: Int): ByteArray
    /** Grows with every change to pixels or layers, so a save knows whether anything is new. */
    external fun changes(h: Long): Long
}
