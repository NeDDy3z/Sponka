package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.neddy.nnotes.R
import com.neddy.nnotes.core.history.Command
import com.neddy.nnotes.core.history.CompositeCommand
import com.neddy.nnotes.core.history.EditLayers
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.Layer
import com.neddy.nnotes.core.model.LayerStack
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

    /** Bumped on every layer change, undo and redo included, so the panel redraws. */
    var version by mutableIntStateOf(0)
        private set

    /** The selected items, for "Move to layer". */
    protected abstract fun selected(): List<CanvasItem>

    /** Puts every item list back in layer order, [onTop] over the rest of its layer, and gives the applied reorders. */
    protected abstract fun regroup(onTop: Set<CanvasItem> = emptySet()): List<Command>

    /** Every item on [layer]. */
    protected abstract fun itemsOn(layer: Int): List<CanvasItem>

    /** Puts copies of the items on layer [from] on layer [to], applied. */
    protected abstract fun copyItems(from: Int, to: Int): List<Command>

    /** Removes every item on [layer], applied; null when it has none. */
    protected abstract fun removeItemsOn(layer: Int): Command?

    /** Puts [items] on [layer], applied. */
    protected abstract fun relayer(items: List<CanvasItem>, layer: Int): Command

    /** Runs [build] with the selection dropped, then records what it did and repaints. */
    protected abstract fun commit(build: () -> Command?)

    /** Shows or hides what is on the [toggled] layers; the paged editor repaints by itself. */
    protected open fun repaint(toggled: Set<Int>) {}

    /** Saves a change no one undoes (the active layer). */
    protected abstract fun touched()

    fun changed(toggled: Set<Int> = emptySet()) {
        version++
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
            CompositeCommand(listOf(e) + copyItems(id, copy))
        }
    }

    /** The layer under [id], when merging into it would neither show nor hide anything, nor touch a locked layer. */
    fun mergeTarget(id: Int): Layer? {
        val i = stack.layers.indexOfFirst { it.id == id }
        val layer = stack.layers.getOrNull(i) ?: return null
        return stack.layers.getOrNull(i - 1)?.takeIf { it.visible == layer.visible && !it.locked && !layer.locked }
    }

    /** Puts everything on layer [id] over what the layer below holds, and takes [id] away. */
    fun mergeDown(id: Int) {
        val below = mergeTarget(id)?.id ?: return
        commit {
            val moved = itemsOn(id).takeIf { it.isNotEmpty() }?.let { relayer(it, below) }
            val e = edit { s ->
                s.layers.removeAll { it.id == id }
                if (s.active == id) s.active = below
            }
            CompositeCommand(listOfNotNull(moved, e))
        }
    }

    fun delete(id: Int) {
        if (stack.layers.size <= 1) return
        commit {
            val erase = removeItemsOn(id)
            val e = edit { s ->
                s.layers.removeAll { it.id == id }
                if (s.active == id) s.active = s.layers.last().id
            }
            CompositeCommand(listOfNotNull(erase, e))
        }
    }

    val canMoveSelection: Boolean get() = selected().isNotEmpty()

    fun moveSelection(id: Int) {
        val items = selected()
        if (items.isEmpty()) return
        commit { CompositeCommand(listOf(relayer(items, id)) + regroup(onTop = items.toSet())) }
    }
}

/** The name a layer shows: its own, or "Layer N" by its place from the bottom. */
@Composable
internal fun layerName(layer: Layer, index: Int): String = layer.name.ifBlank { stringResource(R.string.layer_n, index + 1) }

private val ROW = 48.dp

/** The toolbar's way to the layers, lit while something other than the bottom layer is drawn on. */
@Composable
internal fun LayersButton(owner: Editor, actions: LayerActions, key: Any?) {
    var open by remember { mutableStateOf(false) }
    val above = remember(actions.version, key) { actions.stack.let { it.active != it.layers[0].id } }
    SettingsButton(open, { open = it }, NnotesIcons.layers, stringResource(R.string.layers), lit = above) {
        LayersPane(owner, actions, key)
    }
}

/** The layers of the open file, or for one still in an old format, which holds none, the way to convert it. */
@Composable
internal fun LayersPane(owner: Editor, actions: LayerActions, key: Any?) {
    if (!owner.oldFormatOpen || !actions.stack.isDefault) return LayersList(actions, key)
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.old_format_note), color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp)
        if (owner.canConvertOpenFile) DialogButtons { DialogButton(stringResource(R.string.convert), ButtonKind.CONFIRM) { owner.convertOpenFile() } }
    }
}

