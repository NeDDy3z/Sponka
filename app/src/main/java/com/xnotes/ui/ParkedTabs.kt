package com.xnotes.ui

import com.xnotes.core.history.History
import com.xnotes.core.tabs.TabBudget
import com.xnotes.core.util.FileStamp

/**
 * What a tab keeps while it is off screen: its document (a note's or a canvas's) and its undo, so
 * showing it again skips the file and undo still reaches back. Only a document its file holds whole
 * is kept, so letting one go never loses an edit.
 */
internal class Parked(val document: Any, val undo: History.Stacks, val bytes: Long) {
    /** The file's stamp once the last write of it landed; a tab without one opens from its file. */
    var stamp: FileStamp? = null
}

/** A window's parked tabs by document key, least recently parked first, held to the tab memory budget. */
internal class ParkedTabs {
    private val byKey = LinkedHashMap<String, Parked>()

    fun put(key: String, parked: Parked) {
        byKey.remove(key)
        byKey[key] = parked
    }

    fun take(key: String): Parked? = byKey.remove(key)

    /** Lets [parked] go, unless [key] has been parked again since. */
    fun drop(key: String, parked: Parked) {
        if (byKey[key] === parked) byKey.remove(key)
    }

    /** Lets go of every tab not among [keys], the tabs still open. */
    fun retain(keys: Set<String>) {
        byKey.keys.retainAll(keys)
    }

    /** Unloads the least recently parked until the rest fit [budget] bytes. */
    fun fit(budget: Long) {
        TabBudget.unload(byKey.keys.toList(), { byKey[it]?.bytes ?: 0L }, budget, { false }, { false }).unload.forEach { byKey.remove(it) }
    }

    fun clear() = byKey.clear()
}
