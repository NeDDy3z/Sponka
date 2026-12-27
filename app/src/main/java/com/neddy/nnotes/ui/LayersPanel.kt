package com.neddy.nnotes.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.R
import com.neddy.nnotes.canvas.ItemClipboard
import com.neddy.nnotes.core.history.Command
import com.neddy.nnotes.core.history.CompositeCommand
import com.neddy.nnotes.core.history.EditLayers
import com.neddy.nnotes.core.history.HideOnPage
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.LayerStack
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.deepCopyAll
import com.neddy.nnotes.core.model.hidesLayer
import com.neddy.nnotes.core.model.layerless
import com.neddy.nnotes.core.pal.TextMeasurer
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt

/**
 * The layer actions both editors offer, each one undo step. An editor says how its items are held
 * (pages, or one canvas list) and how it repaints; the stack edits themselves are the same.
 */
abstract class LayerActions {
    abstract val stack: LayerStack

    /** Whether the open file can be given layers: the old formats have none. */
    abstract val holdsLayers: Boolean

    /** Bumped on every layer change, undo and redo included, so the panel redraws. */
    var version by mutableIntStateOf(0)
        private set

    /** The selected items, for "Move to layer". */
    protected abstract fun selected(): List<CanvasItem>

    /** Puts every item list back in layer order, [onTop] over the rest of its layer, and gives the applied reorders. */
    protected abstract fun regroup(onTop: Set<CanvasItem> = emptySet()): List<Command>

    /** Every item on [layer]. */
    protected abstract fun itemsOn(layer: Int): List<CanvasItem>

    /** The document the layers belong to, its dpi, and whether it has pages. */
    protected abstract val home: Any
    protected abstract val dpi: Int

    /** The note's page in view and all its pages; a canvas has none. */
    open val page: Page? get() = null
    protected open val pages: List<Page> get() = emptyList()

    /** Whether [page] has a PDF, which the list then shows under the layers. */
    open val hasPdf: Boolean get() = false
    protected abstract val paged: Boolean
    protected abstract val measurer: TextMeasurer

    /** What is on [layer], page by page; a canvas is one page. */
    protected abstract fun pagesOf(layer: Int): List<List<CanvasItem>>

    /** Puts new items, page by page, on layer [to], applied; [moves] when they were cut, not copied. */
    protected abstract fun put(pages: List<List<CanvasItem>>, to: Int, moves: Boolean): List<Command>

    /** Removes every item on [layer], applied; null when it has none. */
    protected abstract fun removeItemsOn(layer: Int): Command?

    /** Puts [items] on [layer], applied. */
    protected abstract fun relayer(items: List<CanvasItem>, layer: Int): Command

    /** Runs [build] with the selection dropped, then records what it did and repaints. */
    protected abstract fun commit(build: () -> Command?)

    /** Shows or hides what is on the [toggled] layers; the paged editor repaints by itself. */
    protected open fun repaint(toggled: Set<Int>) {}

    /** Layers may fade or blend another way now; the paged editor repaints an edit by itself, a [preview] of one it does not. */
    protected open fun restyled(preview: Boolean) {}

    /** Saves a change no one undoes (the active layer). */
    protected abstract fun touched()

    fun changed(toggled: Set<Int> = emptySet()) {
        version++
        restyled(preview = false)
        if (toggled.isNotEmpty()) repaint(toggled)
    }

    private fun edit(change: (LayerStack) -> Unit): Command {
        val before = stack.copy()
        val after = stack.copy().also(change)
        return EditLayers(stack, before, after, ::changed).also(Command::redo)
    }

    /** [items] in layer order, with [onTop] over the rest of its layer. */
    protected fun ordered(items: List<CanvasItem>, onTop: Set<CanvasItem>): List<CanvasItem> =
        stack.sorted(if (onTop.isEmpty()) items else items.filter { it !in onTop } + items.filter { it in onTop })

    private fun LayerStack.update(id: Int, change: (Layer) -> Layer) {
        val i = layers.indexOfFirst { it.id == id }
        if (i >= 0) layers[i] = change(layers[i])
    }

    /** When the active layer is hidden or locked, new ink goes to the topmost one still open, if any. */
    private fun LayerStack.leave(id: Int) {
        if (active != id) return
        layers.lastOrNull { it.id != id && it.visible && !it.locked }?.let { active = it.id }
    }

