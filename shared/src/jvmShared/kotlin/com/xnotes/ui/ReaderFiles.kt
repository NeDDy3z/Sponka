package com.xnotes.ui

import com.xnotes.platform.contentResolver
import com.xnotes.platform.cacheDir
import com.xnotes.platform.PlatformContext
import com.xnotes.platform.Uri
import com.xnotes.platform.parseUri
import com.xnotes.platform.DocumentsContract
import com.xnotes.core.model.Rgba
import com.xnotes.core.util.ReaderKind
import com.xnotes.platform.MathRendering
import com.xnotes.platform.ReaderHtml
import com.xnotes.platform.ReaderPrint
import com.xnotes.platform.ReaderSheets
import com.xnotes.platform.ReaderSlides
import com.xnotes.platform.asZipRead
import com.xnotes.platform.decodeText
import com.xnotes.res.*
import com.xnotes.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs

/** A file open in the read-only reader. */
data class ReaderFile(val uri: String, val name: String)

internal sealed interface ReaderContent {
    /** [zip] is a book kept open for its pictures, which the page asks for by [ReaderHtml.BOOK_IMAGES] URLs; the reader closes it. */
    class Html(val body: String, val wide: Boolean, val zip: ZipFile? = null) : ReaderContent
    object Failed : ReaderContent
}

internal fun readerLabels(context: PlatformContext) = ReaderHtml.Labels(
    slide = { n, total -> str(Res.string.reader_slide, n, total) },
    notes = str(Res.string.reader_notes),
    truncatedRows = { str(Res.string.reader_rows_truncated, it) },
    truncatedCells = { r, c -> str(Res.string.reader_truncated_cells, r, c) },
    image = str(Res.string.reader_image),
    empty = str(Res.string.reader_empty),
)

internal fun readerColors(p: Palette, background: String = Rgba.toHex(p.paper)) = ReaderHtml.Colors(
    background, Rgba.toHex(p.text), Rgba.toHex(p.textDim), Rgba.toHex(p.accent), Rgba.toHex(raisedOnPaper(p)), Rgba.toHex(p.border),
)

/** Prints a reader file as the light reader shows it, into an A4 PDF in the cache (sideways when wide). Null if it will not open. Without [to], each call replaces the last file. */
internal suspend fun readerFileToPdf(context: PlatformContext, editor: Editor, file: ReaderFile, to: File? = null, preview: Boolean = false): File? {
    // Chromium loads for the print while the file is read, rather than after.
    val content = kotlinx.coroutines.coroutineScope {
        val read = async(Dispatchers.IO) { runCatching { cachedReaderHtmlBody(context, editor, file, readerLabels(context)) }.getOrNull() }
        withContext(Dispatchers.Main) { ReaderPrint.warmUp(context) }
        read.await()
    } ?: return null
    // A preview needs the first page only, so a long book prints just its start.
    val body = if (preview) ReaderHtml.previewCut(content.body, PREVIEW_CHARS) else content.body
    val html = ReaderHtml.printPage(body, readerColors(editor.readerPalette(dark = false), "#ffffff"), content.wide)
    val out = to ?: withContext(Dispatchers.IO) {
        File(context.cacheDir, "convert").apply { deleteRecursively(); mkdirs() }.resolve("${file.name.substringBeforeLast('.')}.pdf")
    }
    return out.takeIf { ReaderPrint.toPdf(context, html, content.wide, out) }
}

/** How much of a file's HTML a preview prints: a few pages' worth. */
private const val PREVIEW_CHARS = 12_000

/** The theme surface that stands out from the page enough to show code blocks and table headers. */
private fun raisedOnPaper(p: Palette): Rgba {
    fun luma(c: Rgba) = (c.r * 299 + c.g * 587 + c.b * 114) / 1000
    val gaps = listOf(p.panel, p.bg, p.surface, p.surfaceHi).map { it to abs(luma(it) - luma(p.paper)) }
    return (gaps.filter { it.second >= 14 }.minByOrNull { it.second } ?: gaps.maxBy { it.second }).first
}

