package com.neddy.nnotes.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import com.neddy.nnotes.platform.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolbarItem
import com.neddy.nnotes.platform.ImageDecoder
import com.neddy.nnotes.res.*
import com.neddy.nnotes.ui.glass.drawGlassBead
import com.neddy.nnotes.ui.glass.glassHere
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
fun Toolbar(
    editor: Editor,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onOpenBackstage: () -> Unit,
    onInsertImage: () -> Unit,
    onAddStickers: () -> Unit,
    onClosePane: (() -> Unit)? = null,
    onImportTemplate: () -> Unit = {},
    onInsertAudio: () -> Unit = {},
    onRecordAudio: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onImagePage: () -> Unit = {},
) {
    // The five stroke tools use the designed vector drawables (res/drawable/ic_stroke_*),
    // tinted at the call site like every other icon; the rest use the built-in line set.
    val toolIcons: Map<Tool, ImageVector> = mapOf(
        Tool.PEN to vectorResource(Res.drawable.ic_stroke_regular),
        Tool.DASHED to vectorResource(Res.drawable.ic_stroke_dashed),
        Tool.CALLIGRAPHY to vectorResource(Res.drawable.ic_stroke_calligraphy),
        Tool.SPEED to vectorResource(Res.drawable.ic_stroke_speed),
        Tool.TAPER to vectorResource(Res.drawable.ic_stroke_taper),
        Tool.HIGHLIGHTER to vectorResource(Res.drawable.ic_stroke_highlighter),
        Tool.ERASER to NnotesIcons.eraser,
        Tool.PAN to NnotesIcons.pan,
        Tool.SELECT to NnotesIcons.select,
        Tool.LASSO to NnotesIcons.lasso,
        Tool.SCREENSHOT to NnotesIcons.scissors,
        Tool.SHAPE to NnotesIcons.shape,
        Tool.TEXT to NnotesIcons.text,
        Tool.TEXT_BOX to NnotesIcons.textBox,
        Tool.TABLE to NnotesIcons.table,
        Tool.MARKUP to NnotesIcons.markup,
        Tool.TAPE to NnotesIcons.tape,
        Tool.INSERT_SPACE to NnotesIcons.insertSpace,
    )
    var configForTool by remember { mutableStateOf<Tool?>(null) }
    var switcherIndex by remember { mutableStateOf<Int?>(null) }
    @Composable
    fun Item(item: ToolbarItem) = ToolbarItemView(
        editor = editor,
        item = item,
        toolIcons = toolIcons,
        configForTool = configForTool,
        setConfigForTool = { configForTool = it },
        switcherIndex = switcherIndex,
        setSwitcherIndex = { switcherIndex = it },
        onOpenBackstage = onOpenBackstage,
        onInsertImage = onInsertImage,
        onTakePhoto = onTakePhoto,
        onImagePage = onImagePage,
        onAddStickers = onAddStickers,
        onInsertAudio = onInsertAudio,
        onRecordAudio = onRecordAudio,
    )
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
        // The bar is driven by the user-customisable layout; separators sit between non-empty
        // sections, and each item dispatches to its renderer (see ToolbarItemView).
        editor.toolbarLayout.visibleSections.forEachIndexed { si, section ->
            if (si > 0) Separator()
            section.visibleEntries.forEach { entry ->
                Item(entry.item)
            }
        }
        if (editor.toolbarLayout.visibleSections.isNotEmpty()) Separator()
        NoteSettingsButton(editor, fullscreen, onToggleFullscreen, onImportTemplate)
    }
}

