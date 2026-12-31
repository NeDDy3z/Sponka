package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.neddy.nnotes.R
import com.neddy.nnotes.core.util.DocumentKind
import com.neddy.nnotes.settings.OpenTab
import com.neddy.nnotes.settings.Preferences
import com.neddy.nnotes.settings.TAB_FULL_NAME
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ColumnScope
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt

internal val STRIP_HEIGHT = 38.dp

/** Whether the strip shows over the open note: with two or more tabs unless hidden, with one only when asked for. */
internal fun stripShown(editor: Editor): Boolean = editor.active.noteOpen && tabsShown(editor)

/** What the gear's tabs tile turns: Show tabs over a single tab, Hide tabs over several. */
internal fun tabsShown(editor: Editor): Boolean =
    if (editor.openTabs.size >= 2) !editor.tray.tabsHidden else editor.tray.singleTabShown
private val TAB_MIN = 120.dp
private val TAB_MAX = 220.dp

/** The tabs as the strip lays them out: a split tab's two halves are one slot, any other tab a slot of its own. */
private fun slots(tabs: List<OpenTab>): List<IntRange> = buildList {
    var i = 0
    while (i < tabs.size) {
        val size = if (tabs[i].pair != null && i + 1 < tabs.size) 2 else 1
        add(i until i + size)
        i += size
    }
}

/** Where slot [from], dropped at slot [to] among the others, lands in the tab list without it. */
private fun landing(slots: List<IntRange>, from: Int, to: Int): Int =
    slots.filterIndexed { i, _ -> i != from }.take(to).sumOf { it.count() }

/** The tab the [active] one opens beside: the latest in [history] (uris, oldest first), else the next one along.
 * Never one already in a split or on screen. */
internal fun splitPartner(tabs: List<OpenTab>, active: Int, onScreen: Set<Int>, history: List<String>): OpenTab? {
    val free = slots(tabs).filter { it.count() == 1 }.map { it.first }.filter { it != active && it !in onScreen }
    if (free.isEmpty()) return null
    history.asReversed().firstNotNullOfOrNull { uri -> free.firstOrNull { tabs[it].uri == uri } }?.let { return tabs[it] }
    return tabs[free.firstOrNull { it > active } ?: free.first()]
}

/** A tab carried off the strip over the note, to open it beside the one there. [at] is the finger, in root coordinates. */
internal class TabDropOut {
    var tab by mutableStateOf<OpenTab?>(null)
    var at by mutableStateOf(Offset.Zero)
    var area = Rect.Zero
    var sideBySide = true

    /** The first pane's share of the note area: the split's divider, or half while there is no split. */
    var ratio = 0.5f

    /** Whether the finger is over the first pane (left or top), or null while it is off the note. */
    fun firstHalf(): Boolean? = when {
        !area.contains(at) -> null
        sideBySide -> at.x < area.left + area.width * ratio
        else -> at.y < area.top + area.height * ratio
    }
}

