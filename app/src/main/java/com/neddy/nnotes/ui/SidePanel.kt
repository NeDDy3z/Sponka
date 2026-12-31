package com.neddy.nnotes.ui

import com.neddy.nnotes.ui.glass.GlassSides
import androidx.compose.ui.graphics.RectangleShape
import com.neddy.nnotes.ui.glass.drawGlassBead
import com.neddy.nnotes.ui.glass.glass
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.settings.Preferences
import com.neddy.nnotes.settings.ToolbarPosition
import com.neddy.nnotes.R
import com.neddy.nnotes.core.model.DeletedPage
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** How wide the side panel is, docked or floating. */
internal const val SIDE_PANEL_DEFAULT_DP = 224
internal const val SIDE_PANEL_MIN_DP = 180
internal const val SIDE_PANEL_MAX_DP = 420

/** The side panel's tabs. */
enum class SidePanelTab { PAGES, CONTENTS, BOOKMARKS, ANNOTATIONS, SEARCH, LAYERS, TRASH }

/** Whether the note's trash has a tab: while it is on, or still holds pages from when it was. */
private fun hasTrashTab(editor: Editor): Boolean {
    editor.prefsVersion
    editor.contentVersion
    return editor.preferences.pageTrashDays != 0 || editor.deletedPages().isNotEmpty()
}

/** The tabs along the panel's top: Annotations only on a note with a PDF, Layers only while it can be edited. */
private fun shownTabs(editor: Editor): List<SidePanelTab> =
    listOfNotNull(SidePanelTab.PAGES, SidePanelTab.CONTENTS, SidePanelTab.BOOKMARKS, SidePanelTab.LAYERS.takeIf { !editor.readOnly }, SidePanelTab.ANNOTATIONS.takeIf { editor.hasPdf }, SidePanelTab.SEARCH, SidePanelTab.TRASH.takeIf { hasTrashTab(editor) })

/**
 * The side panel. The Pages tab shows page thumbnails with a per-page three-dot menu (add / copy /
 * cut / paste / delete / erase / share / save as) and supports multi-select (long-press, then tap
 * more pages) with a bottom action bar. A long-press also picks the pages up to reorder them. Share/Save-as need the activity's SAF launchers, so they're
 * passed in as callbacks; everything else acts on [editor] directly.
 */
@Composable
fun SidePanel(
    editor: Editor,
    onSharePages: (indices: List<Int>, asPdf: Boolean) -> Unit = { _, _ -> },
    onSavePagesAsPdf: (indices: List<Int>) -> Unit = {},
    onSavePagesAsImages: (indices: List<Int>) -> Unit = {},
    onInsertPages: (PageInsert, Int) -> Unit = { _, _ -> },
    onImportTemplate: (com.neddy.nnotes.core.template.TemplateKind) -> Unit = {},
    onTemplateFromImage: (com.neddy.nnotes.core.template.TemplateKind) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val tab = editor.sidePanelTab.takeIf { it in shownTabs(editor) } ?: SidePanelTab.PAGES
    var pickingCover by remember { mutableStateOf(false) }
    if (pickingCover) {
        NewNoteScreen(
            editor = editor,
            initialName = "",
            error = null,
            busy = false,
            onImportTemplate = onImportTemplate,
            onTemplateFromImage = onTemplateFromImage,
            onCreate = { _, _ -> },
            onClose = { pickingCover = false },
            coverEdit = CoverEdit(editor.firstPageMm, editor.coverStyle) { style ->
                if (style.template != editor.coverStyle?.template) editor.rememberTemplateUse(style.template)
                editor.setCover(style)
                pickingCover = false
            },
        )
    }
    // The panel follows the toolbar: a sheet floating over the page beside a floating bar, a strip
    // docked along the page's edge beside a docked one. Either lies over the page, so keeps its touches.
    val sheet = MaterialTheme.shapes.large
    val glassy = com.neddy.nnotes.ui.glass.glassHere()
    val frame = when {
        LocalToolbarLook.current.floating -> Modifier.floatingBar(sheet)
        glassy -> Modifier.glass(RectangleShape, sheet = true, sides = GlassSides.only(ToolbarPosition.RIGHT), lifted = false)
        else -> Modifier.background(palette.panel.toComposeColor()).dockedEdge(ToolbarPosition.RIGHT)
    }
    // At most six tenths of a narrow window, so the page and the grab strip stay in sight on a phone.
    val cap = (with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }.value.toInt() * 6 / 10).coerceIn(SIDE_PANEL_MIN_DP, SIDE_PANEL_MAX_DP)
    SideEffect { editor.sidePanelCapDp = cap }
    // The grab strip stands just past the edge, so it never sits on the list's scrollbar.
    Box(modifier.width(editor.sidePanelWidthDp.dp + RESIZE_HANDLE_W).fillMaxHeight()) {
    Column(
        Modifier
            .width(editor.sidePanelWidthDp.dp)
            .fillMaxHeight()
            .then(frame)
            .keepsTouches()
            .pinchToResize(editor),
    ) {
        PanelTabs(editor, tab)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when (tab) {
                SidePanelTab.PAGES -> PagesTab(editor, onSharePages, onSavePagesAsPdf, onSavePagesAsImages, onInsertPages) { pickingCover = true }
                SidePanelTab.CONTENTS -> ContentsTab(editor)
                SidePanelTab.BOOKMARKS -> BookmarksTab(editor)
                SidePanelTab.LAYERS -> Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) { LayersPane(editor, editor.layerActions, key = editor.contentVersion) }
                SidePanelTab.ANNOTATIONS -> AnnotationsTab(editor)
                SidePanelTab.SEARCH -> SearchTab(editor)
                SidePanelTab.TRASH -> PageTrashTab(editor)
            }
            if (tab == SidePanelTab.PAGES && editor.inPageSelectionMode) {
                PageSelectionBar(editor, onSharePages, onSavePagesAsPdf, onSavePagesAsImages, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
    ResizeHandle(editor, Modifier.align(Alignment.CenterEnd))
    }
}

/** The grab strip along the panel's whole edge: dragged, it resizes the panel; held, it offers the default size back. */
@Composable
private fun ResizeHandle(editor: Editor, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    val label = stringResource(R.string.resize_side_panel)
    Box(
        modifier
            .width(RESIZE_HANDLE_W)
            .fillMaxHeight()
            .semantics { contentDescription = label }
            .pointerInput(editor) {
                var start = 0
                var moved = 0f
                fun end() {
                    editor.sidePanelResizing = false
                    editor.setSidePanelWidth(editor.sidePanelWidthDp, save = true)
                }
                // The finally covers a gesture cut off with the panel, which gets neither end nor cancel.
                try {
                    detectHorizontalDragGestures(
                        onDragStart = { start = editor.sidePanelWidthDp; moved = 0f; editor.sidePanelResizing = true },
                        onDragEnd = ::end,
                        onDragCancel = ::end,
                    ) { change, dx ->
                        change.consume()
                        moved += dx
                        editor.setSidePanelWidth(start + moved.toDp().value.roundToInt())
                    }
                } finally {
                    editor.sidePanelResizing = false
                }
            }
            .pointerInput(editor) {
                detectTapGestures(onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menuAt = it })
            },
    ) {
        ResetSizeMenu(editor, menuAt) { menuAt = null }
    }
}

/** The one-item menu that puts the panel back to its default width, opened at [at] in its parent box, or shut while null. */
@Composable
private fun ResetSizeMenu(editor: Editor, at: Offset?, onDismiss: () -> Unit) {
    // A menu hangs off its anchor's bounds, and an anchor of no size has none (it reads as the corner), so this one is a dot.
    Box(Modifier.offset { (at ?: Offset.Zero).round() }.size(1.dp)) {
        DropdownMenu(expanded = at != null, onDismissRequest = onDismiss) {
            MenuItem(stringResource(R.string.reset_size), NnotesIcons.resize) {
                onDismiss()
                editor.setSidePanelWidth(SIDE_PANEL_DEFAULT_DP, save = true)
            }
        }
    }
}

/** Two fingers spread or pinched on the panel widen or narrow it, and its thumbnails with it; one finger is left to the list. */
private fun Modifier.pinchToResize(editor: Editor): Modifier = pointerInput(editor) {
    try {
        pinchGestures(editor)
    } finally {
        editor.sidePanelResizing = false
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.pinchGestures(editor: Editor) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var startSpan = 0f
        var startWidth = 0
        do {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = e.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                val span = (pressed[0].position - pressed[1].position).getDistance()
                if (startSpan <= 0f) {
                    startSpan = span
                    startWidth = editor.sidePanelWidthDp
                    editor.sidePanelResizing = true
                } else {
                    editor.setSidePanelWidth((startWidth * span / startSpan).roundToInt())
                }
                pressed.forEach { it.consume() }
            }
        } while (e.changes.any { it.pressed })
        if (startSpan > 0f) {
            editor.sidePanelResizing = false
            editor.setSidePanelWidth(editor.sidePanelWidthDp, save = true)
        }
    }
}

