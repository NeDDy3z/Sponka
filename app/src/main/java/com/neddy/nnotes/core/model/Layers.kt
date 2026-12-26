package com.neddy.nnotes.core.model

/** One user layer. A blank [name] shows as "Layer N" in the user's language. */
data class Layer(val id: Int, val name: String = "", val visible: Boolean = true, val locked: Boolean = false)

/**
 * A document's layers, bottom first, and the one new content goes on. Items say which layer they
 * are on through [CanvasItem.layer]; the item lists stay single and flat, kept grouped in this
 * order, so everything that reads z-order from list order keeps working unchanged.
 */
class LayerStack(layers: List<Layer> = listOf(Layer(DEFAULT_ID))) {
    val layers: MutableList<Layer> = layers.ifEmpty { listOf(Layer(DEFAULT_ID)) }.toMutableList()

    var active: Int = this.layers.last().id
        set(value) {
            field = if (byId(value) != null) value else layers.last().id
        }

    /** True for a note or canvas that never had layers touched: nothing to save. */
    val isDefault: Boolean get() = layers.size == 1 && layers[0] == Layer(DEFAULT_ID)

    fun byId(id: Int): Layer? = layers.firstOrNull { it.id == id }

    /** Where [id] sits from the bottom; an id no layer has (a file edited by hand) counts as the bottom. */
    fun rank(id: Int): Int = layers.indexOfFirst { it.id == id }.coerceAtLeast(0)

    fun nextId(): Int = (layers.maxOf { it.id }) + 1

    fun shows(item: CanvasItem): Boolean = byId(item.layer)?.visible ?: true

    /** Can be picked, erased, filled against or moved: its layer is shown and unlocked, and it is not locked itself. */
    fun editable(item: CanvasItem): Boolean {
        if (item.locked) return false
        val layer = byId(item.layer) ?: return true
        return layer.visible && !layer.locked
    }

    val activeEditable: Boolean get() = byId(active)?.let { it.visible && !it.locked } ?: true

    /** The slot a new item on [layer] goes in: just above the topmost item at or below that layer. */
    fun insertIndex(items: List<CanvasItem>, layer: Int = active): Int {
        val r = rank(layer)
        for (i in items.indices.reversed()) if (rank(items[i].layer) <= r) return i + 1
        return 0
    }

    /** The slot at the very bottom of [layer]: just above every item on a lower layer. */
    fun bottomIndex(items: List<CanvasItem>, layer: Int = active): Int {
        val r = rank(layer)
        return items.indexOfFirst { rank(it.layer) >= r }.let { if (it < 0) items.size else it }
    }

    /** [items] regrouped into layer order, keeping their order within each layer. */
    fun sorted(items: List<CanvasItem>): List<CanvasItem> = items.sortedBy { rank(it.layer) }

    fun inOrder(items: List<CanvasItem>): Boolean = items.zipWithNext().all { (a, b) -> rank(a.layer) <= rank(b.layer) }

    /** Puts every item that names a layer this stack has not got onto the bottom layer. */
    fun adopt(items: Iterable<CanvasItem>) {
        val bottom = layers[0].id
        for (item in items) if (byId(item.layer) == null) item.layer = bottom
    }

    fun copy(): LayerStack = LayerStack(layers.toList()).also { it.active = active }

    fun restore(from: LayerStack) {
        layers.clear()
        layers.addAll(from.layers)
        active = from.active
    }

    companion object {
        const val DEFAULT_ID = 0
    }
}

/** [this] without the items on hidden layers: what every painter and export draws. */
fun List<CanvasItem>.shownOn(stack: LayerStack): List<CanvasItem> = if (all(stack::shows)) this else filter(stack::shows)

/** Puts [item] on [stack]'s active layer, above what that layer already holds on this page. */
fun Page.addOnLayer(stack: LayerStack, item: CanvasItem) {
    item.layer = stack.active
    items.add(stack.insertIndex(items, item.layer), item)
}

/** [addOnLayer] for several items, kept in their order. */
fun Page.addAllOnLayer(stack: LayerStack, added: List<CanvasItem>) {
    for (item in added) item.layer = stack.active
    items.addAll(stack.insertIndex(items, stack.active), added)
}
