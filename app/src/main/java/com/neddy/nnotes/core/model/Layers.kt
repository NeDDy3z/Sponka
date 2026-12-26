package com.neddy.nnotes.core.model

/** One user layer. A blank [name] shows as "Layer N" in the user's language. */
data class Layer(val id: Int, val name: String = "", val visible: Boolean = true, val locked: Boolean = false) {
    /** How a tool kept to this layer remembers it, in every file: by name, or by number while it has none. */
    val key: String get() = name.ifBlank { numberKey(id) }

    companion object {
        fun numberKey(id: Int) = "#${id + 1}"
    }
}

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

    /** The layer a tool that remembers [key] draws on, if this file has it. */
    fun keyed(key: String): Layer? = layers.firstOrNull { it.name == key } ?: layers.firstOrNull { Layer.numberKey(it.id) == key }

    /** A new layer that [key] will find. */
    fun blank(key: String): Layer =
        key.removePrefix("#").toIntOrNull()?.minus(1)?.takeIf { it >= 0 && Layer.numberKey(it) == key && byId(it) == null }?.let { Layer(it) }
            ?: Layer(nextId(), key)

    /** Whether a tool kept to [key], or to the active layer without one, can draw: a layer still missing is made when the file [holdsLayers]. */
    fun takes(key: String?, holdsLayers: Boolean): Boolean {
        val own = key?.let(::keyed)
        return own == null && key != null && holdsLayers || open(own?.id ?: active)
    }

    /** Where [id] sits from the bottom; an id no layer has (a file edited by hand) counts as the bottom. */
    fun rank(id: Int): Int = layers.indexOfFirst { it.id == id }.coerceAtLeast(0)

    fun nextId(): Int = (layers.maxOf { it.id }) + 1

    /** The page's own scanned or imported picture belongs to the page, so hiding a layer leaves it. */
    fun shows(item: CanvasItem): Boolean = isPaper(item) || byId(item.layer)?.visible ?: true

    /** Whether [layer] takes edits: it is there, shown and unlocked. */
    fun open(layer: Int): Boolean = byId(layer)?.let { it.visible && !it.locked } == true

    /** Can be picked, erased, filled against or moved: its layer is shown and unlocked, and it is not locked itself. */
    fun editable(item: CanvasItem): Boolean {
        if (item.locked) return false
        val layer = byId(item.layer) ?: return true
        return layer.visible && !layer.locked
    }

    /** [editable], and on the active layer unless [allLayers]. */
    fun reaches(item: CanvasItem, allLayers: Boolean): Boolean = editable(item) && (allLayers || item.layer == active)

    /** The layer that takes what is inserted or pasted: the active one, or the topmost open one while that is hidden or locked. */
    val landing: Int get() = if (open(active)) active else layers.lastOrNull { open(it.id) }?.id ?: active

    /** The slot a new item on [layer] goes in: just above the topmost item at or below that layer. */
    fun insertIndex(items: List<CanvasItem>, layer: Int = active): Int {
        val r = rank(layer)
        val base = paperCount(items)
        for (i in items.indices.reversed()) if (i >= base && rank(items[i].layer) <= r) return i + 1
        return base
    }

    /** The slot at the very bottom of [layer]: just above every item on a lower layer. */
    fun bottomIndex(items: List<CanvasItem>, layer: Int = active): Int {
        val r = rank(layer)
        for (i in paperCount(items) until items.size) if (rank(items[i].layer) >= r) return i
        return items.size
    }

    /** The layer and slot for a dropped colour's fill: just over [above], or else at the bottom of the lowest open layer from there up. Null when none is open. */
    fun fillSlot(items: List<CanvasItem>, above: CanvasItem?): Pair<Int, Int>? {
        val at = above?.let { a -> items.indexOfFirst { it === a } } ?: -1
        if (at >= 0 && open(above!!.layer)) return above.layer to at + 1
        val layer = layers.drop(if (at >= 0) rank(above!!.layer) else 0).firstOrNull { open(it.id) }?.id ?: return null
        val slot = bottomIndex(items, layer)
        return layer to if (at < 0) maxOf(slot, minOf(PageLayers.underText(items), insertIndex(items, layer))) else slot
    }

    /** [items] regrouped into layer order, keeping their order within each layer. */
    fun sorted(items: List<CanvasItem>): List<CanvasItem> = paperCount(items).let { n -> items.take(n) + items.drop(n).sortedBy { rank(it.layer) } }

    fun inOrder(items: List<CanvasItem>): Boolean = items.asSequence().drop(paperCount(items)).zipWithNext().all { (a, b) -> rank(a.layer) <= rank(b.layer) }

    /** Makes [items], from another time or note, fit this stack: on layers it has, in its order. */
    fun fit(items: MutableList<CanvasItem>) {
        adopt(items)
        if (inOrder(items)) return
        val new = sorted(items)
        items.clear()
        items.addAll(new)
    }

    /**
     * Where the content of each layer in [from] goes when it joins this document: onto the same
     * layer here, else onto a copy of it when [grow] allows one, else [landing].
     */
    fun matching(from: LayerStack, used: Set<Int>, grow: Boolean): Map<Int, Int> {
        val single = from.layers.size == 1
        return from.layers.filter { it.id in used }.associate { theirs ->
            val same = layers.firstOrNull { it.copy(id = theirs.id) == theirs && (it.name.isNotEmpty() || it.id == theirs.id) }
            theirs.id to when {
                same != null -> same.id
                single || !grow -> landing
                else -> theirs.copy(id = nextId()).also(layers::add).id
            }
        }
    }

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

        private fun isPaper(item: CanvasItem) = (item as? ImageItem)?.paper == true

        /** How many of [items] are the page's own pictures at the very bottom, which lie under every layer. */
        private fun paperCount(items: List<CanvasItem>): Int = items.indexOfFirst { !isPaper(it) }.let { if (it < 0) items.size else it }
    }
}

/** [this] without the items on hidden layers: what every painter and export draws. */
fun List<CanvasItem>.shownOn(stack: LayerStack): List<CanvasItem> = if (stack.layers.all { it.visible }) this else filter(stack::shows)

/** Puts [item] on [layer], above what that layer already holds on this page. */
fun Page.addOnLayer(stack: LayerStack, item: CanvasItem, layer: Int = stack.landing) {
    item.layer = layer
    items.add(stack.insertIndex(items, item.layer), item)
}

/** [addOnLayer] for several items, kept in their order; with [keep], each on the layer it names while that is open. */
fun Page.addAllOnLayer(stack: LayerStack, added: List<CanvasItem>, keep: Boolean = false) {
    for (item in added) {
        if (!keep || !stack.open(item.layer)) item.layer = stack.landing
        items.add(stack.insertIndex(items, item.layer), item)
    }
}
