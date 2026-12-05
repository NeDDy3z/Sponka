package com.neddy.nnotes.platform

import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.RasterSurface
import com.neddy.nnotes.core.pal.Renderer
import com.neddy.nnotes.core.pal.SurfaceFactory

/** A [RasterSurface] backed by an ARGB_8888 [Bitmap]. */
class BitmapSurface(
    val bitmap: Bitmap,
    override val devicePixelRatio: Double = 1.0,
) : RasterSurface {

    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    override fun fill(color: Rgba) {
        bitmap.eraseColor(color.toArgb())
    }

    override fun renderer(): Renderer = bitmap.renderer()

    override fun recycle() {
        if (!bitmap.isRecycled) bitmap.recycle()
    }

    companion object {
        fun create(widthPx: Int, heightPx: Int, devicePixelRatio: Double = 1.0): BitmapSurface {
            val bmp = createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1))
            return BitmapSurface(bmp, devicePixelRatio)
        }
    }
}

/** Allocates [BitmapSurface]s for the page cache, thumbnails and frames. */
class BitmapSurfaceFactory : SurfaceFactory {
    override fun create(widthPx: Int, heightPx: Int, devicePixelRatio: Double): RasterSurface =
        BitmapSurface.create(widthPx, heightPx, devicePixelRatio)
}
