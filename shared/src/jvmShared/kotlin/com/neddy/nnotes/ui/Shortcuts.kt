package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.KeyEvent
import com.neddy.nnotes.platform.KeyEvents
import com.neddy.nnotes.platform.isAltPressed
import com.neddy.nnotes.platform.isCtrlPressed
import com.neddy.nnotes.platform.isShiftPressed
import com.neddy.nnotes.platform.keyCode
import com.neddy.nnotes.res.*
import org.jetbrains.compose.resources.StringResource

/** A key with its modifiers, stored as "ctrl+shift+54" (Android key code last). */
data class KeyCombo(val keyCode: Int, val ctrl: Boolean = false, val shift: Boolean = false, val alt: Boolean = false) {
    override fun toString() = buildString {
        if (ctrl) append("ctrl+")
        if (shift) append("shift+")
        if (alt) append("alt+")
        append(keyCode)
    }

    val label: String get() = listOfNotNull("Ctrl".takeIf { ctrl }, "Shift".takeIf { shift }, "Alt".takeIf { alt }, keyName(keyCode)).joinToString("+")

    companion object {
        fun parse(s: String): KeyCombo? {
            val parts = s.trim().split('+')
            val code = parts.last().toIntOrNull()?.takeIf { it > 0 } ?: return null
            val mods = parts.dropLast(1).toSet()
            return KeyCombo(code, "ctrl" in mods, "shift" in mods, "alt" in mods)
        }

        fun of(e: KeyEvent) = KeyCombo(e.keyCode, e.isCtrlPressed, e.isShiftPressed, e.isAltPressed)
    }
}

private val keyNames = mapOf(
    KeyEvents.KEYCODE_ENTER to "Enter", KeyEvents.KEYCODE_DEL to "Backspace", KeyEvents.KEYCODE_FORWARD_DEL to "Delete",
    KeyEvents.KEYCODE_TAB to "Tab", KeyEvents.KEYCODE_ESCAPE to "Esc", KeyEvents.KEYCODE_SPACE to "Space",
    KeyEvents.KEYCODE_DPAD_LEFT to "Left", KeyEvents.KEYCODE_DPAD_RIGHT to "Right", KeyEvents.KEYCODE_DPAD_UP to "Up",
    KeyEvents.KEYCODE_DPAD_DOWN to "Down", KeyEvents.KEYCODE_MOVE_HOME to "Home", KeyEvents.KEYCODE_MOVE_END to "End",
    KeyEvents.KEYCODE_PAGE_UP to "Page Up", KeyEvents.KEYCODE_PAGE_DOWN to "Page Down", KeyEvents.KEYCODE_COMMA to ",",
    KeyEvents.KEYCODE_MINUS to "-", KeyEvents.KEYCODE_EQUALS to "=", KeyEvents.KEYCODE_PLUS to "+",
    KeyEvents.KEYCODE_LEFT_BRACKET to "[", KeyEvents.KEYCODE_RIGHT_BRACKET to "]", KeyEvents.KEYCODE_F11 to "F11",
)

private fun keyName(code: Int): String = when (code) {
    in KeyEvents.KEYCODE_A..KeyEvents.KEYCODE_A + 25 -> ('A' + (code - KeyEvents.KEYCODE_A)).toString()
    in KeyEvents.KEYCODE_0..KeyEvents.KEYCODE_0 + 9 -> ('0' + (code - KeyEvents.KEYCODE_0)).toString()
    else -> keyNames[code] ?: "#$code"
}

private fun ctrl(code: Int, shift: Boolean = false) = KeyCombo(code, ctrl = true, shift = shift)
private fun key(code: Int) = KeyCombo(code)

