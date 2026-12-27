package com.neddy.nnotes.gl

import android.widget.FrameLayout
import com.neddy.nnotes.platform.PlatformContext

/** Siblings rather than one view because the canvas needs a multisampled config and the front buffer cannot have one. */
actual class InfiniteSurfaces actual constructor(context: PlatformContext, view: InfiniteCanvasView, pad: GlWetPad) {
    val root = FrameLayout(context).apply {
        addView(view, FrameLayout.LayoutParams(-1, -1))
        addView(pad, FrameLayout.LayoutParams(-1, -1))
    }

    actual fun hasFocus(): Boolean = root.hasFocus()
}
