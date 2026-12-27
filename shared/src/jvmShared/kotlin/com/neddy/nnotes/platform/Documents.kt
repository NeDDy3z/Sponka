package com.neddy.nnotes.platform

import java.io.Closeable
import java.io.FileDescriptor
import java.io.InputStream
import java.io.OutputStream

// The Storage Access Framework as shared code uses it: android.net.Uri, ContentResolver, Cursor and
// DocumentsContract on Android; on desktop, file: URIs whose document IDs are absolute paths.

expect abstract class Uri {
    abstract fun getAuthority(): String?
    abstract fun getLastPathSegment(): String?
    abstract fun getPath(): String?
    abstract fun getScheme(): String?
    abstract override fun toString(): String
}

val Uri.authority: String? get() = getAuthority()
val Uri.lastPathSegment: String? get() = getLastPathSegment()
val Uri.path: String? get() = getPath()
val Uri.scheme: String? get() = getScheme()

/** Uri.parse. */
expect fun parseUri(uriString: String): Uri

expect interface Cursor : Closeable {
    fun getColumnIndex(columnName: String): Int
    fun getColumnIndexOrThrow(columnName: String): Int
    fun getCount(): Int
    fun getInt(columnIndex: Int): Int
    fun getLong(columnIndex: Int): Long
    fun getString(columnIndex: Int): String?
    fun isNull(columnIndex: Int): Boolean
    fun moveToFirst(): Boolean
    fun moveToNext(): Boolean
}

expect open class ParcelFileDescriptor : Closeable {
    open fun getFileDescriptor(): FileDescriptor
    open override fun close()
}

val ParcelFileDescriptor.fileDescriptor: FileDescriptor get() = getFileDescriptor()

expect abstract class ContentResolver {
    fun openInputStream(uri: Uri): InputStream?
    fun openOutputStream(uri: Uri): OutputStream?
    fun openOutputStream(uri: Uri, mode: String): OutputStream?
    fun openFileDescriptor(uri: Uri, mode: String): ParcelFileDescriptor?
    fun getType(uri: Uri): String?
    fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor?
    open fun takePersistableUriPermission(uri: Uri, modeFlags: Int)
    open fun releasePersistableUriPermission(uri: Uri, modeFlags: Int)
}

expect val PlatformContext.contentResolver: ContentResolver

internal expect fun buildDocumentUriUsingTree(treeUri: Uri, documentId: String): Uri
internal expect fun buildChildDocumentsUriUsingTree(treeUri: Uri, parentDocumentId: String): Uri
internal expect fun getDocumentId(documentUri: Uri): String
internal expect fun getTreeDocumentId(documentUri: Uri): String
internal expect fun createDocument(resolver: ContentResolver, parentDocumentUri: Uri, mimeType: String, displayName: String): Uri?
internal expect fun deleteDocument(resolver: ContentResolver, documentUri: Uri): Boolean
internal expect fun renameDocument(resolver: ContentResolver, documentUri: Uri, displayName: String): Uri?
internal expect fun copyDocument(resolver: ContentResolver, sourceDocumentUri: Uri, targetParentDocumentUri: Uri): Uri?
internal expect fun moveDocument(resolver: ContentResolver, sourceDocumentUri: Uri, sourceParentDocumentUri: Uri, targetParentDocumentUri: Uri): Uri?
internal expect fun findDocumentPath(resolver: ContentResolver, treeUri: Uri): List<String>?

/** android.provider.DocumentsContract, its column names checked against the platform by DocumentsTest. */
object DocumentsContract {
    fun buildDocumentUriUsingTree(treeUri: Uri, documentId: String): Uri = com.neddy.nnotes.platform.buildDocumentUriUsingTree(treeUri, documentId)
    fun buildChildDocumentsUriUsingTree(treeUri: Uri, parentDocumentId: String): Uri = com.neddy.nnotes.platform.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
    fun getDocumentId(documentUri: Uri): String = com.neddy.nnotes.platform.getDocumentId(documentUri)
    fun getTreeDocumentId(documentUri: Uri): String = com.neddy.nnotes.platform.getTreeDocumentId(documentUri)
    fun createDocument(resolver: ContentResolver, parentDocumentUri: Uri, mimeType: String, displayName: String): Uri? =
        com.neddy.nnotes.platform.createDocument(resolver, parentDocumentUri, mimeType, displayName)
    fun deleteDocument(resolver: ContentResolver, documentUri: Uri): Boolean = com.neddy.nnotes.platform.deleteDocument(resolver, documentUri)
    fun renameDocument(resolver: ContentResolver, documentUri: Uri, displayName: String): Uri? =
        com.neddy.nnotes.platform.renameDocument(resolver, documentUri, displayName)
    fun copyDocument(resolver: ContentResolver, sourceDocumentUri: Uri, targetParentDocumentUri: Uri): Uri? =
        com.neddy.nnotes.platform.copyDocument(resolver, sourceDocumentUri, targetParentDocumentUri)
    fun moveDocument(resolver: ContentResolver, sourceDocumentUri: Uri, sourceParentDocumentUri: Uri, targetParentDocumentUri: Uri): Uri? =
        com.neddy.nnotes.platform.moveDocument(resolver, sourceDocumentUri, sourceParentDocumentUri, targetParentDocumentUri)

    /** The document IDs from the tree's root down to [treeUri]'s document, or null. */
    fun findDocumentPath(resolver: ContentResolver, treeUri: Uri): List<String>? = com.neddy.nnotes.platform.findDocumentPath(resolver, treeUri)

    object Document {
        const val COLUMN_DOCUMENT_ID = "document_id"
        const val COLUMN_DISPLAY_NAME = "_display_name"
        const val COLUMN_MIME_TYPE = "mime_type"
        const val COLUMN_SIZE = "_size"
        const val COLUMN_LAST_MODIFIED = "last_modified"
        const val COLUMN_FLAGS = "flags"
        const val MIME_TYPE_DIR = "vnd.android.document/directory"
        const val FLAG_SUPPORTS_RENAME = 64
    }
}

/** android.provider.OpenableColumns. */
object OpenableColumns {
    const val DISPLAY_NAME = "_display_name"
    const val SIZE = "_size"
}

/** Uri.fromFile. */
expect fun uriFromFile(file: java.io.File): Uri

/** Lasting read and write access to a picked document or tree: Intent's two grant flags. */
const val URI_READ_WRITE = 3

/** A URI another app may read [file] through, as a camera writes its photo. */
expect fun contentUriFor(context: PlatformContext, file: java.io.File): Uri

/** The usual file extension of [mime], or null where the platform knows none. */
expect fun extensionOfMime(mime: String?): String?