/** Lights the half of the note a carried tab would open in. Draws nothing and takes no touches otherwise. */
@Composable
internal fun TabDropZones(drop: TabDropOut, sideBySide: Boolean, ratio: Float) {
    drop.sideBySide = sideBySide
    drop.ratio = ratio
    Box(Modifier.fillMaxSize().onGloballyPositioned { drop.area = it.boundsInRoot() }) {
        val tab = drop.tab
        val first = drop.firstHalf()
        if (tab != null && first != null) {
            val palette = LocalPalette.current
            val accent = palette.accent.toComposeColor()
            val shape = MaterialTheme.shapes.large
            val share = if (first) ratio else 1f - ratio
            val half = if (sideBySide) Modifier.fillMaxHeight().fillMaxWidth(share) else Modifier.fillMaxWidth().fillMaxHeight(share)
            val corner = when { first -> Alignment.TopStart; sideBySide -> Alignment.TopEnd; else -> Alignment.BottomStart }
            Box(
                half.align(corner).padding(8.dp).clip(shape).background(accent.copy(alpha = 0.16f)).border(2.dp, accent, shape),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier.clip(MaterialTheme.shapes.medium).background(panelColors().sheet).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(kindIcon(tab.name), contentDescription = null, tint = tab.color?.toComposeColor() ?: accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.tab_drop_open_here, DocumentKind.stripSuffix(tab.name)), color = palette.text.toComposeColor(), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Browser-style tabs: the [shown] tab is cut from the surface below, the rest sit dim. A split is one tab.
 * [onScreen] lists the open documents, matched by [same]. A long press lets a tab be moved. */
@Composable
internal fun TabStrip(
    tabs: List<OpenTab>,
    shown: String?,
    onScreen: List<String>,
    same: (String, String) -> Boolean,
    onSelect: (OpenTab) -> Unit,
    onClose: (OpenTab) -> Unit,
    onMove: (OpenTab, Int) -> Unit,
    onMoveFirst: (OpenTab) -> Unit,
    onSplit: (OpenTab) -> Unit,
    onSplitSelf: (() -> Unit)?,
    onSwap: (OpenTab) -> Unit,
    onUnsplit: (OpenTab) -> Unit,
    onCloseSplit: (() -> Unit)?,
    onColor: (OpenTab, com.neddy.nnotes.core.model.Rgba?) -> Unit,
    onCloseOthers: () -> Unit,
    onOpenNote: () -> Unit,
    onCreate: (CreateMode) -> Unit,
    onImport: () -> Unit,
    shareBar: Boolean?,
    onShareBar: (Boolean) -> Unit,
    onRename: (OpenTab) -> Unit,
    onPin: (OpenTab) -> Unit,
    tray: Tray,
    prefs: Preferences,
    onPrefs: (Preferences) -> Unit,
    onOpenPreferences: () -> Unit,
    drop: TabDropOut,
    onDropOut: (OpenTab, first: Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    // The strip is the toolbar's colour; the shown tab stands out as a selection does in a menu.
    val strip = palette.panel.toComposeColor()
    val below = palette.selectionBackground.toComposeColor()
    val slots = slots(tabs)
    val active = if (shown == null) -1 else tabs.indexOfFirst { same(it.uri, shown) }
    val visible = tabs.indices.filter { i -> onScreen.any { same(tabs[i].uri, it) } }.toSet()
    val lead = slots.indexOfFirst { active in it }
    val order = remember { TabDrag(vertical = false) }
    // shortcut: the history lives with the strip, so it starts over while the strip is hidden; move it to Editor if that matters.
    val history = remember { mutableStateListOf<String>() }
    val activeUri = tabs.getOrNull(active)?.uri
    LaunchedEffect(activeUri) {
        history.retainAll { u -> tabs.any { it.uri == u } }
        activeUri?.let { history.remove(it); history.add(it) }
    }
    val partner = splitPartner(tabs, active, visible, history)
    val fill = prefs.tabsFillBar
    Row(
        Modifier.fillMaxWidth().height(STRIP_HEIGHT).background(strip),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val widths = slots.sumOf { if (it.count() == 2) SPLIT_WIDTH.toDouble() else 1.0 }.coerceAtLeast(1.0)
            val fullName = prefs.tabWidth == TAB_FULL_NAME
            val width = if (prefs.tabWidth > 0) prefs.tabWidth.dp else (maxWidth / widths.toFloat()).coerceIn(TAB_MIN, TAB_MAX)
            // shortcut: with full names the scroll to the shown tab guesses from the fitted width; measure tabs if it lands off.
            val scroll = rememberScrollState()
            val widthPx = with(LocalDensity.current) { width.roundToPx() }
            LaunchedEffect(lead, slots.size) { if (lead >= 0) scroll.animateScrollTo((lead * widthPx - widthPx).coerceAtLeast(0)) }
            // shortcut: the strip does not scroll while a tab is carried to its edge; add it if long strips need it.
            // As wide as the strip, so a tab carried past the last one is not cut off where they end.
            Row(Modifier.fillMaxSize().fadeEdges(scroll).horizontalScroll(scroll).padding(start = if (fill) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val caret = order.caret(slots.size)
                val rule = palette.border.toComposeColor()
                slots.forEachIndexed { s, range ->
                    if (caret == s) DropLine(vertical = false)
                    // Touching tabs are told apart by a hairline, except beside the shown one.
                    else if (fill && s > 0 && active !in range && active !in slots[s - 1]) Box(Modifier.width(1.dp).height(16.dp).background(rule))
                    // A lone tab off screen can be carried down onto the note to open beside it.
                    val carryOut: ((Offset?, Boolean) -> Unit)? = if (shown != null && range.count() == 1 && range.first !in visible) { at, released ->
                        val tab = tabs[range.first]
                        if (at != null) drop.at = at
                        drop.tab = tab.takeIf { at != null && !released }
                        if (released && at != null) drop.firstHalf()?.let { onDropOut(tab, it) }
                    } else null
                    ReorderItem(order, s, tabs[range.first].uri, slots.size, strip, { from, to -> onMove(tabs[slots[from].first], landing(slots, from, to)) }, carryOut) {
                        if (range.count() == 2) {
                            // The halves in the order the panes stand on screen.
                            val swapped = tabs[range.first].swapped
                            val (left, right) = if (swapped) range.last to range.first else range.first to range.last
                            val focused = when (active) { left -> 0; right -> 1; else -> -1 }
                            val lead = tabs[range.first]
                            SplitTab(
                                tabs[left], tabs[right], focused, below, Modifier.width(width * SPLIT_WIDTH), fill, onSelect,
                                atStart = s == 0, onMoveFirst = { onMoveFirst(lead) }, onSwap = { onSwap(lead) },
                                onColor = { c -> onColor(tabs[left], c); onColor(tabs[right], c) },
                                shareBar = shareBar, onShareBar = onShareBar,
                            ) { onUnsplit(lead) }
                        } else {
                            val tab = tabs[range.first]
                            Tab(
                                tab, range.first == active, below, if (fullName) Modifier.widthIn(min = TAB_MIN) else Modifier.width(width), { onSelect(tab) }, { onClose(tab) },
                                first = s == 0, onMoveFirst = { onMoveFirst(tab) }, onColor = { onColor(tab, it) }, onRename = { onRename(tab) }, onPin = { onPin(tab) },
                                onSplitWith = partner?.let { p -> { onSplit(p) } },
                                onSplitSelf = onSplitSelf.takeIf { range.first == active },
                                fullName = fullName, fill = fill,
                            )
                        }
                    }
                }
                if (caret == slots.size) DropLine(vertical = false)
            }
        }
        TrayCells(tray)
        TabCounter(tabs, slots, active, visible, shown != null, onSelect, onClose, onMove, onMoveFirst, onSplit, onSwap, onUnsplit, onCloseSplit, onColor, onCloseOthers, onOpenNote, onCreate, onImport, shareBar, onShareBar, onRename, onPin, tray, prefs, onPrefs, onOpenPreferences)
    }
}

/** Fades the strip's ends where more tabs scroll past them, so they are not cut off sharply. */
private fun Modifier.fadeEdges(scroll: ScrollState): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val fade = TAB_FADE.toPx()
        if (scroll.value > 0) {
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), endX = fade), size = Size(fade, size.height), blendMode = BlendMode.DstIn)
        }
        if (scroll.value < scroll.maxValue) {
            val start = size.width - fade
            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = start), Offset(start, 0f), Size(fade, size.height), blendMode = BlendMode.DstIn)
        }
    }