/** Renders one toolbar item by id, reusing the same controls/popups the bar has always used. */
@Composable
private fun ToolbarItemView(
    editor: Editor,
    item: ToolbarItem,
    toolIcons: Map<Tool, ImageVector>,
    configForTool: Tool?,
    setConfigForTool: (Tool?) -> Unit,
    switcherIndex: Int?,
    setSwitcherIndex: (Int?) -> Unit,
    onOpenBackstage: () -> Unit,
    onInsertImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onImagePage: () -> Unit,
    onAddStickers: () -> Unit,
    onInsertAudio: () -> Unit,
    onRecordAudio: () -> Unit,
) {
    when (item) {
        ToolbarItem.HOME -> {
            ToolbarIcon(NnotesIcons.prev, stringResource(Res.string.toolbar_home)) { onOpenBackstage() }
            val untitled = editor.state.document.displayName == null && editor.state.document.path == null
            ToolbarTitle(editor, if (untitled) stringResource(Res.string.untitled) else editor.title) { editor.renameCurrentDocument(it) }
        }
        ToolbarItem.READER ->
            ToolbarIcon(NnotesIcons.bookOpen, stringResource(Res.string.read_only), enabled = editor.canReadOnly) { editor.toggleReadOnly() }
        ToolbarItem.SIDEBAR ->
            ToolbarIcon(NnotesIcons.sidebar, stringResource(Res.string.side_panel), active = editor.sidebarVisible, shortcut = Keys.SIDEBAR) { editor.toggleSidebar() }

        ToolbarItem.PEN -> shownOf(Tool.PENS, editor.tool, editor.lastPen).let { ToolButton(editor, it, toolIcons[it], configForTool, setConfigForTool) }
        ToolbarItem.SELECT -> shownOf(Tool.SELECTIONS, editor.tool, editor.lastSelection).let { ToolButton(editor, it, toolIcons[it], configForTool, setConfigForTool) }
        ToolbarItem.HIGHLIGHTER, ToolbarItem.ERASER, ToolbarItem.PAN, ToolbarItem.SCREENSHOT, ToolbarItem.SHAPE,
        ToolbarItem.TEXT, ToolbarItem.TEXT_BOX, ToolbarItem.TABLE, ToolbarItem.TAPE, ToolbarItem.INSERT_SPACE -> {
            val tool = Tool.fromId(item.id)
            if (tool != null) ToolButton(editor, tool, toolIcons[tool], configForTool, setConfigForTool)
        }

        // Marks a PDF's text, so a note without a PDF has no use for it.
        ToolbarItem.MARKUP ->
            if (editor.hasPdf) ToolButton(editor, Tool.MARKUP, toolIcons[Tool.MARKUP], configForTool, setConfigForTool)

        ToolbarItem.WAND ->
            ToolbarIcon(NnotesIcons.magicWand, stringResource(Res.string.tool_wand), active = editor.wandEnabled) { editor.toggleWand() }
        ToolbarItem.RULER ->
            ToolbarIcon(NnotesIcons.ruler, stringResource(Res.string.tool_ruler), active = editor.rulerVisible) { editor.toggleRuler() }

        ToolbarItem.IMAGE -> NoteInsertMenu(editor, onInsertImage, onTakePhoto, onImagePage, onAddStickers, onInsertAudio, onRecordAudio)

        ToolbarItem.UNDO -> ToolbarIcon(NnotesIcons.undo, stringResource(Res.string.undo), enabled = editor.canUndo, shortcut = Keys.UNDO) { editor.undo() }
        ToolbarItem.REDO -> ToolbarIcon(NnotesIcons.redo, stringResource(Res.string.redo), enabled = editor.canRedo, shortcut = Keys.REDO) { editor.redo() }

        ToolbarItem.SEARCH -> {
            val open = editor.sidebarVisible && editor.sidePanelTab == SidePanelTab.SEARCH
            ToolbarIcon(NnotesIcons.search, stringResource(Res.string.search), active = open) {
                if (open) editor.sidebarVisible = false else editor.openSearch()
            }
        }
        ToolbarItem.ADD_PAGE -> ToolbarIcon(NnotesIcons.addPage, stringResource(Res.string.add_page)) { editor.addPage() }
        ToolbarItem.MARGINS -> MarginsButton(editor)
        ToolbarItem.VIEW -> ViewButton(editor)
        ToolbarItem.TIMER, ToolbarItem.POMODORO, ToolbarItem.STOPWATCH, ToolbarItem.CAST -> TrayToolButton(editor.tray, item)

        ToolbarItem.PENCILCASE ->
            PencilcaseButton(editor)

        ToolbarItem.COLORS -> editor.toolbarColors.take(editor.toolbarColorCount).forEachIndexed { i, color ->
            Box {
                Swatch(
                    color = color.toComposeColor(),
                    active = i == editor.armedSwatch,
                    drag = editor,
                    ink = color,
                    onClick = { if (i == editor.armedSwatch) setSwitcherIndex(i) else editor.pickColor(i) },
                )
                if (switcherIndex == i) ColorSwitcherPopup(editor, i) { setSwitcherIndex(null) }
            }
        }
    }
}