    fun add() = commit {
        edit { s ->
            val id = s.nextId()
            s.layers.add(s.layers.indexOfFirst { it.id == s.active } + 1, Layer(id))
            s.active = id
        }
    }

    fun rename(id: Int, name: String) = commit { edit { s -> s.update(id) { it.copy(name = name.trim()) } } }

    fun setVisible(id: Int, visible: Boolean) = commit {
        edit { s ->
            s.update(id) { it.copy(visible = visible) }
            if (!visible) s.leave(id)
        }
    }

    fun setMultiply(id: Int, multiply: Boolean) = commit { edit { s -> s.update(id) { it.copy(multiply = multiply) } } }

    /** The layer whose opacity is being dragged, and what it was before. */
    private var fading: Pair<Int, Int>? = null

    /** Shows layer [id] at [opacity] percent while a slider is dragged; [endFade] makes it one undo step. */
    fun fade(id: Int, opacity: Int) {
        val layer = stack.byId(id) ?: return
        if (fading == null) fading = id to layer.opacity
        if (layer.opacity == opacity) return
        stack.update(id) { it.copy(opacity = opacity) }
        version++
        restyled(preview = true)
    }

    fun endFade() {
        val (id, before) = fading ?: return
        fading = null
        val opacity = stack.byId(id)?.opacity ?: return
        stack.update(id) { it.copy(opacity = before) }
        if (opacity != before) commit { edit { s -> s.update(id) { it.copy(opacity = opacity) } } }
    }

    fun setPdfVisible(visible: Boolean) = commit { edit { it.pdfHidden = !visible } }

    /** Hides layer [id], or the PDF as [LayerStack.PDF], on the page in view alone, or shows it there again. */
    fun setHiddenHere(id: Int, hidden: Boolean) {
        val page = page ?: return
        commit { hide(page, if (hidden) page.hiddenLayers + id else page.hiddenLayers - id) }
    }

    private fun hide(page: Page, layers: Set<Int>): Command = HideOnPage(page, layers, ::changed).also(Command::redo)

    /** Clears [id] off the pages that hide it, so a layer that gets its number later is not hidden there. */
    private fun unhide(id: Int): List<Command> = pages.filter { it.hidesLayer(id) }.map { hide(it, it.hiddenLayers - id) }

    fun setLocked(id: Int, locked: Boolean) = commit {
        edit { s ->
            s.update(id) { it.copy(locked = locked) }
            if (locked) s.leave(id)
        }
    }

    fun activate(id: Int) {
        if (stack.active == id) return
        stack.active = id
        touched()
        version++
    }

    /** Moves layer [id] one step up the stack (towards the front) or down. */
    fun move(id: Int, up: Boolean) {
        val i = stack.layers.indexOfFirst { it.id == id }
        val j = if (up) i + 1 else i - 1
        if (i < 0 || j !in stack.layers.indices) return
        moveTo(id, j)
    }

    /** Puts layer [id] at place [to], counted from the bottom. */
    fun moveTo(id: Int, to: Int) {
        val from = stack.layers.indexOfFirst { it.id == id }
        if (from < 0 || from == to) return
        commit {
            val e = edit { s -> s.layers.add(to, s.layers.removeAt(from)) }
            CompositeCommand(listOf(e) + regroup())
        }
    }

    /** A copy of layer [id] and all on it, right above it and unlocked. */
    fun duplicate(id: Int) {
        val i = stack.layers.indexOfFirst { it.id == id }
        if (i < 0) return
        val copy = stack.nextId()
        commit {
            val e = edit { s ->
                s.layers.add(i + 1, s.layers[i].copy(id = copy, locked = false))
                if (s.open(copy)) s.active = copy
            }
            val hides = pages.filter { it.hidesLayer(id) }.map { hide(it, it.hiddenLayers + copy) }
            val pages = pagesOf(id)
            CompositeCommand(listOf(e) + hides + put(split(pages.flatten().deepCopyAll(measurer), pages.map { it.size }), copy, moves = false))
        }
    }

    /** Whether [from] can go into [into] without showing or hiding anything, or touching a locked layer. */
    fun canMerge(from: Int, into: Int): Boolean {
        val a = stack.byId(from) ?: return false
        val b = stack.byId(into) ?: return false
        return a != b && a.visible == b.visible && !a.locked && !b.locked && pages.all { it.hidesLayer(from) == it.hidesLayer(into) }
    }

