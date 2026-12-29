package com.neddy.nnotes.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.neddy.nnotes.R
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.util.ReaderKind
import com.neddy.nnotes.platform.AndroidText
import com.neddy.nnotes.platform.MathRendering
import com.neddy.nnotes.platform.ReaderHtml
import com.neddy.nnotes.platform.ReaderPrint
import com.neddy.nnotes.platform.ReaderSheets
import com.neddy.nnotes.platform.ReaderSlides
import com.neddy.nnotes.platform.asZipRead
import com.neddy.nnotes.platform.decodeText
import com.neddy.nnotes.platform.realKind
import com.neddy.nnotes.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs

/** A file open in the read-only reader. */
data class ReaderFile(val uri: String, val name: String)

internal sealed interface ReaderContent {
    /** [zip] is a book kept open for its pictures, which the page asks for by [ReaderHtml.BOOK_IMAGES] URLs; the reader closes it. [picture] is a picture file the page asks for the same way. */
    class Html(val body: String, val wide: Boolean, val zip: ZipFile? = null, val picture: Uri? = null) : ReaderContent
    object Failed : ReaderContent
}

internal fun readerLabels(context: Context) = ReaderHtml.Labels(
    slide = { n, total -> context.getString(R.string.reader_slide, n, total) },
    notes = context.getString(R.string.reader_notes),
    truncatedRows = { context.getString(R.string.reader_rows_truncated, it) },
    truncatedCells = { r, c -> context.getString(R.string.reader_truncated_cells, r, c) },
    image = context.getString(R.string.reader_image),
    empty = context.getString(R.string.reader_empty),
)

internal fun readerColors(p: Palette, background: String = Rgba.toHex(p.paper)) = ReaderHtml.Colors(
    background, Rgba.toHex(p.text), Rgba.toHex(p.textDim), Rgba.toHex(p.accent), Rgba.toHex(raisedOnPaper(p)), Rgba.toHex(p.border),
)