/** A stroke/edit tool button: arms the tool, and re-clicking an armed config tool opens its popup. */
@Composable
private fun ToolButton(
    editor: Editor,
    tool: Tool,
    icon: ImageVector?,
    configForTool: Tool?,
    setConfigForTool: (Tool?) -> Unit,
) {
    if (icon == null) return
    val armed = editor.tool == tool
    val configurable = tool.isStroke || tool == Tool.SHAPE || tool == Tool.ERASER || tool == Tool.SELECT || tool == Tool.LASSO || tool == Tool.TEXT || tool == Tool.TEXT_BOX || tool == Tool.TABLE || tool == Tool.MARKUP || tool == Tool.TAPE || tool == Tool.INSERT_SPACE || tool == Tool.PAN
    Box {
        ToolbarIcon(
            icon,
            stringResource(tool.labelRes),
            active = armed,
            hint = if (armed && configurable) stringResource(Res.string.tip_tap_for_settings) else null,
            shortcut = PAGED_TOOL_KEYS[tool],
            onSecondaryClick = if (configurable) ({ if (!armed) editor.selectTool(tool); setConfigForTool(tool) }) else null,
        ) {
            if (armed && configurable) {
                setConfigForTool(tool)
            } else {
                editor.selectTool(tool)
                setConfigForTool(null)
            }
        }
        if (configForTool == tool) {
            when {
                tool == Tool.SHAPE -> ShapeConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.TABLE -> TableConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.ERASER -> EraserConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.SELECT || tool == Tool.LASSO -> SelectConfigPopup(editor, tool, onPick = { editor.selectTool(it); setConfigForTool(it) }) { setConfigForTool(null) }
                tool == Tool.TEXT -> TextToolConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.TEXT_BOX -> TextBoxConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.MARKUP -> MarkupToolPopup(editor) { setConfigForTool(null) }
                tool == Tool.TAPE -> TapeConfigPopup(editor) { setConfigForTool(null) }
                tool == Tool.INSERT_SPACE -> InsertSpaceConfigPopup(editor, rooms = editor) { setConfigForTool(null) }
                tool == Tool.PAN -> PanConfigPopup(editor) { setConfigForTool(null) }
                else -> ToolConfigPopup(editor, tool, onPick = { editor.selectTool(it); setConfigForTool(it) }) { setConfigForTool(null) }
            }
        }
    }
}

/** Which of [family] a merged toolbar button shows: the armed one, else [last], the one last armed there. */
internal fun shownOf(family: List<Tool>, armed: Tool, last: Tool): Tool = if (armed in family) armed else last

/** The button the gliding circle sits under for [tool]: every kind of a merged button shares one key. */
internal fun glideKeyOf(tool: Tool): Any = when (tool) {
    in Tool.PENS -> Tool.PENS
    in Tool.SELECTIONS -> Tool.SELECTIONS
    else -> tool
}

/** The single keys that arm a tool in a note (see [Editor.handleKeyDown]). */
private val PAGED_TOOL_KEYS = mapOf(
    Tool.PEN to "P",
    Tool.CALLIGRAPHY to "C",
    Tool.HIGHLIGHTER to "H",
    Tool.ERASER to "E",
    Tool.SELECT to "V",
    Tool.LASSO to "L",
    Tool.SHAPE to "S",
    Tool.TEXT to "T",
)