    /** Puts everything on layer [from] on [into], over or under what is there as it was before, and takes [from] away. */
    fun merge(from: Int, into: Int) {
        if (!canMerge(from, into)) return
        commit {
            val moved = itemsOn(from).takeIf { it.isNotEmpty() }?.let { relayer(it, into) }
            val e = edit { s ->
                s.layers.removeAll { it.id == from }
                if (s.active == from) s.active = into
            }
            CompositeCommand(listOfNotNull(moved, e) + unhide(from) + regroup())
        }
    }

    fun copyLayer(id: Int, cut: Boolean = false) {
        val layer = stack.byId(id) ?: return
        if (cut && stack.layers.size <= 1) return
        val pages = pagesOf(id)
        LayerClipboard.clip = LayerClipboard.Clip(
            layer, ItemClipboard.Clip(pages.flatten().deepCopyAll(measurer), dpi, home, cut), pages.map { it.size }.dropLastWhile { it == 0 }, paged,
        )
        if (cut) delete(id)
    }

    /** Whether the layer put by fits here: note to note or canvas to canvas, with a page for each it has something on. */
    val canPasteLayer: Boolean get() = LayerClipboard.clip?.let { it.paged == paged && it.sizes.size <= pagesOf(stack.layers[0].id).size } == true

    /** Puts the copied layer right above layer [id]. */
    fun pasteLayer(id: Int) {
        val clip = LayerClipboard.clip?.takeIf { canPasteLayer } ?: return
        val i = stack.layers.indexOfFirst { it.id == id }
        if (i < 0) return
        val cut = clip.items.cut
        // A cut layer put back keeps its number, which is its name while it has none.
        val new = clip.layer.id.takeIf { cut && stack.byId(it) == null } ?: stack.nextId()
        commit {
            val e = edit { s ->
                s.layers.add(i + 1, clip.layer.copy(id = new, locked = false))
                if (s.open(new)) s.active = new
            }
            val copies = ItemClipboard.copiesFor(clip.items, dpi, clip.items.isFrom(home), measurer)
            CompositeCommand(listOf(e) + put(split(copies, clip.sizes), new, moves = cut))
        }
        if (cut) LayerClipboard.clip = null
    }

    private fun split(items: List<CanvasItem>, sizes: List<Int>): List<List<CanvasItem>> {
        var from = 0
        return sizes.map { n -> items.subList(from, from + n).also { from += n } }
    }

    fun delete(id: Int) {
        if (stack.layers.size <= 1) return
        commit {
            val erase = removeItemsOn(id)
            val e = edit { s ->
                s.layers.removeAll { it.id == id }
                if (s.active == id) s.active = s.layers.last().id
            }
            CompositeCommand(listOfNotNull(erase, e) + unhide(id))
        }
    }

    val canMoveSelection: Boolean get() = selected().any { !it.layerless }

    /** Whether the selection can go onto layer [id]: shown, unlocked, and not where all of it is already. */
    fun canTakeSelection(id: Int): Boolean = stack.open(id, page) && selected().any { it.layer != id && !it.layerless }

    fun moveSelection(id: Int) {
        val items = selected().filterNot { it.layerless }
        if (items.isEmpty()) return
        commit { CompositeCommand(listOf(relayer(items, id)) + regroup(onTop = items.toSet())) }
    }
}

/** The layer Copy or Cut put by, until something replaces it or the app closes. */
internal object LayerClipboard {
    /** [items] hold all pages in a row, [sizes] how many are on each. */
    class Clip(val layer: Layer, val items: ItemClipboard.Clip, val sizes: List<Int>, val paged: Boolean)

    var clip by mutableStateOf<Clip?>(null)
}

/** The name a layer shows: its own, or "Layer N", which stays with it wherever it is moved. */
@Composable
internal fun layerName(layer: Layer): String = layer.name.ifBlank { stringResource(R.string.layer_n, layer.id + 1) }

/** Which layer a tool draws on: the active one, one it keeps to in every file, or a new one its first stroke makes. */
@Composable
internal fun DrawOnRow(actions: LayerActions, key: String?, onPick: (String?) -> Unit) {
    actions.version
    val stack = actions.stack
    val missing = key?.takeIf { stack.keyed(it) == null }?.let(stack::blank)
    val layers = listOfNotNull(missing) + stack.layers.reversed()
    val own = key?.let { k -> layers.indexOf(missing ?: stack.keyed(k)) }
    val options = listOf(stringResource(R.string.active_layer)) + layers.map { layerName(it) } + stringResource(R.string.new_layer)
    MenuRow(stringResource(R.string.draw_on)) {
        ChoiceDropdown(options, if (own == null) 0 else own + 1) { i ->
            onPick(if (i == 0) null else layers.getOrNull(i - 1)?.key ?: Layer.numberKey(stack.nextId()))
        }
    }
}

