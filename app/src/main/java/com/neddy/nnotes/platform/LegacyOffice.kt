package com.neddy.nnotes.platform

import com.neddy.nnotes.core.util.ReaderKind
import com.neddy.nnotes.platform.OfficeHtml.u16le
import com.neddy.nnotes.platform.OfficeHtml.u32le
import com.neddy.nnotes.platform.ReaderHtml.esc
import java.io.InputStream

private const val SNIFF_BYTES = 4096

/** What a file [named] DOC or XLS really holds: such names are often put on RTF, web pages and the newer zipped formats. Other kinds stay as they are. */
internal fun realKind(named: ReaderKind, open: () -> InputStream): ReaderKind {
    if (named != ReaderKind.DOC && named != ReaderKind.XLS) return named
    val head = ByteArray(SNIFF_BYTES)
    var size = 0
    open().use { input ->
        while (size < head.size) {
            val n = input.read(head, size, head.size - size)
            if (n <= 0) break
            size += n
        }
    }
    val start = decodeText(head.copyOf(size)).trimStart().lowercase()
    return when {
        start.startsWith("pk\u0003\u0004") -> if (named == ReaderKind.DOC) ReaderKind.DOCX else ReaderKind.XLSX
        start.startsWith("{\\rtf") -> ReaderKind.RTF
        start.startsWith("<") && ("<html" in start || start.startsWith("<!doctype html") || start.startsWith("<table")) -> ReaderKind.HTML
        else -> named
    }
}

/** The binary Word format of 97 to 2003 as HTML: the main text with its headings, bold, italic and tables.
 * Pictures, list numbers, notes, headers and page layout are not read, nor formatting that comes from a quick save. */
internal object LegacyWord {

    private const val ROW_END = 0x20
    private const val IN_TABLE = 0x10
    private const val HEADING = 0x0F

    // Bold, italic and hidden say how text differs from its style: turned the other way, or, FIXED bits higher, set whatever the style says.
    private const val BOLD = 1
    private const val ITALIC = 2
    private const val HIDDEN = 4
    private const val STYLED = BOLD or ITALIC or HIDDEN
    private const val FIXED = 4
    private const val SPECIAL = 8
    private const val DELETED = 0x80

    /** Where a paragraph's look keeps the bold, italic and hidden of its style. */
    private const val STYLE = 6

    private fun over(style: Int, look: Int) = (style and (look shr FIXED).inv() xor look) and STYLED

    /** What the Symbol font draws for the codes 0x20 to 0x7E and 0xA0 to 0xFE. */
    private const val SYMBOLS_LOW = " !∀#∃%&∍()∗+,−./0123456789:;<=>?≅ΑΒΧΔΕΦΓΗΙϑΚΛΜΝΟΠΘΡΣΤΥςΩΞΨΖ[∴]⊥_‾αβχδεφγηιϕκλμνοπθρστυϖωξψζ{|}∼"
    private const val SYMBOLS_HIGH = "€ϒ′≤⁄∞ƒ♣♦♥♠↔←↑→↓°±″≥×∝∂•÷≠≡≈…⏐⎯↵ℵℑℜ℘⊗⊕∅∩∪⊃⊇⊄⊂⊆∈∉∠∇®©™∏√⋅¬∧∨⇔⇐⇑⇒⇓◊〈®©™∑⎛⎜⎝⎡⎢⎣⎧⎨⎩⎪ 〉∫⌠⎮⌡⎞⎟⎠⎤⎥⎦⎫⎬⎭"

    private fun symbolOf(code: Int): Char? = SYMBOLS_LOW.getOrNull(code - 0x20) ?: SYMBOLS_HIGH.getOrNull(code - 0xA0)

