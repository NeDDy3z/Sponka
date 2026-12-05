package com.neddy.nnotes.platform

import android.text.Html
import com.neddy.nnotes.core.util.ReaderKind
import java.io.File
import java.util.zip.ZipFile

/** Text extraction for imported documents, without third-party libraries. Office and epub files are
 * read as XML, HTML goes through [android.text.Html]. Only paragraph breaks are kept. */
object DocImport {
    /** Caps so a pathological file can't build an unbounded note. */
    private const val MAX_PARAGRAPHS = 20000
    private const val MAX_CHARS = 2_000_000

    /** Extract paragraphs from [file], choosing a parser by [name]'s extension (then [mime]); null when it will not read. */
    fun extract(file: File, name: String, mime: String): List<String>? {
        val paras = runCatching {
            val named = ReaderKind.ofName(name)
            val ext = readAs(name, mime) { file.inputStream() }
            when {
                ext == "txt" || mime == "text/plain" -> plain(file)
                ext == "csv" || mime == "text/csv" -> plain(file)
                ext == "rtf" || mime == "application/rtf" || mime == "text/rtf" -> listOf(htmlToText(OfficeHtml.rtf(text(file))))
                ext == "odt" -> listOf(bookText(withZip(file) { OfficeHtml.odt(it, ReaderHtml::newParser) }))
                ext == "pptx" -> listOf(bookText(withZip(file) { ReaderSlides.pptx(it, ReaderHtml::newParser) }))
                ext == "ppt" -> listOf(htmlToText(OfficeHtml.ppt(file.readBytes())))
                ext == "doc" -> listOf(htmlToText(LegacyWord.html(file.readBytes())))
                ext == "xls" -> listOf(sheetText(LegacyExcel.html(file.readBytes())))
                named == ReaderKind.XLS && ext == "html" -> listOf(rowText(text(file)))
                ext == "html" || ext == "htm" || mime == "text/html" -> listOf(htmlToText(text(file)))
                ext == "docx" -> listOf(bookText(withZip(file) { ReaderHtml.docx(it, ReaderHtml::newParser) }))
                ext == "xlsx" -> listOf(sheetText(withZip(file) { ReaderSheets.xlsx(it, ReaderHtml::newParser) }))
                ext == "epub" -> listOf(bookText(withZip(file) { BookHtml.epub(it) }))
                ext == "fb2" -> listOf(bookText(BookHtml.fb2(file.readBytes(), ReaderHtml::newParser)))
                ext in setOf("mobi", "prc", "azw", "azw3") -> listOf(bookText(BookHtml.mobi(file.readBytes())))
                else -> plain(file) // best effort: treat unknown as text
            }
        }.getOrElse { return null }
        return clamp(paras.flatMap { it.split("\n") }.map { it.trimEnd() })
    }

    /** The extension of the format to read a file as: its own, unless it holds another, or its name tells nothing and [mime] says old Word or Excel (templates, files without an extension). */
    internal fun readAs(name: String, mime: String, open: () -> java.io.InputStream): String {
        val named = ReaderKind.ofName(name)
        val kind = named ?: when (mime) {
            "application/msword" -> ReaderKind.DOC
            "application/vnd.ms-excel" -> ReaderKind.XLS
            else -> null
        }
        val real = kind?.let { realKind(it, open) }
        return if (real != null && real != named) real.extensions.first() else name.substringAfterLast('.', "").lowercase()
    }

    private fun clamp(paras: List<String>): List<String> {
        val out = ArrayList<String>()
        var chars = 0
        for (p in paras) {
            if (out.size >= MAX_PARAGRAPHS || chars >= MAX_CHARS) break
            out.add(p)
            chars += p.length + 1
        }
        // Trim leading/trailing blank paragraphs, but keep interior blanks (they space the text).
        while (out.isNotEmpty() && out.first().isBlank()) out.removeAt(0)
        while (out.isNotEmpty() && out.last().isBlank()) out.removeAt(out.size - 1)
        return out
    }

    private fun text(file: File): String = decodeText(file.readBytes())

    private fun plain(file: File): List<String> = text(file).split("\n")

    /** A book's or deck's text: its pictures would come through as placeholder characters. */
    private fun bookText(html: String): String = htmlToText(html.replace(ReaderHtml.imgTag, ""))

    /** A workbook's cells, a row a line and tab-separated, without the reader's column letters and row numbers. */
    private fun sheetText(html: String): String = rowText(html.replace(Regex("<thead>.*?</thead>"), "").replace(Regex("<th>[^<]*</th>"), ""))

    /** A table's cells, a row a line and tab-separated. */
    private fun rowText(html: String): String = htmlToText(html.replace(Regex("</t[dh]>", RegexOption.IGNORE_CASE), "\t").replace(Regex("</tr>", RegexOption.IGNORE_CASE), "<br>"))

    private fun htmlToText(html: String): String =
        Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun <T> withZip(file: File, block: (ReaderHtml.ZipRead) -> T): T = ZipFile(file).use { block(it.asZipRead()) }
}
