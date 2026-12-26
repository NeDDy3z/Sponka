package com.neddy.nnotes.core.tools

/**
 * User-customisable toolbar layout: ordered [sections], each an ordered list of [ToolbarEntry].
 * Pure model (no Android, no JSON) so the add/remove/move/migration logic is unit-testable on
 * the JVM; the settings layer persists it and the UI renders from it.
 */

/** Every atomic, movable toolbar element. The three block ids each render a fixed multi-control
 *  cluster but move and hide as one unit. [id] is the persistence key (never rename without a
 *  migration); the tool ids match the matching [Tool.id]. */
enum class ToolbarItem(val id: String) {
    HOME("home"),
    SIDEBAR("sidebar"),
    /** Every pen kind ([Tool.PENS]) behind one button that shows the one in use. */
    PEN("pen"),
    HIGHLIGHTER("highlighter"),
    ERASER("eraser"),
    PAN("pan"),

    /** Turns a paged note read-only, as the gear panel's Read-only tile does. */
    READER("reader"),
    /** Rectangle select and lasso ([Tool.SELECTIONS]) behind one button. */
    SELECT("select"),
    SCREENSHOT("screenshot"),
    WAND("wand"),
    TAPE("tape"),
    SHAPE("shape"),
    RULER("ruler"),
    TEXT("text"),
    TEXT_BOX("text_box"),

    /** The text markup tool; only notes with a PDF show it. */
    MARKUP("markup"),
    IMAGE("image"),
    TABLE("table"),
    UNDO("undo"),
    REDO("redo"),
    SEARCH("search"),
    COLORS("colors"),

    /** Shows or hides the floating bar of saved tools. */
    PENCILCASE("pencilcase"),

    /** Notes only: opens and closes room on a page. Last, so a stored bar missing older items too still gets it right after select. */
    INSERT_SPACE("insert_space"),

    /** Notes only: adds a blank page below the current one. Off by default. */
    ADD_PAGE("add_page"),

    /** Notes only: opens the gear panel's Margins page on its own. Off by default. */
    MARGINS("margins"),

    /** Notes only: opens the gear panel's View page on its own. Off by default. */
    VIEW("view"),

    /** The note's or canvas's layers. */
    LAYERS("layers"),

    /** The tab strip's timer, Pomodoro, stopwatch and cast, on the bar too. Off by default. */
    TIMER("timer"),
    POMODORO("pomodoro"),
    STOPWATCH("stopwatch"),
    CAST("cast");

    companion object {
        fun fromId(id: String?): ToolbarItem? = entries.firstOrNull { it.id == id }
    }
}

data class ToolbarEntry(val item: ToolbarItem, val visible: Boolean = true)

data class ToolbarSection(val entries: List<ToolbarEntry>) {
    val visibleEntries: List<ToolbarEntry> get() = entries.filter { it.visible }
    val hasVisible: Boolean get() = entries.any { it.visible }
}

data class ToolbarLayout(val sections: List<ToolbarSection>) {

    /** Sections that paint on the real bar; a separator goes between consecutive ones. */
    val visibleSections: List<ToolbarSection> get() = sections.filter { it.hasVisible }

    fun addSection(): ToolbarLayout = copy(sections = sections + ToolbarSection(emptyList()))

    /**
     * Remove section [i], merging its entries into the previous section, or the next one when [i]
     * is the first. Order and visibility are preserved. No-op when only one section remains.
     */
    fun removeSection(i: Int): ToolbarLayout {
        if (sections.size <= 1 || i !in sections.indices) return this
        val target = if (i == 0) i + 1 else i - 1
        val moved = sections[i].entries
        val rebuilt = sections.mapIndexedNotNull { idx, sec ->
            when (idx) {
                i -> null
                target -> sec.copy(entries = if (target < i) sec.entries + moved else moved + sec.entries)
                else -> sec
            }
        }
        return copy(sections = rebuilt)
    }

    fun moveSection(from: Int, to: Int): ToolbarLayout {
        if (from !in sections.indices || to !in sections.indices || from == to) return this
        val list = sections.toMutableList()
        list.add(to, list.removeAt(from))
        return copy(sections = list)
    }

    fun toggleVisible(sectionIndex: Int, entryIndex: Int): ToolbarLayout {
        val sec = sections.getOrNull(sectionIndex) ?: return this
        val e = sec.entries.getOrNull(entryIndex) ?: return this
        val entries = sec.entries.toMutableList().also { it[entryIndex] = e.copy(visible = !e.visible) }
        return copy(sections = sections.toMutableList().also { it[sectionIndex] = sec.copy(entries = entries) })
    }

