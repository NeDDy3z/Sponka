package com.neddy.nnotes.core.audio

import com.neddy.nnotes.core.util.DocKeys

/**
 * The document a recording belongs to: [key], "kind|document key", finds it again when it opens,
 * [uri] opens it, and [title] names it. A document never saved, or only previewed, has no [uri].
 */
data class RecordingHome(val key: String, val uri: String?, val title: String) {

    /** This home as the document is called [now]; one deleted under the recording has no file now, and keeps its last. */
    fun follow(now: RecordingHome): RecordingHome = if (now.uri == null && uri != null) this else now

    /** Whether the recording can go on without its document on screen: only a stored one opens again. */
    val outlivesScreen: Boolean get() = uri != null

    /** Whether an editor showing the document that goes by [keys] takes the recording over from [owner]: only one nobody has. */
    fun boundTo(keys: List<String>, owner: Any?): Boolean = owner == null && key in keys

    /** The home after the document, or a folder over it, went [from] one document key [to] another; null when this is neither. */
    fun moved(from: String, to: String, newTitle: String?, uriOf: (String) -> String?): RecordingHome? {
        val next = movedKey(key, from, to) ?: return null
        val document = next.substringAfter('|')
        return RecordingHome(next, uriOf(document) ?: uri, newTitle?.takeIf { document == to } ?: title)
    }

    companion object {
        /** A recording's [key] after its document, or a folder over it, went [from] one document key [to] another. */
        fun movedKey(key: String, from: String, to: String): String? =
            DocKeys.moved(key.substringAfter('|'), from, to)?.let { "${key.substringBefore('|')}|$it" }

        /**
         * Of [files], names with when each last changed, those of recordings untouched since [cutoff]. A
         * recording's files go together, and never those of one in [live], given without extension.
         */
        fun expired(files: Map<String, Long>, live: Set<String>, cutoff: Long): List<String> =
            files.keys.groupBy { it.substringBeforeLast('.') }
                .filter { (stem, names) -> stem !in live && names.all { files.getValue(it) < cutoff } }
                .values.flatten()
    }
}
