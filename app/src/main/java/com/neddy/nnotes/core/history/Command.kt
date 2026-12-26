package com.neddy.nnotes.core.history

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Bookmark
import com.neddy.nnotes.core.model.BoxStyle
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.DeletedPage
import com.neddy.nnotes.core.model.Document
import com.neddy.nnotes.core.model.DrawStyle
import com.neddy.nnotes.core.model.GeoHandle
import com.neddy.nnotes.core.model.GeometrySnapshot
import com.neddy.nnotes.core.model.ImageData
import com.neddy.nnotes.core.model.ImageItem
import com.neddy.nnotes.core.model.Labelled
import com.neddy.nnotes.core.model.LayerStack
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.PageMarks
import com.neddy.nnotes.core.model.PageShape
import com.neddy.nnotes.core.model.Resizable
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.ShapeItem
import com.neddy.nnotes.core.model.ShapeLabel
import com.neddy.nnotes.core.model.TapeItem
import com.neddy.nnotes.core.model.TapePattern
import com.neddy.nnotes.core.model.TextItem
import com.neddy.nnotes.core.model.TextMarkup
import com.neddy.nnotes.core.model.TextStyle
import kotlin.math.roundToInt

/**
 * A reversible edit (spec 07). A command is pushed onto the history **after**
 * the edit it represents has already been applied, so `redo()` only ever
 * re-applies something previously undone. Guards keep redo/undo idempotent.
 */
interface Command {
    fun redo()
    fun undo()

    /**
     * The items this command's undo/redo can change, each paired with the page it sits on, so the
     * view repairs just those regions instead of re-rasterizing every cached page. The caller reads
     * the items' bounds on **both** sides of the swap, so a moved or resized item reports where it
     * was as well as where it lands; a command only has to name the items it will disturb.
     *
     * Null means "can't say" and the caller repaints everything, which is what a command whose edit
     * isn't item-shaped (a page insert, a text-flow reflow) must return. [locate] finds the page an
     * item currently sits on, for commands that hold items but not pages.
     */
    fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>>? = null

    /**
     * The markups this command's undo/redo puts on or takes off, each with its page, so the view
     * repaints the page backgrounds just where they lie. Markups are immutable, so a restyle names
     * the old and the new one.
     */
    fun touchedMarkups(): List<Pair<Page, TextMarkup>> = emptyList()

    /** The items this edit put in as new: a finished stroke, a drawn shape, a paste. A recording gives them their moment. */
    fun added(): List<CanvasItem> = emptyList()

    /** The pages whose size, margins or turn this command changes, which the view lays out and repaints afresh. */
    fun reshaped(): List<Page> = emptyList()
}

/** Add an item to a page (finishing a stroke, pasting/inserting, new text); redo puts it back where it was put. */
class AddItem(private val page: Page, private val item: CanvasItem) : Command {
    private val at = page.items.indexOfFirst { it === item }

    override fun redo() {
        if (!page.items.containsRef(item)) page.items.add(if (at < 0) page.items.size else at.coerceAtMost(page.items.size), item)
    }

    override fun undo() {
        page.items.removeRef(item)
    }

    override fun touched(locate: (CanvasItem) -> Page?) = listOf(page to item)

    override fun added() = listOf(item)
}

/** Put an item in at z position [at] on a page: a dropped colour's fill, under the lines it fills. */
class InsertItem(private val page: Page, private val item: CanvasItem, private val at: Int) : Command {
    override fun redo() {
        if (!page.items.containsRef(item)) page.items.add(at.coerceIn(0, page.items.size), item)
    }

    override fun undo() {
        page.items.removeRef(item)
    }

    override fun touched(locate: (CanvasItem) -> Page?) = listOf(page to item)

    override fun added() = listOf(item)
}

/** Add several items to a page as one edit (paste / duplicate); redo puts them back where they were put. */
class AddItems(private val page: Page, private val items: List<CanvasItem>) : Command {
    // Where each one went, low slot first, so redo rebuilds the very same order.
    private val slots = items.map { item -> page.items.indexOfFirst { it === item } to item }.sortedBy { it.first }

    override fun redo() {
        for ((at, item) in slots) {
            if (!page.items.containsRef(item)) page.items.add(if (at < 0) page.items.size else at.coerceAtMost(page.items.size), item)
        }
    }