    fun html(bytes: ByteArray, labels: ReaderHtml.Labels = ReaderHtml.Labels()): String {
        val cfb = OfficeHtml.Cfb(bytes)
        val main = cfb.stream("WordDocument") ?: throw IllegalArgumentException("not a Word file")
        if (u16le(main, 0) != 0xA5EC || u16le(main, 2) < 0xC0) throw IllegalArgumentException("older than Word 97")
        val flags = u16le(main, 0x0A)
        if (flags and 0x100 != 0) throw IllegalArgumentException("encrypted Word file")
        val table = cfb.stream(if (flags and 0x200 != 0) "1Table" else "0Table") ?: throw IllegalArgumentException("damaged Word file")
        val pieces = pieceTable(main, table)
        val count = (u32le(table, pieces - 4) - 4) / 12
        if (count <= 0 || pieces + count * 12L + 4 > table.size) throw IllegalArgumentException("damaged Word file")

        val looks = Looks(main, table, cfb.stream("Data") ?: ByteArray(0))
        val cp1252 = String(ByteArray(256) { it.toByte() }, java.nio.charset.Charset.forName("windows-1252"))
        val body = Body()
        // The notes, headers and text boxes follow the main text in the same pieces.
        val textEnd = u32le(main, 0x4C)
        // No two pieces share text, so only a damaged file has more characters than bytes.
        var left = main.size
        for (i in 0 until count) {
            val from = u32le(table, pieces + i * 4)
            val to = minOf(u32le(table, pieces + i * 4 + 4), textEnd)
            if (from < 0 || to <= from) continue
            val fc = u32le(table, pieces + (count + 1) * 4 + i * 8 + 2)
            val narrow = fc and 0x40000000 != 0
            val width = if (narrow) 1 else 2
            val at = (fc and 0x3FFFFFFF).let { if (narrow) it / 2 else it }
            val chars = minOf(to - from, (main.size - at) / width, left)
            for (k in 0 until chars) {
                val pos = at + k * width
                val ch = if (narrow) cp1252[main[pos].toInt() and 0xff] else u16le(main, pos).toChar()
                body.add(ch, looks.char[pos].toInt() and 0xffff, looks.paragraph[pos].toInt())
            }
            left -= chars.coerceAtLeast(0)
        }
        return body.done().ifEmpty { "<p class=\"missing\">${esc(labels.empty)}</p>" }
    }

    /** Where in [table] the list of text pieces starts, right after its length; formatting saved in front of it is passed over. */
    private fun pieceTable(main: ByteArray, table: ByteArray): Int {
        var at = u32le(main, 0x1A2)
        while (at >= 0 && at + 5 <= table.size) when (table[at].toInt()) {
            1 -> at += 3 + u16le(table, at + 1)
            2 -> return at + 5
            else -> break
        }
        throw IllegalArgumentException("damaged Word file")
    }

    /** The formatting of the text at each byte of the [main] stream, as flags; above them in [char], the code of the symbol shown instead of the character. */
    private class Looks(private val main: ByteArray, private val table: ByteArray, private val data: ByteArray) {
        val char = ShortArray(main.size)
        val paragraph = ShortArray(main.size)
        private var dataLeft = data.size
        private val symbolFonts = symbolFonts()
        private var styles = IntArray(0)

        init {
            styles = styles()
            read(0xFA, 1, char) { at -> charLook(main, at + 1, at + 1 + (main[at].toInt() and 0xff)) }
            read(0x102, 13, paragraph) { at ->
                val words = main[at].toInt() and 0xff
                if (words != 0) paragraphLook(at + 1, at + words * 2) else paragraphLook(at + 2, at + 2 + (main[at + 1].toInt() and 0xff) * 2)
            }
        }