/** How a row glides to its new place when pages are added, removed or moved; while the panel is resized rows follow at once. */
private val ROW_MOVE = androidx.compose.animation.core.spring<IntOffset>(
    stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

/** The grab strip's width beside the panel. */
private val RESIZE_HANDLE_W = 16.dp

/** A page thumbnail's width in a panel [Editor.sidePanelWidthDp] wide: what is left beside the list's insets. */
private fun thumbWidth(editor: Editor) = THUMB_W + (editor.sidePanelWidthDp - SIDE_PANEL_DEFAULT_DP).dp

/** The tabs along the panel's top; the chosen one sits in a pill that glides over to each new pick. */
@Composable
private fun PanelTabs(editor: Editor, current: SidePanelTab) {
    val tabs = shownTabs(editor)
    SideTabStrip(tabs.size, tabs.indexOf(current).coerceAtLeast(0)) {
        PanelTab(editor, SidePanelTab.PAGES, NnotesIcons.thumbnails, stringResource(R.string.pages))
        PanelTab(editor, SidePanelTab.CONTENTS, NnotesIcons.contents, stringResource(R.string.contents))
        PanelTab(editor, SidePanelTab.BOOKMARKS, NnotesIcons.bookmark, stringResource(R.string.bookmarks))
        if (SidePanelTab.LAYERS in tabs) PanelTab(editor, SidePanelTab.LAYERS, NnotesIcons.layers, stringResource(R.string.layers))
        if (SidePanelTab.ANNOTATIONS in tabs) PanelTab(editor, SidePanelTab.ANNOTATIONS, NnotesIcons.markup, stringResource(R.string.annotations))
        PanelTab(editor, SidePanelTab.SEARCH, NnotesIcons.search, stringResource(R.string.search), Keys.SEARCH)
        if (SidePanelTab.TRASH in tabs) PanelTab(editor, SidePanelTab.TRASH, NnotesIcons.trash, stringResource(R.string.trash))
    }
}

/** A row of [count] side panel tabs, the [selected] one in a pill that glides over to each new pick. */
@Composable
internal fun SideTabStrip(count: Int, selected: Int, tabs: @Composable RowScope.() -> Unit) {
    val palette = LocalPalette.current
    var cell by remember { mutableStateOf(0f) }
    // Glides in fixed-size cells, drawn scaled to the real ones, so a resized panel moves the pill at once and only a new pick glides.
    val unit = with(LocalDensity.current) { TAB_PILL_W.toPx() }
    val glide = rememberGlide(if (cell > 0f) unit * (selected + 0.5f) else null)
    val shape = MaterialTheme.shapes.small
    val fill = palette.selectionBackground.toComposeColor()
    val bead = com.neddy.nnotes.ui.glass.glassHere()
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 8.dp)
            .onSizeChanged { cell = it.width / count.toFloat() }
            .drawBehind {
                if (glide.visible == 0f) return@drawBehind
                val w = TAB_PILL_W.toPx().coerceAtMost(cell)
                val h = TAB_PILL_H.toPx()
                val faded = fill.copy(alpha = fill.alpha * glide.visible)
                val k = cell / unit
                val stretch = glide.stretch * k
                translate(glide.start(w / k) * k, (size.height - h) / 2f) {
                    if (bead) drawGlassBead(Offset.Zero, Size(w + stretch, h), faded, palette.isDark)
                    else drawOutline(shape.createOutline(Size(w + stretch, h), layoutDirection, this), faded)
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        content = tabs,
    )
    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
}

/** The pill behind the chosen tab. */
private val TAB_PILL_W = 52.dp
private val TAB_PILL_H = 32.dp

@Composable
private fun RowScope.PanelTab(editor: Editor, tab: SidePanelTab, icon: ImageVector, label: String, shortcut: String? = null) =
    SideTab(editor.sidePanelTab == tab, icon, label, shortcut) { editor.sidePanelTab = tab }

/** One tab of a [SideTabStrip]. */
@Composable
internal fun RowScope.SideTab(selected: Boolean, icon: ImageVector, label: String, shortcut: String? = null, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val tint by animateColorAsState(
        (if (selected) palette.selectionForeground else palette.accent).toComposeColor(),
        tween(GLIDE_TINT_MS),
        label = "tabTint",
    )
    // No ripple: the pill is the feedback, as on the toolbar.
    Tooltip(label, Modifier.weight(1f).height(40.dp), shortcut = shortcut) {
        Box(
            Modifier.selectable(selected, remember { MutableInteractionSource() }, indication = null, role = Role.Tab, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PagesTab(
    editor: Editor,
    onSharePages: (List<Int>, Boolean) -> Unit,
    onSavePagesAsPdf: (List<Int>) -> Unit,
    onSavePagesAsImages: (List<Int>) -> Unit,
    onInsertPages: (PageInsert, Int) -> Unit,
    onPickCover: () -> Unit,
) {
    val listState = rememberLazyListState()
    // Open the panel on the current page, not page 1 (re-runs each open: a hidden panel leaves composition).
    LaunchedEffect(Unit) { listState.scrollToItem(editor.pageIndex) }
    // Keyed by the page's stable id so insert/delete animate and keep each page's cached thumbnail;
    // contentVersion drives a fresh read of the order whenever the page list changes.
    val pages = remember(editor.contentVersion) { editor.pagesSnapshot() }
    val selecting = editor.inPageSelectionMode
    // A read-only note's pages are only turned to: none is picked up, moved or given a menu.
    val reading = editor.readOnly
    // One panel-wide "the list has stopped moving" flag. The custom scrollbar amplifies a slow
    // finger scrub into large page-space jumps, so the old per-row 150ms debounce still fired ~8
    // renders per window it swept past and stormed the CPU / the single-threaded PDF render lock.
    // Gating every row on this flag means a scrub renders nothing until it settles, then the
    // resting window renders once. drop(1) ignores snapshotFlow's initial emission so first-open
    // paints immediately. Keyed on listState only — not contentVersion — so edits don't reset it.
    val settled by produceState(initialValue = true, listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .drop(1)
            .collectLatest {
                value = false
                delay(150)
                value = true
            }
    }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val pagesNow = rememberUpdatedState(pages)
    // A drag of selected pages: what it carries, the finger in this box's space, and the gap they'd land in.
    var drag by remember { mutableStateOf<PageDrag?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var gap by remember { mutableStateOf(0) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val pad = with(density) { LIST_PAD.toPx() }
    val thumbW = thumbWidth(editor)
    // Held beside the thumbnails, the panel offers its default size back.
    var resetAt by remember { mutableStateOf<Offset?>(null) }
    // The gap before the first row whose middle lies below [y]; never above a cover.
    fun gapAt(y: Float): Int {
        val rows = listState.layoutInfo.visibleItemsInfo
        val g = rows.firstOrNull { y - pad < it.offset + it.size / 2f }?.index ?: ((rows.lastOrNull()?.index ?: -1) + 1)
        return if (pagesNow.value.firstOrNull()?.cover == true) g.coerceAtLeast(1) else g
    }
    // Held near the top or bottom edge, the list keeps scrolling so a far page can be reached.
    LaunchedEffect(drag != null) {
        val band = with(density) { 56.dp.toPx() }
        val step = with(density) { 22.dp.toPx() }
        // Only selected pages are carried, so the selection bar floats over the list's foot meanwhile.
        val barRoom = with(density) { SELECTION_BAR_ROOM.toPx() }
        while (drag != null) {
            val y = finger.y
            val bottom = boxSize.height - barRoom
            val delta = when {
                y < band -> -((band - y) / band).coerceIn(0f, 1f) * step
                y > bottom - band -> ((y - (bottom - band)) / band).coerceIn(0f, 1f) * step
                else -> 0f
            }
            if (delta != 0f) {
                listState.scrollBy(delta)
                gap = gapAt(y)
            }
            delay(16L)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { boxSize = it }
            // Long-presses live on the panel, not the rows, so a drag keeps running while the list
            // scrolls its pressed row away: a press selects the page if it isn't yet and picks the whole
            // selection up right away. Taps stay with the rows.
            .pointerInput(editor, reading, thumbW) {
                if (reading) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Selecting and carrying pages edits the note; a reader only taps to go to a page.
                    if (editor.readOnly) return@awaitEachGesture
                    // Only a held, near-still single finger qualifies; a lift, a scroll or a second finger ends the wait first.
                    var tapped = false
                    val longPress = try {
                        withTimeout(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val e = awaitPointerEvent()
                                val c = e.changes.firstOrNull { it.id == down.id }
                                if (c == null || c.isConsumed) return@withTimeout false
                                if (!c.pressed) {
                                    tapped = true
                                    return@withTimeout false
                                }
                                if (e.changes.any { it.id != down.id && it.pressed }) return@withTimeout false
                                if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeout false
                            }
                            @Suppress("UNREACHABLE_CODE") false
                        }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        true
                    }
                    if (!longPress) {
                        // A tap no page took landed on the panel's empty space, which lets the selection go.
                        if (tapped && editor.inPageSelectionMode) editor.clearPageSelection()
                        return@awaitEachGesture
                    }
                    // Claim the gesture to the up, ahead of the row, so its click can't undo what the press did.
                    suspend fun AwaitPointerEventScope.holdToUp() {
                        do {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            e.changes.forEach { it.consume() }
                        } while (e.changes.any { it.id == down.id && it.pressed })
                    }
                    val half = thumbW.toPx() / 2f
                    if (abs(down.position.x - size.width / 2f) > half) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        resetAt = down.position
                        holdToUp()
                        return@awaitEachGesture
                    }
                    val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { down.position.y - pad in it.offset.toFloat()..(it.offset + it.size).toFloat() }
                    val page = row?.let { r -> pagesNow.value.getOrNull(r.index)?.takeIf { it.uid == r.key } } ?: return@awaitEachGesture
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (!editor.isPageSelected(page)) editor.togglePageSelection(row.index)
                    val carried = editor.selectedPagesInOrder().filter { !it.cover }
                    if (page.cover || carried.isEmpty()) {
                        holdToUp()
                        return@awaitEachGesture
                    }
                    val from = Offset((size.width - thumbW.toPx()) / 2f, pad + row.offset)
                    finger = down.position
                    gap = gapAt(down.position.y)
                    drag = PageDrag(carried, from, editor.cachedPageThumbnail(page), editor.pageAspectRatio(page))
                    var dropped = false
                    // Lifted and let go where it lay (the line never left), the pages go back as they were.
                    val startGap = gap
                    var travelled = false
                    try {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) {
                                // A cancelled gesture lifts the finger already consumed; only a real lift drops.
                                dropped = (travelled || gap != startGap) && !c.isConsumed
                                c.consume()
                                break
                            }
                            // Read the move before consuming it: a consumed change reports none.
                            finger += c.positionChange()
                            c.consume()
                            if ((finger - down.position).getDistance() > viewConfiguration.touchSlop) travelled = true
                            gap = gapAt(finger.y)
                        }
                    } finally {
                        val moved = dropped && editor.movePages(carried, gap)
                        drag = null
                        if (moved) editor.clearPageSelection()
                    }
                }
            },
    ) {
        LazyColumn(
            Modifier.fillMaxSize().padding(LIST_PAD),
            state = listState,
            // Room under the last page so it can scroll clear of the floating selection bar.
            contentPadding = PaddingValues(bottom = if (selecting) SELECTION_BAR_ROOM else 0.dp),
            verticalArrangement = Arrangement.spacedBy(ROW_GAP),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            itemsIndexed(pages, key = { _, page -> page.uid }) { index, page ->
                val carried = drag?.pages?.any { it === page } == true
                PageThumb(editor, index, page, selecting, settled, carried, reading, Modifier.animateItem(placementSpec = if (editor.sidePanelResizing) null else ROW_MOVE), onSharePages, onSavePagesAsPdf, onSavePagesAsImages, onInsertPages, onPickCover)
            }
            if (!selecting && pages.isNotEmpty()) item(key = "add") { AddPageButton(editor, pages.lastIndex, onInsertPages) }
        }
        drag?.let { d ->
            DropLine(listState, gap, pad, thumbW)
            DragStack(d, finger, boxSize, thumbW)
        }
        ResetSizeMenu(editor, resetAt) { resetAt = null }
        val thumbHeights = remember(editor.contentVersion, editor.viewSettings.rotation, thumbW, density) {
            with(density) { IntArray(pages.size) { (thumbW * editor.pageAspectRatio(pages[it])).roundToPx() } }
        }
        VerticalScrollbar(listState, thumbHeights, Modifier.align(Alignment.CenterEnd))
    }
}

/** The list's inset in the panel, and the room between its rows. */
private val LIST_PAD = 8.dp
private val ROW_GAP = 10.dp

/** The height of the add-page button that ends the list. */
private val ADD_ROW_H = 44.dp

/** A thumbnail's width in a panel of the default width. */
private val THUMB_W = 150.dp

/** How much of the list's foot the floating selection bar covers, its margins included. */
private val SELECTION_BAR_ROOM = 60.dp

/** Selected pages being carried; the one pressed lay at [from] in the panel and shows as [bitmap] at its [aspect]. */
private class PageDrag(val pages: List<Page>, val from: Offset, val bitmap: ImageBitmap?, val aspect: Float)

/** The accent line across the gap the carried pages would land in, while that gap is in view. */
@Composable
private fun BoxScope.DropLine(listState: LazyListState, gap: Int, pad: Float, thumbW: Dp) {
    val density = LocalDensity.current
    val rows = listState.layoutInfo.visibleItemsInfo
    val half = with(density) { ROW_GAP.toPx() } / 2f
    val y = rows.firstOrNull { it.index == gap }?.let { pad + it.offset - half }
        ?: rows.lastOrNull()?.takeIf { it.index + 1 == gap }?.let { pad + it.offset + it.size + half }
        ?: return
    val thick = with(density) { DROP_LINE.toPx() }
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .offset { IntOffset(0, (y - thick / 2f).roundToInt()) }
            .size(thumbW + 12.dp, DROP_LINE)
            .clip(CircleShape)
            .background(LocalPalette.current.accent.toComposeColor()),
    )
}

private val DROP_LINE = 3.dp

/**
 * The carried pages lifted off the list: the pressed page small and beside the finger, so the drop
 * line under it stays in sight, with up to two more peeking out behind it and their count.
 */
@Composable
private fun DragStack(drag: PageDrag, finger: Offset, room: IntSize, thumbW: Dp) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val lift = remember(drag) { Animatable(0f) }
    LaunchedEffect(drag) { lift.animateTo(1f, tween(LIFT_MS)) }
    val t = lift.value
    val scale = 1f + (STACK_SCALE - 1f) * t
    val cardW = thumbW * scale
    val cardH = cardW * drag.aspect
    val behind = (drag.pages.size - 1).coerceAtMost(2)
    val step = 5.dp
    // Hung below and right of the finger, kept inside the panel.
    val (x, y) = with(density) {
        val spread = (step * behind).toPx()
        val toX = (finger.x + 14.dp.toPx()).coerceIn(0f, (room.width - cardW.toPx() - spread).coerceAtLeast(0f))
        val toY = (finger.y + 6.dp.toPx()).coerceIn(0f, (room.height - cardH.toPx() - spread).coerceAtLeast(0f))
        Offset(drag.from.x + (toX - drag.from.x) * t, drag.from.y + (toY - drag.from.y) * t)
    }
    Box(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.size(cardW + step * behind, cardH + step * behind)) {
        for (i in behind downTo 1) {
            Box(
                Modifier.offset(step * i, step * i).size(cardW, cardH)
                    .background(palette.paper.toComposeColor())
                    .border(1.dp, palette.accent.toComposeColor()),
            )
        }
        Box(
            Modifier.size(cardW, cardH)
                .shadow(6.dp * t)
                .background(palette.paper.toComposeColor())
                .border(2.dp, palette.accent.toComposeColor()),
        ) {
            drag.bitmap?.let { Image(it, null, modifier = Modifier.fillMaxSize()) }
            if (drag.pages.size > 1) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp).clip(CircleShape).background(palette.accent.toComposeColor()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${drag.pages.size}", color = palette.onAccent.toComposeColor(), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** How small the carried page shrinks once lifted, and how long the lift takes. */
private const val STACK_SCALE = 0.6f
private const val LIFT_MS = 150

@Composable
private fun PageThumb(
    editor: Editor,
    index: Int,
    page: Page,
    selecting: Boolean,
    settled: Boolean,
    /** Lifted in a drag: the row dims while the pages are carried. */
    carried: Boolean,
    /** The note is read-only: a tap turns to the page and that is all. */
    reading: Boolean,
    rowModifier: Modifier,
    onSharePages: (List<Int>, Boolean) -> Unit,
    onSavePagesAsPdf: (List<Int>) -> Unit,
    onSavePagesAsImages: (List<Int>) -> Unit,
    onInsertPages: (PageInsert, Int) -> Unit,
    onPickCover: () -> Unit,
) {
    val palette = LocalPalette.current
    val current = index == editor.pageIndex
    val selected = editor.isPageSelected(index)
    var menuOpen by remember { mutableStateOf(false) }
    var sizing by remember { mutableStateOf(false) }
    if (sizing) {
        editor.pageSizeChoice(index)?.let { initial ->
            PageSizeDialog(initial, onApply = { sizing = false; editor.resizePages(listOf(index), it) }) { sizing = false }
        } ?: run { sizing = false }
    }
    val thumbW = thumbWidth(editor)
    val bitmap by pageBitmap(editor, page, settled)
    // Reserve the row's height from the aspect ratio so it stays put before the bitmap loads.
    val aspect = editor.pageAspectRatio(page)
    val borderColor = if (selected || current) palette.accent else palette.border
    Column(rowModifier.alpha(if (carried) 0.35f else 1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .width(thumbW)
                .height(thumbW * aspect)
                .border(if (selected || current) 2.dp else 1.dp, borderColor.toComposeColor())
                // Tap navigates (or toggles selection in select mode). Long-presses belong to the
                // panel (see PagesTab), so a drag survives the row scrolling away.
                .clickable { if (selecting) editor.togglePageSelection(index) else editor.goToPage(index) }
                .then(if (reading) Modifier else Modifier.semantics { onLongClick { editor.togglePageSelection(index); true } }),
        ) {
            bitmap?.let { Image(it, contentDescription = stringResource(R.string.page_n, index + 1), modifier = Modifier.fillMaxSize()) }

            if (selected) {
                Box(Modifier.matchParentSize().background(palette.selectionBackground.withAlpha(77).toComposeColor()))
                SelectMark(checked = true, Modifier.align(Alignment.TopStart))
            } else if (selecting) {
                SelectMark(checked = false, Modifier.align(Alignment.TopStart))
            } else if (!reading) {
                // Three-dot menu, on a faint scrim so it reads over any thumbnail.
                Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                    PageMenuButton { menuOpen = true }
                    PageContextMenu(
                        editor, index, page.cover, page.pdfPage != null, menuOpen, { menuOpen = false }, { sizing = true },
                        onSharePages, onSavePagesAsPdf, onSavePagesAsImages, onInsertPages, onPickCover,
                    )
                }
            }
        }
        val captionColor = (if (current || selected) palette.accent else palette.textDim).toComposeColor()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("%02d".format(index + 1), color = captionColor, fontSize = 10.sp)
            if (page.cover) Text(stringResource(R.string.cover), color = captionColor, fontSize = 10.sp)
        }
    }
}

/** The three-dot button on a page's thumbnail. */
@Composable
private fun PageMenuButton(onClick: () -> Unit) {
    val palette = LocalPalette.current
    Tooltip(stringResource(R.string.page_options)) {
        Box(
            Modifier.size(26.dp).clip(CircleShape)
                .background(palette.panel.toComposeColor().copy(alpha = 0.7f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(NnotesIcons.more, stringResource(R.string.page_options), tint = palette.text.toComposeColor(), modifier = Modifier.size(16.dp))
        }
    }
}

/** [page]'s thumbnail as wide as the panel shows it, or null until it is rendered. */
@Composable
private fun pageBitmap(editor: Editor, page: Page, settled: Boolean): State<ImageBitmap?> {
    // Drawn at twice its dp width, in steps of 100 px so a resize redraws now and then, not on every frame.
    val renderPx = kotlin.math.ceil(thumbWidth(editor).value * 2f / 100f).toInt() * 100
    return key(editor.thumbnailVersion) {
        produceState<ImageBitmap?>(editor.cachedPageThumbnail(page), page, editor.contentVersion, editor.pdfThumbTick, settled, renderPx) {
            val cached = editor.cachedPageThumbnail(page)?.takeIf { it.width * 5 >= renderPx * 4 }
            if (cached != null) {
                value = cached
            } else if (settled) {
                // Render only once the panel has stopped moving (see the panel-wide `settled` flag in
                // PagesTab): a scroll keeps `settled` false, so rows swept past never render — the
                // producer relaunches and renders this row when motion settles.
                value = editor.pageThumbnail(page, renderPx)
            }
            // not cached and not settled: leave value as-is (placeholder); relaunch on settle renders it.
        }
    }
}

/** A page's corner mark while pages are being picked: a check on a picked page, an empty ring on the rest. */
@Composable
private fun SelectMark(checked: Boolean, modifier: Modifier) {
    val palette = LocalPalette.current
    val panel = palette.panel.toComposeColor()
    Box(
        modifier
            .padding(4.dp)
            .size(26.dp)
            .clip(CircleShape)
            // A ring of the panel's colour keeps the check clear of the page drawn under it.
            .background(if (checked) panel else Color.Transparent)
            .padding(2.dp)
            .clip(CircleShape)
            .then(
                if (checked) Modifier.background(palette.accent.toComposeColor())
                else Modifier.background(panel.copy(alpha = 0.5f)).border(1.5.dp, palette.text.toComposeColor(), CircleShape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(NnotesIcons.check, stringResource(R.string.selected), tint = palette.onAccent.toComposeColor(), modifier = Modifier.size(14.dp))
    }
}

/** Page sub-pages of the three-dot menu (main / share-format / save-format / rotate). */
private const val MENU_MAIN = 0
private const val MENU_SHARE = 1
private const val MENU_SAVE = 2
private const val MENU_ROTATE = 3
private const val MENU_ORGANIZE = 4

/** The Rotate sub-page: its back row, then a quarter turn either way and a half turn; [onTurn] gets clockwise quarter turns. */
@Composable
private fun RotateRows(onBack: () -> Unit, onTurn: (Int) -> Unit) {
    val palette = LocalPalette.current
    MenuBack(stringResource(R.string.back_rotate), onBack)
    MenuItem(stringResource(R.string.rotate_right), NnotesIcons.rotateRight, onClick = { onTurn(1) })
    MenuItem(stringResource(R.string.rotate_left), NnotesIcons.rotateLeft, onClick = { onTurn(3) })
    MenuItem(stringResource(R.string.rotate_upside_down), NnotesIcons.rotateHalf, onClick = { onTurn(2) })
}

/** What a page's menu can put in after it: another file's pages, a picked image or a photo as a page. */
enum class PageInsert { FILE, IMAGE, PHOTO }

@Composable
private fun PageContextMenu(
    editor: Editor,
    index: Int,
    isCover: Boolean,
    isPdf: Boolean,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPageSize: () -> Unit,
    onSharePages: (List<Int>, Boolean) -> Unit,
    onSavePagesAsPdf: (List<Int>) -> Unit,
    onSavePagesAsImages: (List<Int>) -> Unit,
    onInsertPages: (PageInsert, Int) -> Unit,
    onPickCover: () -> Unit,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var sub by remember { mutableStateOf(MENU_MAIN) }
    LaunchedEffect(expanded) { if (!expanded) sub = MENU_MAIN } // always reopen on the main page
    val one = listOf(index)
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        when (sub) {
            MENU_SHARE, MENU_SAVE -> PageFormatRows(sub == MENU_SHARE, { sub = MENU_MAIN }) { image ->
                val saving = sub == MENU_SAVE
                onDismiss()
                when {
                    saving && image -> onSavePagesAsImages(one)
                    saving -> onSavePagesAsPdf(one)
                    else -> onSharePages(one, !image)
                }
            }
            MENU_ROTATE -> RotateRows({ sub = MENU_MAIN }) { turns -> onDismiss(); editor.rotatePages(one, turns) }
            MENU_ORGANIZE -> {
                MenuBack(stringResource(R.string.menu_organize)) { sub = MENU_MAIN }
                MenuItem(stringResource(R.string.duplicate), NnotesIcons.duplicate, onClick = { onDismiss(); editor.duplicatePages(one) })
                MenuItem(stringResource(R.string.copy), NnotesIcons.copy, onClick = { editor.copyPages(one); onDismiss() })
                MenuItem(stringResource(R.string.cut), NnotesIcons.cut, onClick = { editor.cutPages(one); onDismiss() })
            }
            else -> {
                MenuItem(stringResource(R.string.share_ellipsis), NnotesIcons.share, more = true, onClick = { sub = MENU_SHARE })
                MenuItem(stringResource(R.string.save_as_ellipsis), NnotesIcons.download, more = true, onClick = { sub = MENU_SAVE })
                MenuDivider()
                // The cover is only ever the first page, so only it offers these.
                if (isCover) {
                    MenuItem(stringResource(R.string.change_cover), NnotesIcons.palette, onClick = { onDismiss(); onPickCover() })
                } else if (index == 0) {
                    MenuItem(stringResource(R.string.add_cover_ellipsis), NnotesIcons.palette, onClick = { onDismiss(); onPickCover() })
                }
                // The ways to add a page open beside this row, so the menu stays short.
                var addOpen by remember { mutableStateOf(false) }
                var row by remember { mutableStateOf(IntSize.Zero) }
                Box(Modifier.onSizeChanged { row = it }) {
                    MenuItem(stringResource(R.string.add_ellipsis), NnotesIcons.plus, more = true, onClick = { addOpen = true })
                    val side = with(LocalDensity.current) { DpOffset(row.width.toDp(), -row.height.toDp()) }
                    CompositionLocalProvider(LocalMenuOffset provides side) {
                        DropdownMenu(expanded = addOpen, onDismissRequest = { addOpen = false }) {
                            AddPageItems(editor, index, onInsertPages) { addOpen = false; onDismiss() }
                        }
                    }
                }
                if (editor.canPastePages) {
                    MenuItem(stringResource(R.string.paste), NnotesIcons.paste, onClick = { scope.launch { editor.pastePagesAfter(index) }; onDismiss() })
                }
                MenuItem(stringResource(R.string.menu_organize), NnotesIcons.moveToFolder, more = true, onClick = { sub = MENU_ORGANIZE })
                MenuItem(stringResource(R.string.rotate_ellipsis), NnotesIcons.rotateRight, more = true, onClick = { sub = MENU_ROTATE })
                MenuItem(stringResource(R.string.page_size_ellipsis), NnotesIcons.pageSize, enabled = !isPdf, onClick = { onDismiss(); onPageSize() })
                MenuDivider()
                if (isCover) MenuItem(stringResource(R.string.remove_cover), NnotesIcons.trash, danger = true, onClick = { editor.removeCover(); onDismiss() })
                MenuItem(stringResource(R.string.erase_page), NnotesIcons.eraser, danger = true, onClick = { editor.erasePages(one); onDismiss() })
                MenuItem(deletePagesLabel(editor), NnotesIcons.trash, danger = true, onClick = { editor.deletePages(one); onDismiss() })
            }
        }
    }
}

/** What the menus call deleting a page: "Move to trash" while the note's trash is on. */
@Composable
private fun deletePagesLabel(editor: Editor): String {
    editor.prefsVersion
    return stringResource(if (editor.preferences.pageTrashDays == 0) R.string.delete else R.string.move_to_trash)
}

/** The ways to put a page in after [index]: blank, from a file, from an image or from a photo. */
@Composable
private fun AddPageItems(editor: Editor, index: Int, onInsertPages: (PageInsert, Int) -> Unit, onDone: () -> Unit) {
    val palette = LocalPalette.current
    fun menuIcon(icon: ImageVector) = @Composable { Icon(icon, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp)) }
    DropdownMenuItem(text = { Text(stringResource(R.string.add_page)) }, leadingIcon = menuIcon(NnotesIcons.plus), onClick = { editor.insertPageAfter(index); onDone() })
    // The other style than the note's New page style setting gives, one page at a time.
    if (editor.newPageCopiesStyle) {
        DropdownMenuItem(text = { Text(stringResource(R.string.add_page_note_style)) }, leadingIcon = menuIcon(NnotesIcons.palette), onClick = { editor.insertPageAfter(index, copyStyle = false); onDone() })
    } else {
        DropdownMenuItem(text = { Text(stringResource(R.string.add_page_same_style)) }, leadingIcon = menuIcon(NnotesIcons.duplicate), onClick = { editor.insertPageAfter(index, copyStyle = true); onDone() })
    }
    DropdownMenuItem(text = { Text(stringResource(R.string.insert_from_file)) }, leadingIcon = menuIcon(NnotesIcons.exportDoc), onClick = { onInsertPages(PageInsert.FILE, index + 1); onDone() })
    DropdownMenuItem(text = { Text(stringResource(R.string.add_image_page)) }, leadingIcon = menuIcon(NnotesIcons.image), onClick = { onInsertPages(PageInsert.IMAGE, index + 1); onDone() })
    DropdownMenuItem(text = { Text(stringResource(R.string.add_photo_page)) }, leadingIcon = menuIcon(NnotesIcons.camera), onClick = { onInsertPages(PageInsert.PHOTO, index + 1); onDone() })
}

/** The + under the last page: the same ways to add a page, at the end of the note. */
@Composable
private fun AddPageButton(editor: Editor, last: Int, onInsertPages: (PageInsert, Int) -> Unit) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .width(thumbWidth(editor))
                .height(ADD_ROW_H)
                .clip(MaterialTheme.shapes.extraSmall)
                .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.extraSmall)
                .clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(NnotesIcons.plus, stringResource(R.string.add_page), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            AddPageItems(editor, last, onInsertPages) { open = false }
        }
    }
}

/** Extract or Move to new note: the name the new note gets, the note's own with which pages suggested, then the pages go into it. */
@Composable
private fun ExtractDialog(editor: Editor, indices: List<Int>, move: Boolean, onDismiss: () -> Unit) {
    val suggested = remember(indices) { editor.extractName(indices) }
    var name by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(suggested, androidx.compose.ui.text.TextRange(0, suggested.length))) }
    val extract = { if (name.text.isNotBlank()) { onDismiss(); editor.extractPages(indices, name.text.trim(), move) } }
    SheetDialog(
        title = stringResource(if (move) R.string.move_to_new_note_title else R.string.extract_to_new_note_title),
        onDismiss = onDismiss,
        foot = {
            ConfirmButtons(stringResource(if (move) R.string.move else R.string.extract), onDismiss, enabled = name.text.isNotBlank(), onConfirm = extract)
        },
    ) {
        DialogField(name, { name = it }, label = stringResource(R.string.new_note_name), autoFocus = true, onDone = extract, onEscape = onDismiss)
    }
}