/** The open file's name, shown only while no tab strip names it (and not down a side rail); a tap renames it. */
@Composable
internal fun ToolbarTitle(owner: Editor, name: String, onRename: (String) -> Boolean) {
    if (LocalBar.current.vertical || owner.openTabs.size >= 2) return
    var renaming by remember { mutableStateOf(false) }
    Tooltip(stringResource(Res.string.rename_note)) {
        Label(name, Modifier.widthIn(max = 160.dp).clip(MaterialTheme.shapes.extraSmall).clickable { renaming = true })
    }
    if (renaming) {
        val failed = stringResource(Res.string.err_rename_note)
        RenameDialog(
            initial = name,
            onConfirm = { renaming = false; if (!onRename(it)) owner.message = failed },
            onDismiss = { renaming = false },
        )
    }
}

/** Renames a note from its tab's menu: a small prefilled text field; the ".xnote" suffix is implicit. */
@Composable
internal fun RenameDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val rename = { if (text.isBlank()) onDismiss() else onConfirm(text) }
    SheetDialog(
        title = stringResource(Res.string.rename_note),
        onDismiss = onDismiss,
        foot = { ConfirmButtons(stringResource(Res.string.rename), onDismiss, onConfirm = rename) },
    ) {
        DialogField(text, { text = it }, autoFocus = true, onDone = rename, onEscape = onDismiss)
    }
}

private const val SELECT_FADE_MS = 150

/**
 * The armed-tool circle of one bar, drawn once behind the row so it can glide from the old tool to
 * the new one. Tool buttons report their centres here and the row paints the circle.
 */
internal class ToolGlide {
    val centers = mutableStateMapOf<Any, Offset>()
    var row: LayoutCoordinates? = null
}

internal val LocalToolGlide = staticCompositionLocalOf<ToolGlide?> { null }

/** One hop of the glide along the bar: where it set out from and is headed, and how far it may stretch. */
internal class GlideTrip {
    var from = 0f
    var to = 0f
    var stretch = 0f
    /** Stretch left over from a hop cut short, let go of over the new one. */
    var carry = 0f

    /** Where the circle's centre is at [t] of the way: eased in and out along a half cosine. */
    fun x(t: Float) = from + (to - from) * (1 - cos(PI * t).toFloat()) / 2

    /** How drawn out it is at [t]: in step with its speed, so it swells and settles smoothly. */
    fun drawnOut(t: Float) = stretch * sin(PI * t).toFloat() + carry * (1 + cos(PI * t).toFloat()) / 2
}

/** A mark gliding along one axis, read while drawing: how faded in, where its centre is and how drawn out. */
internal class Glide internal constructor(
    private val trip: GlideTrip,
    private val progress: Animatable<Float, *>,
    private val shown: Animatable<Float, *>,
) {
    val visible: Float get() = shown.value
    val center: Float get() = trip.x(progress.value)
    val stretch: Float get() = trip.drawnOut(progress.value)

    /** Where the mark starts along the axis, [length] long before stretching; the leading side takes most of the stretch, so the tail trails. */
    fun start(length: Float): Float {
        val ahead = if (trip.to >= trip.from) GLIDE_LEAD else 1 - GLIDE_LEAD
        return center - length / 2 - stretch * (1 - ahead)
    }
}

/**
 * Glides to [along] (px) whenever it changes, drawn out in proportion to its speed: the stretch
 * builds slowly, peaks midway and gathers back as it lands. Null fades the mark out.
 */
