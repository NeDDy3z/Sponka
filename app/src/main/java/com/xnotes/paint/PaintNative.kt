package com.xnotes.paint

import android.view.Surface

/** JNI surface of `libspkp.so` (native/spkp-core), the session around the ProCraft engine. Call only from [PaintSession]'s thread. */
internal object PaintNative {
    init { System.loadLibrary("spkp") }

    const val TOOL_BRUSH = 0
    const val TOOL_ERASER = 1

    external fun create(width: Int, height: Int): Long
    external fun destroy(h: Long)

    /** Adds a layer on top from [png] (as [exportLayer] wrote it); false when the PNG is unreadable or the wrong size. */
    external fun loadLayer(h: Long, id: Int, name: String, visible: Boolean, opacity: Float, blend: String, png: ByteArray): Boolean
    external fun clearHistory(h: Long)

    external fun setWindow(h: Long, surface: Surface?, width: Int, height: Int)
    /** screen = canvas * zoom + (panX, panY). */
    external fun setView(h: Long, panX: Float, panY: Float, zoom: Float)
    /** Draws a frame; true while the canvas wants more. */
    external fun render(h: Long): Boolean

    external fun setTool(h: Long, tool: Int, argb: Int, size: Float, opacity: Float)
    /** Canvas coordinates, [timeMs] from the MotionEvent. */
    external fun strokeBegin(h: Long, x: Float, y: Float, pressure: Float, tilt: Float, timeMs: Long)
    external fun strokeMove(h: Long, x: Float, y: Float, pressure: Float, tilt: Float, timeMs: Long)
    external fun strokeEnd(h: Long)

    external fun undo(h: Long): Boolean
    external fun redo(h: Long): Boolean
    external fun canUndo(h: Long): Boolean
    external fun canRedo(h: Long): Boolean

    external fun fill(h: Long, x: Float, y: Float, argb: Int)
    /** The composited colour at a canvas point, as ARGB. */
    external fun pick(h: Long, x: Float, y: Float): Int

    /** One line per layer, bottom first: `id\tname\tvisible(0|1)\topacity\tblend`. */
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

    external fun exportLayer(h: Long, id: Int): ByteArray
    external fun thumbnail(h: Long, maxSide: Int): ByteArray
    /** Grows with every change to pixels or layers, so a save knows whether anything is new. */
    external fun changes(h: Long): Long
}