/** A Share or Save as sub-page: its back row, then Image (PNG) and PDF; [onPick] says which. */
@Composable
private fun PageFormatRows(share: Boolean, onBack: () -> Unit, onPick: (image: Boolean) -> Unit) {
    val palette = LocalPalette.current
    MenuBack(stringResource(if (share) R.string.back_share_as else R.string.back_save_as), onBack)
    MenuItem(stringResource(R.string.image_png), NnotesIcons.image, onClick = { onPick(true) })
    MenuItem("PDF", NnotesIcons.pdfFile, onClick = { onPick(false) })
}

/**
 * The bar floating over the panel's foot while pages are multi-selected: Select all, Copy and
 * Delete, and a three-dot menu with the rest. A tap anywhere but the pages and this bar lets the
 * selection go.
 */
@Composable
private fun PageSelectionBar(
    editor: Editor,
    onSharePages: (List<Int>, Boolean) -> Unit,
    onSavePagesAsPdf: (List<Int>) -> Unit,
    onSavePagesAsImages: (List<Int>) -> Unit,
    modifier: Modifier = Modifier,
) = PanelSelectionBar(editor.pageSelectionCount, { editor.clearPageSelection() }, modifier) { spare ->
    if (!editor.allPagesSelected) BarAction(NnotesIcons.selectAll, stringResource(R.string.select_all)) { editor.selectAllPages() }
    else BarAction(NnotesIcons.deselectAll, stringResource(R.string.deselect_all)) { editor.clearPageSelection() }
    if (spare >= 2) BarAction(NnotesIcons.copy, stringResource(R.string.copy)) { editor.copyPages(editor.selectedPageIndices()) }
    if (spare >= 1) BarAction(NnotesIcons.trash, deletePagesLabel(editor), tint = LocalPalette.current.danger) { editor.deletePages(editor.selectedPageIndices()) }
    PageSelectionMore(editor, onSharePages, onSavePagesAsPdf, onSavePagesAsImages)
}