private val TAB_FADE = 16.dp

/** A tab carried this far below the strip has left it for the note. */
private val OUT_SLACK = 24.dp

/** A long-press drag that moves one of a row's or column's items, all in root coordinates. */
internal class TabDrag(val vertical: Boolean) {
    var grabbed by mutableStateOf<Int?>(null)

    /** How far the grabbed item has been carried from its place. */
    var shift by mutableFloatStateOf(0f)

    /** How far it has been carried across the row, where the finger started, and whether it left the row for the note. */
    var cross by mutableFloatStateOf(0f)
    var start = Offset.Zero
    var out by mutableStateOf(false)

    /** Each item's place at rest. */
    val bounds = mutableStateMapOf<Int, Rect>()

    fun along(o: Offset) = if (vertical) o.y else o.x

    /** Where the grabbed item [from] lands among the other [count] - 1. */
    fun target(from: Int, count: Int): Int {
        val at = bounds[from]?.let { along(it.center) + shift } ?: return from
        return (0 until count).count { i -> i != from && bounds[i]?.let { along(it.center) < at } == true }
    }

    /** The gap the drop line marks, or null while the item would stay where it is. */
    fun caret(count: Int): Int? {
        val from = grabbed ?: return null
        if (out) return null
        val to = target(from, count)
        return if (to == from) null else if (to < from) to else to + 1
    }
}

@Composable
internal fun ReorderItem(
    order: TabDrag,
    index: Int,
    key: String,
    count: Int,
    lifted: Color,
    onDrop: (from: Int, to: Int) -> Unit,
    carryOut: ((at: Offset?, released: Boolean) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val drop by rememberUpdatedState(onDrop)
    val size by rememberUpdatedState(count)
    val out by rememberUpdatedState(carryOut)
    val carried = order.grabbed == index
    val palette = LocalPalette.current
    Box(
        Modifier
            .onGloballyPositioned { if (order.grabbed == null) order.bounds[index] = Rect(it.positionInRoot(), it.size.toSize()) }
            .zIndex(if (carried) 1f else 0f)
            .graphicsLayer {
                // Frozen in its place while a copy rides under the finger.
                if (carried) alpha = 0.35f
            }
            .pointerInput(key, index) {
                val leave = (STRIP_HEIGHT + OUT_SLACK).toPx()
                fun finger() = order.start + Offset(order.shift, order.cross)
                // Held from the start of the carry, so its drop state is always cleared even if the tab comes on screen meanwhile.
                var held: ((Offset?, Boolean) -> Unit)? = null
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        held = out
                        order.shift = 0f
                        order.cross = 0f
                        order.start = (order.bounds[index]?.topLeft ?: Offset.Zero) + it
                        order.grabbed = index
                    },
                    onDragEnd = {
                        val to = order.target(index, size)
                        val wasOut = order.out
                        order.grabbed = null
                        order.out = false
                        if (wasOut) held?.invoke(finger().takeIf { out != null }, true) else if (to != index) drop(index, to)
                        held = null
                    },
                    onDragCancel = { order.grabbed = null; order.out = false; held?.invoke(null, false); held = null },
                ) { change, drag ->
                    change.consume()
                    order.shift += order.along(drag)
                    order.cross += if (order.vertical) drag.x else drag.y
                    val carry = held ?: return@detectDragGesturesAfterLongPress
                    order.out = out != null && order.cross > leave
                    carry(if (order.out) finger() else null, false)
                }
            },
    ) {
        content()
        if (carried) {
            val along = order.shift.roundToInt()
            val across = order.cross.roundToInt()
            val size = order.bounds[index]?.size ?: Size.Zero
            val density = LocalDensity.current
            Popup(
                offset = if (order.vertical) IntOffset(across, along) else IntOffset(along, across),
                properties = PopupProperties(focusable = false, clippingEnabled = false),
            ) {
                Box(
                    with(density) { Modifier.size(size.width.toDp(), size.height.toDp()) }
                        .shadow(6.dp, MaterialTheme.shapes.small)
                        .clip(MaterialTheme.shapes.small).background(lifted).border(1.dp, palette.accent.toComposeColor(), MaterialTheme.shapes.small),
                ) { content() }
            }
        }
    }
}

/** Where a carried tab would land. */
@Composable
internal fun DropLine(vertical: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            // In the strip under the carried tab, so it never paints over it; in a list above the
            // carried row, which hangs over the very gap the line marks.
            .zIndex(if (vertical) 2f else 0.5f)
            .then(if (vertical) Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(2.dp) else Modifier.width(2.dp).height(22.dp))
            .background(LocalPalette.current.accent.toComposeColor()),
    )
}