/** The toolbar's way to the layers, lit while something other than the bottom layer is drawn on. */
@Composable
internal fun LayersButton(owner: Editor, actions: LayerActions, key: Any?) {
    var open by remember { mutableStateOf(false) }
    val version = actions.version
    val above = remember(version, key) { actions.stack.let { it.active != it.layers[0].id } }
    val active = remember(version, key) { actions.stack.let { s -> s.byId(s.active).takeIf { s.layers.size > 1 } } }
    val label = stringResource(R.string.layers)
    SettingsButton(
        open, { open = it }, NnotesIcons.layers, if (active == null) label else "$label: ${layerName(active)}", lit = above,
        mark = active?.run { if (name.isBlank()) "${id + 1}" else name.substring(0, name.offsetByCodePoints(0, 1)).uppercase() },
    ) {
        LayersPane(owner, actions, key)
    }
}

/** The layers of the open file, or for one still in an old format, which holds none, the way to convert it. */
@Composable
internal fun LayersPane(owner: Editor, actions: LayerActions, key: Any?) {
    if (!owner.oldFormatOpen || !actions.stack.isDefault) return LayersList(actions, key)
    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.old_format_note), color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp)
        if (owner.canConvertOpenFile) DialogButtons { DialogButton(stringResource(R.string.convert), ButtonKind.CONFIRM) { owner.convertOpenFile() } }
    }
}

/** What the panel shows: the list, or [layer]'s options, or while [merging] the layers it can go into. */
private data class LayersPage(val layer: Int? = null, val merging: Boolean = false) {
    val pdf: Boolean get() = layer == LayerStack.PDF
}

/** The layer list, top layer first, built like the tabs menu: a row's options open in place of the list. */
@Composable
private fun LayersList(actions: LayerActions, key: Any? = null) {
    val version = actions.version
    val layers = remember(version, key) { actions.stack.layers.reversed() }
    val active = remember(version, key) { actions.stack.active }
    var page by remember { mutableStateOf(LayersPage()) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    val order = remember { TabDrag(vertical = true) }
    PanelPages(page.takeIf { p -> layers.any { it.id == p.layer } || p.pdf && actions.hasPdf } ?: LayersPage(), depth = { if (it.layer == null) 0 else if (it.merging) 2 else 1 }) { p ->
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val shown = layers.firstOrNull { it.id == p.layer }
            val back = { page = LayersPage() }
            if (p.pdf) {
                MenuBack(stringResource(R.string.pdf_layer), back)
                HideHereRow(actions, LayerStack.PDF, enabled = !actions.stack.pdfHidden, back)
                return@Column
            }
            if (shown != null) {
                if (p.merging) MergeTargets(actions, layers, shown, back)
                else LayerOptions(actions, layers, shown, onRename = { renaming = shown.id }, onMerge = { page = LayersPage(shown.id, merging = true) }, onBack = back)
                return@Column
            }
            ListRow(NnotesIcons.plus, stringResource(R.string.add_layer)) { actions.add() }
            MenuDivider()
            val caret = order.caret(layers.size)
            val card = panelColors().card
            layers.forEachIndexed { i, layer ->
                if (caret == i) DropLine(vertical = true)
                key(layer.id) {
                    ReorderItem(order, i, layer.id.toString(), layers.size, card, { from, to -> actions.moveTo(layers[from].id, layers.lastIndex - to) }) {
                        LayerRow(
                            actions, layer,
                            active = layer.id == active,
                            canUp = i > 0,
                            canDown = i < layers.lastIndex,
                            // A carried row is drawn twice, and two fields would fight over the keyboard.
                            renaming = renaming == layer.id && order.grabbed == null,
                            onRename = { on -> if (on) renaming = layer.id else if (renaming == layer.id) renaming = null },
                            onMore = { page = LayersPage(layer.id) },
                        )
                    }
                }
            }
            if (caret == layers.size) DropLine(vertical = true)
            if (actions.hasPdf) PdfRow(actions) { page = LayersPage(LayerStack.PDF) }
        }
    }
}