/** A selection bar at the panel's foot: how many are picked, a way out, and [actions], told how many of them fit past the first two. */
@Composable
private fun PanelSelectionBar(count: Int, onClear: () -> Unit, modifier: Modifier, actions: @Composable RowScope.(spare: Int) -> Unit) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.large
    // The bar sits at the panel's foot, so its tips open upward.
    CompositionLocalProvider(LocalTipSide provides TipSide.ABOVE) { BoxWithConstraints(modifier) {
        // Close, the count and two actions always fit; a thin panel drops the rest (the pages' stay in their three-dot menu).
        // shortcut: the count's width is a guess of four digits, measure it if counts grow longer.
        val spare = ((maxWidth - 180.dp) / 36.dp).toInt()
        Row(
            Modifier
                .padding(8.dp)
                .fillMaxWidth()
                .height(52.dp)
                .shadow(6.dp, shape)
                .clip(shape)
                .background(palette.surface.toComposeColor())
                // Holds taps between the buttons, which would otherwise reach the pages under the bar and end the selection.
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Tooltip(stringResource(R.string.clear_selection)) {
                IconButton(onClick = onClear, modifier = Modifier.size(40.dp)) {
                    Icon(NnotesIcons.close, stringResource(R.string.clear_selection), tint = palette.text.toComposeColor(), modifier = Modifier.size(18.dp))
                }
            }
            Text("$count", color = palette.text.toComposeColor(), fontSize = 15.sp, fontWeight = FontWeight.Medium, style = tabular())
            Spacer(Modifier.weight(1f))
            actions(spare)
        }
    } }
}

