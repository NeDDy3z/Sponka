package com.neddy.nnotes.platform

import org.junit.Test
import org.junit.Assert.assertEquals

class KeyCodeTest {
    @Test
    fun mapsLettersDigitsAndEditingKeys() {
        assertEquals(KeyEvents.KEYCODE_C, androidKeyCode(java.awt.event.KeyEvent.VK_C))
        assertEquals(KeyEvents.KEYCODE_Z, androidKeyCode(java.awt.event.KeyEvent.VK_Z))
        assertEquals(KeyEvents.KEYCODE_9, androidKeyCode(java.awt.event.KeyEvent.VK_9))
        assertEquals(KeyEvents.KEYCODE_DEL, androidKeyCode(java.awt.event.KeyEvent.VK_BACK_SPACE))
        assertEquals(0, androidKeyCode(java.awt.event.KeyEvent.VK_F1))
    }
}
