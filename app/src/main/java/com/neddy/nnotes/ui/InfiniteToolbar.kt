package com.neddy.nnotes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.neddy.nnotes.R
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolbarItem
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.toComposeColor

/** Which tool a toolbar item arms, for the items that are simply a tool button. */
private val CANVAS_TOOL_OF: Map<ToolbarItem, Tool> = mapOf(
    ToolbarItem.PEN to Tool.PEN,
    ToolbarItem.HIGHLIGHTER to Tool.HIGHLIGHTER,
    ToolbarItem.ERASER to Tool.ERASER,
    ToolbarItem.PAN to Tool.PAN,
    ToolbarItem.SELECT to Tool.SELECT,
    ToolbarItem.SHAPE to Tool.SHAPE,
    ToolbarItem.TAPE to Tool.TAPE,
    ToolbarItem.TEXT_BOX to Tool.TEXT_BOX,
    ToolbarItem.INSERT_SPACE to Tool.INSERT_SPACE,
)

/**
 * The infinite canvas's chrome. A separate bar from the paged [Toolbar] because most of that one
 * addresses pages, viewing modes, pagination and flowing text, none of which exist here; but it is built
 * from the same pieces, so the two look like one app rather than two.
 *
 * It draws from its own [com.neddy.nnotes.core.tools.ToolbarLayout], arranged in Preferences exactly as
 * the paged bar is. Its own, not the paged one: page navigation means nothing here and a waypoint
 * means nothing there, so the two layouts hold different items and are stored apart.
 */
