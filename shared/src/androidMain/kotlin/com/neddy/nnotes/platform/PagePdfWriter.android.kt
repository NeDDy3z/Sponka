package com.neddy.nnotes.platform

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.pal.Renderer
import java.io.OutputStream

internal actual class PagePdfWriter actual constructor() : java.io.Closeable {
    private val pdf = PdfDocument()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var page: PdfDocument.Page? = null

    actual fun startPage(wPts: Int, hPts: Int, number: Int, paper: Rgba, scale: Float, dx: Float, dy: Float): Renderer {
        val started = pdf.startPage(PdfDocument.PageInfo.Builder(wPts, hPts, number).create())
        page = started
        val canvas = started.canvas
        canvas.drawColor(paper.toArgb())
        canvas.scale(scale, scale)
        canvas.translate(dx, dy)
        return AndroidRenderer(canvas)
    }

    actual fun drawBitmap(bmp: Bitmap, w: Float, h: Float) {
        page!!.canvas.drawBitmap(bmp, null, RectF(0f, 0f, w, h), bitmapPaint)
    }

    actual fun finishPage() {
        pdf.finishPage(page!!)
        page = null
    }

    actual fun writeTo(out: OutputStream) = pdf.writeTo(out)

    actual override fun close() = pdf.close()
}