        /** Whether each style is bold, italic or hidden, with what it takes from the style it is based on. */
        private fun styles(): IntArray {
            val sheet = u32le(main, 0xA2)
            val end = minOf(sheet + u32le(main, 0xA6).toLong(), table.size.toLong())
            if (sheet < 0 || sheet + 6 > end) return IntArray(0)
            val looks = IntArray(u16le(table, sheet + 2))
            val bases = IntArray(looks.size) { -1 }
            var at = sheet + 2 + u16le(table, sheet)
            for (i in looks.indices) {
                if (at + 2 > end) break
                val style = at + 2
                val size = u16le(table, at)
                at = style + size + size % 2
                val kind = u16le(table, style + 2) and 0xF
                if (size == 0 || kind != 1 && kind != 2) continue
                bases[i] = u16le(table, style + 2) shr 4
                var part = style + u16le(table, sheet + 4)
                part += u16le(table, part) * 2 + 4 // its name
                // A paragraph style has its paragraph settings first.
                if (kind == 1) part += u16le(table, part).let { it + it % 2 } + 2
                looks[i] = charLook(table, part + 2, minOf(part + 2 + u16le(table, part), at))
            }
            fun resolved(i: Int, depth: Int): Int = if (i !in looks.indices || depth > 10) 0 else over(resolved(bases[i], depth + 1), looks[i])
            return IntArray(looks.size) { resolved(it, 0) }
        }

        /** The numbers the Symbol font goes by in the list of fonts. */
        private fun symbolFonts(): Set<Int> {
            val list = u32le(main, 0x112)
            val end = minOf(list + u32le(main, 0x116).toLong(), table.size.toLong())
            val found = HashSet<Int>()
            var at = list + 4
            var font = 0
            while (list >= 0 && at < end) {
                val next = at + (table[at].toInt() and 0xff) + 1
                if (next <= end && next - at > 40 && String(table, at + 40, next - at - 40, Charsets.UTF_16LE).substringBefore('\u0000') == "Symbol") found.add(font)
                at = next
                font++
            }
            return found
        }

        /** Fills [looks] from the 512-byte pages listed at [listAt] in the header, each with its runs of text and, [slot] bytes apart, where a run's formatting is. */
        private fun read(listAt: Int, slot: Int, looks: ShortArray, look: (Int) -> Int) {
            val list = u32le(main, listAt)
            val pages = (u32le(main, listAt + 4) - 4) / 8
            if (list < 0 || pages <= 0 || list + pages * 8L + 4 > table.size) return
            // Runs come in text order, so one that goes back is damage and would only cost time.
            var filled = 0
            for (i in 0 until pages) {
                val start = (u32le(table, list + (pages + 1) * 4 + i * 4) and 0x3FFFFF) * 512L
                if (start + 512 > main.size) continue
                val page = start.toInt()
                val runs = main[page + 511].toInt() and 0xff
                for (r in 0 until runs) {
                    val slotAt = page + (runs + 1) * 4 + r * slot
                    if (slotAt >= page + 511) break
                    val from = maxOf(filled, u32le(main, page + r * 4))
                    val to = minOf(u32le(main, page + r * 4 + 4), main.size)
                    if (to <= from) continue
                    filled = to
                    val offset = (main[slotAt].toInt() and 0xff) * 2
                    if (offset != 0) looks.fill(look(page + offset).toShort(), from, to)
                }
            }
        }

        private fun charLook(b: ByteArray, from: Int, to: Int): Int {
            var look = 0
            var symbol = -1
            fun set(flag: Int, value: Int) { look = if (value and 1 != 0) look or flag else look and flag.inv() }
            // 0 and 1 are off and on, 0x80 is as the style has it and 0x81 the opposite.
            fun toggle(flag: Int, value: Int) {
                if (value and 0x80 == 0) { look = look or (flag shl FIXED); set(flag, value) }
                else if (value and 1 != 0) look = look xor flag
            }
            settings(b, from, to) { code, at ->
                val value = b[at].toInt()
                when (code) {
                    0x0835 -> toggle(BOLD, value)
                    0x0836 -> toggle(ITALIC, value)
                    0x083C -> toggle(HIDDEN, value)
                    0x0800 -> set(DELETED, value) // in a tracked change
                    0x4A30 -> look = look xor (styles.getOrNull(u16le(b, at)) ?: 0) // a style on the characters alone
                    0x0855 -> set(SPECIAL, value)
                    0x6A09 -> symbol = if (u16le(b, at) in symbolFonts) u16le(b, at + 2) and 0xff else 0
                }
            }
            return when {
                symbol < 0 -> look
                symbolOf(symbol) == null -> look or SPECIAL
                else -> look and SPECIAL.inv() or (symbol shl 8)
            }
        }