    /**
     * Move the entry at ([fromSection], [fromIndex]) to ([toSection], [toIndex]), keeping its
     * visibility. The target index is interpreted against the layout after the source is removed.
     */
    fun moveItem(fromSection: Int, fromIndex: Int, toSection: Int, toIndex: Int): ToolbarLayout {
        val src = sections.getOrNull(fromSection) ?: return this
        val entry = src.entries.getOrNull(fromIndex) ?: return this
        if (toSection !in sections.indices) return this
        val mutable = sections.map { it.entries.toMutableList() }.toMutableList()
        mutable[fromSection].removeAt(fromIndex)
        val adjusted = if (toSection == fromSection && toIndex > fromIndex) toIndex - 1 else toIndex
        mutable[toSection].add(adjusted.coerceIn(0, mutable[toSection].size), entry)
        return copy(sections = mutable.mapIndexed { idx, e -> sections[idx].copy(entries = e) })
    }

    /** Add any of [among] missing from this layout, visible, so the bar never goes stale
     *  across versions: an item with a designated neighbour ([INSERT_AFTER]) slots in right
     *  after it; anything else is appended to the last section. */
    fun withMissingItemsAppended(among: Set<ToolbarItem> = NOTE_ITEMS): ToolbarLayout {
        var layout = this
        for (item in ToolbarItem.entries) {
            if (item !in among) continue
            if (layout.sections.any { s -> s.entries.any { it.item == item } }) continue
            layout = layout.insertMissing(item)
        }
        return layout
    }

    private fun insertMissing(item: ToolbarItem): ToolbarLayout {
        val anchor = INSERT_AFTER[item]
        if (anchor != null) {
            sections.forEachIndexed { si, sec ->
                val i = sec.entries.indexOfFirst { it.item == anchor }
                if (i >= 0) {
                    val entries = sec.entries.toMutableList().also { it.add(i + 1, ToolbarEntry(item, item !in HIDDEN_BY_DEFAULT)) }
                    return copy(sections = sections.toMutableList().also { it[si] = sec.copy(entries = entries) })
                }
            }
        }
        val last = sections.last()
        return copy(sections = sections.dropLast(1) + last.copy(entries = last.entries + ToolbarEntry(item, item !in HIDDEN_BY_DEFAULT)))
    }

