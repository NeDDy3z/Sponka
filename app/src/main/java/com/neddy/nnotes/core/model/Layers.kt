package com.neddy.nnotes.core.model

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.pal.BlendMode
import com.neddy.nnotes.core.pal.Renderer

/** One user layer. A blank [name] shows as "Layer N" in the user's language. [opacity] is in percent. */
data class Layer(
    val id: Int,
    val name: String = "",
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Int = 100,
    val multiply: Boolean = false,
) {
    /** Painted item by item, with nothing done to the layer as a whole. */
    val plain: Boolean get() = opacity >= 100 && !multiply

    val alpha: Double get() = opacity / 100.0
    val blend: BlendMode get() = if (multiply) BlendMode.MULTIPLY else BlendMode.SRC_OVER

    /** How a tool kept to this layer remembers it, in every file: by name, or by number while it has none. */
    val key: String get() = name.ifBlank { numberKey(id) }

    companion object {
        /** The least a layer fades to: hiding it is what the eye is for. */
        const val MIN_OPACITY = 10

        fun numberKey(id: Int) = "#${id + 1}"
    }
}

/** Tape and recordings are on no layer: always shown, never locked with one, and above them all. */
val CanvasItem.layerless: Boolean get() = this is TapeItem || this is AudioItem

/**
 * A document's layers, bottom first, and the one new content goes on. Items say which layer they
 * are on through [CanvasItem.layer]; the item lists stay single and flat, kept grouped in this
 * order, so everything that reads z-order from list order keeps working unchanged.
 */
class LayerStack(layers: List<Layer> = listOf(Layer(DEFAULT_ID))) {
    /** Swapped whole when a document's own stack changes size, so thumbnails can read it off the main thread. */
    @Volatile
    var layers: MutableList<Layer> = layers.ifEmpty { listOf(Layer(DEFAULT_ID)) }.toMutableList()
        private set

    var active: Int = this.layers.last().id
        set(value) {
            field = if (byId(value) != null) value else layers.last().id
        }

    /** Whether the note's PDF is hidden. It is no layer, but shows under them in the list, as [PDF]. */
    var pdfHidden = false

    /** Set on a copy for an export of everything: nothing on it counts as hidden. */
    var showsAll = false

    /** True for a note or canvas that never had layers touched: nothing to save. */
    val isDefault: Boolean get() = layers.size == 1 && layers[0] == Layer(DEFAULT_ID) && !pdfHidden

    /** This stack as a painter off the main thread can read it, or null when every layer paints [Layer.plain]. */
    fun looks(): LayerStack? = if (layers.all { it.plain }) null else copy()

    /** The layer [item] is on, when that fades or blends as a whole. */
    fun lookOf(item: CanvasItem): Layer? = if (item.layerless || isPaper(item)) null else byId(item.layer)?.takeUnless { it.plain }

    val multiplies: Boolean get() = layers.any { it.multiply }

    fun byId(id: Int): Layer? = layers.firstOrNull { it.id == id }

    /** The layer a tool that remembers [key] draws on, if this file has it. */
    fun keyed(key: String): Layer? = layers.firstOrNull { it.name == key } ?: layers.firstOrNull { Layer.numberKey(it.id) == key }

    /** A new layer that [key] will find. */
    fun blank(key: String): Layer =
        key.removePrefix("#").toIntOrNull()?.minus(1)?.takeIf { it >= 0 && Layer.numberKey(it) == key && byId(it) == null }?.let { Layer(it) }
            ?: Layer(nextId(), key)

    /** Whether a tool kept to [key], or to the active layer without one, can draw: a layer still missing is made when the file [holdsLayers]. */
    fun takes(key: String?, holdsLayers: Boolean, page: Page? = null): Boolean {
        val own = key?.let(::keyed)
        return own == null && key != null && holdsLayers || open(own?.id ?: active, page)
    }

    /** Where [id] sits from the bottom; an id no layer has (a file edited by hand) counts as the bottom. */
    fun rank(id: Int): Int = layers.indexOfFirst { it.id == id }.coerceAtLeast(0)

    private fun rank(item: CanvasItem): Int = if (item.layerless) Int.MAX_VALUE else rank(item.layer)

