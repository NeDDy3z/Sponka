package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.byLook
import com.neddy.nnotes.core.model.composite
import com.neddy.nnotes.core.model.forExport
import com.neddy.nnotes.core.model.shownOn
import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.neddy.nnotes.core.infinite.BackgroundPattern
import com.neddy.nnotes.core.infinite.CanvasPdfLayout
import com.neddy.nnotes.core.model.LayerStack
import com.neddy.nnotes.core.infinite.InfiniteDocument
import com.neddy.nnotes.core.infinite.isFinite
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.ConnectorItem
import com.neddy.nnotes.core.model.PagePattern
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.ShapeItem
import com.neddy.nnotes.core.model.paintPagePattern
import com.neddy.nnotes.core.pal.Mark
import com.neddy.nnotes.core.pal.Renderer
import java.io.BufferedOutputStream
import java.io.OutputStream

/**
 * Flattens an infinite canvas into a one-page PDF, the canvas counterpart of [PdfExporter].
 *
 * There is nothing to paginate, so the page is cut to the drawing ([CanvasPdfLayout]) and everything
 * goes on it in one pass. What lands there is vector: the items are the same [CanvasItem]s the paged
 * note holds, so they paint themselves through [PdfBoxRenderer] and the ink stays real paths rather
 * than a screenshot of the canvas. The GL pipeline that draws them live is not involved at all — its
 * meshes are a render artifact, and reading pixels back off the GPU would give a raster of whatever
 * happened to be on screen at whatever zoom it was at.
 *
 * Text boxes become real, selectable text. Neon, whose glow has no vector form, is rasterized in
 * place by [PdfItemRaster], exactly as it is on a paged export.
 */
object CanvasPdfExporter {

    /** Cap on PdfBox's in-RAM scratch during the write; the rest spills to temp files in the cache
     *  dir, so a canvas carrying many large images can't exhaust the heap. */
    private const val SCRATCH_MAIN_MEM_BYTES = 32L * 1024 * 1024

    /**
     * [paperColor] fills the page (the on-screen paper: the canvas's own colour, or the theme's).
     * [onProgress] reports `(itemsDone, totalItems)`, starting at `(0, total)`, and [isCancelled] is
     * polled per item so a dense canvas can show a dialog and abort before [out] is written. The
     * file is tagged and titled [title].
     */
    fun export(
        context: Context,
        doc: InfiniteDocument,
        out: OutputStream,
        paperColor: Rgba,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        title: String = doc.title,
        layers: LayerStack = doc.layers,
    ) {
        PDFBoxResourceLoader.init(context.applicationContext)
        // A non-finite item is outside the page by construction (contentBounds skips it too), and
        // drawn anyway it would put a NaN coordinate into the content stream and corrupt the file.
        // Recordings are left out, and the page fits what is left.
        val items = doc.items.filter { it.paintBounds().isFinite() }.forExport().shownOn(layers)
        val bounds = if (items.size == doc.itemCount) doc.contentBounds() else items.fold(null as Rect?) { acc, it -> acc?.union(it.paintBounds()) ?: it.paintBounds() }
        val layout = CanvasPdfLayout.of(bounds, doc.dpi)
        onProgress(0, items.size)
        val mem = MemoryUsageSetting.setupMixed(SCRATCH_MAIN_MEM_BYTES).setTempDir(context.cacheDir)
        val outDoc = PDDocument(mem)
        val ctx = PdfExportContext(outDoc)
        ctx.tags = PdfTags(outDoc, PdfExporter.tagSetup(context, title))
        try {
            val wPts = layout.widthPoints.toFloat()
            val hPts = layout.heightPoints.toFloat()
            val page = PDPage(PDRectangle(wPts, hPts))
            outDoc.addPage(page)
            PDPageContentStream(outDoc, page).use { cs ->
                cs.beginMarkedContent(COSName.ARTIFACT)
                cs.setNonStrokingColor(paperColor.r / 255f, paperColor.g / 255f, paperColor.b / 255f)
                cs.addRect(0f, 0f, wPts, hPts)
                cs.fill()
                cs.endMarkedContent()
                if (!paintContent(cs, ctx, page, doc, items, layout, hPts, onProgress, isCancelled)) return
            }
            ctx.finish()
            // PdfBox writes a file token by token; buffered, that is a few large writes, not many tiny ones.
            val sink = BufferedOutputStream(out, 1 shl 16)
            outDoc.save(sink)
            sink.flush()
        } finally {
            outDoc.runCatching { close() }
        }
    }

    /** Ruling then items in z-order. False when the export was cancelled part-way. */
    private fun paintContent(
        cs: PDPageContentStream,
        ctx: PdfExportContext,
        pdfPage: PDPage,
        doc: InfiniteDocument,
        items: List<CanvasItem>,
        layout: CanvasPdfLayout.Layout,
        hPts: Float,
        onProgress: (Int, Int) -> Unit,
        isCancelled: () -> Boolean,
    ): Boolean {
        val cover = layout.cover
        val s = layout.scale
        // Map the cover's top-left corner onto the page's, in the (translate + axis scale) form
        // PdfBoxRenderer takes: user = (ox + x·s, oy − y·s).
        val r = PdfBoxRenderer(cs, ctx, pdfPage, -cover.left * s, hPts + cover.top * s, s)
        r.beginMark(Mark.Decoration)
        paintRuling(doc, r, layout)
        r.endMark()
        var done = 0
        r.beginMark(Mark.Drawing) // what a layer that fades or blends is as a whole
        items.byLook(doc.layers.looks()) { run, look ->
            look.composite(r, cover) {
                for (item in run) {
                    if (isCancelled()) return false
                    r.beginMark(PdfTags.markOf(item))
                    if (PdfItemRaster.needsRaster(item)) {
                        PdfItemRaster.item(item, cover)?.let { raster ->
                            r.drawItemBitmap(raster.bmp, raster.rect)
                            raster.bmp.recycle()
                        }
                        if (item is ShapeItem) item.paintLabel(r)
                        if (item is ConnectorItem) item.paintLabel(r)
                    } else {
                        item.paint(r)
                    }
                    r.endMark()
                    // Let the ribbon go the moment the single pass is past it, so a dense canvas's whole
                    // worth of geometry is never resident at once — least of all during the write below.
                    PdfItemRaster.releaseInkGeometry(item)
                    onProgress(++done, items.size)
                }
            }
        }
        r.endMark()
        r.endPage()
        return !isCancelled()
    }

    /**
     * The canvas ruling as real vector lines, where the screen draws it procedurally in a fragment
     * shader. [BackgroundPattern] still chooses the level, handed the page's own scale as a zoom: a
     * canvas too wide to fit 1:1 gets the coarser grid it would show zoomed out that far, instead of
     * a mesh too fine for any reader to resolve. Line weight comes from the paged ruling, so a grid
     * looks the same whichever kind of document it was exported from.
     */
    private fun paintRuling(doc: InfiniteDocument, r: Renderer, layout: CanvasPdfLayout.Layout) {
        val bg = doc.background
        if (bg.pattern == PagePattern.NONE) return
        val spacing = bg.clampedSpacing
        val period = spacing * BackgroundPattern.levelMultiplier(spacing, layout.zoomEquivalent(doc.dpi), bg.limitedGrid)
        paintPagePattern(r, bg.pattern, bg.patternColor, period, layout.cover, layout.cover)
    }
}
