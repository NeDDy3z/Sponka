package com.neddy.nnotes.platform

import java.io.Closeable
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption

// Desktop documents are plain files: a document's URI is its file: URI, its ID its absolute path with
// forward slashes (shared code joins and splits IDs at '/'), and a tree is a folder. A children URI is the
// folder's URI with ?children.

actual abstract class Uri {
    actual abstract fun getAuthority(): String?
    actual abstract fun getLastPathSegment(): String?
    actual abstract fun getPath(): String?
    actual abstract fun getScheme(): String?
    actual abstract override fun toString(): String
}

private class DesktopUri(private val value: String) : Uri() {
    private val parsed = runCatching { URI(value) }.getOrNull()
    override fun getAuthority(): String? = parsed?.authority
    override fun getLastPathSegment(): String? = getPath()?.trimEnd('/')?.substringAfterLast('/')?.ifEmpty { null }
    override fun getPath(): String? = parsed?.path
    override fun getScheme(): String? = parsed?.scheme
    override fun toString(): String = value
    override fun equals(other: Any?): Boolean = other is DesktopUri && other.value == value
    override fun hashCode(): Int = value.hashCode()
}

actual fun parseUri(uriString: String): Uri = DesktopUri(uriString)

/** The file: URI of this file, the desktop's document URI. */
fun File.toDocumentUri(): Uri = DesktopUri(absoluteFile.toPath().toUri().toString())

/** The file a document URI names, null for any other URI. */
fun Uri.toFile(): File? = runCatching {
    val u = URI(toString().substringBefore('?'))
    if (u.scheme == "file") File(u) else null
}.getOrNull()

private fun Uri.isChildrenUri() = toString().endsWith("?children")

private fun Uri.requireFile(): File = toFile() ?: throw java.io.FileNotFoundException(toString())

actual interface Cursor : Closeable {
    actual fun getColumnIndex(columnName: String): Int
    actual fun getColumnIndexOrThrow(columnName: String): Int
    actual fun getCount(): Int
    actual fun getInt(columnIndex: Int): Int
    actual fun getLong(columnIndex: Int): Long
    actual fun getString(columnIndex: Int): String?
    actual fun isNull(columnIndex: Int): Boolean
    actual fun moveToFirst(): Boolean
    actual fun moveToNext(): Boolean
}

private class RowsCursor(private val columns: List<String>, private val rows: List<List<Any?>>) : Cursor {
    private var pos = -1
    private fun cell(i: Int): Any? = rows[pos][i]
    override fun getColumnIndex(columnName: String): Int = columns.indexOf(columnName)
    override fun getColumnIndexOrThrow(columnName: String): Int =
        getColumnIndex(columnName).also { require(it >= 0) { "no column $columnName" } }
    override fun getCount(): Int = rows.size
    override fun getInt(columnIndex: Int): Int = (cell(columnIndex) as? Number)?.toInt() ?: 0
    override fun getLong(columnIndex: Int): Long = (cell(columnIndex) as? Number)?.toLong() ?: 0L
    override fun getString(columnIndex: Int): String? = cell(columnIndex)?.toString()
    override fun isNull(columnIndex: Int): Boolean = cell(columnIndex) == null
    override fun moveToFirst(): Boolean { pos = 0; return rows.isNotEmpty() }
    override fun moveToNext(): Boolean { if (pos < rows.size) pos++; return pos < rows.size }
    override fun close() {}
}

actual open class ParcelFileDescriptor(private val file: RandomAccessFile) : Closeable {
    actual open fun getFileDescriptor(): FileDescriptor = file.fd
    actual open override fun close() = file.close()
}

private const val ALL_FLAGS = 2 or 4 or 8 or DocumentsContract.Document.FLAG_SUPPORTS_RENAME or 128 or 256