/** The current text style with figures of one width, so counts and page numbers line up. */
@Composable
internal fun tabular(): TextStyle = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

/** The selection bar's three-dot menu: everything else that can be done to the selected pages. */
@Composable
private fun PageSelectionMore(
    editor: Editor,
    onSharePages: (List<Int>, Boolean) -> Unit,
    onSavePagesAsPdf: (List<Int>) -> Unit,
    onSavePagesAsImages: (List<Int>) -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    var sub by remember { mutableStateOf(MENU_MAIN) }
    var sizing by remember { mutableStateOf<com.neddy.nnotes.core.model.PageSizeChoice?>(null) }
    var extracting by remember { mutableStateOf<Pair<List<Int>, Boolean>?>(null) }
    LaunchedEffect(open) { if (!open) sub = MENU_MAIN }
    extracting?.let { (picked, move) -> ExtractDialog(editor, picked, move) { extracting = null } }
    fun close() { open = false }
    sizing?.let { initial ->
        PageSizeDialog(initial, onApply = { sizing = null; editor.resizePages(editor.selectedPageIndices(), it) }) { sizing = null }
    }
    Box {
        BarAction(NnotesIcons.more, stringResource(R.string.more)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { close() }) {
            when (sub) {
                MENU_ROTATE -> RotateRows({ sub = MENU_MAIN }) { turns -> close(); editor.rotatePages(editor.selectedPageIndices(), turns) }
                MENU_SHARE, MENU_SAVE -> PageFormatRows(sub == MENU_SHARE, { sub = MENU_MAIN }) { image ->
                    val picked = editor.selectedPageIndices()
                    val saving = sub == MENU_SAVE
                    close()
                    when {
                        saving && image -> onSavePagesAsImages(picked)
                        saving -> onSavePagesAsPdf(picked)
                        else -> onSharePages(picked, !image)
                    }
                }
                MENU_ORGANIZE -> {
                    MenuBack(stringResource(R.string.menu_organize)) { sub = MENU_MAIN }
                    MenuItem(stringResource(R.string.copy), NnotesIcons.copy, onClick = { close(); editor.copyPages(editor.selectedPageIndices()) })
                    MenuItem(stringResource(R.string.cut), NnotesIcons.cut, onClick = { close(); editor.cutPages(editor.selectedPageIndices()) })
                    MenuItem(stringResource(R.string.duplicate), NnotesIcons.duplicate, onClick = { close(); editor.duplicatePages(editor.selectedPageIndices()) })
                    MenuItem(stringResource(R.string.extract_to_new_note), NnotesIcons.extract, onClick = {
                        close()
                        extracting = editor.selectedPageIndices() to false
                    })
                    MenuItem(stringResource(R.string.move_to_new_note), NnotesIcons.moveToFolder, onClick = {
                        close()
                        extracting = editor.selectedPageIndices() to true
                    })
                }
                else -> {
                    MenuItem(stringResource(R.string.share_ellipsis), NnotesIcons.share, more = true, onClick = { sub = MENU_SHARE })
                    MenuItem(stringResource(R.string.save_as_ellipsis), NnotesIcons.download, more = true, onClick = { sub = MENU_SAVE })
                    MenuDivider()
                    if (!editor.allPagesSelected) MenuItem(stringResource(R.string.select_all), NnotesIcons.selectAll, onClick = { close(); editor.selectAllPages() })
                    else MenuItem(stringResource(R.string.deselect_all), NnotesIcons.deselectAll, onClick = { close(); editor.clearPageSelection() })
                    MenuItem(stringResource(R.string.menu_organize), NnotesIcons.moveToFolder, more = true, onClick = { sub = MENU_ORGANIZE })
                    MenuItem(stringResource(R.string.rotate_ellipsis), NnotesIcons.rotateRight, more = true, onClick = { sub = MENU_ROTATE })
                    val plain = editor.selectedPagesInOrder().firstOrNull { it.pdfPage == null }
                    MenuItem(stringResource(R.string.page_size_ellipsis), NnotesIcons.pageSize, enabled = plain != null, onClick = {
                        close()
                        sizing = plain?.let { editor.pageSizeChoice(editor.pageIndexOf(it)) }
                    })
                    MenuDivider()
                    MenuItem(stringResource(R.string.erase), NnotesIcons.eraser, danger = true, onClick = { close(); editor.erasePages(editor.selectedPageIndices()) })
                    MenuItem(deletePagesLabel(editor), NnotesIcons.trash, danger = true, onClick = { close(); editor.deletePages(editor.selectedPageIndices()) })
                }
            }
        }
    }
}

