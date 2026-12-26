package com.neddy.nnotes.core.history

import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.LayerStack
import com.neddy.nnotes.core.model.Page

/** The layer list itself changed (added, renamed, hidden, locked, reordered, made active). Repaints everything. */
class EditLayers(
    private val stack: LayerStack,
    private val before: LayerStack,
    private val after: LayerStack,
    private val onChange: () -> Unit = {},
) : Command {
    override fun redo() {
        stack.restore(after)
        onChange()
    }

    override fun undo() {
        stack.restore(before)
        onChange()
    }
}

/** Items put on [layer]. Their place in the list is a separate reorder in the same step. */
class SetItemLayer(private val items: List<CanvasItem>, private val layer: Int) : Command {
    private val before = items.map { it.layer }

    override fun redo() {
        for (item in items) item.layer = layer
    }

    override fun undo() {
        items.forEachIndexed { i, item -> item.layer = before[i] }
    }

    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>> = pagedItems(items, locate)
}