    fun nextId(): Int = (layers.maxOf { it.id }) + 1

    /** Whether [item], on [page] of a note, shows. The page's own scanned or imported picture belongs to the page, so hiding a layer leaves it. */
    fun shows(item: CanvasItem, page: Page? = null): Boolean = showsAll || item.layerless || isPaper(item) || visible(item.layer, page)

    private fun visible(layer: Int, page: Page?): Boolean = byId(layer)?.visible ?: true && page?.hidesLayer(layer) != true

    /** Whether the PDF page under [page] shows; its text can only be found, marked and followed while it does. */
    fun showsPdf(page: Page): Boolean = showsAll || !pdfHidden && !page.hidesLayer(PDF)

    /** Whether any of [pages] holds something this stack keeps from showing. */
    fun hidesOn(pages: List<Page>): Boolean =
        pages.any { p -> p.pdfPage != null && !showsPdf(p) || p.items.any { !shows(it, p) } }

    /** The stack an export draws by: with [all], a copy that shows everything. */
    fun forExport(all: Boolean): LayerStack = if (all) copy().also { it.showsAll = true } else this

    /** Whether [layer] takes edits, on [page] of a note: it is there, shown and unlocked. */
    fun open(layer: Int, page: Page? = null): Boolean = byId(layer)?.let { !it.locked && visible(layer, page) } == true

    /** Whether the layer [item] is on lets it be edited; a lock of its own does not count. */
    fun open(item: CanvasItem, page: Page? = null): Boolean =
        item.layerless || visible(item.layer, page) && byId(item.layer)?.locked != true

    /** Can be picked, erased, filled against or moved: its layer is shown and unlocked, and it is not locked itself. */
    fun editable(item: CanvasItem, page: Page? = null): Boolean = !item.locked && open(item, page)

    /** [editable], and unless [allLayers] on the active layer or on none. */
    fun reaches(item: CanvasItem, allLayers: Boolean, page: Page? = null): Boolean =
        editable(item, page) && (allLayers || item.layerless || item.layer == active)

    /** The layer that takes what is inserted or pasted, on [page] of a note: the active one, or the topmost open one while that is hidden or locked. */
    fun landing(page: Page? = null): Int = if (open(active, page)) active else layers.lastOrNull { open(it.id, page) }?.id ?: active

    /** The slot a new item on [layer] goes in: just above the topmost item at or below that layer. */
    fun insertIndex(items: List<CanvasItem>, layer: Int = active): Int {
        val r = rank(layer)
        val base = paperCount(items)
        for (i in items.indices.reversed()) if (i >= base && rank(items[i]) <= r) return i + 1
        return base
    }

    /** The slot a new [item] goes in: on top of its layer, or of everything when it is on none. */
    fun slotFor(items: List<CanvasItem>, item: CanvasItem): Int = if (item.layerless) items.size else insertIndex(items, item.layer)

    /** The slot at the very bottom of [layer]: just above every item on a lower layer. */
    fun bottomIndex(items: List<CanvasItem>, layer: Int = active): Int {
        val r = rank(layer)
        for (i in paperCount(items) until items.size) if (rank(items[i]) >= r) return i
        return items.size
    }

    /** The layer and slot for a dropped colour's fill: just over [above], or else at the bottom of the lowest open layer from there up. Null when none is open. */
    fun fillSlot(items: List<CanvasItem>, above: CanvasItem?, page: Page? = null): Pair<Int, Int>? {
        val at = above?.takeIf { !it.layerless }?.let { a -> items.indexOfFirst { it === a } } ?: -1
        if (at >= 0 && open(above!!.layer, page)) return above.layer to at + 1
        val layer = layers.drop(if (at >= 0) rank(above!!.layer) else 0).firstOrNull { open(it.id, page) }?.id ?: return null
        val slot = bottomIndex(items, layer)
        return layer to if (at < 0) maxOf(slot, minOf(PageLayers.underText(items), insertIndex(items, layer))) else slot
    }

    /** [items] regrouped into layer order, keeping their order within each layer. */
    fun sorted(items: List<CanvasItem>): List<CanvasItem> = paperCount(items).let { n -> items.take(n) + items.drop(n).sortedBy { rank(it) } }