@Composable
private fun BarAction(icon: ImageVector, desc: String, tint: Rgba = LocalPalette.current.textDim, onClick: () -> Unit) {
    Tooltip(desc) {
        IconButton(onClick = onClick, modifier = Modifier.size(34.dp, 40.dp)) {
            Icon(icon, desc, tint = tint.toComposeColor(), modifier = Modifier.size(19.dp))
        }
    }
}

private class ScrollbarMetrics(
    val viewport: Float,
    val contentHeight: Float,
    val fraction: Float,
    val rows: RowExtents,
)

/**
 * A draggable scrollbar for [listState], shown only while the list overflows. Square thumb
 * (no rounded corners) that turns the accent colour while pressed/dragged. Row heights come from
 * [thumbHeights], not an average of the visible rows: that average shifts as rows of another
 * height scroll in, which made a drag jump back and forth.
 */
@Composable
private fun VerticalScrollbar(listState: LazyListState, thumbHeights: IntArray, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val gapPx = with(density) { ROW_GAP.roundToPx() }
    val addRowPx = with(density) { ADD_ROW_H.roundToPx() }
    val heights by rememberUpdatedState(thumbHeights)
    val minThumbPx = with(density) { 28.dp.toPx() }
    var dragging by remember { mutableStateOf(false) }

    val metrics = remember(listState, density) {
        derivedStateOf {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            val total = info.totalItemsCount
            val viewport = info.viewportSize.height.toFloat()
            if (total == 0 || visible.isEmpty() || viewport <= 0f) return@derivedStateOf null
            val pageRow = visible.firstOrNull { it.index < heights.size } ?: return@derivedStateOf null
            val caption = pageRow.size - heights[pageRow.index]
            val rows = RowExtents(IntArray(total) { if (it < heights.size) heights[it] + caption else addRowPx }, gapPx)
            val contentHeight = (rows.total + info.afterContentPadding).toFloat()
            if (contentHeight <= viewport) return@derivedStateOf null // everything fits: no scrollbar
            val scrolled = rows.top(listState.firstVisibleItemIndex) + listState.firstVisibleItemScrollOffset
            ScrollbarMetrics(viewport, contentHeight, (scrolled / (contentHeight - viewport)).coerceIn(0f, 1f), rows)
        }
    }

    val thumbColor = (if (dragging) palette.accent else palette.textDim).toComposeColor()
    Box(
        modifier
            .fillMaxHeight()
            .width(8.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (metrics.value == null) return@awaitEachGesture // nothing to scroll
                    down.consume()
                    dragging = true
                    var lastY = down.position.y
                    // Track the thumb position locally (seeded from the current scroll) and accumulate
                    // drag deltas, so rapid moves don't fight the derived state's recomposition lag.
                    var frac = metrics.value?.fraction ?: 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) break
                        val dy = change.position.y - lastY
                        lastY = change.position.y
                        val m = metrics.value
                        if (dy != 0f && m != null) {
                            val track = size.height.toFloat()
                            val thumb = (m.viewport / m.contentHeight * track).coerceAtLeast(minThumbPx)
                            val travel = track - thumb
                            if (travel > 0f) {
                                // Map the thumb's new track position to an absolute page index + offset
                                // and jump straight there. scrollBy(dy * factor) instead made
                                // LazyColumn measure/compose *every* page it scrolled past on the UI
                                // thread — pegging it for a 497-page PDF. requestScrollToItem jumps directly
                                // to the destination and only composes the landing window, once a
                                // frame however many moves came in.
                                frac = (frac + dy / travel).coerceIn(0f, 1f)
                                val (index, offset) = m.rows.at((frac * (m.contentHeight - m.viewport)).roundToInt())
                                listState.requestScrollToItem(index, offset)
                            }
                            change.consume()
                        }
                    }
                    dragging = false
                }
            }
            .drawBehind {
                val m = metrics.value ?: return@drawBehind
                val thumb = (m.viewport / m.contentHeight * size.height).coerceAtLeast(minThumbPx)
                drawRect(
                    color = thumbColor,
                    topLeft = Offset(0f, (size.height - thumb) * m.fraction),
                    size = Size(size.width, thumb),
                )
            },
    )
}

