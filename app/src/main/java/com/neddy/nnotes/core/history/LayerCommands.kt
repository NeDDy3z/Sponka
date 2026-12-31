package com.neddy.nnotes.core.history

import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.LayerStack
import com.neddy.nnotes.core.model.Page

/** The layer list itself changed (added, renamed, hidden, locked, reordered, made active). [onChange] is told which layers were shown or hidden. */
class EditLayers(
    private val stack: LayerStack,
    private val before: LayerStack,
    private val after: LayerStack,
    private val onChange: (toggled: Set<Int>) -> Unit = {},
) : Command {
    private val toggled = before.layers.filter { l -> after.byId(l.id)?.let { it.visible != l.visible } == true }.mapTo(HashSet()) { it.id }
        .also { if (before.pdfHidden != after.pdfHidden) it += LayerStack.PDF }
    private val restyled = before.layers.any { l -> after.byId(l.id)?.let { it.opacity != l.opacity || it.multiply != l.multiply } == true }

    override fun redo() {
        stack.restore(after)
        onChange(toggled)
    }

    override fun undo() {
        stack.restore(before)
        onChange(toggled)
    }

    /** Only showing, hiding, fading or blending a layer looks different by itself; a reorder's items move in a step of their own. */
    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>>? = if (toggled.isEmpty() && !restyled) emptyList() else null
}

/** What one page hides on its own changed. [onChange] is told which layers were shown or hidden there. */
class HideOnPage(private val page: Page, private val after: Set<Int>, private val onChange: (toggled: Set<Int>) -> Unit = {}) : Command {
    private val before = page.hiddenLayers
    private val toggled = (before - after) + (after - before)

    override fun redo() {
        page.hiddenLayers = after
        onChange(toggled)
    }

    override fun undo() {
        page.hiddenLayers = before
        onChange(toggled)
    }

    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>> = page.items.filter { it.layer in toggled }.map { page to it }
}

/**
 * The layer a tool kept to [key] draws on, or without one the [LayerStack.landing] layer. One this
 * file has not got is made on top when it [holdsLayers]; the step that made it comes along.
 */
fun LayerStack.layerFor(key: String?, holdsLayers: Boolean, page: Page? = null, onChange: (toggled: Set<Int>) -> Unit): Pair<Int, Command?> {
    if (key == null) return landing(page) to null
    keyed(key)?.let { return it.id to null }
    if (!holdsLayers) return landing(page) to null
    val made = blank(key)
    val after = copy().also { it.layers.add(made) }
    return made.id to EditLayers(this, copy(), after, onChange).also(Command::redo)
}

/** [add] and what [made] its layer, as one step. */
fun withLayer(made: Command?, add: Command): Command = if (made == null) add else CompositeCommand(listOf(made, add))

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