        private fun paragraphLook(from: Int, to: Int): Int {
            // The first nine styles after Normal are always the heading levels.
            val style = u16le(main, from)
            var look = (style.takeIf { it in 1..9 } ?: 0) or ((styles.getOrNull(style) ?: 0) shl STYLE)
            fun read(b: ByteArray, start: Int, end: Int) = settings(b, start, end) { code, at ->
                when (code) {
                    0x2416 -> if (b[at].toInt() != 0) look = look or IN_TABLE
                    0x2417 -> if (b[at].toInt() != 0) look = look or ROW_END
                }
            }
            read(main, from + 2, to)
            // A row of many cells keeps its settings in the data stream.
            settings(main, from + 2, to) { code, at ->
                val far = u32le(main, at)
                if (code == 0x6646 && far >= 0 && far + 2L <= data.size) {
                    val size = minOf(u16le(data, far), data.size - far - 2, dataLeft)
                    dataLeft -= size
                    read(data, far + 2, far + 2 + size)
                }
            }
            return look
        }

        /** Each setting in [b] between [from] and [to]: its code, and where its value starts. */
        private inline fun settings(b: ByteArray, from: Int, to: Int, each: (Int, Int) -> Unit) {
            val end = minOf(to, b.size)
            var at = from
            while (at + 3 <= end) {
                val code = u16le(b, at)
                at += 2
                val size = when (code shr 13) {
                    0, 1 -> 1
                    2, 4, 5 -> 2
                    3 -> 4
                    7 -> 3
                    else -> if (code == 0xD608) u16le(b, at) + 1 else (b[at].toInt() and 0xff) + 1
                }
                if (at + size > end) return
                each(code, at)
                at += size
            }
        }
    }

    /** The document as it is read, a character at a time. */
    private class Body {
        private val out = StringBuilder()
        private val rows = StringBuilder()
        private val row = StringBuilder()
        private val cell = StringBuilder()
        private val paragraph = StringBuilder()
        private val run = StringBuilder()
        private var runLook = 0
        /** The fields open around the text, true for one still in its instruction, which is not shown. */
        private val fields = ArrayList<Boolean>()
        private var instructions = 0
        private val skipped = StringBuilder()
        private var hasText = false

        fun add(ch: Char, look: Int, paragraphLook: Int) {
            when (ch) {
                '\u0013' -> { if (instructions == 0) skipped.setLength(0); fields.add(true); instructions++; return }
                '\u0014' -> { if (fields.lastOrNull() == true) { fields[fields.lastIndex] = false; instructions-- }; return }
                '\u0015' -> { if (fields.removeLastOrNull() == true) instructions--; return }
            }
            if (instructions > 0) { skipped.append(ch); return }
            when (ch) {
                '\r', '\u000C' -> endParagraph(paragraphLook, pageBreak = ch != '\r')
                '\u0007' -> if (paragraphLook and ROW_END != 0) endRow() else endCell()
                '\u000B', '\u000E' -> { flushRun(); paragraph.append("<br>") }
                '\u001E' -> text('-', look, paragraphLook)
                else -> if (ch == '\t' || ch >= ' ') text(ch, look, paragraphLook)
            }
        }

        private fun text(ch: Char, look: Int, paragraphLook: Int) {
            // Special characters stand for symbols and objects the reader does not draw.
            if (look and (DELETED or SPECIAL) != 0) return
            // A heading is drawn as one, whatever its style says.
            val style = over((paragraphLook shr STYLE) and if (paragraphLook and HEADING != 0) HIDDEN else STYLED, look)
            if (style and HIDDEN != 0) return
            val shown = if (look shr 8 != 0) symbolOf(look shr 8) ?: return else ch
            if (style != runLook) { flushRun(); runLook = style }
            run.append(shown)
            hasText = hasText || !shown.isWhitespace()
        }