@Composable
private fun Tab(
    tab: OpenTab,
    shown: Boolean,
    below: Color,
    modifier: Modifier,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    first: Boolean,
    onMoveFirst: () -> Unit,
    onColor: (com.neddy.nnotes.core.model.Rgba?) -> Unit,
    onRename: () -> Unit,
    onPin: () -> Unit,
    onSplitWith: (() -> Unit)?,
    onSplitSelf: (() -> Unit)?,
    fullName: Boolean = false,
    fill: Boolean = false,
) {
    val palette = LocalPalette.current
    // The shown tab's second tap opens its own menu.
    var menu by remember { mutableStateOf(false) }
    var colours by remember { mutableStateOf(false) }
    LaunchedEffect(menu) { if (!menu) colours = false }
    val press = remember { MutableInteractionSource() }
    // The whole slot takes the tap, top to bottom of the strip and from its edge up to the x, not only the drawn tab.
    Box(
        modifier.fillMaxHeight().clickable(press, indication = null, role = Role.Tab) { if (shown) menu = true else onSelect() },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.height(tabHeight(fill))) {
            Row(
                Modifier
                    .fillMaxHeight()
                    .tabFrame(fill)
                    .background(if (shown) below else Color.Transparent)
                    .indication(press, LocalIndication.current)
                    .padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val dim = (if (shown) palette.selectionForeground else palette.textDim).toComposeColor()
                Icon(
                    kindIcon(tab.name),
                    contentDescription = null,
                    tint = tab.color?.toComposeColor() ?: dim,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    DocumentKind.stripSuffix(tab.name),
                    color = dim,
                    fontSize = 13.sp,
                    fontWeight = if (shown) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (fullName) Modifier.padding(end = 4.dp) else Modifier.weight(1f),
                )
                if (tab.pinned) Icon(NnotesIcons.pin, contentDescription = stringResource(R.string.pinned), tint = dim, modifier = Modifier.size(12.dp))
                if (isPreviewUri(tab.uri)) Text(
                    stringResource(R.string.preview),
                    color = dim,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 4.dp, end = 2.dp),
                )
                Box(
                    Modifier.size(24.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(NnotesIcons.close, contentDescription = stringResource(R.string.close_tab), tint = dim, modifier = Modifier.size(14.dp))
                }
            }
            tab.color?.let { c -> ColorEdge(c, Modifier.align(Alignment.TopCenter), if (fill) 10.dp else 13.dp, if (fill) 0.dp else 3.dp) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.large, containerColor = panelColors().sheet) {
                PanelPages(colours, depth = { if (it) 1 else 0 }) { page ->
                    if (page) ListPage { ColorCodeMenuContent({ colours = false }) { menu = false; onColor(it) } }
                    else ListPage {
                        ListTitle(DocumentKind.stripSuffix(tab.name))
                        if (!first) ListRow(NnotesIcons.arrowUp, stringResource(R.string.move_to_first)) { menu = false; onMoveFirst() }
                        ListRow(NnotesIcons.split, stringResource(R.string.open_in_split), enabled = onSplitWith != null) { menu = false; onSplitWith?.invoke() }
                        if (onSplitSelf != null) ListRow(NnotesIcons.split, stringResource(R.string.split_same_note)) { menu = false; onSplitSelf() }
                        ListRow(NnotesIcons.edit, stringResource(R.string.rename)) { menu = false; onRename() }
                        ListRow(NnotesIcons.pin, stringResource(if (tab.pinned) R.string.unpin_tab else R.string.pin_tab)) { menu = false; onPin() }
                        ListRow(NnotesIcons.palette, stringResource(R.string.colour_code), next = true) { colours = true }
                    }
                }
            }
        }
    }
}

/** A thin outline that tells the tabs apart. */
@Composable
private fun Modifier.tabOutline(): Modifier = border(1.dp, LocalPalette.current.border.toComposeColor(), MaterialTheme.shapes.small)

private fun tabHeight(fill: Boolean) = if (fill) STRIP_HEIGHT else STRIP_HEIGHT - 6.dp

/** A tab's inset, outline and corners. Filling the bar, tabs touch from top to bottom. */
@Composable
private fun Modifier.tabFrame(fill: Boolean): Modifier =
    if (fill) clip(MaterialTheme.shapes.small)
    else padding(3.dp).tabOutline().clip(MaterialTheme.shapes.small)

/** A tab's colour code, run along its top edge as a tab group's is. */
@Composable
private fun ColorEdge(color: com.neddy.nnotes.core.model.Rgba, modifier: Modifier, inset: Dp, top: Dp) {
    Box(
        modifier.padding(horizontal = inset).padding(top = top).fillMaxWidth().height(3.dp)
            .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp)).background(color.toComposeColor()),
    )
}

/** How much wider than a tab the split tab is: room for two names, not two whole tabs. */
private const val SPLIT_WIDTH = 1.7f

/** One tab for a split screen's two panes. [focused] is 0 or 1, or -1 when the split is off screen.
 * A half opens the split with its pane focused; the x splits it back. */
