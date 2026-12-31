package com.neddy.nnotes.platform

import android.content.Context
import com.neddy.nnotes.core.util.DocumentKind
import com.neddy.nnotes.sync.LocalNoteStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Turns .xnote and .xcanvas files into .spkn and .spkc ones. Only the name changes: the bytes stay as
 * they are until the next save, so nothing can be lost midway, and two devices converting the same
 * note end up with the same file.
 */
object FormatConverter {
    data class Moved(val oldUri: String, val newUri: String, val oldName: String, val newName: String)

    class Result(val moved: List<Moved>, val failed: Int)

    /** Every old file under [treeUri], Trash left out. IO. */
    fun oldFiles(context: Context, treeUri: String): List<LocalNoteStore.LocalEntry> =
        LocalNoteStore.listTree(context, treeUri).files.filter { isOld(it.relativePath) }

    private fun isOld(path: String) = DocumentKind.isLegacy(path) && !LocalNoteStore.isTrashPath(path)

    /** Converts every old file under [treeUri] but those [skip] names. IO; the caller keeps sync out meanwhile. */
    fun convert(context: Context, treeUri: String, skip: (String) -> Boolean, onProgress: (Int, Int) -> Unit): Result {
        val files = LocalNoteStore.listTree(context, treeUri).files
        val taken = files.mapTo(HashSet()) { it.relativePath.lowercase() }
        val old = files.filter { isOld(it.relativePath) && !skip(it.documentUri) }
        val moved = ArrayList<Moved>()
        old.forEachIndexed { i, f ->
            onProgress(i, old.size)
            val path = freePath(f.relativePath, taken)
            val name = path.substringAfterLast('/')
            LocalNoteStore.rename(context, f.documentUri, name)?.let {
                taken.add(path.lowercase())
                moved.add(Moved(f.documentUri, it, f.relativePath.substringAfterLast('/'), name))
            }
        }
        return Result(moved, old.size - moved.size)
    }

    /** The converted name of the old file at [path], numbered when [taken] (lowercased paths) has it already. */
    internal fun freePath(path: String, taken: Set<String>): String {
        val to = requireNotNull(DocumentKind.converted(path))
        if (to.lowercase() !in taken) return to
        val dot = to.lastIndexOf('.')
        var n = 1
        while ("${to.take(dot)}_$n${to.drop(dot)}".lowercase() in taken) n++
        return "${to.take(dot)}_$n${to.drop(dot)}"
    }

    private fun pendingFile(context: Context) = File(File(context.filesDir, "config").apply { mkdirs() }, "converted_files.json")

    /** Keeps [moves] a background sync made, for the editor to carry recents, tabs and the rest across later. */
    @Synchronized
    fun remember(context: Context, moves: List<Moved>) {
        if (moves.isEmpty()) return
        val all = JSONArray()
        for (m in pending(context) + moves) all.put(JSONObject().put("from", m.oldUri).put("to", m.newUri).put("old", m.oldName).put("new", m.newName))
        val file = pendingFile(context)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(all.toString())
        tmp.renameTo(file)
    }

    @Synchronized
    fun takeRemembered(context: Context): List<Moved> = pending(context).also { pendingFile(context).delete() }

    private fun pending(context: Context): List<Moved> = runCatching {
        val all = JSONArray(pendingFile(context).readText())
        (0 until all.length()).map { all.getJSONObject(it) }.map { Moved(it.getString("from"), it.getString("to"), it.getString("old"), it.getString("new")) }
    }.getOrDefault(emptyList())
}