        private fun flushRun() {
            if (run.isEmpty()) return
            var s = esc(run.toString())
            if (runLook and BOLD != 0) s = "<b>$s</b>"
            if (runLook and ITALIC != 0) s = "<i>$s</i>"
            paragraph.append(s)
            run.setLength(0)
        }

        private fun endParagraph(look: Int, pageBreak: Boolean = false) {
            flushRun()
            val level = (look and HEADING).coerceAtMost(6)
            val html = when {
                paragraph.isBlank() -> if (pageBreak) "" else "<p class=\"gap\"></p>"
                level > 0 -> "<h$level>$paragraph</h$level>"
                else -> "<p style=\"white-space:pre-wrap\">$paragraph</p>"
            }
            paragraph.setLength(0)
            if (look and IN_TABLE != 0) cell.append(html) else { endTable(); out.append(html) }
        }

        private fun endCell() {
            flushRun()
            if (paragraph.isNotBlank()) endParagraph(IN_TABLE)
            paragraph.setLength(0)
            row.append("<td>").append(cell).append("</td>")
            cell.setLength(0)
        }

        private fun endRow() {
            if (run.isNotEmpty() || paragraph.isNotEmpty() || cell.isNotEmpty()) endCell()
            if (row.isNotEmpty()) rows.append("<tr>").append(row).append("</tr>")
            row.setLength(0)
        }

        private fun endTable() {
            endRow()
            if (rows.isNotEmpty()) out.append("<table><tbody>").append(rows).append("</tbody></table>")
            rows.setLength(0)
        }

        fun done(): String {
            // A field that never ends is damage, and all the text after it would be lost.
            if (instructions > 0) {
                instructions = 0
                for (ch in skipped) add(ch, 0, 0)
            }
            flushRun()
            if (paragraph.isNotBlank()) endParagraph(0) else endTable()
            return if (hasText) out.toString() else ""
        }
    }
}

/** The binary Excel format of 97 to 2003 as HTML tables: each sheet's values as [ReaderSheets] shows them. Fonts, fills and charts are not read. */
internal object LegacyExcel {

    private const val BOF = 0x0809
    private const val EOF = 0x0A
    private const val CONTINUE = 0x3C

    /** Excel keeps number formats this short, and longer ones would only slow the patterns that read them. */
    private const val MAX_FORMAT = 255

    /** Characters of cell text for a whole workbook: small cells can all point at one long string. */
    private const val MAX_TEXT = 8_000_000

    fun html(bytes: ByteArray, labels: ReaderHtml.Labels = ReaderHtml.Labels()): String {
        val cfb = OfficeHtml.Cfb(bytes)
        val b = cfb.stream("Workbook") ?: cfb.stream("Book") ?: throw IllegalArgumentException("not an Excel 97 workbook")
        if (u16le(b, 0) != BOF || u16le(b, 4) != 0x0600) throw IllegalArgumentException("not an Excel 97 workbook")
        val book = Book(b)
        val sheets = book.sheets
        val starts = java.util.TreeSet(sheets.map { it.second })
        // A sheet ends where the next begins at the latest, so sheets of a damaged file cannot be read over and over.
        return ReaderSheets.workbook(sheets.map { it.first }, labels) { i -> book.sheet(sheets[i].second, starts.higher(sheets[i].second) ?: b.size) }
    }

    private class Book(private val b: ByteArray) {
        /** The visible worksheets' names and where they start. */
        val sheets = ArrayList<Pair<String, Int>>()
        private val formats = HashMap<Int, String>()
        private val cellFormats = ArrayList<Int>()
        private val styles = HashMap<Int, ReaderSheets.CellStyle>()
        private val shared = ArrayList<String>()
        private var from1904 = false
        private var textLeft = MAX_TEXT