private fun mimeOf(f: File): String =
    if (f.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR
    else runCatching { Files.probeContentType(f.toPath()) }.getOrNull() ?: "application/octet-stream"

private fun column(f: File, name: String): Any? = when (name) {
    DocumentsContract.Document.COLUMN_DOCUMENT_ID -> f.absoluteFile.invariantSeparatorsPath
    DocumentsContract.Document.COLUMN_DISPLAY_NAME -> f.name
    DocumentsContract.Document.COLUMN_MIME_TYPE -> mimeOf(f)
    DocumentsContract.Document.COLUMN_SIZE -> if (f.isFile) f.length() else null
    DocumentsContract.Document.COLUMN_LAST_MODIFIED -> f.lastModified()
    DocumentsContract.Document.COLUMN_FLAGS -> ALL_FLAGS
    else -> null
}

private val DEFAULT_COLUMNS = listOf(
    DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
    DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
    DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_FLAGS,
)

actual abstract class ContentResolver {
    actual fun openInputStream(uri: Uri): InputStream? = FileInputStream(uri.requireFile())

    actual fun openOutputStream(uri: Uri): OutputStream? = openOutputStream(uri, "w")

    actual fun openOutputStream(uri: Uri, mode: String): OutputStream? = FileOutputStream(uri.requireFile(), 'a' in mode)

    actual fun openFileDescriptor(uri: Uri, mode: String): ParcelFileDescriptor? {
        val file = uri.requireFile()
        if ('w' !in mode && !file.isFile) throw java.io.FileNotFoundException(file.path)
        val raf = RandomAccessFile(file, if ('w' in mode) "rw" else "r")
        if ('t' in mode) raf.setLength(0)
        return ParcelFileDescriptor(raf)
    }

    actual fun getType(uri: Uri): String? = uri.toFile()?.takeIf { it.exists() }?.let(::mimeOf)

    actual fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? {
        val file = uri.toFile() ?: return null
        val files = if (uri.isChildrenUri()) file.listFiles()?.sortedBy { it.name }.orEmpty() else listOfNotNull(file.takeIf { it.exists() })
        val columns = projection?.toList() ?: DEFAULT_COLUMNS
        return RowsCursor(columns, files.map { f -> columns.map { column(f, it) } })
    }

    // Plain files need no grants.
    actual open fun takePersistableUriPermission(uri: Uri, modeFlags: Int) {}

    actual open fun releasePersistableUriPermission(uri: Uri, modeFlags: Int) {}
}

/** The desktop's one resolver, over the file system. */
object DesktopContentResolver : ContentResolver()

actual val PlatformContext.contentResolver: ContentResolver get() = DesktopContentResolver

internal actual fun buildDocumentUriUsingTree(treeUri: Uri, documentId: String): Uri = File(documentId).toDocumentUri()

internal actual fun buildChildDocumentsUriUsingTree(treeUri: Uri, parentDocumentId: String): Uri =
    DesktopUri(File(parentDocumentId).toDocumentUri().toString() + "?children")

internal actual fun getDocumentId(documentUri: Uri): String = documentUri.requireFile().absoluteFile.invariantSeparatorsPath

internal actual fun getTreeDocumentId(documentUri: Uri): String = documentUri.requireFile().absoluteFile.invariantSeparatorsPath

/** [name] in [dir], or "name (n).ext" when that is taken, as Android's storage provider names it. */
private fun freeName(dir: File, name: String): File {
    var f = File(dir, name)
    val base = name.substringBeforeLast('.').takeIf { '.' in name && !name.startsWith('.') } ?: name
    val ext = if (base == name) "" else "." + name.substringAfterLast('.')
    var n = 1
    while (f.exists()) f = File(dir, "$base (${n++})$ext")
    return f
}

internal actual fun createDocument(resolver: ContentResolver, parentDocumentUri: Uri, mimeType: String, displayName: String): Uri? {
    val f = freeName(parentDocumentUri.toFile() ?: return null, displayName)
    val ok = if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) f.mkdirs() else f.createNewFile()
    return if (ok) f.toDocumentUri() else null
}

internal actual fun deleteDocument(resolver: ContentResolver, documentUri: Uri): Boolean =
    documentUri.toFile()?.let { it.exists() && it.deleteRecursively() } ?: false

internal actual fun renameDocument(resolver: ContentResolver, documentUri: Uri, displayName: String): Uri? {
    val f = documentUri.toFile() ?: return null
    if (f.name == displayName) return documentUri
    val to = freeName(f.parentFile, displayName)
    return if (f.renameTo(to)) to.toDocumentUri() else null
}

internal actual fun copyDocument(resolver: ContentResolver, sourceDocumentUri: Uri, targetParentDocumentUri: Uri): Uri? {
    val src = sourceDocumentUri.toFile() ?: return null
    val to = freeName(targetParentDocumentUri.toFile() ?: return null, src.name)
    return if (src.copyRecursively(to)) to.toDocumentUri() else null
}

internal actual fun moveDocument(resolver: ContentResolver, sourceDocumentUri: Uri, sourceParentDocumentUri: Uri, targetParentDocumentUri: Uri): Uri? {
    val src = sourceDocumentUri.toFile() ?: return null
    val to = freeName(targetParentDocumentUri.toFile() ?: return null, src.name)
    // An atomic move fails across file systems; a plain one copies and deletes there.
    return runCatching { Files.move(src.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE); to.toDocumentUri() }.getOrNull()
        ?: runCatching { Files.move(src.toPath(), to.toPath()); to.toDocumentUri() }.getOrNull()
}

// shortcut: a tree URI here does not record its root, so the path above a folder is unknown; callers fall back.
internal actual fun findDocumentPath(resolver: ContentResolver, treeUri: Uri): List<String>? = null

actual fun uriFromFile(file: File): Uri = file.toDocumentUri()

actual fun contentUriFor(context: PlatformContext, file: File): Uri = file.toDocumentUri()

actual fun extensionOfMime(mime: String?): String? = null
