package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    /** Puts every item list back in layer order and gives the applied reorders. */
    protected abstract fun regroup(): List<Command>

    /** Removes every item on [layer], applied; null when it has none. */
    protected abstract fun removeItemsOn(layer: Int): Command?

    /** Puts [items] on [layer], applied. */
    protected abstract fun relayer(items: List<CanvasItem>, layer: Int): Command

    /** Runs [build] with the selection dropped, then records what it did and repaints. */
    protected abstract fun commit(build: () -> Command?)

    /** Repaints after an undo or redo of a layer change; the paged editor already does that itself. */
    protected open fun repaint() {}

    /** Saves a change no one undoes (the active layer). */
    protected abstract fun touched()

    fun changed() {
        version++
        repaint()
    }

    private fun edit(change: (LayerStack) -> Unit): Command {
        val before = stack.copy()
        change(stack)
        return EditLayers(stack, before, stack.copy(), ::changed)
    }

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
        commit {
            val e = edit { s -> s.layers.add(j, s.layers.removeAt(i)) }
            CompositeCommand(listOf(e) + regroup())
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
        commit { CompositeCommand(listOf(relayer(items, id)) + regroup()) }
    }
}

/** The name a layer shows: its own, or "Layer N" by its place from the bottom. */
@Composable
internal fun layerName(layer: Layer, index: Int): String = layer.name.ifBlank { stringResource(R.string.layer_n, index + 1) }

/** The layer list, top layer first: tap to draw on it, eye and lock toggles, and a menu per row. */
@Composable
internal fun LayersList(actions: LayerActions, key: Any? = null) {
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
        for ((row, i) in layers.indices.reversed().withIndex()) {
            key(layers[i].id) {
                if (row > 0) Box(Modifier.padding(start = 14.dp, end = 8.dp).fillMaxWidth().height(1.dp).background(palette.border.toComposeColor()))
                LayerRow(actions, layers[i], i, layers.size, layers[i].id == active) { renaming = layers[i] }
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
private fun LayerRow(actions: LayerActions, layer: Layer, index: Int, count: Int, active: Boolean, onRename: () -> Unit) {
    val palette = LocalPalette.current
    val accent = palette.accent.toComposeColor()
    val dim = palette.textDim.toComposeColor()
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(if (active) palette.selectionBackground.toComposeColor() else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { actions.activate(layer.id) }
            .padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            layerName(layer, index),
            color = if (active) accent else if (layer.visible) palette.text.toComposeColor() else dim,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        val eye = stringResource(if (layer.visible) R.string.hide_layer else R.string.show_layer)
        IconButton(onClick = { actions.setVisible(layer.id, !layer.visible) }, modifier = Modifier.size(36.dp)) {
            Icon(if (layer.visible) NnotesIcons.eye else NnotesIcons.eyeOff, eye, tint = dim, modifier = Modifier.size(16.dp))
        }
        val lock = stringResource(if (layer.locked) R.string.unlock_layer else R.string.lock_layer)
        IconButton(onClick = { actions.setLocked(layer.id, !layer.locked) }, modifier = Modifier.size(36.dp)) {
            Icon(if (layer.locked) NnotesIcons.lock else NnotesIcons.unlock, lock, tint = if (layer.locked) accent else dim, modifier = Modifier.size(16.dp))
        }
        LayerMenu(actions, layer, index, count, onRename)
    }
}

/** A layer row's three-dot menu: rename, move up or down, take the selection, delete. */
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
            MenuItem(stringResource(R.string.move_layer_up), NnotesIcons.arrowUp, enabled = index < count - 1, onClick = { open = false; actions.move(layer.id, up = true) })
            MenuItem(stringResource(R.string.move_layer_down), NnotesIcons.arrowDown, enabled = index > 0, onClick = { open = false; actions.move(layer.id, up = false) })
            MenuItem(stringResource(R.string.move_selection_here), NnotesIcons.layers, enabled = actions.canMoveSelection, onClick = { open = false; actions.moveSelection(layer.id) })
            MenuItem(stringResource(R.string.delete), NnotesIcons.trash, enabled = count > 1, danger = true, onClick = { open = false; actions.delete(layer.id) })
        }
    }
}