        init {
            val seen = HashSet<Int>()
            records(0, b.size) { type, at, end ->
                when (type) {
                    0x2F -> throw IllegalArgumentException("encrypted workbook")
                    0x22 -> from1904 = u16le(b, at) == 1
                    0x85 -> if (end - at >= 8) {
                        val start = u32le(b, at)
                        val visible = b[at + 4].toInt() and 3 == 0
                        if (visible && b[at + 5].toInt() == 0 && start > 0 && seen.add(start)) {
                            sheets.add(Text(at + 7, end).string(b[at + 6].toInt() and 0xff) to start)
                        }
                    }
                    0x041E -> formats[u16le(b, at)] = Text(at + 2, end).string().take(MAX_FORMAT)
                    0xE0 -> cellFormats.add(u16le(b, at + 2))
                    0xFC -> {
                        val text = Text(at + 8, end)
                        repeat(u32le(b, at + 4)) { if (!text.isDone()) shared.add(text.string()) else return@records }
                    }
                }
            }
        }

        /** Each record between [from] and [to] with its type and where its data starts and ends, up to the end mark; an embedded chart's are passed over. */
        private inline fun records(from: Int, to: Int, each: (Int, Int, Int) -> Unit) {
            var at = from
            var depth = 0
            while (at + 4 <= to) {
                val type = u16le(b, at)
                val start = at + 4
                val end = start + u16le(b, at + 2)
                if (end > b.size) return
                if (type == BOF) depth++
                else if (type == EOF) { if (--depth <= 0) return }
                else if (depth == 1) each(type, start, end)
                at = end
            }
        }

        fun sheet(start: Int, limit: Int): ReaderSheets.Sheet? {
            if (u16le(b, start) != BOF) return null
            val sheet = ReaderSheets.Sheet()
            // A formula's text follows it in a record of its own.
            var textCell = -1
            fun put(cell: Int, col: Int, style: Int, text: () -> String) = sheet.put(u16le(b, cell) + 1, col, style(style), hasValue = true) {
                text().take(textLeft).also { textLeft -= it.length }
            }
            fun put(cell: Int, text: () -> String) = put(cell, u16le(b, cell + 2), u16le(b, cell + 4), text)
            fun number(cell: Int, col: Int, style: Int, value: Double) = put(cell, col, style) {
                val cellStyle = style(style)
                ReaderSheets.numberText(if (from1904 && cellStyle?.date == true && value >= 1) value + DAYS_TO_1904 else value, cellStyle)
            }
            records(start, limit) { type, at, end ->
                val size = end - at
                when (type) {
                    0x7D -> if (size >= 10) sheet.columns(u16le(b, at), u16le(b, at + 2), u16le(b, at + 4) / 256.0, hidden = b[at + 8].toInt() and 1 != 0)
                    0x0208 -> if (size >= 16 && b[at + 12].toInt() and 0x20 != 0) sheet.hiddenRows.add(u16le(b, at) + 1)
                    0xFD -> if (size >= 10) put(at) { shared.getOrNull(u32le(b, at + 6)).orEmpty() }
                    0x0204, 0xD6 -> if (size >= 9) put(at) { Text(at + 6, end).string() }
                    0x0203 -> if (size >= 14) number(at, u16le(b, at + 2), u16le(b, at + 4), double(at + 6))
                    0x027E -> if (size >= 10) number(at, u16le(b, at + 2), u16le(b, at + 4), compact(u32le(b, at + 6)))
                    0xBD -> for (k in 0 until (size - 6) / 6) {
                        number(at, u16le(b, at + 2) + k, u16le(b, at + 4 + k * 6), compact(u32le(b, at + 6 + k * 6)))
                    }
                    0x06 -> if (size >= 14) {
                        textCell = -1
                        if (u16le(b, at + 12) != 0xFFFF) number(at, u16le(b, at + 2), u16le(b, at + 4), double(at + 6))
                        else when (b[at + 6].toInt()) {
                            0 -> textCell = at
                            1 -> put(at) { bool(b[at + 8]) }
                            2 -> put(at) { error(b[at + 8]) }
                        }
                    }
                    0x0207 -> if (textCell >= 0) { put(textCell) { Text(at, end).string() }; textCell = -1 }
                    0x0205 -> if (size >= 8) put(at) { if (b[at + 7].toInt() == 0) bool(b[at + 6]) else error(b[at + 6]) }
                    0xE5 -> for (k in 0 until minOf(u16le(b, at), (size - 2) / 8)) {
                        val m = at + 2 + k * 8
                        sheet.merge(u16le(b, m) + 1, u16le(b, m + 2) + 1, u16le(b, m + 4), u16le(b, m + 6))
                    }
                }
            }
            return sheet
        }