    companion object {
        /** Later-added items that belong beside an existing one in stored layouts. */
        private val INSERT_AFTER = mapOf(
            ToolbarItem.TEXT_BOX to ToolbarItem.TEXT,
            ToolbarItem.WAND to ToolbarItem.SELECT,
            ToolbarItem.TABLE to ToolbarItem.IMAGE,
            ToolbarItem.TAPE to ToolbarItem.WAND,
            ToolbarItem.INSERT_SPACE to ToolbarItem.SELECT,
            ToolbarItem.LAYERS to ToolbarItem.READER,
            ToolbarItem.MARKUP to ToolbarItem.TEXT_BOX,
            ToolbarItem.SEARCH to ToolbarItem.REDO,
            ToolbarItem.ADD_PAGE to ToolbarItem.SEARCH,
            ToolbarItem.READER to ToolbarItem.ADD_PAGE,
            ToolbarItem.PENCILCASE to ToolbarItem.PAN,
            ToolbarItem.MARGINS to ToolbarItem.READER,
            ToolbarItem.VIEW to ToolbarItem.MARGINS,
            ToolbarItem.CAST to ToolbarItem.STOPWATCH,
        )

        /** Items that join the bar hidden, both in [DEFAULT] and when added to a stored layout. */
        private val HIDDEN_BY_DEFAULT = setOf(
            ToolbarItem.ADD_PAGE, ToolbarItem.MARGINS, ToolbarItem.VIEW,
            ToolbarItem.TIMER, ToolbarItem.POMODORO, ToolbarItem.STOPWATCH, ToolbarItem.CAST,
        )

        /**
         * The two bars hold different things, so each has its own set and neither can be handed the
         * other's: flowing text, the ruler and the page tools mean nothing on an unbounded canvas. An item
         * outside a layout's set is dropped on load rather than drawn as a dead chip.
         */
        val CANVAS_ITEMS: Set<ToolbarItem> = setOf(
            ToolbarItem.HOME,
            ToolbarItem.PEN, ToolbarItem.HIGHLIGHTER, ToolbarItem.ERASER,
            ToolbarItem.PAN, ToolbarItem.SELECT, ToolbarItem.WAND, ToolbarItem.INSERT_SPACE,
            ToolbarItem.TAPE, ToolbarItem.SHAPE, ToolbarItem.TEXT_BOX,
            ToolbarItem.IMAGE, ToolbarItem.COLORS, ToolbarItem.LAYERS, ToolbarItem.PENCILCASE, ToolbarItem.UNDO, ToolbarItem.REDO,
            ToolbarItem.TIMER, ToolbarItem.POMODORO, ToolbarItem.STOPWATCH, ToolbarItem.CAST,
        )

        /** Everything the paged bar can hold: the whole enum. Page, zoom and view settings live behind the gear on both bars. */
        val NOTE_ITEMS: Set<ToolbarItem> = ToolbarItem.entries.toSet()

        /** The note bar as it ships; the gear after it is always on the bar, not part of the layout. */
        val DEFAULT: ToolbarLayout = of(
            listOf(ToolbarItem.HOME),
            listOf(ToolbarItem.SIDEBAR),
            listOf(ToolbarItem.PEN, ToolbarItem.HIGHLIGHTER, ToolbarItem.ERASER),
            listOf(ToolbarItem.PAN, ToolbarItem.PENCILCASE, ToolbarItem.SELECT, ToolbarItem.INSERT_SPACE, ToolbarItem.SCREENSHOT),
            listOf(ToolbarItem.WAND, ToolbarItem.TAPE, ToolbarItem.SHAPE, ToolbarItem.RULER, ToolbarItem.TEXT, ToolbarItem.TEXT_BOX, ToolbarItem.MARKUP),
            listOf(ToolbarItem.IMAGE, ToolbarItem.TABLE),
            listOf(ToolbarItem.COLORS),
            listOf(ToolbarItem.UNDO, ToolbarItem.REDO),
            listOf(ToolbarItem.SEARCH, ToolbarItem.ADD_PAGE, ToolbarItem.READER, ToolbarItem.LAYERS, ToolbarItem.MARGINS, ToolbarItem.VIEW),
            listOf(ToolbarItem.TIMER, ToolbarItem.POMODORO, ToolbarItem.STOPWATCH, ToolbarItem.CAST),
        )

        /** Mirrors the hardcoded canvas bar (see InfiniteToolbar.kt). */
        val CANVAS_DEFAULT: ToolbarLayout = of(
            listOf(ToolbarItem.HOME),
            listOf(ToolbarItem.PEN, ToolbarItem.HIGHLIGHTER, ToolbarItem.ERASER),
            listOf(ToolbarItem.PAN, ToolbarItem.PENCILCASE, ToolbarItem.SELECT, ToolbarItem.INSERT_SPACE),
            listOf(ToolbarItem.WAND, ToolbarItem.TAPE, ToolbarItem.SHAPE, ToolbarItem.TEXT_BOX),
            listOf(ToolbarItem.IMAGE),
            listOf(ToolbarItem.COLORS),
            listOf(ToolbarItem.UNDO, ToolbarItem.REDO),
            listOf(ToolbarItem.LAYERS),
            listOf(ToolbarItem.TIMER, ToolbarItem.POMODORO, ToolbarItem.STOPWATCH, ToolbarItem.CAST),
        )

        private fun of(vararg groups: List<ToolbarItem>): ToolbarLayout =
            ToolbarLayout(groups.map { g -> ToolbarSection(g.map { ToolbarEntry(it, it !in HIDDEN_BY_DEFAULT) }) })

        /**
         * Build from raw (id, visible) pairs per section as read from storage: ids outside [among]
         * are dropped, duplicates keep their first occurrence, empty input falls back to [fallback],
         * and any item of [among] not present is appended so the bar never goes stale across
         * versions.
         */
        fun fromRaw(
            rawSections: List<List<Pair<String, Boolean>>>,
            among: Set<ToolbarItem> = NOTE_ITEMS,
            fallback: ToolbarLayout = DEFAULT,
        ): ToolbarLayout {
            if (rawSections.isEmpty()) return fallback
            val seen = LinkedHashSet<ToolbarItem>()
            val sections = rawSections.map { raw ->
                ToolbarSection(
                    raw.mapNotNull { (id, visible) ->
                        val item = ToolbarItem.fromId(id) ?: return@mapNotNull null
                        if (item !in among) return@mapNotNull null
                        if (!seen.add(item)) return@mapNotNull null
                        ToolbarEntry(item, visible)
                    },
                )
            }
            if (sections.all { it.entries.isEmpty() }) return fallback
            // A section emptied by dropped items goes with them; one stored empty is the user's and stays.
            val kept = sections.filterIndexed { i, s -> s.entries.isNotEmpty() || rawSections[i].isEmpty() }
            return ToolbarLayout(kept).withMissingItemsAppended(among)
        }
    }
}