/** Prints a reader file as the light reader shows it, into an A4 PDF in the cache (sideways when wide). Null if it will not open. Without [to], each call replaces the last file. */
internal suspend fun readerFileToPdf(context: Context, editor: Editor, file: ReaderFile, to: File? = null, preview: Boolean = false): File? {
    // Chromium loads for the print while the file is read, rather than after.
    val content = kotlinx.coroutines.coroutineScope {
        val read = async(Dispatchers.IO) { runCatching { cachedReaderHtmlBody(context, editor, file, readerLabels(context)) }.getOrNull() }
        withContext(Dispatchers.Main) { runCatching { android.webkit.WebView(context).destroy() } }
        read.await()
    } ?: return null
    // A preview needs the first page only, so a long book prints just its start.
    val body = if (preview) ReaderHtml.previewCut(content.body, PREVIEW_CHARS) else content.body
    val html = ReaderHtml.printPage(body, readerColors(editor.readerPalette(dark = false), "#ffffff"), content.wide)
    val a4 = android.print.PrintAttributes.MediaSize.ISO_A4
    val media = if (content.wide) a4.asLandscape() else a4
    val out = to ?: withContext(Dispatchers.IO) {
        File(context.cacheDir, "convert").apply { deleteRecursively(); mkdirs() }.resolve("${file.name.substringBeforeLast('.')}.pdf")
    }
    return out.takeIf { ReaderPrint.toPdf(context, html, media, out) }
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
private val readCache = object : android.util.LruCache<String, ReaderContent.Html>(8_000_000) {
    override fun sizeOf(key: String, value: ReaderContent.Html) = value.body.length
}

/** [readerHtmlBody] through [readCache]; a body holding an open book zip is not kept, as its reader closes the zip. IO. */
internal fun cachedReaderHtmlBody(context: Context, editor: Editor, file: ReaderFile, labels: ReaderHtml.Labels, serveImages: Boolean = false): ReaderContent.Html? {
    // Pictures come inlined or served, and the labels in the app's language: each makes its own entry.
    val served = serveImages && ReaderKind.ofName(file.name).let { it == ReaderKind.EPUB || it == ReaderKind.IMAGE }
    val language = context.resources.configuration.locales[0].toLanguageTag()
    val key = editor.stampOf(file.uri)?.let { "${file.uri}|$served|$language|${it.size}|${it.modified}" }
    key?.let { k -> readCache.get(k)?.let { return it } }
    val read = readerHtmlBody(context, editor, file, labels, serveImages)
    // A body past the whole budget would push every other file out, and then itself.
    if (key != null && read != null && read.zip == null && read.body.length <= readCache.maxSize()) readCache.put(key, read)
    return read
}

/** The HTML body of a reader file; null for an unknown kind. [serveImages] leaves an EPUB's pictures in its open zip, and a picture in its file, rather than inlined. */
internal fun readerHtmlBody(context: Context, editor: Editor, file: ReaderFile, labels: ReaderHtml.Labels, serveImages: Boolean = false): ReaderContent.Html? {
    val uri = Uri.parse(file.uri)
    if (serveImages && ReaderKind.ofName(file.name) == ReaderKind.EPUB) return openEpub(context, uri, labels)
    val kind = ReaderKind.ofName(file.name)?.let { named ->
        realKind(named) { context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("cannot read file") }
    }
    return when (kind) {
        ReaderKind.MARKDOWN -> {
            val vault = lazy { editor.browseRoot?.let { root -> LinkedFiles(editor.browseRootDocId(root), { editor.browseChildren(root, it) }, { editor.browseDocId(it.documentUri) }) } }
            ReaderContent.Html(
                ReaderHtml.markdown(readText(context, uri), labels, formulaMemo()) { readLinkedImage(context, uri, it, vault) }, wide = false,
            )
        }
        // Its own address each time it is read, so the WebView never shows an older picture it kept.
        ReaderKind.IMAGE -> if (serveImages) ReaderContent.Html(ReaderHtml.image("${ReaderHtml.BOOK_IMAGES}${System.nanoTime()}/${Uri.encode(file.name)}", file.name), wide = false, picture = uri)
        else ReaderContent.Html(ReaderHtml.image(readBytes(context, uri), file.name), wide = false)
        ReaderKind.CSV -> ReaderContent.Html(ReaderHtml.csv(readText(context, uri), labels), wide = true)
        ReaderKind.DOCX -> ReaderContent.Html(withZip(context, uri) { ReaderHtml.docx(it, ReaderHtml::newParser, labels) }, wide = false)
        ReaderKind.PPTX -> ReaderContent.Html(withZip(context, uri) { ReaderSlides.pptx(it, ReaderHtml::newParser, labels) }, wide = false)
        ReaderKind.XLSX -> ReaderContent.Html(withZip(context, uri) { ReaderSheets.xlsx(it, ReaderHtml::newParser, labels) }, wide = true)
        ReaderKind.TXT -> ReaderContent.Html(com.neddy.nnotes.platform.OfficeHtml.text(readText(context, uri), labels), wide = false)
        ReaderKind.RTF -> ReaderContent.Html(com.neddy.nnotes.platform.OfficeHtml.rtf(readText(context, uri), labels), wide = false)
        ReaderKind.TEX -> ReaderContent.Html(com.neddy.nnotes.platform.OfficeHtml.tex(readText(context, uri), labels), wide = false)
        ReaderKind.XML -> ReaderContent.Html(com.neddy.nnotes.platform.OfficeHtml.xml(readText(context, uri), labels), wide = true)
        ReaderKind.HTML -> ReaderContent.Html(com.neddy.nnotes.platform.BookHtml.html(readText(context, uri), labels), wide = false)
        ReaderKind.ODT -> ReaderContent.Html(withZip(context, uri) { com.neddy.nnotes.platform.OfficeHtml.odt(it, ReaderHtml::newParser, labels) }, wide = false)
        ReaderKind.ODP -> ReaderContent.Html(withZip(context, uri) { ReaderSlides.odp(it, ReaderHtml::newParser, labels) }, wide = false)
        ReaderKind.PPT -> ReaderContent.Html(com.neddy.nnotes.platform.OfficeHtml.ppt(readBytes(context, uri), labels), wide = false)
        ReaderKind.DOC -> ReaderContent.Html(com.neddy.nnotes.platform.LegacyWord.html(readBytes(context, uri), labels), wide = false)
        ReaderKind.XLS -> ReaderContent.Html(com.neddy.nnotes.platform.LegacyExcel.html(readBytes(context, uri), labels), wide = true)
        ReaderKind.EPUB -> ReaderContent.Html(withZip(context, uri) { com.neddy.nnotes.platform.BookHtml.epub(it, labels) }, wide = false)
        ReaderKind.FB2 -> ReaderContent.Html(com.neddy.nnotes.platform.BookHtml.fb2(readBytes(context, uri), ReaderHtml::newParser, labels), wide = false)
        ReaderKind.MOBI -> ReaderContent.Html(com.neddy.nnotes.platform.BookHtml.mobi(readBytes(context, uri), labels), wide = false)
        null -> null
    }
}

// Painted black and used as a mask, so the formula takes the reader's text colour in either theme.
private fun readerMath(latex: String, display: Boolean): String? {
    // The box comes back in page px, so ask for the size that makes it come out in CSS px.
    val (bmp, box) = MathRendering.formulaBitmap(latex, READER_MATH_PX / AndroidText.POINTS_TO_PX, Rgba(0, 0, 0, 255), display) ?: return null
    val png = java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    bmp.recycle()
    return ReaderHtml.mathHtml(latex, png, box.width, box.ascent, box.descent, display)
}

/** [readerMath] for one file: a formula written again is typeset once, and past [MAX_FORMULAS] the rest keep their source, so a formula-heavy file still opens quickly. */
private fun formulaMemo(): ReaderHtml.MathTypeset {
    val done = HashMap<Pair<String, Boolean>, String?>()
    return ReaderHtml.MathTypeset { latex, display ->
        val key = latex to display
        when {
            key in done -> done[key]
            done.size >= MAX_FORMULAS -> null
            else -> readerMath(latex, display).also { done[key] = it }
        }
    }
}

private const val MAX_FORMULAS = 500

// The reader's body font size in CSS px.
private const val READER_MATH_PX = 17.0

private fun openEpub(context: Context, uri: Uri, labels: ReaderHtml.Labels): ReaderContent.Html {
    val temp = File.createTempFile("reader", ".zip", context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
            ?: throw IllegalStateException("cannot read file")
        val zip = ZipFile(temp)
        val body = runCatching {
            com.neddy.nnotes.platform.BookHtml.epub(zip.asZipRead(), labels) { ReaderHtml.BOOK_IMAGES + Uri.encode(it, "/") }
        }.onFailure { zip.close() }.getOrThrow()
        return ReaderContent.Html(body, wide = false, zip)
    } finally {
        // The open zip keeps reading the file after it is gone.
        temp.delete()
    }
}

private fun <T> withZip(context: Context, uri: Uri, block: (ReaderHtml.ZipRead) -> T): T {
    val temp = File.createTempFile("reader", ".zip", context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
            ?: throw IllegalStateException("cannot read file")
        return ZipFile(temp).use { block(it.asZipRead()) }
    } finally {
        temp.delete()
    }
}

/** Finds files by name in a folder tree, nearest the top folder first. The walk goes only as far as a lookup needs and goes on
 * from there for the next, so one link costs a few folder reads and many links one walk at most. Not thread-safe. */
internal class LinkedFiles(rootId: String, private val children: (String) -> List<BrowseEntry>, private val folderId: (BrowseEntry) -> String) {
    private val found = HashMap<String, BrowseEntry>()
    private val seen = HashSet<String>()
    private val queue = ArrayDeque<String>().apply { addLast(rootId) }

    fun find(name: String): BrowseEntry? {
        val key = name.lowercase()
        while (key !in found && queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!seen.add(id)) continue
            val list = children(id)
            list.forEach { if (!it.isDir) found.putIfAbsent(it.name.lowercase(), it) }
            list.forEach { if (it.isDir) queue.addLast(folderId(it)) }
        }
        return found[key]
    }
}

/** An image a Markdown file links to: first beside the file, then any file of that name in the [vault], the way Obsidian finds it. */
private fun readLinkedImage(context: Context, md: Uri, path: String, vault: Lazy<LinkedFiles?>): ByteArray? {
    val besideMd = runCatching {
        val dir = DocumentsContract.getDocumentId(md).substringBeforeLast('/', "")
        val id = if (path.startsWith("/") || dir.isEmpty()) null else dir.substringBefore(':') + ":" + ReaderHtml.resolvePath(dir.substringAfter(':'), path)
        id?.let { readBytes(context, DocumentsContract.buildDocumentUriUsingTree(md, it)) }
    }.getOrNull()
    if (besideMd != null) return besideMd
    val name = path.substringAfterLast('/').trim().lowercase().ifEmpty { return null }
    val hit = vault.value?.find(name) ?: return null
    return runCatching { readBytes(context, Uri.parse(hit.documentUri)) }.getOrNull()
}

private fun readBytes(context: Context, uri: Uri): ByteArray =
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("cannot read file")

private fun readText(context: Context, uri: Uri): String = decodeText(readBytes(context, uri))
