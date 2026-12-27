package com.neddy.nnotes.platform

import android.provider.DocumentsContract as Platform

actual typealias Uri = android.net.Uri

actual fun parseUri(uriString: String): Uri = android.net.Uri.parse(uriString)

actual typealias Cursor = android.database.Cursor

actual typealias ParcelFileDescriptor = android.os.ParcelFileDescriptor

actual typealias ContentResolver = android.content.ContentResolver

actual val PlatformContext.contentResolver: ContentResolver get() = getContentResolver()

internal actual fun buildDocumentUriUsingTree(treeUri: Uri, documentId: String): Uri = Platform.buildDocumentUriUsingTree(treeUri, documentId)
internal actual fun buildChildDocumentsUriUsingTree(treeUri: Uri, parentDocumentId: String): Uri = Platform.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
internal actual fun getDocumentId(documentUri: Uri): String = Platform.getDocumentId(documentUri)
internal actual fun getTreeDocumentId(documentUri: Uri): String = Platform.getTreeDocumentId(documentUri)
internal actual fun createDocument(resolver: ContentResolver, parentDocumentUri: Uri, mimeType: String, displayName: String): Uri? =
    Platform.createDocument(resolver, parentDocumentUri, mimeType, displayName)
internal actual fun deleteDocument(resolver: ContentResolver, documentUri: Uri): Boolean = Platform.deleteDocument(resolver, documentUri)
internal actual fun renameDocument(resolver: ContentResolver, documentUri: Uri, displayName: String): Uri? =
    Platform.renameDocument(resolver, documentUri, displayName)
internal actual fun copyDocument(resolver: ContentResolver, sourceDocumentUri: Uri, targetParentDocumentUri: Uri): Uri? =
    Platform.copyDocument(resolver, sourceDocumentUri, targetParentDocumentUri)
internal actual fun moveDocument(resolver: ContentResolver, sourceDocumentUri: Uri, sourceParentDocumentUri: Uri, targetParentDocumentUri: Uri): Uri? =
    Platform.moveDocument(resolver, sourceDocumentUri, sourceParentDocumentUri, targetParentDocumentUri)
internal actual fun findDocumentPath(resolver: ContentResolver, treeUri: Uri): List<String>? =
    Platform.findDocumentPath(resolver, treeUri)?.path

actual fun uriFromFile(file: java.io.File): Uri = android.net.Uri.fromFile(file)

actual fun contentUriFor(context: PlatformContext, file: java.io.File): Uri =
    androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

actual fun extensionOfMime(mime: String?): String? = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
