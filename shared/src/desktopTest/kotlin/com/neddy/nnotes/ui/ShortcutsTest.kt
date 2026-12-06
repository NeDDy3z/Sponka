package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.KeyEvent
import com.neddy.nnotes.platform.KeyEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutsTest {
    private fun press(code: Int, ctrl: Boolean = false, shift: Boolean = false, alt: Boolean = false): KeyEvent {
        var meta = 0
        if (ctrl) meta = meta or KeyEvents.META_CTRL_ON
        if (shift) meta = meta or KeyEvents.META_SHIFT_ON
        if (alt) meta = meta or KeyEvents.META_ALT_ON
        return KeyEvent(KeyEvents.ACTION_DOWN, code, meta)
    }

    @Test
    fun defaultsMatchTheOldFixedKeys() {
        val none = emptyMap<String, String>()
        assertEquals(Shortcut.UNDO, Shortcut.match(press(KeyEvents.KEYCODE_Z, ctrl = true), none))
        assertEquals(Shortcut.REDO, Shortcut.match(press(KeyEvents.KEYCODE_Z, ctrl = true, shift = true), none))
        assertEquals(Shortcut.PASTE, Shortcut.match(press(KeyEvents.KEYCODE_V, ctrl = true), none))
        assertEquals(Shortcut.SELECT, Shortcut.match(press(KeyEvents.KEYCODE_V), none))
        assertEquals(Shortcut.ZOOM_IN, Shortcut.match(press(KeyEvents.KEYCODE_EQUALS, ctrl = true, shift = true), none))
        assertEquals(Shortcut.OPEN, Shortcut.match(press(KeyEvents.KEYCODE_O, ctrl = true, shift = true), none))
        assertEquals(Shortcut.FULLSCREEN, Shortcut.match(press(KeyEvents.KEYCODE_F11), none))
        assertNull(Shortcut.match(press(KeyEvents.KEYCODE_SPACE, shift = true), none))
    }

    @Test
    fun navigationKeysAreShortcuts() {
        val none = emptyMap<String, String>()
        assertEquals(Shortcut.NEXT_PAGE, Shortcut.match(press(KeyEvents.KEYCODE_PAGE_DOWN), none))
        assertEquals(Shortcut.PREV_PAGE, Shortcut.match(press(KeyEvents.KEYCODE_DPAD_LEFT), none))
        assertEquals(Shortcut.NEXT_TAB, Shortcut.match(press(KeyEvents.KEYCODE_TAB, ctrl = true), none))
        assertEquals(Shortcut.PREV_TAB, Shortcut.match(press(KeyEvents.KEYCODE_TAB, ctrl = true, shift = true), none))
        assertNull(Shortcut.match(press(KeyEvents.KEYCODE_TAB), none))
        val bound = Shortcut.bind(none, Shortcut.PAN, KeyCombo(KeyEvents.KEYCODE_SPACE, alt = true))
        assertEquals(Shortcut.PAN, Shortcut.match(press(KeyEvents.KEYCODE_SPACE, alt = true), bound))
    }

    @Test
    fun anOverrideReplacesTheDefault() {
        val bound = Shortcut.bind(emptyMap(), Shortcut.UNDO, KeyCombo(KeyEvents.KEYCODE_Y, ctrl = true))
        assertEquals(Shortcut.UNDO, Shortcut.match(press(KeyEvents.KEYCODE_Y, ctrl = true), bound))
        assertNull(Shortcut.match(press(KeyEvents.KEYCODE_Z, ctrl = true), bound))
    }

    @Test
    fun aTakenComboLeavesItsOldShortcut() {
        val bound = Shortcut.bind(emptyMap(), Shortcut.PEN, KeyCombo(KeyEvents.KEYCODE_E))
        assertEquals(Shortcut.PEN, Shortcut.match(press(KeyEvents.KEYCODE_E), bound))
        assertEquals(emptyList<KeyCombo>(), Shortcut.ERASER.combos(bound))
        val zoom = Shortcut.bind(emptyMap(), Shortcut.FIT_PAGE, KeyCombo(KeyEvents.KEYCODE_PLUS, ctrl = true))
        assertEquals(listOf(KeyCombo(KeyEvents.KEYCODE_EQUALS, ctrl = true)), Shortcut.ZOOM_IN.combos(zoom))
    }

    @Test
    fun combosRoundTrip() {
        val combo = KeyCombo(KeyEvents.KEYCODE_S, ctrl = true, shift = true, alt = true)
        assertEquals(combo, KeyCombo.parse(combo.toString()))
        assertEquals("Ctrl+Shift+Alt+S", combo.label)
        assertNull(KeyCombo.parse(""))
    }
}