    override fun undo() {
        for (item in items) page.items.removeRef(item)
    }

    override fun touched(locate: (CanvasItem) -> Page?) = items.map { page to it }

    override fun added() = items
}

/** Remove a set of (page, item) pairs (object erase, or delete selection). Build it **before** removing them, so undo puts each back in its place. */
class EraseItems(private val removals: List<Pair<Page, CanvasItem>>) : Command {
    private val slots = slotsOf(removals)

    override fun redo() {
        for ((page, item) in removals) page.items.removeRef(item)
    }

    override fun undo() {
        putBack(removals, slots)
    }

    override fun touched(locate: (CanvasItem) -> Page?) = removals
}

/** Each pair's place in its page's list, the end for an item that is not on it. */
private fun slotsOf(pairs: List<Pair<Page, CanvasItem>>): List<Int> {
    val places = java.util.IdentityHashMap<CanvasItem, Int>()
    for (page in pairs.map { it.first }.distinct()) page.items.forEachIndexed { i, item -> places[item] = i }
    return pairs.map { (_, item) -> places[item] ?: Int.MAX_VALUE }
}

/** Puts [pairs] back at their [slots], lowest first, so every slot means what it did when it was read. */
private fun putBack(pairs: List<Pair<Page, CanvasItem>>, slots: List<Int>) {
    for (i in pairs.indices.sortedBy { slots[it] }) {
        val (page, item) = pairs[i]
        if (!page.items.containsRef(item)) page.items.add(slots[i].coerceAtMost(page.items.size), item)
    }
}

/**
 * Replace a page's whole item list via before/after snapshots. Used by the area eraser, which
 * splits strokes into fragments in place: the snapshots capture the net result of a drag (robust
 * to a fragment being re-split later in the same gesture) and restore exact z-order on undo/redo.
 */
class ReplacePageItems(
    private val page: Page,
    private val before: List<CanvasItem>,
    private val after: List<CanvasItem>,
) : Command {
    override fun redo() = page.items.replaceWith(after)
    override fun undo() = page.items.replaceWith(before)

    /** Only the fragments the split added or removed moved; the untouched majority of the page didn't. */
    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>> {
        val out = ArrayList<Pair<Page, CanvasItem>>()
        val kept = identitySetOf(after)
        for (item in before) if (item !in kept) out.add(page to item)
        val was = identitySetOf(before)
        for (item in after) if (item !in was) out.add(page to item)
        return out
    }
}

