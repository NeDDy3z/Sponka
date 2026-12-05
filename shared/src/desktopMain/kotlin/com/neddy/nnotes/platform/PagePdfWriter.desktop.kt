package com.neddy.nnotes.platform

import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.Renderer
import java.io.IOException
import java.io.OutputStream

// shortcut: no raster PDF fallback on desktop, so PDFs PdfBox can't parse fail to export; add a Skia raster + PdfBox image writer if users hit it.
internal actual class PagePdfWriter actual constructor() : java.io.Closeable {
    actual fun startPage(wPts: Int, hPts: Int, number: Int, paper: Rgba, scale: Float, dx: Float, dy: Float): Renderer =
        throw IOException("Rasterized PDF export is not available on desktop")

    actual fun drawBitmap(bmp: Bitmap, w: Float, h: Float) = Unit
    actual fun finishPage() = Unit
    actual fun writeTo(out: OutputStream) = Unit
    actual override fun close() = Unit
}