        private fun style(cellFormat: Int): ReaderSheets.CellStyle? =
            cellFormats.getOrNull(cellFormat)?.let { id -> styles.getOrPut(id) { ReaderSheets.CellStyle.of(id, formats, "") } }

        private fun double(at: Int) = Double.fromBits((u32le(b, at).toLong() and 0xFFFFFFFFL) or (u32le(b, at + 4).toLong() shl 32))

        /** A number in Excel's four-byte form: an integer or the top of a double, either of them maybe times 100. */
        private fun compact(rk: Int): Double {
            val value = if (rk and 2 != 0) (rk shr 2).toDouble() else Double.fromBits((rk and 3.inv()).toLong() shl 32)
            return if (rk and 1 != 0) value / 100 else value
        }

        private fun bool(value: Byte) = if (value.toInt() != 0) "TRUE" else "FALSE"

        private fun error(code: Byte) = when (code.toInt()) {
            0x00 -> "#NULL!"
            0x07 -> "#DIV/0!"
            0x0F -> "#VALUE!"
            0x17 -> "#REF!"
            0x1D -> "#NAME?"
            0x24 -> "#NUM!"
            else -> "#N/A"
        }

        /** The strings of a record from [at] to [end], read on through the records that continue it. */
        private inner class Text(private var at: Int, private var end: Int) {
            /** Moves on to the next continuing record; false when there is none. */
            private fun next(): Boolean {
                if (end + 4 > b.size || u16le(b, end) != CONTINUE || end + 4 + u16le(b, end + 2) > b.size) return false
                at = end + 4
                end = at + u16le(b, end + 2)
                return true
            }

            fun isDone(): Boolean {
                while (at >= end) if (!next()) return true
                return false
            }

            private fun byte(): Int = if (isDone()) 0 else b[at++].toInt() and 0xff

            private fun short(): Int = byte() or (byte() shl 8)

            private fun skip(count: Long) {
                var left = count
                while (left > 0 && !isDone()) {
                    val n = minOf(left, (end - at).toLong())
                    at += n.toInt()
                    left -= n
                }
            }

            fun string(length: Int = short()): String {
                val flags = byte()
                val runs = if (flags and 8 != 0) short() else 0
                val extra = if (flags and 4 != 0) (short() or (short() shl 16)).toLong() and 0xFFFFFFFFL else 0L
                val out = StringBuilder()
                var wide = flags and 1 != 0
                while (out.length < length) {
                    if (at >= end) {
                        if (isDone()) break
                        // Each continuing record says anew whether its characters take one byte or two.
                        wide = byte() and 1 != 0
                        continue
                    }
                    val n = minOf(length - out.length, if (wide) (end - at) / 2 else end - at)
                    if (n == 0) { at = end; continue }
                    repeat(n) {
                        out.append(if (wide) u16le(b, at).toChar() else (b[at].toInt() and 0xff).toChar())
                        at += if (wide) 2 else 1
                    }
                }
                skip(runs * 4L + extra)
                return out.toString()
            }
        }
    }

    private const val DAYS_TO_1904 = 1462
}