/** The note's PDF under its layers: it can be hidden, but not drawn on, moved or taken away. */
@Composable
private fun PdfRow(actions: LayerActions, onMore: () -> Unit) {
    val palette = LocalPalette.current
    val hidden = actions.stack.pdfHidden
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(MaterialTheme.shapes.medium).background(panelColors().card).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.pdf_layer), color = (if (hidden) palette.textDim else palette.text).toComposeColor(), fontSize = 14.sp, modifier = Modifier.weight(1f))
        EyeButton(actions, LayerStack.PDF, !hidden, onActive = false) { actions.setPdfVisible(hidden) }
        // Where a layer has its arrows, so the eyes line up.
        Box(Modifier.width(60.dp), contentAlignment = Alignment.Center) { Icon(NnotesIcons.lock, null, tint = palette.disabled.toComposeColor(), modifier = Modifier.size(18.dp)) }
        RowButton(NnotesIcons.more, stringResource(R.string.layer_options), onActive = false, onClick = onMore)
    }
}

/** Hides or shows [layer], by [onToggle]; hidden on the page in view alone, it looks different and a tap shows it there again. */
@Composable
private fun EyeButton(actions: LayerActions, layer: Int, visible: Boolean, onActive: Boolean, onToggle: () -> Unit) {
    if (visible && actions.page?.hidesLayer(layer) == true) {
        return RowButton(NnotesIcons.eyeClosed, stringResource(R.string.show_on_page), onActive) { actions.setHiddenHere(layer, false) }
    }
    RowButton(if (visible) NnotesIcons.eye else NnotesIcons.eyeOff, stringResource(if (visible) R.string.hide_layer else R.string.show_layer), onActive, onClick = onToggle)
}

/** Hides [layer] on the page in view alone; a canvas has no pages, so no such row. */
@Composable
private fun HideHereRow(actions: LayerActions, layer: Int, enabled: Boolean, onBack: () -> Unit) {
    val hidden = (actions.page ?: return).hidesLayer(layer)
    ListRow(if (hidden) NnotesIcons.eye else NnotesIcons.eyeClosed, stringResource(if (hidden) R.string.show_on_page else R.string.hide_on_page), enabled = enabled) {
        onBack()
        actions.setHiddenHere(layer, !hidden)
    }
}

/** Tap to draw on the layer, tap twice to rename it, hold to move it. */
@Composable
private fun LayerRow(
    actions: LayerActions,
    layer: Layer,
    active: Boolean,
    canUp: Boolean,
    canDown: Boolean,
    renaming: Boolean,
    onRename: (Boolean) -> Unit,
    onMore: () -> Unit,
) {
    val palette = LocalPalette.current
    val name = layerName(layer)
    // Told apart by hand: combinedClickable would hold every single tap back to wait for a second.
    val doubleTap = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var lastTap by remember { mutableLongStateOf(0L) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (active) palette.selectionBackground.toComposeColor() else panelColors().card)
            .selectable(active, enabled = !renaming, role = Role.RadioButton) {
                val now = SystemClock.uptimeMillis()
                if (now - lastTap < doubleTap) onRename(true) else actions.activate(layer.id)
                lastTap = now
            }
            .padding(start = if (renaming) 4.dp else 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (renaming) {
            LayerNameField(name) { typed ->
                if (typed != name) actions.rename(layer.id, typed)
                onRename(false)
            }
            return@Row
        }
        Text(
            name,
            color = (if (active) palette.selectionForeground else if (!layer.visible || actions.page?.hidesLayer(layer.id) == true) palette.textDim else palette.text).toComposeColor(),
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (layer.locked) RowButton(NnotesIcons.lock, stringResource(R.string.unlock_layer), active) { actions.setLocked(layer.id, false) }
        EyeButton(actions, layer.id, layer.visible, active) { actions.setVisible(layer.id, !layer.visible) }
        RowButton(NnotesIcons.arrowUp, stringResource(R.string.move_layer_up), active, canUp) { actions.move(layer.id, up = true) }
        RowButton(NnotesIcons.arrowDown, stringResource(R.string.move_layer_down), active, canDown) { actions.move(layer.id, up = false) }
        RowButton(NnotesIcons.more, stringResource(R.string.layer_options), active, onClick = onMore)
    }
}

/** The name typed in its row, kept however the field goes away: Done, a tap elsewhere or the panel closing. */
@Composable
private fun RowScope.LayerNameField(name: String, onDone: (String) -> Unit) {
    var raw by remember { mutableStateOf(name) }
    var done by remember { mutableStateOf(false) }
    val finish by rememberUpdatedState(onDone)
    val commit = { if (!done) { done = true; finish(raw) } }
    DisposableEffect(Unit) { onDispose { commit() } }
    FieldFrame(Modifier.weight(1f)) {
        NativeField(raw, { raw = it }, Modifier.weight(1f), maxLen = 60, autoFocus = true, textSp = 14f, onDone = commit, onBlur = commit)
    }
}

@Composable
private fun RowButton(icon: ImageVector, label: String, onActive: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val tint = when {
        onActive -> palette.selectionForeground.toComposeColor().copy(alpha = if (enabled) 1f else 0.4f)
        enabled -> palette.textDim.toComposeColor()
        else -> palette.disabled.toComposeColor()
    }
    Box(
        Modifier.width(30.dp).fillMaxHeight().clip(MaterialTheme.shapes.small).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp))
    }
}

