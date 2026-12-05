package com.neddy.nnotes.format

import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.text.CellIndex
import com.neddy.nnotes.core.text.CellSpan
import com.neddy.nnotes.core.text.CharStyle
import com.neddy.nnotes.core.text.FlowTable
import com.neddy.nnotes.core.text.ParaAlign
import com.neddy.nnotes.core.text.Paragraph
import com.neddy.nnotes.core.text.Run
import com.neddy.nnotes.core.text.TableBorders
import com.neddy.nnotes.core.text.TableStyle
import com.neddy.nnotes.core.text.TextFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowXmlTableTest {

    private fun para(text: String, style: CharStyle = CharStyle.DEFAULT) =
        Paragraph(if (text.isEmpty()) mutableListOf() else mutableListOf(Run(text, style)))

    private fun roundTrip(flow: TextFlow): TextFlow =
        TextFlow().also { FlowXml.readInto(it, FlowXml.write(flow)) }

    @Test
    fun tablesRoundTripWithTheirLookAndGeometry() {
        val style = TableStyle(
            paddingPt = 6.0,
            lineColor = Rgba(10, 20, 30),
            lineWidthPt = 1.5,
            borders = TableBorders.HORIZONTAL,
            headerRow = true,
            banded = true,
            tint = Rgba(200, 100, 50),
        )
        val table = FlowTable(listOf(0.25, 0.75), listOf(0.0, 30.0), style)
        val flow = TextFlow().apply {
            paragraphs.add(para("intro"))
            paragraphs.add(para("Name", CharStyle(italic = true)).apply { this.table = table; cellStart = true })
            paragraphs.add(para("Notes").apply { this.table = table; cellStart = true; align = ParaAlign.CENTER })
            paragraphs.add(para("Ada").apply { this.table = table; cellStart = true })
            paragraphs.add(para("line one").apply { this.table = table; cellStart = true })
            paragraphs.add(para("line two").apply { this.table = table })
            paragraphs.add(para("outro"))
        }
        val back = roundTrip(flow)
        assertEquals(flow.paragraphs.map { it.plainText() }, back.paragraphs.map { it.plainText() })
        val b = CellIndex(back.paragraphs).tables.single()
        assertEquals(2, b.rows)
        assertEquals(2, b.cols)
        assertEquals(4, b.cellFirstPara(1, 1))
        assertEquals(5, b.cellLastPara(1, 1))
        assertEquals(style, b.table.style)
        assertEquals(0.25, b.table.widths[0], 1e-4)
        assertEquals(listOf(0.0, 30.0), b.table.minHeights)
        assertTrue(back.paragraphs[1].runs.single().style.italic)
        assertEquals(ParaAlign.CENTER, back.paragraphs[2].align)
        assertNull(back.paragraphs.last().table)
    }

    @Test
    fun aNarrowedTableRoundTripsItsOwnWidth() {
        val table = FlowTable(listOf(0.5, 0.5), listOf(0.0), TableStyle(), width = 0.625)
        val flow = TextFlow().apply {
            paragraphs.add(para("intro"))
            paragraphs.add(para("a").apply { this.table = table; cellStart = true })
            paragraphs.add(para("b").apply { this.table = table; cellStart = true })
            paragraphs.add(para("outro"))
        }
        assertTrue(String(FlowXml.write(flow)).contains("style:rel-width=\"62.5%\""))
        assertEquals(0.625, CellIndex(roundTrip(flow).paragraphs).tables.single().table.width, 1e-9)
    }

    @Test
    fun aFullWidthTableWritesNoTableStyle() {
        val table = FlowTable(listOf(0.5, 0.5), listOf(0.0), TableStyle())
        val flow = TextFlow().apply {
            paragraphs.add(para("intro"))
            paragraphs.add(para("a").apply { this.table = table; cellStart = true })
            paragraphs.add(para("b").apply { this.table = table; cellStart = true })
            paragraphs.add(para("outro"))
        }
        assertFalse(String(FlowXml.write(flow)).contains("rel-width"))
        assertEquals(FlowTable.FULL_WIDTH, CellIndex(roundTrip(flow).paragraphs).tables.single().table.width, 1e-9)
    }

    @Test
    fun theTableNamespaceOnlyAppearsWithTables() {
        val plain = TextFlow().apply { paragraphs.add(para("x")) }
        assertFalse(String(FlowXml.write(plain)).contains("xmlns:table"))
    }

    @Test
    fun foreignOdfTablesAreReadForgivingly() {
        val odf = """
            <?xml version="1.0"?>
            <office:document-content xmlns:office="urn:o" xmlns:text="urn:t" xmlns:table="urn:tb">
              <office:body><office:text>
                <table:table>
                  <table:table-column table:number-columns-repeated="3"/>
                  <table:table-header-rows>
                    <table:table-row><table:table-cell><text:p>A</text:p></table:table-cell>
                      <table:table-cell table:number-columns-repeated="2"><text:p>B</text:p></table:table-cell>
                    </table:table-row>
                  </table:table-header-rows>
                  <table:table-row><table:table-cell><text:p>C</text:p></table:table-cell></table:table-row>
                </table:table>
              </office:text></office:body>
            </office:document-content>
        """.trimIndent()
        val flow = TextFlow()
        FlowXml.readInto(flow, odf.toByteArray())
        val b = CellIndex(flow.paragraphs).tables.single()
        assertEquals(3, b.cols)
        assertEquals(2, b.rows)
        assertTrue(b.table.style.headerRow)
        assertEquals(listOf("", "A", "B", "B", "C", "", "", ""), flow.paragraphs.map { it.plainText() })
    }

    private fun mergedFlow(): TextFlow {
        val table = FlowTable(FlowTable.even(3), List(2) { 0.0 }, merges = listOf(CellSpan(0..1, 1..2)))
        return TextFlow().apply {
            paragraphs.add(para("intro"))
            for (text in listOf("a", "joined", "", "d", "", "")) paragraphs.add(para(text).apply { this.table = table; cellStart = true })
            paragraphs.add(para("outro"))
        }
    }

    @Test
    fun mergedCellsRoundTripAsOdfSpans() {
        val xml = String(FlowXml.write(mergedFlow()))
        assertTrue(xml.contains("table:number-columns-spanned=\"2\" table:number-rows-spanned=\"2\""))
        assertEquals(3, Regex("<table:covered-table-cell>").findAll(xml).count())
        val back = roundTrip(mergedFlow())
        assertEquals(listOf(CellSpan(0..1, 1..2)), CellIndex(back.paragraphs).tables.single().table.merges)
        assertEquals(mergedFlow().paragraphs.map { it.plainText() }, back.paragraphs.map { it.plainText() })
    }

    @Test
    fun aReaderThatIgnoresSpansStillShowsAllText() {
        val xml = String(FlowXml.write(mergedFlow())).replace(Regex(" table:number-(columns|rows)-spanned=\"\\d+\""), "")
        val back = TextFlow().also { FlowXml.readInto(it, xml.toByteArray()) }
        assertEquals(mergedFlow().paragraphs.map { it.plainText() }, back.paragraphs.map { it.plainText() })
        assertTrue(CellIndex(back.paragraphs).tables.single().table.merges.isEmpty())
    }

    @Test
    fun aTableWithoutMergesWritesNoSpans() {
        val flow = mergedFlow().also { it.paragraphs[1].table!!.merges = emptyList() }
        assertFalse(String(FlowXml.write(flow)).let { it.contains("spanned") || it.contains("covered") })
    }

    @Test
    fun malformedSpansNeverHideText() {
        val good = "table:number-columns-spanned=\"2\" table:number-rows-spanned=\"2\""
        val spans = listOf("2147483647" to "2147483647", "-3" to "0", "x" to "", "1" to "9")
        for ((wide, tall) in spans) {
            val xml = String(FlowXml.write(mergedFlow()))
                .replace(good, "table:number-columns-spanned=\"$wide\" table:number-rows-spanned=\"$tall\"")
            val back = TextFlow().also { FlowXml.readInto(it, xml.toByteArray()) }
            assertTrue(CellIndex(back.paragraphs).tables.single().table.merges.isEmpty())
            assertEquals(mergedFlow().paragraphs.map { it.plainText() }, back.paragraphs.map { it.plainText() })
        }
        // A covered cell holding text of its own takes the merge apart.
        val hiding = mergedFlow().also { it.paragraphs[5].runs.add(Run("hidden")) }
        assertTrue(CellIndex(roundTrip(hiding).paragraphs).tables.single().table.merges.isEmpty())
    }
}