/** Translate a selection by a fixed delta. */
class MoveItems(
    private val items: List<CanvasItem>,
    private val dx: Double,
    private val dy: Double,
) : Command {
    override fun redo() {
        for (it in items) it.translate(dx, dy)
    }

    override fun undo() {
        for (it in items) it.translate(-dx, -dy)
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(items, locate)
}

/**
 * Hand items over to another page (a selection dragged across a page boundary). Each item leaves
 * its old page's list, shifts by the delta between the two page spaces, and lands on top of its
 * layer on the new page. Paired with the [MoveItems] of the same drag in one composite step.
 */
class TransferItems(private val transfers: List<Transfer>, private val layers: LayerStack) : Command {
    private val slots = slotsOf(transfers.map { it.from to it.item })

    class Transfer(
        val from: Page,
        val to: Page,
        val item: CanvasItem,
        val dx: Double,
        val dy: Double,
    )

    override fun redo() {
        for (t in transfers) {
            if (!t.from.items.removeRef(t.item)) continue
            t.item.translate(t.dx, t.dy)
            if (!t.to.items.containsRef(t.item)) t.to.items.add(layers.insertIndex(t.to.items, t.item.layer), t.item)
        }
    }

    override fun undo() {
        for (t in transfers) if (t.to.items.removeRef(t.item)) t.item.translate(-t.dx, -t.dy)
        putBack(transfers.map { it.from to it.item }, slots)
    }

    /** Both pages: the item has to be rubbed out of the one it left and painted onto the one it joins. */
    override fun touched(locate: (CanvasItem) -> Page?) =
        transfers.flatMap { listOf(it.from to it.item, it.to to it.item) }
}

/** Resize an item by swapping its opaque geometry handle. */
class ResizeItem(
    private val item: Resizable,
    private val oldGeom: GeoHandle,
    private val newGeom: GeoHandle,
) : Command {
    override fun redo() = item.setGeometry(newGeom)
    override fun undo() = item.setGeometry(oldGeom)

    override fun touched(locate: (CanvasItem) -> Page?) =
        (item as? CanvasItem)?.let { pagedItems(listOf(it), locate) }
}

/**
 * Scale or rotate a selection: each item swaps between its before/after geometry snapshots. Used by
 * the unified resize/rotate handles, which can change a shape's kind (a rotated box shape becomes a
 * polygon), so a plain geometry handle isn't enough — full snapshots restore the exact prior state.
 */
class TransformItems(
    private val items: List<CanvasItem>,
    private val before: List<GeometrySnapshot>,
    private val after: List<GeometrySnapshot>,
) : Command {
    override fun redo() = items.forEachIndexed { i, it -> it.restoreGeometry(after[i]) }
    override fun undo() = items.forEachIndexed { i, it -> it.restoreGeometry(before[i]) }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(items, locate)
}

/** An edit of the text in a box: [edit] on its flow, after which the box sets its text again. */
class BoxEdit(val item: TextItem, private val edit: Command) : Command {
    override fun redo() {
        edit.redo()
        item.retype()
    }

    override fun undo() {
        edit.undo()
        item.retype()
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(listOf(item), locate)
}

/** Change the text of an existing text box. */
class EditText(
    private val item: TextItem,
    private val oldText: String,
    private val newText: String,
    /** Told each time the text flips, (from, to); a recognized formula relearns its corrections here. */
    private val onSwap: ((String, String) -> Unit)? = null,
) : Command {
    override fun redo() {
        item.text = newText
        onSwap?.invoke(oldText, newText)
    }

    override fun undo() {
        item.text = oldText
        onSwap?.invoke(newText, oldText)
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(listOf(item), locate)
}

/** A text box's base style: what its text takes where a run says nothing of its own. A null [color] follows the theme. */
data class BoxBase(val color: Rgba?, val sizePt: Double, val face: com.neddy.nnotes.core.pal.FontFace) {
    companion object {
        fun of(t: TextItem) = BoxBase(t.color, t.pointSize, t.face)
    }
}

/** Change a text box's base style. Wrap it in a [BoxEdit], which sets the text again. */
class RebaseBox(private val item: TextItem, private val old: BoxBase, private val new: BoxBase) : Command {
    private fun put(b: BoxBase) {
        item.flow.defaultColor = b.color
        item.flow.defaultSizePt = b.sizePt
        item.flow.defaultFace = b.face
    }

    override fun redo() = put(new)
    override fun undo() = put(old)
}

/** Change a text box's own frame: its fill, border and corners. */
class RestyleBox(private val item: TextItem, private val old: BoxStyle, private val new: BoxStyle) : Command {
    override fun redo() {
        item.box = new
    }

    override fun undo() {
        item.box = old
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(listOf(item), locate)
}

/** Type, retype, restyle or clear a label: labels are immutable, so the two sides are kept whole. */
class EditLabel(
    private val item: Labelled,
    private val oldLabel: ShapeLabel?,
    private val newLabel: ShapeLabel?,
) : Command {
    override fun redo() {
        item.label = newLabel
    }

    override fun undo() {
        item.label = oldLabel
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(listOf(item), locate)
}

/**
 * Restyle drawn items (ink colour and stroke width) in place. Each item keeps its own before/after
 * pair, so undoing a mixed selection puts every item back to the style it actually had.
 */
class RestyleItems(private val entries: List<Entry>) : Command {
    class Entry(val item: CanvasItem, val before: DrawStyle, val after: DrawStyle)

    override fun redo() {
        for (e in entries) e.after.applyTo(e.item)
    }

    override fun undo() {
        for (e in entries) e.before.applyTo(e.item)
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(entries.map { it.item }, locate)
}

/** Print a new pattern on tape: one step for the whole selection. */
class RepatternTape(private val entries: List<Entry>) : Command {
    class Entry(val tape: TapeItem, val before: TapePattern, val after: TapePattern)

    override fun redo() {
        for (e in entries) e.tape.pattern = e.after
    }

    override fun undo() {
        for (e in entries) e.tape.pattern = e.before
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(entries.map { it.tape }, locate)

    companion object {
        /** The entries that print [pattern] on [tapes], those already printed with it left out. */
        fun of(tapes: List<TapeItem>, pattern: TapePattern): List<Entry> =
            tapes.filter { it.pattern != pattern }.map { Entry(it, it.pattern, pattern) }
    }
}

/** Recolour shapes' fills, each keeping its own opacity: one step for the whole selection. */
class RefillShapes(private val entries: List<Entry>) : Command {
    class Entry(val shape: ShapeItem, val before: Rgba?, val after: Rgba?)

    override fun redo() {
        for (e in entries) e.shape.fillRgba = e.after
    }

    override fun undo() {
        for (e in entries) e.shape.fillRgba = e.before
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(entries.map { it.shape }, locate)

    companion object {
        /** The entries that recolour [shapes]' fills in [color] (null: each in its outline's, which a dropped colour has none of), unchanged ones left out. */
        fun of(shapes: List<ShapeItem>, color: Rgba?): List<Entry> = shapes.mapNotNull { s ->
            val f = s.fillRgba ?: return@mapNotNull null
            if (color == null && s.isFill) return@mapNotNull null
            val next = (color ?: s.strokeRgba).copy(a = f.a)
            if (next == f) null else Entry(s, f, next)
        }
    }
}

/** Which of dashed, neon and filled the selection can take (null: none of it can) and whether all of it is. */
data class Effects(val dashed: Boolean?, val neon: Boolean?, val filled: Boolean?)

/** Turn dashes, glow and fill on or off on shapes and connectors: one step for the whole selection. */
class RestyleEffects(private val entries: List<Entry>) : Command {
    class Entry(val item: CanvasItem, val before: State, val after: State)

    data class State(val dashed: Boolean, val neon: Boolean, val fill: Rgba?) {
        fun applyTo(item: CanvasItem) {
            when (item) {
                is ShapeItem -> { item.dashed = dashed; item.neon = neon; item.fillRgba = fill }
                is com.neddy.nnotes.core.model.ConnectorItem -> { item.dashed = dashed; item.neon = neon }
                else -> {}
            }
        }
    }

    override fun redo() {
        for (e in entries) e.after.applyTo(e.item)
    }

    override fun undo() {
        for (e in entries) e.before.applyTo(e.item)
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(entries.map { it.item }, locate)

    companion object {
        private fun state(item: CanvasItem): State? = when (item) {
            is ShapeItem -> if (item.isFill || item.shape == com.neddy.nnotes.core.shapes.ShapeKind.GLYPHS) null else State(item.dashed, item.neon, item.fillRgba)
            is com.neddy.nnotes.core.model.ConnectorItem -> State(item.dashed, item.neon, null)
            else -> null
        }

        fun effects(items: List<CanvasItem>): Effects {
            val styled = items.filter { !it.locked && state(it) != null }
            val fillable = styled.filterIsInstance<ShapeItem>().filter { it.canFill }
            return Effects(
                dashed = styled.takeIf { it.isNotEmpty() }?.all { state(it)!!.dashed },
                neon = styled.takeIf { it.isNotEmpty() }?.all { state(it)!!.neon },
                filled = fillable.takeIf { it.isNotEmpty() }?.all { it.fillRgba != null },
            )
        }

        /** The entries that set the non-null of [dashed], [neon] and [filled] on [items]; a new fill takes the outline's colour at the shape tool's opacity. */
        fun of(items: List<CanvasItem>, dashed: Boolean?, neon: Boolean?, filled: Boolean?): List<Entry> = items.mapNotNull { item ->
            if (item.locked) return@mapNotNull null
            val before = state(item) ?: return@mapNotNull null
            val fill = when {
                item !is ShapeItem || !item.canFill || filled == null -> before.fill
                !filled -> null
                else -> before.fill ?: item.strokeRgba.copy(a = (com.neddy.nnotes.core.tools.ShapeConfig.FILL_ALPHA * 255).roundToInt())
            }
            val after = State(dashed ?: before.dashed, neon ?: before.neon, fill)
            if (after == before) null else Entry(item, before, after)
        }
    }
}

/**
 * Pin items in place, or release them. One command for the whole selection, so a lock and its undo
 * are a single step however much was held.
 */
class LockItems(private val items: List<CanvasItem>, private val locked: Boolean) : Command {
    override fun redo() {
        for (item in items) item.locked = locked
    }

    override fun undo() {
        for (item in items) item.locked = !locked
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(items, locate)
}

/** Replace a page's item list (bring-to-front), via full before/after snapshots. */
class ReorderItems(
    private val page: Page,
    private val oldOrder: List<CanvasItem>,
    private val newOrder: List<CanvasItem>,
) : Command {
    override fun redo() = page.items.replaceWith(newOrder)
    override fun undo() = page.items.replaceWith(oldOrder)

    /** Nothing moved, so only where the items that changed depth overlap can look different. */
    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>> {
        val out = ArrayList<Pair<Page, CanvasItem>>()
        for (i in 0 until maxOf(oldOrder.size, newOrder.size)) {
            val was = oldOrder.getOrNull(i)
            val now = newOrder.getOrNull(i)
            if (was === now) continue
            if (was != null) out.add(page to was)
            if (now != null) out.add(page to now)
        }
        return out
    }
}

/** Insert a page at an index; bookmarks stay on their pages. */
class AddPage(
    private val document: Document,
    private val page: Page,
    private val index: Int,
) : Command {
    private var marks = PageMarks.NONE

    override fun redo() {
        if (!document.pages.containsRef(page)) document.insertPage(page, index, marks)
    }

    override fun undo() {
        marks = document.removePage(page)
    }
}

/** Swap the note's source PDF (another note's PDF merged in); [onSwap] reloads what draws it. */
class SetPdfFile(
    private val document: Document,
    private val before: java.io.File?,
    private val after: java.io.File?,
    private val onSwap: () -> Unit,
) : Command {
    override fun redo() {
        document.pdfFile = after
        onSwap()
    }

    override fun undo() {
        document.pdfFile = before
        onSwap()
    }
}

/** Several commands applied as one undoable unit: redo in order, undo in reverse. */
class CompositeCommand(private val commands: List<Command>) : Command {
    override fun redo() {
        for (c in commands) c.redo()
    }

    override fun undo() {
        for (c in commands.asReversed()) c.undo()
    }

    /** One vague step makes the whole composite vague: the caller has to repaint everything. */
    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>>? {
        val out = ArrayList<Pair<Page, CanvasItem>>()
        for (c in commands) out.addAll(c.touched(locate) ?: return null)
        return out
    }

    override fun touchedMarkups(): List<Pair<Page, TextMarkup>> = commands.flatMap { it.touchedMarkups() }

    override fun added(): List<CanvasItem> = commands.flatMap { it.added() }

    override fun reshaped(): List<Page> = commands.flatMap { it.reshaped() }
}

/** Items put in group [group] together, or taken out of their groups with null. Nothing changes how they look. */
class Regroup(private val items: List<CanvasItem>, private val group: Int?) : Command {
    private val before = items.map { it.group }

    override fun redo() {
        for (item in items) item.group = group
    }

    override fun undo() {
        items.forEachIndexed { i, item -> item.group = before[i] }
    }

    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>> = emptyList()
}

/**
 * A picture swapped for another of itself, as a crop does: its file and its box, before and after.
 * A crop writes just what showed, so the part it showed of the old file is all of the new one;
 * a GIF keeps its file, to go on playing, and shows [partAfter] of it.
 */
class ReplaceImage(
    private val item: ImageItem,
    private val before: Pair<ImageData, Rect>,
    private val after: Pair<ImageData, Rect>,
    private val partAfter: Rect? = null,
) : Command {
    private val partBefore = item.part

    override fun redo() {
        item.image = after.first
        item.rect = after.second
        item.part = partAfter
    }

    override fun undo() {
        item.image = before.first
        item.rect = before.second
        item.part = partBefore
    }

    override fun touched(locate: (CanvasItem) -> Page?) = pagedItems(listOf(item), locate)
}

/** Pages turned or resized: each one's [PageShape] before and after. The view repaints them whole. */
class ReshapePages(
    private val pages: List<Page>,
    private val before: List<PageShape>,
    private val after: List<PageShape>,
) : Command {
    override fun redo() = pages.forEachIndexed { i, page -> after[i].restore(page) }
    override fun undo() = pages.forEachIndexed { i, page -> before[i].restore(page) }

    override fun touched(locate: (CanvasItem) -> Page?): List<Pair<Page, CanvasItem>> = emptyList()

    override fun reshaped(): List<Page> = pages
}

/** Delete a page and its bookmarks (reversible by re-inserting both at the original index), into the note's trash as [trashed] when given. */
class DeletePage(
    private val document: Document,
    private val page: Page,
    private val index: Int,
    private val trashed: DeletedPage? = null,
    private var marks: PageMarks = PageMarks.NONE,
) : Command {

    override fun redo() {
        if (!document.pages.containsRef(page)) return
        marks = document.removePage(page)
        trashed?.let { gone ->
            gone.bookmarks = marks.bookmarks.map { it.second.label }
            document.deletedPages.add(gone)
        }
    }

    override fun undo() {
        trashed?.let { document.deletedPages.removeRef(it) }
        if (!document.pages.containsRef(page)) document.insertPage(page, index, marks)
    }
}

/** Put a page of the note's trash back where it was deleted from, or at the end when the note is now shorter; never above a cover. */
class RestorePage(document: Document, trashed: DeletedPage) : Command {
    private val page = trashed.page
    private val wasCover = page.cover
    private val hasCover = document.pages.firstOrNull()?.cover == true
    private val deletion = DeletePage(
        document, page, trashed.index.coerceAtLeast(if (hasCover) 1 else 0), trashed,
        PageMarks(trashed.bookmarks.map { Int.MAX_VALUE to Bookmark(0, it) }, emptyList()), // after the bookmarks there are
    )

    override fun redo() {
        page.cover = wasCover && !hasCover
        deletion.undo()
    }

    override fun undo() {
        deletion.redo()
        page.cover = wasCover
    }
}

/** Put the pages in a new order: [before] and [after] hold the same pages. Bookmarks go with their pages. */
class MovePages(
    private val document: Document,
    private val before: List<Page>,
    private val after: List<Page>,
) : Command {
    override fun redo() = arrange(after)

    override fun undo() = arrange(before)

    private fun arrange(order: List<Page>) {
        val pages = document.pages
        val marks = document.bookmarks.mapNotNull { mark -> pages.getOrNull(mark.page)?.let { mark to it } }
        val breaks = document.flow.paragraphs.mapNotNull { para -> para.breakToPage?.let { pages.getOrNull(it) }?.let { para to it } }
        // Pages never override equals, so these sets compare by reference. A page this move never
        // knew stays in the note, after the rest.
        val present = HashSet(pages)
        val known = HashSet(order)
        val next = order.filter { it in present } + pages.filter { it !in known }
        pages.clear()
        pages.addAll(next)
        for ((mark, page) in marks) next.indexOf(page).takeIf { it >= 0 }?.let { mark.page = it }
        for ((para, page) in breaks) next.indexOf(page).takeIf { it >= 0 }?.let { para.breakToPage = it }
    }

    companion object {
        /** [pages] with [moving] taken out, kept in their order, and put back together before the page at [gap], an index into [pages]. */
        fun <T> order(pages: List<T>, moving: Collection<T>, gap: Int): List<T> {
            val carried = HashSet(moving)
            val stay = pages.filter { it !in carried }
            val at = pages.subList(0, gap.coerceIn(0, pages.size)).count { it !in carried }
            return stay.subList(0, at) + pages.filter { it in carried } + stay.subList(at, stay.size)
        }
    }
}

// --- touched-region helpers ---

/**
 * Pair each item with the page it currently sits on. An item on no page (never happens for a live
 * command, but a stale reference would) has no cache to repair, so it drops out rather than forcing
 * the whole command to give up.
 */
internal fun pagedItems(
    items: List<CanvasItem>,
    locate: (CanvasItem) -> Page?,
): List<Pair<Page, CanvasItem>> = items.mapNotNull { item -> locate(item)?.let { it to item } }

/** Items never override equals, so a plain hash set already compares by reference. */
private fun identitySetOf(items: List<CanvasItem>): Set<CanvasItem> = HashSet(items)

// --- identity-based list helpers (items/pages compare by reference) ---

private fun <T> List<T>.containsRef(target: T): Boolean = any { it === target }

private fun <T> MutableList<T>.removeRef(target: T): Boolean {
    val i = indexOfFirst { it === target }
    if (i < 0) return false
    removeAt(i)
    return true
}

private fun <T> MutableList<T>.replaceWith(items: List<T>) {
    clear()
    addAll(items)
}
