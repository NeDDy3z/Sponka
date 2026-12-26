package com.neddy.nnotes.core.infinite

import com.neddy.nnotes.core.history.Command
import com.neddy.nnotes.core.model.CanvasItem

/**
 * Undo commands for the flat, pageless canvas. The paged commands in `core.history` that only
 * touch item geometry (move, resize, transform, rotate) work here unchanged and are reused
 * through [OnCanvas]; only the ones that add to or remove from a [com.neddy.nnotes.core.model.Page]
 * need a sibling, because an infinite canvas has no page to hold the list.
 *
 * Every one of these mutates through [InfiniteDocument], never the backing list, so an undo also
 * re-files the spatial index and tells the renderer which GPU buffers to patch.
 */

/** Add an item (finishing a stroke, pasting, inserting an image); redo puts it back where it was put. */
class AddCanvasItem(
    private val doc: InfiniteDocument,
    private val item: CanvasItem,
) : Command {
    private val at = doc.indexOfRef(item)

    override fun redo() {
        if (!doc.containsRef(item)) doc.add(if (at < 0) doc.itemCount else at.coerceAtMost(doc.itemCount), item)
    }

    override fun undo() {
        doc.remove(item)
    }

    override fun added() = listOf(item)
}

/** Put an item in at z position [at]: a dropped colour's fill, under the lines it fills. */
class InsertCanvasItem(
    private val doc: InfiniteDocument,
    private val item: CanvasItem,
    private val at: Int,
) : Command {
    override fun redo() {
        if (!doc.containsRef(item)) doc.add(at.coerceIn(0, doc.itemCount), item)
    }

    override fun undo() {
        doc.remove(item)
    }

    override fun added() = listOf(item)
}

/** Add several items as one edit (paste, duplicate, an eraser split's survivors); redo puts them back where they were put. */
class AddCanvasItems(
    private val doc: InfiniteDocument,
    private val items: List<CanvasItem>,
) : Command {
    private val slots = items.map { doc.indexOfRef(it) to it }.sortedBy { it.first }

    override fun redo() {
        for ((at, item) in slots) {
            if (!doc.containsRef(item)) doc.add(if (at < 0) doc.itemCount else at.coerceAtMost(doc.itemCount), item)
        }
    }

    override fun undo() {
        doc.removeAll(items)
    }

    override fun added() = items
}

/**
 * Remove items, restoring each to its own z position on undo. The slots are captured at
 * construction time (before the removal is applied) and re-inserted low index first, so a
 * multi-item delete comes back in exactly the order it left.
 */
class EraseCanvasItems private constructor(
    private val doc: InfiniteDocument,
    private val slots: List<Pair<Int, CanvasItem>>,
) : Command {
    override fun redo() {
        doc.removeAll(slots.map { it.second })
    }

    override fun undo() {
        for ((at, item) in slots) if (!doc.containsRef(item)) doc.add(at, item)
    }

    companion object {
        /** Capture [items]' z slots. Call **before** removing them from [doc]. */
        fun capture(doc: InfiniteDocument, items: List<CanvasItem>): EraseCanvasItems {
            val slots = items
                .map { doc.indexOfRef(it) to it }
                .filter { it.first >= 0 }
                .sortedBy { it.first }
            return EraseCanvasItems(doc, slots)
        }
    }
}

/**
 * Swap the whole item list between before and after snapshots. The area eraser splits strokes
 * into fragments in place, possibly re-splitting a fragment later in the same drag, so only the
 * net list can be undone reliably. Bring-to-front uses it too, since that is purely a reorder.
 */
class ReplaceCanvasItems(
    private val doc: InfiniteDocument,
    private val before: List<CanvasItem>,
    private val after: List<CanvasItem>,
) : Command {
    override fun redo() = doc.replaceAll(after)
    override fun undo() = doc.replaceAll(before)
}

/** True when [a] and [b] hold the very same items in the very same order. */
fun sameOrder(a: List<CanvasItem>, b: List<CanvasItem>): Boolean =
    a.size == b.size && a.indices.all { a[it] === b[it] }

/**
 * One area-erase drag: each item the eraser cut, swapped for the fragments that survived it.
 *
 * The paged canvas records this as a before and after snapshot of the whole page's item list, which
 * an infinite canvas cannot afford: the "page" is the entire document, so a single erase gesture
 * would copy every reference the canvas holds, on the main thread, mid-drag. Recording only what
 * was touched keeps the cost proportional to the erasing rather than to the document.
 *
 * A fragment can be cut again later in the same drag, so the entries are coalesced as the drag
 * runs: each one holds the item as it was when the drag began and the fragments left when it
 * ended, never the states in between. Each also carries the slot the original occupied, because a
 * fully erased item leaves no fragment to find its way back by.
 */
class SplitCanvasItems(
    private val doc: InfiniteDocument,
    private val splits: List<Split>,
) : Command {

    class Split(val at: Int, val original: CanvasItem, val fragments: List<CanvasItem>)

    override fun redo() {
        for (split in splits) doc.replaceItem(split.original, split.fragments)
    }

    override fun undo() {
        // Reverse order, so each recorded slot is read against the state it was captured in.
        for (split in splits.asReversed()) doc.restoreItem(split.original, split.fragments, split.at)
    }
}

/**
 * Run a paged geometry command against the canvas, telling the document which items moved so the
 * index re-files them and the renderer re-uploads their vertices. Wraps `MoveItems`,
 * `ResizeItem` and `TransformItems` without forking any of them.
 */
class OnCanvas(
    private val doc: InfiniteDocument,
    private val inner: Command,
    private val touched: List<CanvasItem>,
) : Command {
    override fun redo() {
        inner.redo()
        doc.itemsChanged(touched)
    }

    override fun undo() {
        inner.undo()
        doc.itemsChanged(touched)
    }
}