@Composable
private fun SplitTab(
    first: OpenTab,
    second: OpenTab,
    focused: Int,
    below: Color,
    modifier: Modifier,
    fill: Boolean,
    onSelect: (OpenTab) -> Unit,
    atStart: Boolean,
    onMoveFirst: () -> Unit,
    onSwap: () -> Unit,
    onColor: (com.neddy.nnotes.core.model.Rgba?) -> Unit,
    shareBar: Boolean?,
    onShareBar: (Boolean) -> Unit,
    onUnsplit: () -> Unit,
) {
    val palette = LocalPalette.current
    val shown = focused >= 0
    val dim = if (shown) palette.selectionForeground.toComposeColor().copy(alpha = 0.7f) else palette.textDim.toComposeColor()
    // The focused half's second tap opens the split's own menu.
    var menu by remember { mutableStateOf(false) }
    var colours by remember { mutableStateOf(false) }
    LaunchedEffect(menu) { if (!menu) colours = false }
    val presses = remember { listOf(MutableInteractionSource(), MutableInteractionSource()) }
    Box(modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
        // Each half takes taps over its whole share of the slot, top to bottom; the x keeps its own.
        Row(Modifier.matchParentSize()) {
            listOf(first to 0, second to 1).forEach { (tab, i) ->
                Box(Modifier.weight(1f).fillMaxHeight().clickable(presses[i], indication = null, role = Role.Tab) { if (focused == i) menu = true else onSelect(tab) })
            }
            Spacer(Modifier.width(SPLIT_CLOSE_ROOM))
        }
        Box(Modifier.height(tabHeight(fill))) {
            Row(
                Modifier
                    .fillMaxHeight()
                    .tabFrame(fill)
                    .background(if (shown) below else Color.Transparent)
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                @Composable
                fun half(tab: OpenTab, on: Boolean, press: MutableInteractionSource) {
                    Box(Modifier.weight(1f).fillMaxHeight().indication(press, LocalIndication.current)) {
                        Row(Modifier.fillMaxHeight().padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(kindIcon(tab.name), contentDescription = null, tint = tab.color?.toComposeColor() ?: dim, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                DocumentKind.stripSuffix(tab.name),
                                color = if (on) palette.selectionForeground.toComposeColor() else dim,
                                fontSize = 13.sp,
                                fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        tab.color?.let { c -> ColorEdge(c, Modifier.align(Alignment.TopCenter), 10.dp, 0.dp) }
                    }
                }
                half(first, focused == 0, presses[0])
                Box(Modifier.width(1.dp).height(16.dp).background(palette.border.toComposeColor()))
                half(second, focused == 1, presses[1])
                Box(
                    Modifier.size(24.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onUnsplit),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(NnotesIcons.close, contentDescription = stringResource(R.string.close_split), tint = dim, modifier = Modifier.size(14.dp))
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.large, containerColor = panelColors().sheet) {
                PanelPages(colours, depth = { if (it) 1 else 0 }) { page ->
                    if (page) ListPage { ColorCodeMenuContent({ colours = false }) { menu = false; onColor(it) } }
                    else ListPage {
                        ListTitle(splitName(first, second))
                        SplitActions(
                            atStart, { menu = false; onMoveFirst() }, onSwap, { colours = true }, { menu = false; onUnsplit() },
                            shareBar, onShareBar,
                        )
                    }
                }
            }
        }
    }
}

/** What the x of a split tab and the room around it take at its end. */
private val SPLIT_CLOSE_ROOM = 28.dp

/** A split tab's own actions, in its menu. */
@Composable
private fun SplitActions(
    first: Boolean,
    onMoveFirst: () -> Unit,
    onSwap: () -> Unit,
    onColours: () -> Unit,
    onUnsplit: () -> Unit,
    shareBar: Boolean?,
    onShareBar: (Boolean) -> Unit,
) {
    if (!first) ListRow(NnotesIcons.arrowUp, stringResource(R.string.move_to_first), onClick = onMoveFirst)
    ListRow(NnotesIcons.flipHorizontal, stringResource(R.string.swap_sides), onClick = onSwap)
    ListRow(NnotesIcons.split, stringResource(R.string.unsplit_tab), onClick = onUnsplit)
    if (shareBar != null) ListSwitch(NnotesIcons.toolbar, stringResource(R.string.split_one_toolbar), shareBar, onShareBar)
    ListRow(NnotesIcons.palette, stringResource(R.string.colour_code), next = true, onClick = onColours)
}

private fun splitName(first: OpenTab, second: OpenTab) =
    DocumentKind.stripSuffix(first.name) + " | " + DocumentKind.stripSuffix(second.name)

private fun kindIcon(name: String): ImageVector = when (DocumentKind.ofName(name)) {
    DocumentKind.CANVAS -> NnotesIcons.canvas
    DocumentKind.PDF -> NnotesIcons.pdfFile
    else -> if (com.neddy.nnotes.core.util.ReaderKind.isReadable(name)) NnotesIcons.lock else NnotesIcons.note
}

/** The number of tabs in a box, opening the list of them all with what can be done to each. */
@Composable
private fun TabCounter(
    tabs: List<OpenTab>,
    slots: List<IntRange>,
    shown: Int,
    onScreen: Set<Int>,
    canSplit: Boolean,
    onSelect: (OpenTab) -> Unit,
    onClose: (OpenTab) -> Unit,
    onMove: (OpenTab, Int) -> Unit,
    onMoveFirst: (OpenTab) -> Unit,
    onSplit: (OpenTab) -> Unit,
    onSwap: (OpenTab) -> Unit,
    onUnsplit: (OpenTab) -> Unit,
    onCloseSplit: (() -> Unit)?,
    onColor: (OpenTab, com.neddy.nnotes.core.model.Rgba?) -> Unit,
    onCloseOthers: () -> Unit,
    onOpenNote: () -> Unit,
    onCreate: (CreateMode) -> Unit,
    onImport: () -> Unit,
    shareBar: Boolean?,
    onShareBar: (Boolean) -> Unit,
    onRename: (OpenTab) -> Unit,
    onPin: (OpenTab) -> Unit,
    tray: Tray,
    prefs: Preferences,
    onPrefs: (Preferences) -> Unit,
    onOpenPreferences: () -> Unit,
) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    // The tab whose three-dot menu is open over the list.
    var acting by remember { mutableStateOf<String?>(null) }
    var tools by remember { mutableStateOf(false) }
    var preferences by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    if (confirmClose) {
        SheetDialog(
            title = stringResource(R.string.close_all_tabs_title),
            onDismiss = { confirmClose = false },
            text = stringResource(R.string.close_all_tabs_text),
            foot = {
                ConfirmButtons(stringResource(R.string.close_all_tabs), { confirmClose = false }, ButtonKind.DESTROY) {
                    confirmClose = false
                    onCloseOthers()
                }
            },
        )
    }
    LaunchedEffect(open) { if (!open) { acting = null; tools = false; preferences = false; settings = false; creating = false } }
    // The list follows the tabs' width when asked: whole names, or the fixed width and the row's icon and button.
    val listWidth = when {
        !prefs.tabListWidth || prefs.tabWidth == 0 -> Modifier.width(LIST_WIDTH)
        prefs.tabWidth == TAB_FULL_NAME -> Modifier.width(IntrinsicSize.Max).widthIn(min = LIST_WIDTH)
        else -> Modifier.width(prefs.tabWidth.dp + LIST_CHROME)
    }
    // Short of the window, so only the tabs scroll and the rows above them stay put; on a low window the whole menu scrolls.
    val listHeight = (with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } - 112.dp).coerceAtLeast(440.dp)
    val order = remember { TabDrag(vertical = true) }
    val toolOrder = remember { TabDrag(vertical = true) }
    val text = palette.text.toComposeColor()
    Box(Modifier.fillMaxHeight().padding(end = 6.dp), contentAlignment = Alignment.Center) {
        Tooltip(stringResource(R.string.all_tabs)) {
            Row(
                Modifier.height(30.dp).clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { open = true }.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // A whole-pixel line, or the antialiasing draws some sides thicker than others.
                val line = with(LocalDensity.current) { 1.5.dp.roundToPx().coerceAtLeast(1).toDp() }
                Box(
                    Modifier.widthIn(min = 20.dp).height(20.dp).border(line, text, MaterialTheme.shapes.extraSmall).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // The font's own padding and line gap would sit the digits low in the box.
                    Text(
                        if (tabs.size > 99) "\u221E" else tabs.size.toString(),
                        color = text,
                        fontSize = if (tabs.size > 99) 14.sp else 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = androidx.compose.ui.text.TextStyle(
                            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                                androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                                androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                            ),
                        ),
                    )
                }
                Icon(NnotesIcons.chevronDown, contentDescription = null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.large, containerColor = panelColors().sheet) {
            val page = when {
                tools -> CounterPage.TOOLS
                settings -> CounterPage.SETTINGS
                preferences -> CounterPage.PREFERENCES
                creating -> CounterPage.NEW
                else -> CounterPage.LIST
            }
            PanelPages(page, depth = CounterPage::depth) { p ->
                when (p) {
                    CounterPage.TOOLS -> ListPage {
                        MenuBack(stringResource(R.string.tools)) { tools = false }
                        val items = tray.ordered
                        val caret = toolOrder.caret(items.size)
                        val card = panelColors().card
                        items.forEachIndexed { i, item ->
                            if (caret == i) DropLine(vertical = true)
                            ReorderItem(toolOrder, i, item.id, items.size, card, { from, to ->
                                tray.reorder(items.toMutableList().apply { add(to, removeAt(from)) })
                            }) {
                                ListRow(trayIcon(item), trayLabel(item), selected = tray.has(item), grip = true) { tray.toggle(item) }
                            }
                        }
                        if (caret == items.size) DropLine(vertical = true)
                    }
                    CounterPage.NEW -> ListPage {
                        MenuBack(stringResource(R.string.create_new)) { creating = false }
                        ListRow(NnotesIcons.edit, stringResource(R.string.new_note_menu)) { open = false; onCreate(CreateMode.FILE) }
                        ListRow(NnotesIcons.hourglass, stringResource(R.string.temporary_note)) { open = false; onCreate(CreateMode.TEMPORARY) }
                        ListRow(NnotesIcons.canvas, stringResource(R.string.new_canvas_menu)) { open = false; onCreate(CreateMode.CANVAS) }
                        ListRow(NnotesIcons.pages, stringResource(R.string.use_template)) { open = false; onCreate(CreateMode.TEMPLATE) }
                        ListRow(NnotesIcons.importDoc, stringResource(R.string.import_file)) { open = false; onImport() }
                    }
                    CounterPage.PREFERENCES -> ListPage {
                        MenuBack(stringResource(R.string.preferences)) { preferences = false }
                        ListRow(NnotesIcons.tabs, stringResource(R.string.tabs_settings), next = true) { settings = true }
                        ListRow(NnotesIcons.sliders, stringResource(R.string.app_preferences)) { open = false; onOpenPreferences() }
                    }
                    CounterPage.SETTINGS -> ListPage {
                        MenuBack(stringResource(R.string.tabs_settings)) { settings = false }
                        TabWidthSettings(prefs, onPrefs)
                    }
                    CounterPage.LIST -> ListPage(listWidth.heightIn(max = listHeight)) {
                        ListRow(NnotesIcons.plus, stringResource(R.string.create_new), next = true) { creating = true }
                        ListRow(NnotesIcons.folder, stringResource(R.string.open_note)) { open = false; onOpenNote() }
                        ListRow(NnotesIcons.close, stringResource(R.string.close_all_tabs), danger = true) { open = false; confirmClose = true }
                        MenuDivider()
                        ListRow(NnotesIcons.wrench, stringResource(R.string.tools), next = true) { tools = true }
                        ListRow(NnotesIcons.settings, stringResource(R.string.preferences), next = true) { preferences = true }
                        if (onCloseSplit != null) ListRow(NnotesIcons.split, stringResource(R.string.close_split)) { open = false; onCloseSplit() }
                        if (shareBar != null) ListSwitch(NnotesIcons.toolbar, stringResource(R.string.split_one_toolbar), shareBar, onShareBar)
                        MenuDivider()
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val caret = order.caret(slots.size)
                            val card = panelColors().card
                            slots.forEachIndexed { s, range ->
                                if (caret == s) DropLine(vertical = true)
                                ReorderItem(order, s, tabs[range.first].uri, slots.size, card, { from, to -> onMove(tabs[slots[from].first], landing(slots, from, to)) }) {
                                    // A split tab is one row under the split screen's icon, its names in the panes' order.
                                    val t = tabs[range.first]
                                    val label = when {
                                        range.count() == 1 -> DocumentKind.stripSuffix(t.name)
                                        t.swapped -> splitName(tabs[range.last], t)
                                        else -> splitName(t, tabs[range.last])
                                    }
                                    ListRow(
                                        if (range.count() == 2) NnotesIcons.split else kindIcon(t.name),
                                        label,
                                        tint = t.color?.toComposeColor(),
                                        selected = range.any { it == shown || it in onScreen },
                                        onMore = { acting = t.uri },
                                        menu = {
                                            fun hide() { acting = null }
                                            fun leave() { open = false }
                                            CounterTabMenu(
                                                t, first = s == 0, expanded = acting == t.uri, onDismiss = ::hide,
                                                onMoveFirst = { hide(); onMoveFirst(t) },
                                                onColor = { c -> hide(); range.forEach { onColor(tabs[it], c) } },
                                                onClose = { leave(); onClose(t) },
                                                onSplit = { leave(); onSplit(t) }.takeIf { canSplit && range.first !in onScreen },
                                                onRename = { leave(); onRename(t) },
                                                onPin = { hide(); onPin(t) },
                                                onSwap = { hide(); onSwap(t) },
                                                onUnsplit = { leave(); onUnsplit(t) }.takeIf { range.count() == 2 },
                                            )
                                        },
                                    ) { open = false; onSelect(t) }
                                }
                            }
                            if (caret == slots.size) DropLine(vertical = true)
                        }
                    }
                }
            }
        }
    }
}

/** Which page of the tabs menu shows, and how deep it is. */
private enum class CounterPage(val depth: Int) { LIST(0), NEW(1), TOOLS(1), PREFERENCES(1), SETTINGS(2) }

/** A tab's three-dot menu in the tabs list; a split tab ([onUnsplit]) is acted on as one. */
@Composable
private fun CounterTabMenu(
    tab: OpenTab,
    first: Boolean,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onMoveFirst: () -> Unit,
    onColor: (com.neddy.nnotes.core.model.Rgba?) -> Unit,
    onClose: () -> Unit,
    onSplit: (() -> Unit)?,
    onRename: () -> Unit,
    onPin: () -> Unit,
    onSwap: () -> Unit,
    onUnsplit: (() -> Unit)?,
) {
    var colours by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) { if (!expanded) colours = false }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (colours) {
            ColorCodeMenuContent({ colours = false }, onColor)
            return@DropdownMenu
        }
        if (!first) MenuItem(stringResource(R.string.move_to_first), NnotesIcons.arrowUp, onClick = onMoveFirst)
        if (onUnsplit != null) {
            MenuItem(stringResource(R.string.swap_sides), NnotesIcons.flipHorizontal, onClick = onSwap)
            MenuItem(stringResource(R.string.unsplit_tab), NnotesIcons.split, onClick = onUnsplit)
        } else {
            MenuItem(stringResource(R.string.open_in_split), NnotesIcons.split, enabled = onSplit != null, onClick = { onSplit?.invoke() })
            MenuItem(stringResource(R.string.rename), NnotesIcons.edit, onClick = onRename)
            MenuItem(stringResource(if (tab.pinned) R.string.unpin_tab else R.string.pin_tab), NnotesIcons.pin, onClick = onPin)
        }
        MenuItem(stringResource(R.string.colour_code), NnotesIcons.palette, more = true, onClick = { colours = true })
        if (onUnsplit == null) {
            MenuDivider()
            MenuItem(stringResource(R.string.close_tab), NnotesIcons.close, danger = true, onClick = onClose)
        }
    }
}