/** What the three dots open: everything that can be done to [layer], as rows. */
@Composable
private fun LayerOptions(actions: LayerActions, layers: List<Layer>, layer: Layer, onRename: () -> Unit, onMerge: () -> Unit, onBack: () -> Unit) {
    val id = layer.id
    MenuBack(layerName(layer), onBack)
    ListRow(NnotesIcons.edit, stringResource(R.string.rename)) { onBack(); onRename() }
    ListRow(
        if (layer.locked) NnotesIcons.unlock else NnotesIcons.lock,
        stringResource(if (layer.locked) R.string.unlock_layer else R.string.lock_layer),
    ) { onBack(); actions.setLocked(id, !layer.locked) }
    HideHereRow(actions, id, enabled = layer.visible, onBack)
    MenuDivider()
    DisposableEffect(id) { onDispose { actions.endFade() } }
    Column(Modifier.padding(horizontal = 12.dp)) {
        PanelSlider(
            stringResource(R.string.caption_opacity), "${layer.opacity}%", layer.opacity.toFloat(), Layer.MIN_OPACITY.toFloat()..100f,
            onChangeFinished = actions::endFade, buttonStep = 5f,
        ) { actions.fade(id, it.roundToInt()) }
        PanelToggle(stringResource(R.string.filter_multiply), layer.multiply) { actions.setMultiply(id, it) }
    }
    MenuDivider()
    ListRow(NnotesIcons.cut, stringResource(R.string.cut), enabled = layers.size > 1) { onBack(); actions.copyLayer(id, cut = true) }
    ListRow(NnotesIcons.copy, stringResource(R.string.copy)) { onBack(); actions.copyLayer(id) }
    ListRow(NnotesIcons.paste, stringResource(R.string.paste), enabled = actions.canPasteLayer) { onBack(); actions.pasteLayer(id) }
    ListRow(NnotesIcons.duplicate, stringResource(R.string.duplicate)) { onBack(); actions.duplicate(id) }
    MenuDivider()
    ListRow(NnotesIcons.arrowDownToLine, stringResource(R.string.merge_with), enabled = layers.any { actions.canMerge(id, it.id) }, next = true, onClick = onMerge)
    if (actions.canMoveSelection) ListRow(NnotesIcons.toLayer, stringResource(R.string.move_selection_here), enabled = actions.canTakeSelection(id)) { onBack(); actions.moveSelection(id) }
    MenuDivider()
    ListRow(NnotesIcons.trash, stringResource(R.string.delete), danger = true, enabled = layers.size > 1) { onBack(); actions.delete(id) }
}

/** The list while [from] waits for the layer to go into: a tap on one merges. */
@Composable
private fun MergeTargets(actions: LayerActions, layers: List<Layer>, from: Layer, onDone: () -> Unit) {
    PanelCaption(stringResource(R.string.merge_with))
    for (layer in layers) {
        val source = layer.id == from.id
        ListRow(NnotesIcons.layers, layerName(layer), selected = source, enabled = source || actions.canMerge(from.id, layer.id)) {
            if (!source) { onDone(); actions.merge(from.id, layer.id) }
        }
    }
    MenuDivider()
    ListRow(NnotesIcons.close, stringResource(R.string.cancel), onClick = onDone)
}