/** The editor's rebindable shortcuts; [edits] ones are left alone while a note is read-only. */
enum class Shortcut(val label: StringResource, val defaults: List<KeyCombo>, val edits: Boolean = false) {
    UNDO(Res.string.undo, listOf(ctrl(KeyEvents.KEYCODE_Z)), edits = true),
    REDO(Res.string.redo, listOf(ctrl(KeyEvents.KEYCODE_Z, shift = true)), edits = true),
    NEW_NOTE(Res.string.new_note, listOf(ctrl(KeyEvents.KEYCODE_N))),
    OPEN(Res.string.open, listOf(ctrl(KeyEvents.KEYCODE_O))),
    SAVE(Res.string.save, listOf(ctrl(KeyEvents.KEYCODE_S))),
    SAVE_AS(Res.string.save_as, listOf(ctrl(KeyEvents.KEYCODE_S, shift = true))),
    EXPORT_PDF(Res.string.export_pdf, listOf(ctrl(KeyEvents.KEYCODE_E))),
    COPY(Res.string.copy, listOf(ctrl(KeyEvents.KEYCODE_C))),
    CUT(Res.string.cut, listOf(ctrl(KeyEvents.KEYCODE_X)), edits = true),
    PASTE(Res.string.paste, listOf(ctrl(KeyEvents.KEYCODE_V)), edits = true),
    DUPLICATE(Res.string.duplicate, listOf(ctrl(KeyEvents.KEYCODE_D)), edits = true),
    GROUP(Res.string.group, listOf(ctrl(KeyEvents.KEYCODE_G)), edits = true),
    UNGROUP(Res.string.ungroup, listOf(ctrl(KeyEvents.KEYCODE_G, shift = true)), edits = true),
    SELECT_ALL(Res.string.select_all, listOf(ctrl(KeyEvents.KEYCODE_A)), edits = true),
    SIDEBAR(Res.string.toolbar_sidebar, listOf(ctrl(KeyEvents.KEYCODE_B))),
    SEARCH(Res.string.search, listOf(ctrl(KeyEvents.KEYCODE_F))),
    PREFERENCES(Res.string.preferences, listOf(ctrl(KeyEvents.KEYCODE_COMMA))),
    ZOOM_IN(Res.string.zoom_in, listOf(ctrl(KeyEvents.KEYCODE_EQUALS), ctrl(KeyEvents.KEYCODE_PLUS))),
    ZOOM_OUT(Res.string.zoom_out, listOf(ctrl(KeyEvents.KEYCODE_MINUS))),
    FIT_WIDTH(Res.string.fit_width, listOf(ctrl(KeyEvents.KEYCODE_0))),
    FIT_PAGE(Res.string.fit_page, listOf(ctrl(KeyEvents.KEYCODE_9))),
    FIT_HEIGHT(Res.string.fit_height, listOf(ctrl(KeyEvents.KEYCODE_8))),
    BRING_FORWARD(Res.string.bring_forward, listOf(ctrl(KeyEvents.KEYCODE_RIGHT_BRACKET)), edits = true),
    BRING_TO_FRONT(Res.string.bring_to_front, listOf(ctrl(KeyEvents.KEYCODE_RIGHT_BRACKET, shift = true)), edits = true),
    SEND_BACKWARD(Res.string.send_backward, listOf(ctrl(KeyEvents.KEYCODE_LEFT_BRACKET)), edits = true),
    SEND_TO_BACK(Res.string.send_to_back, listOf(ctrl(KeyEvents.KEYCODE_LEFT_BRACKET, shift = true)), edits = true),
    FULLSCREEN(Res.string.toolbar_fullscreen, listOf(key(KeyEvents.KEYCODE_F11))),
    PEN(Res.string.tool_pen, listOf(key(KeyEvents.KEYCODE_P)), edits = true),
    CALLIGRAPHY(Res.string.tool_calligraphy, listOf(key(KeyEvents.KEYCODE_C)), edits = true),
    HIGHLIGHTER(Res.string.tool_highlighter, listOf(key(KeyEvents.KEYCODE_H)), edits = true),
    ERASER(Res.string.tool_eraser, listOf(key(KeyEvents.KEYCODE_E)), edits = true),
    SELECT(Res.string.tool_select, listOf(key(KeyEvents.KEYCODE_V)), edits = true),
    LASSO(Res.string.tool_lasso, listOf(key(KeyEvents.KEYCODE_L)), edits = true),
    SHAPE(Res.string.tool_shape, listOf(key(KeyEvents.KEYCODE_S)), edits = true),
    TEXT(Res.string.tool_text, listOf(key(KeyEvents.KEYCODE_T)), edits = true);

    /** The keys that run this; [overrides] maps names to comma-separated combos, "" meaning none. */
    fun combos(overrides: Map<String, String>): List<KeyCombo> =
        overrides[name]?.split(',')?.mapNotNull(KeyCombo::parse) ?: defaults

    companion object {
        /**
         * The shortcut for [e]. A press with an extra Shift or Alt still finds the plain binding when
         * nothing is bound to it exactly, as the fixed keys did before they could be changed.
         */
        fun match(e: KeyEvent, overrides: Map<String, String>): Shortcut? {
            val combo = KeyCombo.of(e)
            return entries.firstOrNull { combo in it.combos(overrides) }
                ?: KeyCombo(combo.keyCode, combo.ctrl).let { plain -> entries.firstOrNull { plain in it.combos(overrides) } }
        }

        /** [overrides] with [combo] bound to [action] alone; any other shortcut using it loses it. */
        fun bind(overrides: Map<String, String>, action: Shortcut, combo: KeyCombo): Map<String, String> {
            val out = overrides.toMutableMap()
            for (other in entries) {
                if (other == action) continue
                val combos = other.combos(overrides)
                if (combo in combos) out[other.name] = (combos - combo).joinToString(",")
            }
            out[action.name] = combo.toString()
            return out
        }
    }
}

/** A shortcut is being recorded in Preferences: the editors leave the keyboard alone. */
@Volatile
internal var shortcutRecording = false
