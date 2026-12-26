package com.xnotes.ui

import androidx.compose.ui.input.pointer.PointerType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuHoverTest {
    @Test
    fun stylusEraserAndMouseCanHoverMenus() {
        assertTrue(PointerType.Stylus.canHoverMenu())
        assertTrue(PointerType.Eraser.canHoverMenu())
        assertTrue(PointerType.Mouse.canHoverMenu())
    }

    @Test
    fun touchAndUnknownPointersDoNotPreviewMenus() {
        assertFalse(PointerType.Touch.canHoverMenu())
        assertFalse(PointerType.Unknown.canHoverMenu())
    }
}