@Composable
internal fun rememberGlide(along: Float?): Glide {
    val density = LocalDensity.current
    val trip = remember { GlideTrip() }
    val progress = remember { Animatable(1f) }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(along) {
        if (along == null) {
            shown.animateTo(0f, tween(SELECT_FADE_MS))
            return@LaunchedEffect
        }
        val t = progress.value
        trip.carry = if (shown.value == 0f) 0f else trip.drawnOut(t)
        trip.from = if (shown.value == 0f) along else trip.x(t)
        trip.to = along
        val hopDp = abs(trip.to - trip.from) / density.density
        // Longer hops stretch further, levelling off towards the cap rather than hitting it.
        trip.stretch = with(density) { GLIDE_MAX_STRETCH.toPx() } * (1 - exp(-hopDp / GLIDE_REACH_DP))
        launch { shown.animateTo(1f, tween(SELECT_FADE_MS)) }
        progress.snapTo(0f)
        progress.animateTo(1f, tween((GLIDE_BASE_MS + hopDp * GLIDE_MS_PER_DP).toInt().coerceAtMost(GLIDE_MAX_MS), easing = LinearEasing))
    }
    return remember { Glide(trip, progress, shown) }
}

/** Paints [glide]'s circle under the button keyed [armed], gliding across to each new tool. */
@Composable
internal fun Modifier.toolGlide(glide: ToolGlide, armed: Any?): Modifier {
    val target = glide.centers[armed]
    val density = LocalDensity.current
    val bar = LocalBar.current
    val r = with(density) { bar.circle.toPx() / 2 }
    val motion = rememberGlide(target?.let { if (bar.vertical) it.y else it.x })
    // Where the circle sits across the bar, kept from the last tool so a fade out stays put.
    val across = remember { floatArrayOf(0f) }
    if (target != null) across[0] = if (bar.vertical) target.x else target.y
    val fill = LocalPalette.current.selectionBackground.toComposeColor()
    val bead = glassHere()
    val dark = LocalPalette.current.isDark
    return onPlaced { glide.row = it }.drawBehind {
        if (motion.visible == 0f) return@drawBehind
        val s = motion.stretch
        val start = motion.start(2 * r)
        val topLeft = if (bar.vertical) Offset(across[0] - r, start) else Offset(start, across[0] - r)
        val size = if (bar.vertical) Size(2 * r, 2 * r + s) else Size(2 * r + s, 2 * r)
        val faded = fill.copy(alpha = fill.alpha * motion.visible)
        if (bead) drawGlassBead(topLeft, size, faded, dark)
        else drawRoundRect(faded, topLeft = topLeft, size = size, cornerRadius = CornerRadius(r))
    }
}

/** How long a gliding mark's icon takes to turn, so it changes with the mark's arrival rather than ahead of it. */
internal const val GLIDE_TINT_MS = 2 * SELECT_FADE_MS

private val GLIDE_MAX_STRETCH = 48.dp
private const val GLIDE_REACH_DP = 120f
private const val GLIDE_LEAD = 0.65f
private const val GLIDE_MS_PER_DP = 0.6f
private const val GLIDE_BASE_MS = 80f
private const val GLIDE_MAX_MS = 300

/**
 * A toolbar button, named by a tooltip when the pen hovers it. With a [glideKey] it is one of the
 * bar's tools and its selection is the bar's gliding circle; otherwise [active] fades in a circle
 * of its own.
 */
