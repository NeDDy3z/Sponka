package com.neddy.nnotes.ui

import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolConversions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypedValueTest {
    @Test
    fun readsTheFirstNumber() {
        assertEquals("12", firstNumber("12 mm (45 px)"))
        assertEquals("80", firstNumber("80%  (default)"))
        assertEquals("2.5", firstNumber("2,5"))
        assertEquals("-10", firstNumber("Contrast  -10%"))
        assertEquals("10", firstNumber("+10%"))
        assertEquals("12.5", firstNumber("\u0661\u0662\u066B\u0665"))
        assertEquals("3", firstNumber("3."))
        assertEquals(".5", firstNumber(".5"))
    }

    @Test
    fun noNumberIsNull() {
        for (text in listOf("", "-", ".", "Off")) assertNull(firstNumber(text))
    }

    @Test
    fun typedWidthWidensOnlyWhenNeeded() {
        fun typed(tool: Tool, v: Double) = ToolConversions.snapWidth(tool, v, ToolConversions.FINE_WIDTH_STEP)
            .let { it to ToolConversions.needsExpandedRange(tool, it) }
        assertEquals(60.0 to true, typed(Tool.HIGHLIGHTER, 60.0))
        assertEquals(120.0 to true, typed(Tool.HIGHLIGHTER, 999.0))
        assertEquals(4.0 to false, typed(Tool.HIGHLIGHTER, 0.5))
        assertEquals(2.5 to true, typed(Tool.SHAPE, 2.5))
        assertEquals(12.0 to false, typed(Tool.PEN, 12.0))
    }
}