/** The layer list, top layer first: tap to draw on it, an eye to hide it, a grip to move it, and a menu per row. */
@Composable
private fun LayersList(actions: LayerActions, key: Any? = null) {
    val palette = LocalPalette.current
    val version = actions.version
    val layers = remember(version, key) { actions.stack.layers.toList() }
    val active = remember(version, key) { actions.stack.active }
    var renaming by remember { mutableStateOf<Layer?>(null) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)
                .fillMaxWidth()
                .height(44.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(palette.selectionBackground.toComposeColor())
                .clickable(role = Role.Button) { actions.add() },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(NnotesIcons.plus, null, tint = palette.selectionForeground.toComposeColor(), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.add_layer), color = palette.selectionForeground.toComposeColor(), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        // A plain column, not a lazy one: a note has a handful of layers, and the canvas panel already scrolls.
        // Dragging moves the rows at once, and the layers once it ends.
        val rows = remember(layers) { layers.indices.reversed().toList().toMutableStateList() }
        var dragging by remember(layers) { mutableStateOf<Int?>(null) }
        var drift by remember(layers) { mutableFloatStateOf(0f) }
        val rowPx = with(LocalDensity.current) { ROW.toPx() }
        for (i in rows) {
            val layer = layers[i]
            key(layer.id) {
                val grip = Modifier.pointerInput(layers, i) {
                    detectVerticalDragGestures(
                        onDragStart = { dragging = i; drift = 0f },
                        onDragEnd = { dragging = null; drift = 0f; actions.moveTo(layer.id, rows.lastIndex - rows.indexOf(i)) },
                        onDragCancel = { dragging = null; drift = 0f; rows.sortDescending() },
                    ) { change, dy ->
                        change.consume()
                        drift += dy
                        val from = rows.indexOf(i)
                        val to = (from + (drift / rowPx).roundToInt()).coerceIn(0, rows.lastIndex)
                        if (to != from) {
                            rows.add(to, rows.removeAt(from))
                            drift -= (to - from) * rowPx
                        }
                    }
                }
                val lifted = dragging == i
                Box(Modifier.zIndex(if (lifted) 1f else 0f).graphicsLayer { translationY = if (lifted) drift else 0f; alpha = if (lifted) 0.85f else 1f }) {
                    LayerRow(actions, layer, i, layers.size, layer.id == active, grip.takeIf { layers.size > 1 }) { renaming = layer }
                }
            }
        }
    }
    renaming?.let { layer ->
        var name by remember(layer) { mutableStateOf(layer.name) }
        val rename = { actions.rename(layer.id, name); renaming = null }
        SheetDialog(
            title = stringResource(R.string.rename_layer),
            onDismiss = { renaming = null },
            foot = { ConfirmButtons(stringResource(R.string.rename), { renaming = null }, onConfirm = rename) },
        ) {
            DialogField(name, { name = it }, onDone = rename)
        }
    }
}

@Composable
private fun LayerRow(actions: LayerActions, layer: Layer, index: Int, count: Int, active: Boolean, grip: Modifier?, onRename: () -> Unit) {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    val dim = palette.textDim.toComposeColor()
    Row(
        Modifier
            .fillMaxWidth()
            .height(ROW)
            .background(if (active) palette.selectionBackground.toComposeColor() else androidx.compose.ui.graphics.Color.Transparent)
            .selectable(active, role = Role.RadioButton) { actions.activate(layer.id) }
            .padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            layerName(layer, index),
            color = if (!layer.visible) dim else if (active) accent else palette.text.toComposeColor(),
            fontWeight = if (active) FontWeight.Medium else null,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (layer.locked) IconButton(onClick = { actions.setLocked(layer.id, false) }, modifier = Modifier.size(36.dp)) {
            Icon(NnotesIcons.lock, stringResource(R.string.unlock_layer), tint = accent, modifier = Modifier.size(16.dp))
        }
        val eye = stringResource(if (layer.visible) R.string.hide_layer else R.string.show_layer)
        IconButton(onClick = { actions.setVisible(layer.id, !layer.visible) }, modifier = Modifier.size(36.dp)) {
            Icon(if (layer.visible) NnotesIcons.eye else NnotesIcons.eyeOff, eye, tint = dim, modifier = Modifier.size(16.dp))
        }
        if (grip != null) Box(grip.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Icon(NnotesIcons.grip, stringResource(R.string.drag_to_reorder), tint = dim, modifier = Modifier.size(16.dp))
        }
        LayerMenu(actions, layer, index, count, onRename)
    }
}

/** A layer row's three-dot menu. */
@Composable
private fun LayerMenu(actions: LayerActions, layer: Layer, index: Int, count: Int, onRename: () -> Unit) {
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        Tooltip(stringResource(R.string.layer_options)) {
            IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
                Icon(NnotesIcons.more, stringResource(R.string.layer_options), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem(stringResource(R.string.rename), NnotesIcons.edit, onClick = { open = false; onRename() })
            MenuItem(
                stringResource(if (layer.locked) R.string.unlock_layer else R.string.lock_layer),
                if (layer.locked) NnotesIcons.unlock else NnotesIcons.lock,
                onClick = { open = false; actions.setLocked(layer.id, !layer.locked) },
            )
            MenuItem(stringResource(R.string.duplicate), NnotesIcons.duplicate, onClick = { open = false; actions.duplicate(layer.id) })
            MenuItem(stringResource(R.string.merge_down), NnotesIcons.arrowDownToLine, enabled = actions.mergeTarget(layer.id) != null, onClick = { open = false; actions.mergeDown(layer.id) })
            MenuItem(stringResource(R.string.move_layer_up), NnotesIcons.arrowUp, enabled = index < count - 1, onClick = { open = false; actions.move(layer.id, up = true) })
            MenuItem(stringResource(R.string.move_layer_down), NnotesIcons.arrowDown, enabled = index > 0, onClick = { open = false; actions.move(layer.id, up = false) })
            MenuItem(stringResource(R.string.move_selection_here), NnotesIcons.layers, enabled = actions.canMoveSelection, onClick = { open = false; actions.moveSelection(layer.id) })
            MenuItem(stringResource(R.string.delete), NnotesIcons.trash, enabled = count > 1, danger = true, onClick = { open = false; actions.delete(layer.id) })
        }
    }
}