private val LIST_WIDTH = 280.dp

/** Tab width and whether the tabs list follows it, in the tabs menu; [TabWidthPrefs] is the same in Preferences. */
@Composable
internal fun TabWidthSettings(prefs: Preferences, onPrefs: (Preferences) -> Unit) {
    MenuCard(listOf(
        {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelCaption(stringResource(R.string.tab_width))
                val mode = when (prefs.tabWidth) { 0 -> 0; TAB_FULL_NAME -> 1; else -> 2 }
                PanelSegmented(
                    listOf(stringResource(R.string.tab_width_fit), stringResource(R.string.tab_width_full), stringResource(R.string.tab_width_fixed)),
                    mode,
                    { onPrefs(prefs.copy(tabWidth = when (it) { 0 -> 0; 1 -> TAB_FULL_NAME; else -> TAB_FIXED_DEFAULT })) },
                )
                if (prefs.tabWidth > 0) {
                    val w = prefs.tabWidth
                    MenuStepper(
                        stringResource(R.string.tab_width_dp, w),
                        stringResource(R.string.narrower),
                        stringResource(R.string.wider),
                        Modifier.fillMaxWidth(),
                        canLess = w > TAB_FIXED_MIN,
                        canMore = w < TAB_FIXED_MAX,
                        onLess = { onPrefs(prefs.copy(tabWidth = (w - TAB_FIXED_STEP).coerceAtLeast(TAB_FIXED_MIN))) },
                        onMore = { onPrefs(prefs.copy(tabWidth = (w + TAB_FIXED_STEP).coerceAtMost(TAB_FIXED_MAX))) },
                    )
                }
            }
        },
        { MenuSwitch(stringResource(R.string.tab_list_width), prefs.tabListWidth, enabled = prefs.tabWidth != 0) { onPrefs(prefs.copy(tabListWidth = it)) } },
        { MenuSwitch(stringResource(R.string.pref_tabs_fill_bar), prefs.tabsFillBar) { onPrefs(prefs.copy(tabsFillBar = it)) } },
    ))
}

