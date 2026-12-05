package com.neddy.nnotes.ui

import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.tools.PencilcaseItem
import com.neddy.nnotes.core.tools.ShapeConfig
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

class ArmedSwatchTest {
    private val pink = Rgba(255, 107, 154)
    private val white = Rgba(245, 240, 230)
    private val black = Rgba(0, 0, 0)

    private fun host(active: Int, ink: Rgba) = Proxy.newProxyInstance(
        ToolPopupHost::class.java.classLoader,
        arrayOf(ToolPopupHost::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getHostToolbarColors" -> listOf(pink, white)
            "getHostActiveColorIndex" -> active
            "getHostInk" -> ink
            else -> error("unexpected ${method.name}")
        }
    } as ToolPopupHost

    @Test
    fun `the picked swatch is armed while the ink is its colour`() {
        assertEquals(1, host(active = 1, ink = white).armedSwatch)
    }

    @Test
    fun `no swatch is armed while the ink came from the pencilcase`() {
        assertNull(host(active = 0, ink = black).armedSwatch)
    }

    @Test
    fun `a table saved with its own colour stays armed only while the ink is that colour`() {
        fun table(ink: Rgba, own: Rgba?) = PencilcaseItem.of(
            Tool.TABLE, ToolDefaults.configFor(Tool.TABLE), ShapeConfig(), ink, PencilcaseItem.DEFAULT_TABLE.copy(color = own),
        )
        val saved = table(ink = pink, own = black)
        assertEquals(saved, table(ink = black, own = null))
        assertNotEquals(saved, table(ink = pink, own = null))
    }
}
