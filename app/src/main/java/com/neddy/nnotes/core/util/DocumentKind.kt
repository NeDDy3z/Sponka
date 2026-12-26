package com.neddy.nnotes.core.util

/**
 * The document types the app stores, and the file extension each uses.
 *
 * The extension is spelled once here rather than at the two dozen sites that used to hard-code
 * `.xnote`. That matters now there are two: every place that lists, names, renames or opens a file
 * has to agree on which extensions are documents, and a place that forgets one silently hides the
 * user's files from the explorer.
 */
enum class DocumentKind(val extension: String, val legacyExtension: String? = null) {
    /** The paged notebook. */
    NOTE("spkn", "xnote"),

    /** The infinite canvas. */
    CANVAS("spkc", "xcanvas"),

    /** A PDF: a paged notebook too, one that keeps its note inside it once it has been written on. */
    PDF("pdf"),
    ;

    /** The extension with its dot, as it appears at the end of a file name. */
    val suffix: String get() = ".$extension"

    /** The extension files written before the rename carry; they still open and get ported. */
    val legacySuffix: String? get() = legacyExtension?.let { ".$it" }

    /** Which of this kind's suffixes [name] ends with, or null. */
    fun suffixOf(name: String): String? =
        listOfNotNull(suffix, legacySuffix).firstOrNull { name.endsWith(it, ignoreCase = true) }

    companion object {
        /** The kind [name] denotes, or null when it is not a document at all. */
        fun ofName(name: String): DocumentKind? =
            entries.firstOrNull { it.suffixOf(name) != null }

        /** True when [name] still has an extension from before the rename. */
        fun isLegacy(name: String): Boolean =
            entries.any { k -> k.legacySuffix?.let { name.endsWith(it, ignoreCase = true) } == true }

        fun isDocument(name: String): Boolean = ofName(name) != null

        /** [name] without its document extension, or unchanged when it has none. */
        fun stripSuffix(name: String): String {
            val suffix = ofName(name)?.suffixOf(name) ?: return name
            return name.dropLast(suffix.length)
        }

        /** [name] with [kind]'s extension, added only if it is not already the right one. */
        fun withSuffix(name: String, kind: DocumentKind): String {
            if (name.endsWith(kind.suffix, ignoreCase = true)) return name
            val legacy = kind.legacySuffix?.takeIf { name.endsWith(it, ignoreCase = true) }
            return (if (legacy != null) name.dropLast(legacy.length) else name) + kind.suffix
        }
    }
}