@Composable
private fun ContentsTab(editor: Editor) {
    val palette = LocalPalette.current
    // tocVersion bumps when the off-thread outline parse lands (and to empty on document swap).
    val version = editor.tocVersion
    val entries = remember(version) { editor.tableOfContents }
    if (entries.isEmpty()) {
        EmptyHint(stringResource(R.string.no_contents))
        return
    }
    val targets = remember(version, editor.contentVersion) { editor.tocTargets() }
    val folded = editor.tocFolded
    val rows = remember(entries, folded) { shownToc(entries, folded) }
    // The entry being read: the one leading furthest on without passing the current page, the deepest of a tie.
    val here = editor.pageIndex
    val reading = remember(targets, here) {
        var best = -1
        for (i in targets.indices) if (targets[i] in 0..here && (best < 0 || targets[i] >= targets[best])) best = i
        best
    }
    // Folded away, it shows on the row that holds it: the last open one before it.
    val marked = remember(rows, reading) { if (reading < 0) -1 else rows.indexOfLast { it.index <= reading } }
    val listState = rememberLazyListState()
    LaunchedEffect(entries) { if (marked > 0) listState.scrollToItem((marked - 3).coerceAtLeast(0)) }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
    ) {
        itemsIndexed(rows, key = { _, r -> r.index }) { i, r ->
            TocLine(editor, r, targets[r.index], marked = i == marked, folded = r.index in folded, first = i == 0)
        }
    }
}

/** An outline entry the Contents tab shows: its [index] among the entries, and whether entries nest under it. */
private class TocRow(val index: Int, val entry: com.neddy.nnotes.platform.PdfOutlineEntry, val parent: Boolean)

/** The entries not hidden under a folded one. */
private fun shownToc(entries: List<com.neddy.nnotes.platform.PdfOutlineEntry>, folded: Set<Int>): List<TocRow> {
    val rows = ArrayList<TocRow>()
    var shut = Int.MAX_VALUE
    for (i in entries.indices) {
        val e = entries[i]
        if (e.level > shut) continue
        shut = Int.MAX_VALUE
        val parent = (entries.getOrNull(i + 1)?.level ?: -1) > e.level
        rows += TocRow(i, e, parent)
        if (parent && i in folded) shut = e.level
    }
    return rows
}

/** How far each level indents, the deepest one indented, and where the first level's guide runs. */
private val TOC_STEP = 14.dp
private const val TOC_MAX_DEPTH = 5
private val TOC_GUIDE = 18.dp