    fun inOrder(items: List<CanvasItem>): Boolean = items.asSequence().drop(paperCount(items)).zipWithNext().all { (a, b) -> rank(a) <= rank(b) }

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
                single || !grow -> landing()
                else -> theirs.copy(id = nextId()).also { layers = (layers + it).toMutableList() }.id
            }
        }
    }

    /** Puts every item that names a layer this stack has not got onto the bottom layer. */
    fun adopt(items: Iterable<CanvasItem>) {
        val bottom = layers[0].id
        for (item in items) if (byId(item.layer) == null) item.layer = bottom
    }

    /** Takes in [pages] of a note with the layers [from]: every item, and what each page hides, goes onto the matching layer here. */
    fun receive(from: LayerStack, pages: List<Page>, grow: Boolean) {
        val items = pages.flatMap { it.items }
        val to = matching(from, items.filterNot { it.layerless }.mapTo(HashSet()) { it.layer }, grow)
        for (item in items) item.layer = to[item.layer] ?: landing()
        for (page in pages) {
            fit(page.items)
            page.hiddenLayers = if (!grow) emptySet() else buildSet {
                page.hiddenLayers.mapNotNullTo(this) { to[it] }
                if (!pdfHidden && page.pdfPage != null && !from.showsPdf(page)) add(PDF)
            }
        }
    }

    fun copy(): LayerStack = LayerStack(layers.toList()).also {
        it.active = active
        it.pdfHidden = pdfHidden
    }

    fun restore(from: LayerStack) {
        layers = from.layers.toMutableList()
        active = from.active
        pdfHidden = from.pdfHidden
    }

    companion object {
        const val DEFAULT_ID = 0

        /** Stands for the note's PDF among [Page.hiddenLayers]. */
        const val PDF = -1

        private fun isPaper(item: CanvasItem) = (item as? ImageItem)?.paper == true

        /** How many of [items] are the page's own pictures at the very bottom, which lie under every layer. */
        private fun paperCount(items: List<CanvasItem>): Int = items.indexOfFirst { !isPaper(it) }.let { if (it < 0) items.size else it }
    }
}

/** [this], a canvas's items or those of [page], without the ones on hidden layers: what every painter and export draws. */
fun List<CanvasItem>.shownOn(stack: LayerStack, page: Page? = null): List<CanvasItem> =
    if (stack.layers.all { it.visible } && page?.hiddenLayers.isNullOrEmpty()) this else filter { stack.shows(it, page) }

/** Gives [paint] these items in runs, each with the layer that fades or blends it as a whole under [looks], or null. */
inline fun List<CanvasItem>.byLook(looks: LayerStack?, paint: (run: List<CanvasItem>, look: Layer?) -> Unit) {
    if (looks == null) return paint(this, null)
    var from = 0
    while (from < size) {
        val look = looks.lookOf(this[from])
        var to = from + 1
        while (to < size && looks.lookOf(this[to]) === look) to++
        paint(subList(from, to), look)
        from = to
    }
}

/** [paint] through one layer over [area] with this layer's opacity and blend, or straight on [r] without one. */
inline fun Layer?.composite(r: Renderer, area: Rect, paint: () -> Unit) {
    if (this == null) return paint()
    r.saveLayerBlended(area, alpha, blend)
    paint()
    r.restore()
}

fun Page.hidesLayer(id: Int): Boolean = hiddenLayers.isNotEmpty() && id in hiddenLayers

/** Puts [item] on [layer], above what that layer already holds on this page. */
fun Page.addOnLayer(stack: LayerStack, item: CanvasItem, layer: Int = stack.landing(this)) {
    item.layer = layer
    items.add(stack.slotFor(items, item), item)
}

/** [addOnLayer] for several items, kept in their order; with [keep], each on the layer it names while that is open. */
fun Page.addAllOnLayer(stack: LayerStack, added: List<CanvasItem>, keep: Boolean = false) {
    for (item in added) {
        if (!keep || !stack.open(item.layer, this)) item.layer = stack.landing(this)
        items.add(stack.slotFor(items, item), item)
    }
}