@Composable
internal fun ToolbarIcon(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    enabled: Boolean = true,
    glideKey: Any? = null,
    hint: String? = null,
    shortcut: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val bar = LocalBar.current
    val glide = if (glideKey != null) LocalToolGlide.current else null
    val tint by animateColorAsState(
        when {
            !enabled -> palette.disabled.toComposeColor()
            active -> palette.selectionForeground.toComposeColor()
            else -> palette.textDim.toComposeColor()
        },
        // A gliding circle takes a moment to arrive, so the icon turns with it rather than ahead of it.
        tween(if (glide != null) GLIDE_TINT_MS else SELECT_FADE_MS), label = "toolTint",
    )
    val fill by animateFloatAsState(if (active && glide == null) 1f else 0f, tween(SELECT_FADE_MS), label = "toolFill")
    if (glide != null) DisposableEffect(glide, glideKey) { onDispose { glide.centers.remove(glideKey) } }
    val circle = palette.selectionBackground.toComposeColor()
    // As glass a button's own mark is the same bead the gliding one is.
    val bead = glassHere()
    // No ripple: the circle is the feedback, and a white flash over it reads as a glitch.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.85f else 1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "toolPress")
    Tooltip(contentDescription, hint = hint, shortcut = shortcut) {
        Box(
            Modifier
                .size(bar.button)
                .then(if (onSecondaryClick != null && enabled) Modifier.onSecondaryClick(onSecondaryClick) else Modifier)
                .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(bar.circle)
                    .then(
                        if (glide == null || glideKey == null) Modifier
                        else Modifier.onGloballyPositioned { c ->
                            glide.row?.let { glide.centers[glideKey] = it.localPositionOf(c, Offset(c.size.width / 2f, c.size.height / 2f)) }
                        },
                    )
                    .drawBehind {
                        if (fill <= 0f) return@drawBehind
                        val faded = circle.copy(alpha = circle.alpha * fill)
                        if (bead) drawGlassBead(Offset.Zero, size, faded, palette.isDark) else drawCircle(faded)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(bar.icon).graphicsLayer { scaleX = press; scaleY = press })
            }
        }
    }
}

/** Runs [action] as soon as the right mouse button goes down here. */
internal fun Modifier.onSecondaryClick(action: () -> Unit): Modifier = pointerInput(action) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                action()
            }
        }
    }
}

/** Closes this pane of a split, leaving the other one to fill the window. Shown on both toolbars. */
@Composable
internal fun ClosePaneButton(onClose: () -> Unit) {
    Rule()
    ToolbarIcon(NnotesIcons.close, stringResource(Res.string.close_pane), onClick = onClose)
}

/** The air after the pinned end of a bar, matching the scrolling strip's own. */
@Composable
internal fun BarEndGap() {
    androidx.compose.foundation.layout.Spacer(if (LocalBar.current.vertical) Modifier.height(4.dp) else Modifier.width(4.dp))
}

/** A toolbar ink swatch; given a [drag] host and its [ink], it can also be pulled off the bar onto the page to fill. */
@Composable
internal fun Swatch(
    color: androidx.compose.ui.graphics.Color,
    active: Boolean,
    drag: ColorDropHost? = null,
    ink: Rgba? = null,
    onClick: () -> Unit,
) {
    val bar = LocalBar.current
    val palette = LocalPalette.current
    val panel = palette.panel.toComposeColor().luminance()
    val lum = color.luminance()
    // A swatch close to the bar's own colour (black on OLED, white on light) gets a hairline so it still shows.
    val blends = (maxOf(lum, panel) + 0.05f) / (minOf(lum, panel) + 0.05f) < 1.6f
    Box(
        modifier = Modifier
            .then(if (bar.vertical) Modifier.padding(vertical = 3.dp) else Modifier.padding(horizontal = 3.dp))
            .size(bar.swatch)
            .then(if (drag != null && ink != null) Modifier.colorDragSource(drag, ink, bar.vertical) else Modifier)
            // The selection ring is white on a dark theme and black on a light one, so it shows whatever the swatch.
            .then(if (active) Modifier.border(2.dp, if (palette.isDark) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Black, CircleShape) else Modifier)
            .padding(4.dp)
            .then(if (blends) Modifier.border(1.dp, palette.textDim.toComposeColor(), CircleShape) else Modifier)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
    )
}

@Composable
internal fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = LocalBar.current.label,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

@Composable
internal fun Separator() {
    Box(Modifier.padding(if (LocalBar.current.vertical) PaddingValues(vertical = 4.dp) else PaddingValues(horizontal = 4.dp))) { Rule() }
}

/** A hairline across the bar. */
@Composable
internal fun Rule() {
    val bar = LocalBar.current
    Box(
        Modifier
            .then(if (bar.vertical) Modifier.height(1.dp).width(bar.rule) else Modifier.width(1.dp).height(bar.rule))
            .background(LocalPalette.current.border.toComposeColor()),
    )
}