@Composable
fun InfiniteToolbar(
    editor: InfiniteEditor,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onOpenBackstage: () -> Unit,
    onInsertImage: () -> Unit = {},
    onClosePane: (() -> Unit)? = null,
    onInsertAudio: () -> Unit = {},
    onRecordAudio: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    owner: Editor,
) {
    // The stroke tools use the same designed drawables the paged toolbar does, so a pen looks like
    // a pen on either canvas rather than like a generic glyph.
    val toolIcons: Map<Tool, ImageVector> = mapOf(
        Tool.PEN to ImageVector.vectorResource(R.drawable.ic_stroke_regular),
        Tool.DASHED to ImageVector.vectorResource(R.drawable.ic_stroke_dashed),
        Tool.CALLIGRAPHY to ImageVector.vectorResource(R.drawable.ic_stroke_calligraphy),
        Tool.SPEED to ImageVector.vectorResource(R.drawable.ic_stroke_speed),
        Tool.TAPER to ImageVector.vectorResource(R.drawable.ic_stroke_taper),
        Tool.HIGHLIGHTER to ImageVector.vectorResource(R.drawable.ic_stroke_highlighter),
        Tool.PAN to NnotesIcons.pan,
        Tool.ERASER to NnotesIcons.eraser,
        Tool.SHAPE to NnotesIcons.shape,
        Tool.SELECT to NnotesIcons.select,
        Tool.LASSO to NnotesIcons.lasso,
        Tool.TAPE to NnotesIcons.tape,
        Tool.TEXT_BOX to NnotesIcons.textBox,
        Tool.INSERT_SPACE to NnotesIcons.insertSpace,
    )
    var eraserOpen by remember { mutableStateOf(false) }
    var shapeOpen by remember { mutableStateOf(false) }
    var penOpen by remember { mutableStateOf<Tool?>(null) }
    var selectOpen by remember { mutableStateOf<Tool?>(null) }
    var tapeOpen by remember { mutableStateOf(false) }
    var insertOpen by remember { mutableStateOf(false) }
    var textBoxOpen by remember { mutableStateOf(false) }
    var panOpen by remember { mutableStateOf(false) }
    // Which swatch has the colour picker open, as on the paged bar: tapping the armed swatch again
    // opens it, so the five colours are both the ink and the way to change it.
    var switcherIndex by remember { mutableStateOf<Int?>(null) }

    // Pinned outside the scrolling strip, so closing a split pane is always one tap away.
    ToolbarFrame(
        armed = glideKeyOf(editor.tool),
        trailing = {
            onClosePane?.let {
                ClosePaneButton(it)
                BarEndGap()
            }
        },
    ) {
        val sections = editor.toolbarLayout.visibleSections
        sections.forEachIndexed { index, section ->
            if (index > 0) Separator()
            for (entry in section.visibleEntries) {
                when (val item = entry.item) {
                    ToolbarItem.HOME -> {
                        ToolbarIcon(NnotesIcons.prev, stringResource(R.string.toolbar_home)) { onOpenBackstage() }
                        val untitled = editor.document.displayName == null && editor.document.path == null
                        ToolbarTitle(owner, if (untitled) stringResource(R.string.untitled) else editor.title) { name ->
                            val fileName = com.neddy.nnotes.core.util.DocumentKind.renamed(name.trim(), editor.document.displayName.orEmpty(), com.neddy.nnotes.core.util.DocumentKind.CANVAS)
                            editor.document.path?.let { owner.renameDocument(it, fileName) } ?: false
                        }
                    }

                    in CANVAS_TOOL_OF -> {
                        val tool = when (item) {
                            ToolbarItem.PEN -> shownOf(Tool.PENS, editor.tool, editor.lastPen)
                            ToolbarItem.SELECT -> shownOf(Tool.SELECTIONS, editor.tool, editor.lastSelection)
                            else -> CANVAS_TOOL_OF.getValue(item)
                        }
                        val icon = toolIcons[tool]
                        if (icon != null) {
                            Box {
                                // Tapping the armed tool again opens its settings, as the paged bar does.
                                val armed = editor.tool == tool
                                val configurable = tool.isStroke || tool == Tool.ERASER || tool == Tool.SHAPE || tool == Tool.SELECT || tool == Tool.LASSO || tool == Tool.TAPE || tool == Tool.PAN || tool == Tool.TEXT_BOX || tool == Tool.INSERT_SPACE
                                ToolbarIcon(
                                    icon,
                                    stringResource(tool.labelRes),
                                    active = armed,
                                    glideKey = glideKeyOf(tool),
                                    hint = if (armed && configurable) stringResource(R.string.tip_tap_for_settings) else null,
                                ) {
                                    when {
                                        tool == Tool.ERASER && editor.tool == tool -> eraserOpen = true
                                        tool == Tool.SHAPE && editor.tool == tool -> shapeOpen = true
                                        (tool == Tool.SELECT || tool == Tool.LASSO) && editor.tool == tool -> selectOpen = tool
                                        tool == Tool.PAN && editor.tool == tool -> panOpen = true
                                        tool == Tool.TAPE && editor.tool == tool -> tapeOpen = true
                                        tool == Tool.INSERT_SPACE && editor.tool == tool -> insertOpen = true
                                        tool == Tool.TEXT_BOX && editor.tool == tool -> textBoxOpen = true
                                        tool.isStroke && editor.tool == tool -> penOpen = tool
                                        else -> editor.armTool(tool)
                                    }
                                }
                                // The very popups the paged toolbar opens, not lookalikes: same
                                // controls, same wording, same ranges, and they cannot drift apart.
                                if (tool == Tool.ERASER && eraserOpen) EraserConfigPopup(editor) { eraserOpen = false }
                                if (tool == Tool.SHAPE && shapeOpen) ShapeConfigPopup(editor) { shapeOpen = false }
                                if (selectOpen == tool) SelectConfigPopup(editor, tool, onPick = { editor.armTool(it); selectOpen = it }) { selectOpen = null }
                                if (tool == Tool.PAN && panOpen) PanConfigPopup(editor) { panOpen = false }
                                if (tool == Tool.TAPE && tapeOpen) TapeConfigPopup(editor) { tapeOpen = false }
                                if (tool == Tool.INSERT_SPACE && insertOpen) InsertSpaceConfigPopup(editor, rooms = null) { insertOpen = false }
                                if (tool == Tool.TEXT_BOX && textBoxOpen) TextBoxConfigPopup(owner) { textBoxOpen = false }
                                if (penOpen == tool) ToolConfigPopup(editor, tool, onPick = { editor.armTool(it); penOpen = it }) { penOpen = null }
                            }
                        }
                    }

                    ToolbarItem.WAND -> ToolbarIcon(
                        NnotesIcons.magicWand,
                        stringResource(R.string.tool_wand),
                        active = editor.wandEnabled,
                    ) { editor.toggleWand() }

                    ToolbarItem.IMAGE -> InsertButton(
                        owner = editor,
                        imageRows = listOf(
                            InsertRow(NnotesIcons.image, stringResource(R.string.insert_image_ellipsis)) { onInsertImage() },
                            InsertRow(NnotesIcons.camera, stringResource(R.string.take_photo)) { onTakePhoto() },
                        ),
                        onAudioFromFile = onInsertAudio,
                        onRecord = onRecordAudio,
                    )

                    ToolbarItem.COLORS ->
                        editor.toolbarColors.take(editor.toolbarColorCount).forEachIndexed { i, color ->
                            Box {
                                Swatch(color.toComposeColor(), active = editor.armedSwatch == i, drag = editor, ink = color) {
                                    if (editor.armedSwatch == i) switcherIndex = i else editor.pickColor(i)
                                }
                                if (switcherIndex == i) ColorSwitcherPopup(editor, i) { switcherIndex = null }
                            }
                        }

                    ToolbarItem.LAYERS -> LayersButton(owner, editor.layerActions, key = editor.document)

                    ToolbarItem.PENCILCASE ->
                        PencilcaseButton(owner)

                    ToolbarItem.TIMER, ToolbarItem.POMODORO, ToolbarItem.STOPWATCH, ToolbarItem.CAST ->
                        TrayToolButton(owner.tray, item)

                    ToolbarItem.UNDO ->
                        ToolbarIcon(NnotesIcons.undo, stringResource(R.string.undo), enabled = editor.canUndo, shortcut = Keys.UNDO) { editor.undo() }
                    ToolbarItem.REDO ->
                        ToolbarIcon(NnotesIcons.redo, stringResource(R.string.redo), enabled = editor.canRedo, shortcut = Keys.REDO) { editor.redo() }

                    // Everything else belongs to the paged bar; a canvas layout never holds one.
                    else -> Unit
                }
            }
        }
        if (sections.isNotEmpty()) Separator()
        CanvasSettingsButton(editor, owner, fullscreen, onToggleFullscreen)

        if (!LocalBar.current.vertical) editor.renderFailure?.let {
            Separator()
            Label(stringResource(R.string.gl_unavailable))
        }
        if (!LocalBar.current.vertical && editor.outOfMemory) {
            Separator()
            Label(stringResource(R.string.canvas_out_of_memory))
        }
        Spacer(Modifier.padding(horizontal = 2.dp))
    }
}