/** [TabWidthSettings] as rows of a Preferences card. */
@Composable
internal fun TabWidthPrefs(prefs: Preferences, onPrefs: (Preferences) -> Unit) {
    val fixed = prefs.tabWidth > 0
    PrefRow(stringResource(R.string.tab_width)) {
        ChoiceDropdown(
            listOf(0 to stringResource(R.string.tab_width_fit), TAB_FULL_NAME to stringResource(R.string.tab_width_full), TAB_FIXED_DEFAULT to stringResource(R.string.tab_width_fixed)),
            if (fixed) TAB_FIXED_DEFAULT else prefs.tabWidth,
        ) { onPrefs(prefs.copy(tabWidth = it)) }
    }
    if (fixed) {
        val range = TAB_FIXED_MIN.toFloat()..TAB_FIXED_MAX.toFloat()
        val set = { v: Float -> onPrefs(prefs.copy(tabWidth = snapTo(v, range, TAB_FIXED_STEP.toFloat()).roundToInt())) }
        PrefSlider(
            stringResource(R.string.tab_width_fixed), stringResource(R.string.tab_width_dp, prefs.tabWidth), prefs.tabWidth.toFloat(), range,
            steps = (TAB_FIXED_MAX - TAB_FIXED_MIN) / TAB_FIXED_STEP - 1, onType = set, onChange = set,
        )
    }
    if (prefs.tabWidth != 0) CheckRow(stringResource(R.string.tab_list_width), prefs.tabListWidth) { onPrefs(prefs.copy(tabListWidth = it)) }
    CheckRow(stringResource(R.string.pref_tabs_fill_bar), prefs.tabsFillBar) { onPrefs(prefs.copy(tabsFillBar = it)) }
}