/** Reader files already read, by uri and stamp, so a tab come back to or a convert after reading skips the read and the parse. */
// shortcut: a fixed 8M-char budget (about 16 MB); size it from the memory class if big files still reload.
private val readCache = object : com.xnotes.platform.LruCache<String, ReaderContent.Html>(8_000_000) {
    override fun sizeOf(key: String, value: ReaderContent.Html) = value.body.length
}

/** [readerHtmlBody] through [readCache]; a body holding an open book zip is not kept, as its reader closes the zip. IO. */
internal fun cachedReaderHtmlBody(context: PlatformContext, editor: Editor, file: ReaderFile, labels: ReaderHtml.Labels, serveImages: Boolean = false): ReaderContent.Html? {
    // A book's pictures come inlined or from its zip, and the labels in the app's language: each makes its own entry.
    val zipped = serveImages && ReaderKind.ofName(file.name) == ReaderKind.EPUB
    val language = java.util.Locale.getDefault().toLanguageTag()
    val key = editor.stampOf(file.uri)?.let { "${file.uri}|$zipped|$language|${it.size}|${it.modified}" }
    key?.let { k -> readCache.get(k)?.let { return it } }
    val read = readerHtmlBody(context, editor, file, labels, serveImages)
    if (key != null && read != null && read.zip == null) readCache.put(key, read)
    return read
}

/** The HTML body of a reader file; null for an unknown kind. [serveImages] leaves an EPUB's pictures in its open zip rather than inlined. */
internal fun readerHtmlBody(context: PlatformContext, editor: Editor, file: ReaderFile, labels: ReaderHtml.Labels, serveImages: Boolean = false): ReaderContent.Html? {
    val uri = parseUri(file.uri)
    if (serveImages && ReaderKind.ofName(file.name) == ReaderKind.EPUB) return openEpub(context, uri, labels)
    return when (ReaderKind.ofName(file.name)) {
        ReaderKind.MARKDOWN -> ReaderContent.Html(
            ReaderHtml.markdown(readText(context, uri), labels, ::readerMath) { readLinkedImage(context, editor, uri, it) }, wide = false,
        )
        ReaderKind.IMAGE -> ReaderContent.Html(ReaderHtml.image(readBytes(context, uri), file.name), wide = false)
        ReaderKind.CSV -> ReaderContent.Html(ReaderHtml.csv(readText(context, uri), labels), wide = true)
        ReaderKind.DOCX -> ReaderContent.Html(withZip(context, uri) { ReaderHtml.docx(it, ReaderHtml::newParser, labels) }, wide = false)
        ReaderKind.PPTX -> ReaderContent.Html(withZip(context, uri) { ReaderSlides.pptx(it, ReaderHtml::newParser, labels) }, wide = false)
        ReaderKind.XLSX -> ReaderContent.Html(withZip(context, uri) { ReaderSheets.xlsx(it, ReaderHtml::newParser, labels) }, wide = true)
        ReaderKind.TXT -> ReaderContent.Html(com.xnotes.platform.OfficeHtml.text(readText(context, uri), labels), wide = false)
        ReaderKind.RTF -> ReaderContent.Html(com.xnotes.platform.OfficeHtml.rtf(readText(context, uri), labels), wide = false)
        ReaderKind.TEX -> ReaderContent.Html(com.xnotes.platform.OfficeHtml.tex(readText(context, uri), labels), wide = false)
        ReaderKind.XML -> ReaderContent.Html(com.xnotes.platform.OfficeHtml.xml(readText(context, uri), labels), wide = true)
        ReaderKind.HTML -> ReaderContent.Html(com.xnotes.platform.BookHtml.html(readText(context, uri), labels), wide = false)
        ReaderKind.ODT -> ReaderContent.Html(withZip(context, uri) { com.xnotes.platform.OfficeHtml.odt(it, ReaderHtml::newParser, labels) }, wide = false)
        ReaderKind.ODP -> ReaderContent.Html(withZip(context, uri) { ReaderSlides.odp(it, ReaderHtml::newParser, labels) }, wide = false)
        ReaderKind.PPT -> ReaderContent.Html(com.xnotes.platform.OfficeHtml.ppt(readBytes(context, uri), labels), wide = false)
        ReaderKind.EPUB -> ReaderContent.Html(withZip(context, uri) { com.xnotes.platform.BookHtml.epub(it, labels) }, wide = false)
        ReaderKind.FB2 -> ReaderContent.Html(com.xnotes.platform.BookHtml.fb2(readBytes(context, uri), ReaderHtml::newParser, labels), wide = false)
        ReaderKind.MOBI -> ReaderContent.Html(com.xnotes.platform.BookHtml.mobi(readBytes(context, uri), labels), wide = false)
        null -> null
    }
}