/** One outline row: a fold chevron when entries nest under it, the title, and the page it opens ([target], or -1 for none). */
@Composable
private fun TocLine(editor: Editor, row: TocRow, target: Int, marked: Boolean, folded: Boolean, first: Boolean) {
    val palette = LocalPalette.current
    val depth = row.entry.level.coerceIn(0, TOC_MAX_DEPTH)
    val guide = palette.border.toComposeColor()
    val ink = when {
        marked -> palette.selectionForeground
        target < 0 -> palette.materialColors.outline
        depth >= 2 -> palette.textDim
        else -> palette.text
    }.toComposeColor()
    Row(
        Modifier
            // A gap before each top-level entry keeps the chapters apart.
            .padding(top = if (depth == 0 && !first) 6.dp else 0.dp)
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (marked) palette.selectionBackground.toComposeColor() else Color.Transparent)
            .drawBehind {
                for (a in 0 until depth) {
                    val x = (TOC_GUIDE + TOC_STEP * a).toPx()
                    drawLine(guide, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                }
            }
            .then(if (target >= 0) Modifier.clickable { editor.goToPage(target) } else Modifier)
            .padding(start = 4.dp + TOC_STEP * depth, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp, 36.dp)
                .then(
                    if (!row.parent) Modifier
                    else Modifier.clickable(role = Role.Button) {
                        editor.tocFolded = if (folded) editor.tocFolded - row.index else editor.tocFolded + row.index
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (row.parent) {
                Icon(
                    if (folded) NnotesIcons.chevronRight else NnotesIcons.chevronDown,
                    stringResource(if (folded) R.string.expand_entry else R.string.collapse_entry),
                    tint = (if (marked) palette.selectionForeground else palette.textDim).toComposeColor(),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            row.entry.title,
            color = ink,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = if (depth == 0) FontWeight.Medium else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = 9.dp),
        )
        if (target >= 0) {
            Text(
                "${target + 1}",
                color = (if (marked) palette.selectionForeground else palette.textDim).toComposeColor(),
                fontSize = 12.sp,
                style = tabular(),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun BookmarksTab(editor: Editor) {
    val palette = LocalPalette.current
    var showAdd by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<com.neddy.nnotes.core.model.Bookmark?>(null) }
    // Read the version so the list recomposes on add/remove.
    val version = editor.bookmarkVersion
    val bookmarks = remember(version) { editor.bookmarks }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)
                .fillMaxWidth()
                .height(44.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(palette.selectionBackground.toComposeColor())
                .clickable(role = Role.Button) { showAdd = true },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(NnotesIcons.plus, null, tint = palette.selectionForeground.toComposeColor(), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.add_bookmark), color = palette.selectionForeground.toComposeColor(), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        if (bookmarks.isEmpty()) {
            EmptyHint(stringResource(R.string.no_bookmarks))
        } else {
            LazyColumn(Modifier.fillMaxWidth()) {
                itemsIndexed(bookmarks) { i, bm ->
                    if (i > 0) Box(Modifier.padding(start = 44.dp, end = 8.dp).fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
                    BookmarkRow(editor, bm, here = bm.page == editor.pageIndex) { renaming = bm }
                }
            }
        }
    }

    renaming?.let { mark ->
        var label by remember(mark) { mutableStateOf(mark.label) }
        val rename = { if (label.isNotBlank()) { editor.renameBookmark(mark, label); renaming = null } }
        SheetDialog(
            title = stringResource(R.string.rename_bookmark),
            onDismiss = { renaming = null },
            foot = { ConfirmButtons(stringResource(R.string.rename), { renaming = null }, enabled = label.isNotBlank(), onConfirm = rename) },
        ) {
            DialogField(label, { label = it }, onDone = rename)
        }
    }

    if (showAdd) {
        val defaultLabel = stringResource(R.string.page_n, editor.pageIndex + 1)
        var label by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(defaultLabel, androidx.compose.ui.text.TextRange(0, defaultLabel.length))) }
        val add = { editor.addBookmark(label.text.ifBlank { defaultLabel }); showAdd = false }
        SheetDialog(
            title = stringResource(R.string.add_bookmark),
            onDismiss = { showAdd = false },
            foot = { ConfirmButtons(stringResource(R.string.add), { showAdd = false }, onConfirm = add) },
        ) {
            DialogField(label, { label = it }, autoFocus = true, onDone = add, onEscape = { showAdd = false })
        }
    }
}

/** The note's trash: its deleted pages, the last deleted first, to restore or delete for good. A read-only note only shows them. */
@Composable
private fun PageTrashTab(editor: Editor) {
    val palette = LocalPalette.current
    val days = remember(editor.prefsVersion) { editor.preferences.pageTrashDays }
    val pages = remember(editor.contentVersion) { editor.deletedPages() }
    val now = remember(pages) { System.currentTimeMillis() }
    val reading = editor.readOnly
    val listState = rememberLazyListState()
    val picked = remember { mutableStateListOf<DeletedPage>() }
    LaunchedEffect(pages, reading) { picked.retainAll { !reading && it in pages } }
    var confirming by remember { mutableStateOf<List<DeletedPage>?>(null) }
    fun toggle(page: DeletedPage) { if (!picked.remove(page)) picked.add(page) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp)) {
                Text(
                    when (days) {
                        0 -> stringResource(R.string.trash_off_hint)
                        Preferences.TRASH_FOREVER -> stringResource(R.string.trash_forever_hint)
                        else -> pluralStringResource(R.plurals.trash_deleted_after, days, days)
                    },
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                )
                if (!reading && pages.isNotEmpty()) TextLink(stringResource(R.string.empty_trash)) { confirming = pages }
            }
            if (pages.isEmpty()) EmptyHint(stringResource(R.string.trash_empty))
            Box(Modifier.weight(1f)) {
                LazyColumn(
                    Modifier.fillMaxSize().padding(LIST_PAD),
                    state = listState,
                    contentPadding = PaddingValues(bottom = if (picked.isNotEmpty()) SELECTION_BAR_ROOM else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(ROW_GAP),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    items(pages, key = { it.page.uid }) { deleted ->
                        DeletedPageThumb(
                            editor, deleted, now, days, settled = !listState.isScrollInProgress, reading,
                            selecting = picked.isNotEmpty(), selected = deleted in picked, onToggle = { toggle(deleted) },
                            onRestore = { editor.restoreDeletedPages(listOf(deleted)) }, onDelete = { confirming = listOf(deleted) },
                        )
                    }
                }
                val density = LocalDensity.current
                val thumbW = thumbWidth(editor)
                val thumbHeights = remember(pages, editor.viewSettings.rotation, thumbW, density) {
                    with(density) { IntArray(pages.size) { (thumbW * editor.pageAspectRatio(pages[it].page)).roundToPx() } }
                }
                VerticalScrollbar(listState, thumbHeights, Modifier.align(Alignment.CenterEnd))
            }
        }
        if (picked.isNotEmpty()) {
            PanelSelectionBar(picked.size, { picked.clear() }, Modifier.align(Alignment.BottomCenter)) { spare ->
                if (spare >= 1 && picked.size < pages.size) {
                    BarAction(NnotesIcons.selectAll, stringResource(R.string.select_all)) { picked.clear(); picked.addAll(pages) }
                }
                BarAction(NnotesIcons.restore, stringResource(R.string.restore)) { editor.restoreDeletedPages(picked.toList()) }
                BarAction(NnotesIcons.trash, stringResource(R.string.delete_permanently), tint = palette.danger) { confirming = picked.toList() }
            }
        }
    }
    confirming?.let { targets ->
        val all = targets.size == pages.size
        SheetDialog(
            title = stringResource(R.string.delete_permanently_confirm),
            onDismiss = { confirming = null },
            foot = {
                ConfirmButtons(stringResource(if (all) R.string.empty_trash else R.string.delete), { confirming = null }, ButtonKind.DESTROY) {
                    confirming = null
                    editor.deletePagesForGood(targets)
                }
            },
        )
    }
}

/** One page in the note's trash: its thumbnail, when it was deleted and how long it has left. */
@Composable
private fun DeletedPageThumb(
    editor: Editor,
    deleted: DeletedPage,
    now: Long,
    days: Int,
    settled: Boolean,
    reading: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalPalette.current
    val page = deleted.page
    val thumbW = thumbWidth(editor)
    val bitmap by pageBitmap(editor, page, settled)
    var menuOpen by remember { mutableStateOf(false) }
    val left = trashDaysLeft(deleted.at, now, days)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .width(thumbW)
                .height(thumbW * editor.pageAspectRatio(page))
                .border(if (selected) 2.dp else 1.dp, (if (selected) palette.accent else palette.border).toComposeColor())
                .then(if (reading) Modifier else Modifier.combinedClickable(onLongClick = onToggle) { if (selecting) onToggle() else menuOpen = true }),
        ) {
            bitmap?.let { Image(it, contentDescription = stringResource(R.string.page_n, deleted.index + 1), modifier = Modifier.fillMaxSize()) }
            if (selected) Box(Modifier.matchParentSize().background(palette.selectionBackground.withAlpha(77).toComposeColor()))
            if (selecting) {
                SelectMark(checked = selected, Modifier.align(Alignment.TopStart))
            } else if (!reading) {
                Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                    PageMenuButton { menuOpen = true }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        MenuItem(stringResource(R.string.restore), NnotesIcons.restore, onClick = { menuOpen = false; onRestore() })
                        MenuItem(stringResource(R.string.delete_permanently), NnotesIcons.trash, danger = true, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val clock24 = is24Hour(LocalContext.current, editor.preferences.clock)
            Text(
                formatWhen(rememberExplorerWords(), deleted.at, now, "day", true, clock24, java.time.ZoneId.systemDefault()),
                color = palette.textDim.toComposeColor(), fontSize = 10.sp,
            )
            if (left != null) {
                Text(
                    if (left == 0) stringResource(R.string.today) else pluralStringResource(R.plurals.days_count, left, left),
                    color = (if (left <= 3) palette.danger else palette.textDim).toComposeColor(), fontSize = 10.sp,
                )
            }
        }
    }
}

/** Every text markup in the note, page by page: the marked text, its note when it has one, and its page. */
@Composable
private fun AnnotationsTab(editor: Editor) {
    val palette = LocalPalette.current
    val marks = remember(editor.contentVersion) {
        editor.pagesSnapshot().flatMapIndexed { i, page -> page.markups.map { i to it } }
    }
    if (marks.isEmpty()) {
        EmptyHint(stringResource(R.string.no_annotations))
        return
    }
    LazyColumn(Modifier.fillMaxWidth()) {
        // Keyed by place: a copied page carries its markups with their ids, so an id can show twice.
        itemsIndexed(marks) { i, (page, mark) ->
            if (i > 0) Box(Modifier.padding(start = 26.dp, end = 8.dp).fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
            AnnotationRow(mark, page, here = page == editor.pageIndex) { editor.goToPage(page) }
        }
    }
}

/** One markup: a bar in its colour, the text it marks, its note, and its page. */
@Composable
private fun AnnotationRow(mark: com.neddy.nnotes.core.model.TextMarkup, page: Int, here: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = onClick).padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(mark.color.toComposeColor()))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                mark.text.replace('\n', ' ').trim(),
                color = palette.textDim.toComposeColor(),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            mark.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    note,
                    color = palette.text.toComposeColor(),
                    fontSize = 13.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Text(
            "${page + 1}",
            color = if (here) accent else palette.textDim.toComposeColor(),
            fontSize = 12.sp,
            style = tabular(),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** One bookmark: its ribbon, filled when it marks the page in view, its label and page, and its menu. */
@Composable
private fun BookmarkRow(editor: Editor, mark: com.neddy.nnotes.core.model.Bookmark, here: Boolean, onRename: () -> Unit) {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    Row(
        Modifier.fillMaxWidth().height(48.dp).clickable { editor.goToPage(mark.page) }.padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (here) NnotesIcons.bookmarkFilled else NnotesIcons.bookmark, null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            mark.label,
            color = if (here) accent else palette.text.toComposeColor(),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "${mark.page + 1}",
            color = if (here) accent else palette.textDim.toComposeColor(),
            fontSize = 12.sp,
            style = tabular(),
            modifier = Modifier.padding(start = 8.dp),
        )
        BookmarkMenu(editor, mark, onRename)
    }
}

/** A bookmark row's three-dot menu: Rename and Delete. */
@Composable
private fun BookmarkMenu(editor: Editor, mark: com.neddy.nnotes.core.model.Bookmark, onRename: () -> Unit) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        Tooltip(stringResource(R.string.bookmark_options)) {
            IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
                Icon(NnotesIcons.more, stringResource(R.string.bookmark_options), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem(stringResource(R.string.rename), NnotesIcons.edit, onClick = { open = false; onRename() })
            MenuItem(stringResource(R.string.delete), NnotesIcons.trash, danger = true, onClick = { open = false; editor.removeBookmark(mark) })
        }
    }
}

@Composable
internal fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(text, color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp)
    }
}