@Composable
private fun NoteInsertMenu(editor: Editor, onInsertImage: () -> Unit, onTakePhoto: () -> Unit, onImagePage: () -> Unit, onAddStickers: () -> Unit, onInsertAudio: () -> Unit, onRecordAudio: () -> Unit) {
    var linkOpen by remember { mutableStateOf(false) }
    InsertButton(
        owner = editor,
        imageRows = listOf(
            InsertRow(NnotesIcons.image, stringResource(Res.string.insert_image_ellipsis)) { onInsertImage() },
            InsertRow(NnotesIcons.camera, stringResource(Res.string.take_photo)) { onTakePhoto() },
            InsertRow(NnotesIcons.page, stringResource(Res.string.image_as_page)) { onImagePage() },
            InsertRow(NnotesIcons.paste, stringResource(Res.string.paste_image)) { editor.pasteImage() },
            InsertRow(NnotesIcons.sticker, stringResource(Res.string.stickers), more = true) { stickersOpen = true },
        ),
        onAudioFromFile = onInsertAudio,
        onRecord = onRecordAudio,
        linkRows = if (editor.browseRoot == null) emptyList() else listOf(
            InsertRow(NnotesIcons.link, stringResource(Res.string.add_link_to_document)) { linkOpen = true },
        ),
    ) {
        if (linkOpen) DocumentLinkDialog(editor, onDismiss = { linkOpen = false }) { path, label ->
            linkOpen = false
            editor.insertDocumentLink(path, label)
        }
    }
}

private val STICKER_TILE = 80.dp
private val STICKER_GAP = 6.dp

/**
 * The sticker library, a page of the Insert menu: a grid of saved images that insert with one tap,
 * so a recurring image never needs the gallery round trip. Stickers live on disk (see
 * [Editor.stickers]); each tile decodes its own small preview off the main thread.
 */
@Composable
private fun StickersMenu(editor: Editor, onAddStickers: () -> Unit, onDismiss: () -> Unit) {
    val palette = LocalPalette.current
    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.add_stickers)) },
            leadingIcon = { Icon(NnotesIcons.plus, contentDescription = null, modifier = Modifier.size(18.dp)) },
            onClick = onAddStickers,
        )
        if (editor.stickers.isEmpty()) {
            Text(
                stringResource(Res.string.no_stickers),
                color = palette.textDim.toComposeColor(),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        } else {
            // Both dimensions must be fixed: the menu measures its content by intrinsics, which a
            // lazy grid cannot answer (it crashes) — a fixed size short-circuits the query.
            val rows = ((editor.stickers.size + 2) / 3).coerceAtMost(3)
            val dragState = rememberLazyGridState()
            LazyVerticalGrid(
                state = dragState,
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.dragScroll(dragState)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .width(72.dp * 3 + 6.dp * 2)
                    .height(72.dp * rows + 6.dp * (rows - 1)),
            ) {
                items(editor.stickers, key = { it.name }) { file ->
                    StickerTile(
                        file = editor.stickerThumb(file),
                        onInsert = { editor.insertSticker(file); onDismiss() },
                        onRemove = { editor.removeSticker(file) },
                    )
                }
            }
            Text(
                stringResource(Res.string.stickers_hint),
                color = palette.textDim.toComposeColor(),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
    Text(
        stringResource(R.string.stickers_hint),
        color = LocalPalette.current.textDim.toComposeColor(),
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StickerTile(file: java.io.File, onInsert: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val thumbPx = with(LocalDensity.current) { STICKER_TILE.roundToPx() }
    val thumb by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            ImageDecoder.decodeSampledFile(file.path, thumbPx, thumbPx)?.asImageBitmap()
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(STICKER_TILE)
            .clip(MaterialTheme.shapes.small)
            .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .combinedClickable(onClick = onInsert, onLongClick = onRemove),
        contentAlignment = Alignment.Center,
    ) {
        thumb?.let {
            Image(
                bitmap = it,
                contentDescription = stringResource(Res.string.sticker),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(3.dp),
            )
        }
    }
}