// Painted black and used as a mask, so the formula takes the reader's text colour in either theme.
private fun readerMath(latex: String, display: Boolean): String? {
    // The box comes back in page px, so ask for the size that makes it come out in CSS px.
    val (bmp, box) = MathRendering.formulaBitmap(latex, READER_MATH_PX / com.xnotes.platform.POINTS_TO_PX, Rgba(0, 0, 0, 255), display) ?: return null
    val png = java.io.ByteArrayOutputStream().also { bmp.compress(com.xnotes.platform.CompressFormat.PNG, 100, it) }.toByteArray()
    bmp.recycle()
    return ReaderHtml.mathHtml(latex, png, box.width, box.ascent, box.descent, display)
}

// The reader's body font size in CSS px.
private const val READER_MATH_PX = 17.0

private fun openEpub(context: PlatformContext, uri: Uri, labels: ReaderHtml.Labels): ReaderContent.Html {
    val temp = File.createTempFile("reader", ".zip", context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
            ?: throw IllegalStateException("cannot read file")
        val zip = ZipFile(temp)
        val body = runCatching {
            com.xnotes.platform.BookHtml.epub(zip.asZipRead(), labels) { ReaderHtml.BOOK_IMAGES + java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20").replace("%2F", "/") }
        }.onFailure { zip.close() }.getOrThrow()
        return ReaderContent.Html(body, wide = false, zip)
    } finally {
        // The open zip keeps reading the file after it is gone.
        temp.delete()
    }
}

private fun <T> withZip(context: PlatformContext, uri: Uri, block: (ReaderHtml.ZipRead) -> T): T {
    val temp = File.createTempFile("reader", ".zip", context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
            ?: throw IllegalStateException("cannot read file")
        return ZipFile(temp).use { block(it.asZipRead()) }
    } finally {
        temp.delete()
    }
}

/** An image a Markdown file links to: first beside the file, then any file of that name in the vault, the way Obsidian finds it. */
private fun readLinkedImage(context: PlatformContext, editor: Editor, md: Uri, path: String): ByteArray? {
    val besideMd = runCatching {
        val dir = DocumentsContract.getDocumentId(md).substringBeforeLast('/', "")
        val id = if (path.startsWith("/") || dir.isEmpty()) null else dir.substringBefore(':') + ":" + ReaderHtml.resolvePath(dir.substringAfter(':'), path)
        id?.let { readBytes(context, DocumentsContract.buildDocumentUriUsingTree(md, it)) }
    }.getOrNull()
    if (besideMd != null) return besideMd
    val hit = editor.browseRoot?.let { editor.findLinkedFile(it, path) } ?: return null
    return runCatching { readBytes(context, parseUri(hit.documentUri)) }.getOrNull()
}

private fun readBytes(context: PlatformContext, uri: Uri): ByteArray =
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("cannot read file")

private fun readText(context: PlatformContext, uri: Uri): String = decodeText(readBytes(context, uri))
