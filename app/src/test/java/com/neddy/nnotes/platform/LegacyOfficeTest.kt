package com.neddy.nnotes.platform

import com.neddy.nnotes.core.util.ReaderKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class LegacyOfficeTest {

    /** Made with macOS textutil from a page with a heading, bold, italic, three scripts, a 2x2 table with an empty cell, a link and a list. */
    private val sampleDoc = javaClass.getResourceAsStream("/legacy/sample.doc")!!.use { it.readBytes() }

    private fun u16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
    private fun u32(v: Int) = u16(v) + u16(v ushr 16)
    private fun f64(v: Double) = v.toRawBits().let { u32(it.toInt()) + u32((it ushr 32).toInt()) }
    private fun join(parts: List<ByteArray>) = ByteArrayOutputStream().also { out -> parts.forEach(out::write) }.toByteArray()
    private fun ByteArray.put(at: Int, bytes: ByteArray) = apply { bytes.copyInto(this, at) }

    /** A compound file of [streams], the ones under 4096 bytes kept in the mini stream. */
    private fun cfb(vararg streams: Pair<String, ByteArray>): ByteArray {
        val sectors = ArrayList<ByteArray>()
        val fat = ArrayList<Int>()
        fun store(data: ByteArray): Int {
            if (data.isEmpty()) return -2
            val first = sectors.size
            val count = (data.size + 511) / 512
            for (k in 0 until count) {
                sectors += data.copyOfRange(k * 512, minOf(data.size, k * 512 + 512)).copyOf(512)
                fat += if (k == count - 1) -2 else first + k + 1
            }
            return first
        }
        val mini = ByteArrayOutputStream()
        val miniFat = ArrayList<Int>()
        val starts = streams.map { (_, data) ->
            if (data.size >= 4096) return@map store(data)
            val first = miniFat.size
            val count = (data.size + 63) / 64
            for (k in 0 until count) miniFat += if (k == count - 1) -2 else first + k + 1
            mini.write(data.copyOf(count * 64))
            first
        }
        val miniStart = store(mini.toByteArray())
        val miniFatStart = store(join(miniFat.map(::u32)))
        fun entry(name: String, type: Int, right: Int, child: Int, start: Int, size: Int) = ByteArray(128)
            .put(0, name.toByteArray(Charsets.UTF_16LE)).put(64, u16(name.length * 2 + 2)).put(66, byteArrayOf(type.toByte()))
            .put(68, u32(-1)).put(72, u32(right)).put(76, u32(child)).put(116, u32(start)).put(120, u32(size))
        val dirStart = store(join(listOf(entry("Root Entry", 5, -1, 1, miniStart, mini.size())) + streams.mapIndexed { i, (name, data) ->
            entry(name, 2, if (i == streams.lastIndex) -1 else i + 2, -1, starts[i], data.size)
        }))
        val fatSectors = (1..200).first { it * 128 >= fat.size + it }
        val fatStart = sectors.size
        repeat(fatSectors) { fat += -3 }
        val table = join(fat.map(::u32)).let { t -> t.copyOf(fatSectors * 512).also { it.fill(-1, t.size) } }
        for (k in 0 until fatSectors) sectors += table.copyOfRange(k * 512, k * 512 + 512)
        val header = ByteArray(512)
            .put(0, u32(0xE011CFD0.toInt()) + u32(0xE11AB1A1.toInt())).put(0x1E, u16(9)).put(0x20, u16(6))
            .put(0x30, u32(dirStart)).put(0x38, u32(4096)).put(0x3C, u32(miniFatStart)).put(0x44, u32(-2))
        for (k in 0 until 109) header.put(0x4C + k * 4, u32(if (k < fatSectors) fatStart + k else -1))
        return header + join(sectors)
    }

    private fun rec(type: Int, vararg parts: ByteArray) = join(parts.toList()).let { u16(type) + u16(it.size) + it }
    private val bof = rec(0x0809, u16(0x0600), u16(0x0010), ByteArray(12))
    private val eof = rec(0x0A)
    private fun cell(row: Int, col: Int, xf: Int = 0) = u16(row) + u16(col) + u16(xf)
    private fun narrow(s: String) = u16(s.length) + byteArrayOf(0) + s.toByteArray(Charsets.ISO_8859_1)
    private fun wide(s: String) = u16(s.length) + byteArrayOf(1) + s.toByteArray(Charsets.UTF_16LE)
    private fun xf(format: Int) = rec(0xE0, u16(0), u16(format), ByteArray(16))

    private class TestSheet(val name: String, val body: ByteArray, val state: Int = 0)

    private fun workbook(globals: ByteArray, vararg sheets: TestSheet, padding: Int = 0, stream: String = "Workbook"): ByteArray {
        val headed = sheets.map { it.name.toByteArray(Charsets.ISO_8859_1) }
        var at = bof.size + globals.size + headed.sumOf { 12 + it.size } + eof.size
        val bound = sheets.mapIndexed { i, s ->
            rec(0x85, u32(at), byteArrayOf(s.state.toByte(), 0, headed[i].size.toByte(), 0), headed[i]).also { at += bof.size + s.body.size + eof.size }
        }
        return cfb(stream to bof + globals + join(bound) + eof + join(sheets.map { bof + it.body + eof }) + ByteArray(padding))
    }

    private fun rows(html: String) = Regex("<tr><th>(\\d+)</th>(.*?)</tr>").findAll(html)
        .associate { m -> m.groupValues[1].toInt() to Regex("<td[^>]*>(.*?)</td>").findAll(m.groupValues[2]).map { it.groupValues[1] }.toList() }

    @Test
    fun docKeepsTextFormattingAndTables() {
        val html = LegacyWord.html(sampleDoc)
        assertTrue(html, html.contains("Hello <b>bold</b> and <i>italic</i> caf\u00E9 &lt;tag&gt; &amp; more."))
        assertTrue(html, html.contains("P\u0159\u00EDli\u0161 \u017Elu\u0165ou\u010Dk\u00FD k\u016F\u0148, \u041F\u0440\u0438\u0432\u0435\u0442 \u043C\u0438\u0440, \u65E5\u672C\u8A9E"))
        val table = html.substringAfter("<table>").substringBefore("</table>")
        val cells = Regex("<tr>(.*?)</tr>").findAll(table).map { r -> Regex("<td>(.*?)</td>").findAll(r.groupValues[1]).map { it.groupValues[1].replace(Regex("<[^>]*>"), "") }.toList() }.toList()
        assertEquals(listOf(listOf("A1", "B1"), listOf("", "B2")), cells)
        assertTrue(html, html.contains("the link"))
        assertFalse(html, html.contains("HYPERLINK"))
        assertTrue(html.indexOf("Heading one") < html.indexOf("Hello") && html.indexOf("</table>") < html.indexOf("the link"))
    }

    /** A Word file built by hand: [text] in cp1252 and then [wideText] in UTF-16, without any formatting. */
    private fun doc(text: String, wideText: String, flags: Int = 0x200, version: Int = 0xC1, textEnd: Int = text.length + wideText.length): ByteArray {
        val narrowAt = 1024
        val wideAt = narrowAt + text.length + text.length % 2
        val main = ByteArray(wideAt + wideText.length * 2)
            .put(0, u16(0xA5EC)).put(2, u16(version)).put(0x0A, u16(flags)).put(0x4C, u32(textEnd))
            .put(narrowAt, text.toByteArray(charset("windows-1252"))).put(wideAt, wideText.toByteArray(Charsets.UTF_16LE))
        val pieces = join(listOf(0, text.length, text.length + wideText.length).map(::u32)) +
            u16(0) + u32(narrowAt * 2 or 0x40000000) + u16(0) + u16(0) + u32(wideAt) + u16(0)
        val clx = byteArrayOf(1) + u16(3) + ByteArray(3) + byteArrayOf(2) + u32(pieces.size) + pieces
        return cfb("WordDocument" to main.put(0x1A2, u32(0) + u32(clx.size)), "1Table" to clx)
    }

    @Test
    fun aSmallDocReadsItsPiecesAndHidesFieldCodesAndNotes() {
        val text = "\u201CHi\u201D \u0013 HYPERLINK \"x\" \u0013 INNER \u0014no\u0015\u0014shown\u0015 a\u000Bb\u0001\u0002\r"
        val html = LegacyWord.html(doc(text, "\u041F\u0440\u0438\u0432\u0435\u0442\rfootnote", textEnd = text.length + 7))
        assertEquals("<p style=\"white-space:pre-wrap\">\u201CHi\u201D shown a<br>b</p><p style=\"white-space:pre-wrap\">\u041F\u0440\u0438\u0432\u0435\u0442</p>", html)
    }

    @Test
    fun aFieldThatNeverEndsKeepsTheTextAfterIt() {
        val html = LegacyWord.html(doc("start\r\u0013 PAGE\r", "rest\r"))
        assertTrue(html, html.contains(">start</p>") && html.contains(">rest</p>"))
    }

    /** One 512-byte formatting page: runs of text from [start], each its length and settings, listed [slot] bytes apart. */
    private fun formatPage(start: Int, runs: List<Pair<Int, ByteArray>>, slot: Int): ByteArray {
        val page = ByteArray(512).put(511, byteArrayOf(runs.size.toByte()))
        var at = start
        var free = 510
        runs.forEachIndexed { i, (length, look) ->
            page.put(i * 4, u32(at))
            at += length
            free = (free - look.size) and 1.inv()
            page.put(free, look).put((runs.size + 1) * 4 + i * slot, byteArrayOf((free / 2).toByte()))
        }
        return page.put(runs.size * 4, u32(at))
    }

    /** A Word file with formatting as Word lays it out: [chars] are runs with their settings, [paragraphs] with their style and settings. */
    private fun formattedDoc(chars: List<Pair<String, ByteArray>>, paragraphs: List<Triple<String, Int, ByteArray>>, data: ByteArray = ByteArray(0)): ByteArray {
        val text = chars.joinToString("") { it.first }
        assertEquals(text, paragraphs.joinToString("") { it.first })
        val charPage = formatPage(1024, chars.map { (t, look) -> t.length to byteArrayOf(look.size.toByte()) + look }, 1)
        val paragraphPage = formatPage(1024, paragraphs.map { (t, style, look) ->
            val body = u16(style) + look
            t.length to (if (body.size % 2 == 1) byteArrayOf(((body.size + 1) / 2).toByte()) else byteArrayOf(0, (body.size / 2).toByte())) + body
        }, 13)
        val clx = byteArrayOf(2) + u32(16) + u32(0) + u32(text.length) + u16(0) + u32(2048 or 0x40000000) + u16(0)
        val charList = u32(1024) + u32(1024 + text.length) + u32(4)
        val paragraphList = u32(1024) + u32(1024 + text.length) + u32(5)
        val fonts = u16(2) + u16(0) + join(listOf("Arial", "Symbol").map { byteArrayOf((41 + it.length * 2).toByte()) + ByteArray(39) + "$it\u0000".toByteArray(Charsets.UTF_16LE) })
        // Normal, then up to number 10 none, a hidden style and one based on it that is also bold; 12 is a bold style for characters.
        fun style(kind: Int, base: Int, vararg looks: ByteArray) = (u16(0) + u16(kind or (base shl 4)) + ByteArray(6) + u16(1) + "S\u0000".toByteArray(Charsets.UTF_16LE) +
            (if (kind == 1) u16(3) + ByteArray(4) else ByteArray(0)) + join(looks.toList()).let { u16(it.size) + it }).let { u16(it.size) + it + ByteArray(it.size % 2) }
        val styles = u16(4) + u16(13) + u16(10) + style(1, 0xFFF) + ByteArray(18) + style(1, 0, setting(0x083C, 0x81)) + style(1, 10, setting(0x0835, 1)) + style(2, 0xFFF, setting(0x0835, 1))
        val main = ByteArray(3072).put(0, u16(0xA5EC)).put(2, u16(0xC1)).put(0x0A, u16(0x200)).put(0x4C, u32(text.length))
            .put(0xFA, u32(clx.size) + u32(12)).put(0x102, u32(clx.size + 12) + u32(12)).put(0xA2, u32(clx.size + 24 + fonts.size) + u32(styles.size)).put(0x112, u32(clx.size + 24) + u32(fonts.size)).put(0x1A2, u32(0) + u32(clx.size))
            .put(1024, text.toByteArray(Charsets.ISO_8859_1)).put(2048, charPage).put(2560, paragraphPage)
        return cfb("WordDocument" to main, "1Table" to clx + charList + paragraphList + fonts + styles, "Data" to data)
    }

    private fun setting(code: Int, value: Int) = u16(code) + byteArrayOf(value.toByte())

    @Test
    fun docShowsHeadingsAndLeavesOutHiddenAndDeletedText() {
        val plain = ByteArray(0)
        val chars = listOf(
            "Title\r" to plain, "Deep\r" to plain, "Seen " to plain, "secret " to setting(0x083C, 1), "gone " to setting(0x0800, 1),
            "bold" to setting(0x0835, 1), "both" to setting(0x0835, 1) + setting(0x0836, 1), "(" to setting(0x0855, 1), "\r" to plain,
        )
        val html = LegacyWord.html(formattedDoc(chars, listOf(Triple("Title\r", 1, plain), Triple("Deep\r", 8, plain), Triple("Seen secret gone boldboth(\r", 0, plain))))
        assertEquals("<h1>Title</h1><h6>Deep</h6><p style=\"white-space:pre-wrap\">Seen <b>bold</b><i><b>both</b></i></p>", html)
    }

    @Test
    fun docTextMayTurnItsStyleAround() {
        val plain = ByteArray(0)
        val chars = listOf(
            "a" to plain, "b" to setting(0x083C, 0x81), "c" to setting(0x083C, 0x80), "d" to setting(0x083C, 0) + setting(0x0835, 0x81), "\r" to plain,
            "e" to plain, "f" to setting(0x083C, 0x81), "g" to u16(0x4A30) + u16(12), "h" to u16(0x4A30) + u16(12) + setting(0x0835, 0x81), "\r" to plain,
        )
        val html = LegacyWord.html(formattedDoc(chars, listOf(Triple("abcd\r", 11, plain), Triple("efgh\r", 0, plain))))
        assertEquals("<p><b>b</b>d</p><p>e<b>g</b>h</p>", html.replace(" style=\"white-space:pre-wrap\"", ""))
    }

    @Test
    fun docShowsTheSymbolFontsLettersAndLeavesOutOtherSymbols() {
        fun symbol(font: Int, code: Int) = u16(0x6A09) + u16(font) + u16(0xF000 + code)
        val plain = ByteArray(0)
        val chars = listOf("5 " to plain, "(" to symbol(1, 0x6D), "g 20 " to plain, "(" to setting(0x0855, 1) + symbol(1, 0xB0), "C" to plain, "(" to symbol(0, 0x6D), "\r" to plain)
        val html = LegacyWord.html(formattedDoc(chars, listOf(Triple("5 (g 20 (C(\r", 0, plain))))
        assertEquals("<p style=\"white-space:pre-wrap\">5 \u03BCg 20 \u00B0C</p>", html)
    }

    @Test
    fun docRowsEndByTheirOwnSettingsOrThoseInTheDataStream() {
        val inTable = setting(0x2416, 1)
        val rowEnd = inTable + setting(0x2417, 1)
        val paragraphs = listOf(
            Triple("a\u0007", 0, inTable), Triple("\u0007", 0, inTable), Triple("\u0007", 0, rowEnd),
            Triple("b\u0007", 0, inTable), Triple("c\u0007", 0, inTable), Triple("\u0007", 0, u16(0x6646) + u32(0)), Triple("after\r", 0, ByteArray(0)),
        )
        val html = LegacyWord.html(formattedDoc(listOf(paragraphs.joinToString("") { it.first } to ByteArray(0)), paragraphs, u16(rowEnd.size) + rowEnd))
        val text = html.replace(Regex("</?p[^>]*>"), "")
        assertEquals("<table><tbody><tr><td>a</td><td></td></tr><tr><td>b</td><td>c</td></tr></tbody></table>after", text)
    }

    @Test
    fun encryptedAndOlderFilesAreRefused() {
        LegacyWord.html(doc("ok\r", "ok"))
        assertThrows(IllegalArgumentException::class.java) { LegacyWord.html(doc("ok\r", "ok", flags = 0x300)) }
        assertThrows(IllegalArgumentException::class.java) { LegacyWord.html(doc("ok\r", "ok", version = 0x68)) }
        val sheet = TestSheet("S", rec(0x0203, cell(0, 0), f64(1.0)))
        LegacyExcel.html(workbook(ByteArray(0), sheet))
        assertThrows(IllegalArgumentException::class.java) { LegacyExcel.html(workbook(rec(0x2F, ByteArray(6)), sheet)) }
        assertThrows(IllegalArgumentException::class.java) { LegacyExcel.html(cfb("Book" to rec(0x0809, u16(0x0500), u16(5), ByteArray(4)) + eof)) }
        assertThrows(IllegalArgumentException::class.java) { LegacyExcel.html(sampleDoc) }
        assertThrows(IllegalArgumentException::class.java) { LegacyWord.html("plain text".toByteArray()) }
    }

    private fun everyCellKind(padding: Int = 0): ByteArray {
        val formats = rec(0x041E, u16(164), narrow("dd/mm/yyyy hh:mm")) + rec(0x041E, u16(165), narrow("\"Kc \"0.00")) +
            xf(0) + xf(14) + xf(164) + xf(165) + rec(0xFC, u32(2), u32(2), narrow("<first>"), wide("\u0158\u00E1dek"))
        val body = rec(0x7D, u16(5), u16(5), u16(2560), u16(0), u16(1), u16(0)) +
            rec(0x0208, u16(7), u16(0), u16(1), u16(0), u16(0), u16(0), u32(0x20)) +
            rec(0xFD, cell(0, 0), u32(0)) + rec(0xFD, cell(0, 1), u32(1)) + rec(0x0204, cell(0, 2), wide("\u65E5\u672C")) +
            rec(0x0203, cell(1, 0), f64(1234.5)) + rec(0x0203, cell(1, 1, 1), f64(45292.0)) + rec(0x0203, cell(1, 2, 2), f64(45292.5)) +
            rec(0x0203, cell(1, 3, 3), f64(2.0)) +
            rec(0x027E, cell(2, 0), u32((12345 shl 2) or 3)) + rec(0x027E, cell(2, 1), u32(((-7) shl 2) or 2)) +
            rec(0xBD, u16(3), u16(0), u16(0), u32((1 shl 2) or 2), u16(0), u32((2 shl 2) or 2), u16(1)) +
            rec(0x06, cell(4, 0), f64(42.0), ByteArray(8)) +
            rec(0x06, cell(4, 1), ByteArray(6), u16(0xFFFF), ByteArray(8)) + rec(0x0207, narrow("joined")) +
            rec(0x06, cell(4, 2), byteArrayOf(1, 0, 1, 0, 0, 0), u16(0xFFFF), ByteArray(8)) +
            rec(0x06, cell(4, 3), byteArrayOf(2, 0, 7, 0, 0, 0), u16(0xFFFF), ByteArray(8)) +
            rec(0x0205, cell(5, 0), byteArrayOf(0, 0)) + rec(0x0205, cell(5, 1), byteArrayOf(0x2A, 1)) +
            bof + rec(0x0203, cell(0, 0), f64(999.0)) + eof +
            rec(0x0203, cell(6, 0), f64(5.0)) + rec(0x0203, cell(6, 5), f64(777.0)) + rec(0x0203, cell(7, 0), f64(888.0)) +
            rec(0xE5, u16(1), u16(6), u16(6), u16(0), u16(1))
        return workbook(formats, TestSheet("One & only", body), TestSheet("Second", rec(0x0204, cell(0, 0), narrow("two"))), TestSheet("Secret", rec(0x0204, cell(0, 0), narrow("hidden")), state = 1), padding = padding)
    }

    @Test
    fun xlsReadsEveryKindOfCell() {
        for (padding in listOf(0, 8000)) {
            val html = LegacyExcel.html(everyCellKind(padding))
            val parts = ReaderHtml.sheetParts(html)
            assertEquals(listOf("One & only", "Second"), parts.map(ReaderHtml::sheetName))
            val rows = rows(parts[0])
            assertEquals(listOf("&lt;first&gt;", "\u0158\u00E1dek", "\u65E5\u672C"), rows[1]!!.take(3))
            assertEquals(listOf("1234.5", "2024-01-01", "2024-01-01 12:00"), rows[2]!!.take(3))
            assertTrue(rows[2]!![3], Regex("Kc 2[.,]00").matches(rows[2]!![3]))
            assertEquals(listOf("123.45", "-7"), rows[3]!!.take(2))
            assertEquals(listOf("1", "2"), rows[4]!!.take(2))
            assertEquals(listOf("42", "joined", "TRUE", "#DIV/0!"), rows[5]!!.take(4))
            assertEquals(listOf("FALSE", "#N/A"), rows[6]!!.take(2))
            assertTrue(parts[0], parts[0].contains("colspan=\"2\">5</td>"))
            for (absent in listOf("777", "888", "999", "hidden", "Secret")) assertFalse(absent, html.contains(absent))
        }
    }

    @Test
    fun xlsMayNameItsStreamInCapitals() {
        val sheet = TestSheet("S", rec(0x0204, cell(0, 0), narrow("found")))
        for (stream in listOf("WORKBOOK", "BOOK")) assertTrue(stream, LegacyExcel.html(workbook(ByteArray(0), sheet, stream = stream)).contains("found"))
    }

    @Test
    fun xlsStringSplitOverRecordsMaySwitchItsWidth() {
        val sst = rec(0xFC, u32(3), u32(3), u16(6) + byteArrayOf(0) + "abc".toByteArray()) +
            rec(0x3C, byteArrayOf(1) + "\u0159\u0161".toByteArray(Charsets.UTF_16LE)) + rec(0x3C, byteArrayOf(0) + "z".toByteArray(),
            // A rich string: its run list is cut by the next record, without a new width.
            u16(2) + byteArrayOf(8) + u16(2) + "hi".toByteArray() + ByteArray(5)) + rec(0x3C, ByteArray(3), narrow("last"))
        val body = join((0..2).map { rec(0xFD, cell(0, it), u32(it)) })
        assertEquals(listOf("abc\u0159\u0161z", "hi", "last"), rows(LegacyExcel.html(workbook(sst, TestSheet("S", body))))[1])
    }

    @Test
    fun xlsDatesMayCountFrom1904() {
        val body = rec(0x0203, cell(0, 0, 0), f64(43830.0)) + rec(0x0203, cell(0, 1, 0), f64(0.5)) + rec(0x0203, cell(0, 2, 0), f64(1e300))
        val row = rows(LegacyExcel.html(workbook(rec(0x22, u16(1)) + xf(14), TestSheet("S", body))))[1]!!
        assertEquals(listOf("2024-01-01", "12:00"), row.take(2))
    }

    @Test
    fun aMisnamedFileGoesToTheReaderOfWhatItHolds() {
        fun real(named: ReaderKind, content: ByteArray) = realKind(named) { content.inputStream() }
        val zip = byteArrayOf(0x50, 0x4B, 3, 4, 20, 0, 8, 8, 0x80.toByte())
        assertEquals(ReaderKind.DOCX, real(ReaderKind.DOC, zip))
        assertEquals(ReaderKind.XLSX, real(ReaderKind.XLS, zip))
        assertEquals(ReaderKind.RTF, real(ReaderKind.DOC, "{\\rtf1 hi}".toByteArray()))
        assertEquals(ReaderKind.HTML, real(ReaderKind.XLS, "\uFEFF<?xml version=\"1.0\"?>\n<HTML><table></table>".toByteArray()))
        assertEquals(ReaderKind.DOC, real(ReaderKind.DOC, sampleDoc))
        assertEquals(ReaderKind.DOC, real(ReaderKind.DOC, ByteArray(0)))
        assertEquals(ReaderKind.XLS, real(ReaderKind.XLS, "<?xml version=\"1.0\"?><Workbook/>".toByteArray()))
        assertEquals(ReaderKind.PPT, realKind(ReaderKind.PPT) { throw AssertionError("not opened") })
    }

    @Test
    fun aFileWithoutAKnownExtensionIsReadByItsType() {
        fun readAs(name: String, mime: String) = DocImport.readAs(name, mime) { sampleDoc.inputStream() }
        assertEquals("doc", readAs("letter.dot", "application/msword"))
        assertEquals("doc", readAs("report", "application/msword"))
        assertEquals("xls", readAs("book.xlt", "application/vnd.ms-excel"))
        assertEquals("csv", readAs("table.csv", "application/vnd.ms-excel"))
        assertEquals("markdown", readAs("a.markdown", "text/markdown"))
        assertEquals("log", readAs("a.log", "text/plain"))
        assertEquals("rtf", DocImport.readAs("letter.dot", "application/msword") { "{\\rtf1 hi}".byteInputStream() })
    }

    @Test
    fun paddingAndEscapedLettersInAFormatMakeNoDate() {
        fun isDate(code: String) = ReaderSheets.CellStyle.of(164, mapOf(164 to code), "").date
        assertFalse(isDate("_-* #,##0.00\\ _D_M_-;\\-* #,##0.00\\ _D_M_-"))
        assertFalse(isDate("0.0\\h"))
        assertTrue(isDate("d\\.m\\.yyyy"))
        assertTrue(isDate("[\$-409]mmm\\-yy"))
    }

    @Test(timeout = 60_000)
    fun damagedFilesEndCleanly() {
        val random = java.util.Random(408)
        val samples = listOf<Pair<ByteArray, (ByteArray) -> String>>(
            sampleDoc to { LegacyWord.html(it) }, doc("a\u0013b\u0014c\u0015\u0007\r", "wide\r") to { LegacyWord.html(it) },
            everyCellKind() to { LegacyExcel.html(it) }, everyCellKind(8000) to { LegacyExcel.html(it) },
        )
        fun check(bytes: ByteArray, read: (ByteArray) -> String) {
            val failure = runCatching { read(bytes) }.exceptionOrNull() ?: return
            assertTrue(failure.stackTraceToString(), failure is IllegalArgumentException)
        }
        for ((file, read) in samples) {
            for (cut in 0 until file.size step 97) check(file.copyOf(cut), read)
            repeat(3000) {
                val broken = file.clone()
                repeat(1 + random.nextInt(20)) {
                    val at = random.nextInt(broken.size)
                    if (random.nextBoolean()) broken[at] = random.nextInt(256).toByte()
                    else broken.put(at and 3.inv(), u32(listOf(0, -1, Int.MAX_VALUE, Int.MIN_VALUE, 1, random.nextInt(64)).random(kotlin.random.Random(random.nextLong()))).copyOf(minOf(4, broken.size - (at and 3.inv()))))
                }
                check(broken, read)
            }
        }
    }

    @Test(timeout = 20_000)
    fun sectorsAndSharedTextInALoopDoNotHangOrFillMemory() {
        val looped = everyCellKind(8000)
        for (at in 512 until looped.size - 4 step 4) if (OfficeHtml.u32le(looped, at) == -2) looped.put(at, u32(0))
        runCatching { LegacyExcel.html(looped) }

        // Header sectors that list themselves as the next ones.
        val header = ByteArray(1 shl 20).put(0, cfb("x" to ByteArray(1)).copyOf(512)).put(0x44, u32(0))
        assertEquals(null, OfficeHtml.Cfb(header).stream("Workbook"))

        val long = "x".repeat(8000)
        val body = join((0 until 2000).flatMap { r -> (0 until 20).map { c -> rec(0xFD, cell(r, c), u32(0)) } })
        val html = LegacyExcel.html(workbook(rec(0xFC, u32(1), u32(1), narrow(long)), TestSheet("S", body)))
        assertTrue(html.length < 12_000_000)

        val merges = join((0 until 200).map { rec(0xE5, u16(1000), join((0 until 1000).map { u16(it) + u16(65535) + u16(0) + u16(255) })) })
        LegacyExcel.html(workbook(ByteArray(0), TestSheet("S", rec(0x0203, cell(0, 0), f64(1.0)) + merges)))
    }
}
