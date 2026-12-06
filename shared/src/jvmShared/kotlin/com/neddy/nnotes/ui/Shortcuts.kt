package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.KeyEvent
import com.neddy.nnotes.platform.KeyEvents
import com.neddy.nnotes.platform.isAltPressed
import com.neddy.nnotes.platform.isCtrlPressed
import com.neddy.nnotes.platform.isShiftPressed
import com.neddy.nnotes.platform.keyCode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.neddy.nnotes.core.tools.Tool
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

/** Where a shortcut is listed in Preferences. */
enum class ShortcutGroup(val label: StringResource) {
    FILE(Res.string.shortcut_group_file),
    EDIT(Res.string.shortcut_group_edit),
    TOOLS(Res.string.shortcut_group_tools),
    VIEW(Res.string.shortcut_group_view),
    NAVIGATION(Res.string.shortcut_group_navigation),
}

private val none = emptyList<KeyCombo>()

/** The editor's rebindable shortcuts; [edits] ones are left alone while a note is read-only. */
enum class Shortcut(val label: StringResource, val defaults: List<KeyCombo>, val group: ShortcutGroup, val edits: Boolean = false, val tool: Tool? = null) {
    NEW_NOTE(Res.string.new_note, listOf(ctrl(KeyEvents.KEYCODE_N)), ShortcutGroup.FILE),
    OPEN(Res.string.open, listOf(ctrl(KeyEvents.KEYCODE_O)), ShortcutGroup.FILE),
    SAVE(Res.string.save, listOf(ctrl(KeyEvents.KEYCODE_S)), ShortcutGroup.FILE),
    SAVE_AS(Res.string.save_as, listOf(ctrl(KeyEvents.KEYCODE_S, shift = true)), ShortcutGroup.FILE),
    EXPORT_PDF(Res.string.export_pdf, listOf(ctrl(KeyEvents.KEYCODE_E)), ShortcutGroup.FILE),
    PREFERENCES(Res.string.preferences, listOf(ctrl(KeyEvents.KEYCODE_COMMA)), ShortcutGroup.FILE),
    UNDO(Res.string.undo, listOf(ctrl(KeyEvents.KEYCODE_Z)), ShortcutGroup.EDIT, edits = true),
    REDO(Res.string.redo, listOf(ctrl(KeyEvents.KEYCODE_Z, shift = true), ctrl(KeyEvents.KEYCODE_Y)), ShortcutGroup.EDIT, edits = true),
    COPY(Res.string.copy, listOf(ctrl(KeyEvents.KEYCODE_C)), ShortcutGroup.EDIT),
    CUT(Res.string.cut, listOf(ctrl(KeyEvents.KEYCODE_X)), ShortcutGroup.EDIT, edits = true),
    PASTE(Res.string.paste, listOf(ctrl(KeyEvents.KEYCODE_V)), ShortcutGroup.EDIT, edits = true),
    DUPLICATE(Res.string.duplicate, listOf(ctrl(KeyEvents.KEYCODE_D)), ShortcutGroup.EDIT, edits = true),
    GROUP(Res.string.group, listOf(ctrl(KeyEvents.KEYCODE_G)), ShortcutGroup.EDIT, edits = true),
    UNGROUP(Res.string.ungroup, listOf(ctrl(KeyEvents.KEYCODE_G, shift = true)), ShortcutGroup.EDIT, edits = true),
    SELECT_ALL(Res.string.select_all, listOf(ctrl(KeyEvents.KEYCODE_A)), ShortcutGroup.EDIT, edits = true),
    BRING_FORWARD(Res.string.bring_forward, listOf(ctrl(KeyEvents.KEYCODE_RIGHT_BRACKET)), ShortcutGroup.EDIT, edits = true),
    BRING_TO_FRONT(Res.string.bring_to_front, listOf(ctrl(KeyEvents.KEYCODE_RIGHT_BRACKET, shift = true)), ShortcutGroup.EDIT, edits = true),
    SEND_BACKWARD(Res.string.send_backward, listOf(ctrl(KeyEvents.KEYCODE_LEFT_BRACKET)), ShortcutGroup.EDIT, edits = true),
    SEND_TO_BACK(Res.string.send_to_back, listOf(ctrl(KeyEvents.KEYCODE_LEFT_BRACKET, shift = true)), ShortcutGroup.EDIT, edits = true),
    ADD_PAGE(Res.string.add_page, none, ShortcutGroup.EDIT, edits = true),
    PEN(Res.string.tool_pen, listOf(key(KeyEvents.KEYCODE_P)), ShortcutGroup.TOOLS, edits = true, tool = Tool.PEN),
    DASHED(Res.string.tool_dashed, none, ShortcutGroup.TOOLS, edits = true, tool = Tool.DASHED),
    CALLIGRAPHY(Res.string.tool_calligraphy, listOf(key(KeyEvents.KEYCODE_C)), ShortcutGroup.TOOLS, edits = true, tool = Tool.CALLIGRAPHY),
    SPEED(Res.string.tool_speed, none, ShortcutGroup.TOOLS, edits = true, tool = Tool.SPEED),
    TAPER(Res.string.tool_taper, none, ShortcutGroup.TOOLS, edits = true, tool = Tool.TAPER),
    HIGHLIGHTER(Res.string.tool_highlighter, listOf(key(KeyEvents.KEYCODE_H)), ShortcutGroup.TOOLS, edits = true, tool = Tool.HIGHLIGHTER),
    ERASER(Res.string.tool_eraser, listOf(key(KeyEvents.KEYCODE_E)), ShortcutGroup.TOOLS, edits = true, tool = Tool.ERASER),
    PAN(Res.string.tool_pan, none, ShortcutGroup.TOOLS, tool = Tool.PAN),
    SELECT(Res.string.tool_select, listOf(key(KeyEvents.KEYCODE_V)), ShortcutGroup.TOOLS, edits = true, tool = Tool.SELECT),
    LASSO(Res.string.tool_lasso, listOf(key(KeyEvents.KEYCODE_L)), ShortcutGroup.TOOLS, edits = true, tool = Tool.LASSO),
    SHAPE(Res.string.tool_shape, listOf(key(KeyEvents.KEYCODE_S)), ShortcutGroup.TOOLS, edits = true, tool = Tool.SHAPE),
    TEXT(Res.string.tool_text, listOf(key(KeyEvents.KEYCODE_T)), ShortcutGroup.TOOLS, edits = true, tool = Tool.TEXT),
    TEXT_BOX(Res.string.tool_text_box, none, ShortcutGroup.TOOLS, edits = true, tool = Tool.TEXT_BOX),
    TABLE(Res.string.tool_table, none, ShortcutGroup.TOOLS, edits = true, tool = Tool.TABLE),
    TAPE(Res.string.tool_tape, none, ShortcutGroup.TOOLS, edits = true, tool = Tool.TAPE),
    MARKUP(Res.string.tool_markup, none, ShortcutGroup.TOOLS, edits = true, tool = Tool.MARKUP),
    SCREENSHOT(Res.string.tool_screenshot, none, ShortcutGroup.TOOLS, tool = Tool.SCREENSHOT),
    INSERT_SPACE(Res.string.tool_insert_space, none, ShortcutGroup.TOOLS, edits = true, tool = Tool.INSERT_SPACE),
    RULER(Res.string.tool_ruler, none, ShortcutGroup.TOOLS),
    WAND(Res.string.tool_wand, none, ShortcutGroup.TOOLS),
    READ_MODE(Res.string.read_only, none, ShortcutGroup.VIEW),
    SIDEBAR(Res.string.toolbar_sidebar, listOf(ctrl(KeyEvents.KEYCODE_B)), ShortcutGroup.VIEW),
    SEARCH(Res.string.search, listOf(ctrl(KeyEvents.KEYCODE_F)), ShortcutGroup.VIEW),
    ZOOM_IN(Res.string.zoom_in, listOf(ctrl(KeyEvents.KEYCODE_EQUALS), ctrl(KeyEvents.KEYCODE_PLUS)), ShortcutGroup.VIEW),
    ZOOM_OUT(Res.string.zoom_out, listOf(ctrl(KeyEvents.KEYCODE_MINUS)), ShortcutGroup.VIEW),
    FIT_WIDTH(Res.string.fit_width, listOf(ctrl(KeyEvents.KEYCODE_0)), ShortcutGroup.VIEW),
    FIT_PAGE(Res.string.fit_page, listOf(ctrl(KeyEvents.KEYCODE_9)), ShortcutGroup.VIEW),
    FIT_HEIGHT(Res.string.fit_height, listOf(ctrl(KeyEvents.KEYCODE_8)), ShortcutGroup.VIEW),
    FULLSCREEN(Res.string.toolbar_fullscreen, listOf(key(KeyEvents.KEYCODE_F11)), ShortcutGroup.VIEW),
    NEXT_PAGE(Res.string.next_page, listOf(key(KeyEvents.KEYCODE_PAGE_DOWN), key(KeyEvents.KEYCODE_DPAD_RIGHT), key(KeyEvents.KEYCODE_DPAD_DOWN)), ShortcutGroup.NAVIGATION),
    PREV_PAGE(Res.string.previous_page, listOf(key(KeyEvents.KEYCODE_PAGE_UP), key(KeyEvents.KEYCODE_DPAD_LEFT), key(KeyEvents.KEYCODE_DPAD_UP)), ShortcutGroup.NAVIGATION),
    FIRST_PAGE(Res.string.first_page, listOf(ctrl(KeyEvents.KEYCODE_MOVE_HOME)), ShortcutGroup.NAVIGATION),
    LAST_PAGE(Res.string.last_page, listOf(ctrl(KeyEvents.KEYCODE_MOVE_END)), ShortcutGroup.NAVIGATION),
    NEXT_TAB(Res.string.next_tab, listOf(ctrl(KeyEvents.KEYCODE_TAB)), ShortcutGroup.NAVIGATION),
    PREV_TAB(Res.string.previous_tab, listOf(ctrl(KeyEvents.KEYCODE_TAB, shift = true)), ShortcutGroup.NAVIGATION),
    CLOSE_TAB(Res.string.close_tab, listOf(ctrl(KeyEvents.KEYCODE_W)), ShortcutGroup.NAVIGATION),
    HOME(Res.string.toolbar_home, none, ShortcutGroup.NAVIGATION);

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

/** The bindings in use, for the tooltips that name a shortcut's keys. */
internal var activeKeyBindings by androidx.compose.runtime.mutableStateOf(emptyMap<String, String>())

/** How [shortcut] is pressed now, for a tooltip; null when nothing is bound to it. */
internal fun keysOf(shortcut: Shortcut): String? = shortcut.combos(activeKeyBindings).firstOrNull()?.label

/** A shortcut is being recorded in Preferences: the editors leave the keyboard alone. */
@Volatile
internal var shortcutRecording = false
