package com.neddy.nnotes.core.audio

import java.io.File

/** Which editors, [O], have a document on screen, and the recordings left behind that wait to be placed in one. Main thread. */
class RecordingScreens<O : Any>(private val homeOf: (O) -> RecordingHome) {
    private val showing = LinkedHashSet<O>()
    private val waiting = HashMap<O, List<String>>()
    private val reading = HashMap<File, O>()

    fun show(owner: O) { showing += owner }

    /** [owner] holds the document that goes by [keys]; its left recordings are still to be looked for. */
    fun opened(owner: O, keys: List<String>, shown: Boolean) {
        waiting[owner] = keys
        if (shown) show(owner)
    }

    /** [owner] lets its document go, and with it whatever was about to be placed there. */
    fun left(owner: O) {
        showing -= owner
        waiting -= owner
        reading.values.removeAll { it === owner }
    }

    /** The editor with the document of [key] on screen. */
    fun showing(key: String): O? = showing.firstOrNull { homeOf(it).key == key }

    /** The names to look for left recordings under, given once for each opening. */
    fun takeKeys(owner: O): List<String>? = waiting.remove(owner)

    /** [file] is being read, to be placed at [owner] once that is done. */
    fun read(file: File, owner: O) { reading[file] = owner }

    /** Whether [file], now read, may still be placed at [owner]: not when its document was left meanwhile. Once only. */
    fun doneReading(file: File, owner: O): Boolean {
        if (reading[file] !== owner) return false
        reading -= file
        return true
    }
}