/** One page of the tabs menus: rows on cards, as the tabs list itself. */
@Composable
private fun ListPage(modifier: Modifier = Modifier.width(LIST_WIDTH), content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)

/** A menu's name at its top left, as on the tool menus. */
@Composable
private fun ListTitle(text: String) = Text(
    text,
    color = LocalPalette.current.text.toComposeColor(),
    fontSize = 15.sp,
    fontWeight = FontWeight.Medium,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp),
)

/** A list row's icon, gaps and options button around its name. */
private val LIST_CHROME = 100.dp

private const val TAB_FIXED_DEFAULT = 160
private const val TAB_FIXED_MIN = 80
private const val TAB_FIXED_MAX = 400
private const val TAB_FIXED_STEP = 20

/** A switch on a card of its own, as the tabs list's rows are; a long [label] wraps to a second line. */
@Composable
private fun ListSwitch(icon: ImageVector, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(panelColors().card)
            .clickable(role = Role.Switch) { onChange(!checked) }
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = palette.text.toComposeColor(), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        CompactSwitch(checked, onChange = onChange)
    }
}

/** One row of the tabs list, on a card of its own as the tool menus' rows are. */
@Composable
internal fun ListRow(
    icon: ImageVector,
    label: String,
    tint: Color? = null,
    selected: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    next: Boolean = false,
    grip: Boolean = false,
    onMore: (() -> Unit)? = null,
    menu: @Composable () -> Unit = {},
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val fg = when {
        !enabled -> palette.disabled
        selected -> palette.selectionForeground
        danger -> palette.danger
        else -> palette.text
    }.toComposeColor()
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (selected) palette.selectionBackground.toComposeColor() else panelColors().card)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = if (onMore != null) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint ?: if (selected || danger) fg else palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = fg, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (next) Icon(NnotesIcons.next, contentDescription = null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
        if (grip) Icon(NnotesIcons.grip, stringResource(R.string.drag_to_reorder), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
        if (onMore != null) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(NnotesIcons.more, contentDescription = stringResource(R.string.tab_options), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
                menu()
            }
        }
    }
}
