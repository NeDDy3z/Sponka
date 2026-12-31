package com.neddy.nnotes.sync

import android.content.Context
import android.net.Uri
import com.neddy.nnotes.platform.PdfExports
import com.neddy.nnotes.sync.merge.SpknBundle
import java.io.File
import java.io.FileInputStream

/** This device's side of a sync: the notes folder, and what the running app is doing with its files. */
interface LocalFiles {
    /** Where transfers are staged. */
    val tmpDir: File

    /** How the conflict records name this device. */
    val deviceName: String

    fun listTree(): LocalNoteStore.LocalTree
    fun entryAt(path: String): LocalNoteStore.LocalEntry?
    fun modifiedOf(uri: String): Long
    fun copyTo(uri: String, to: File): Boolean
    fun fingerprintsOf(uri: String): SpknBundle.Fingerprints?
    fun writeNote(path: String, from: File): String
    fun rename(uri: String, name: String): String?
    fun delete(path: String): Boolean
    fun ensureDir(path: String): Boolean
    fun deleteDirIfEmpty(path: String): Boolean
    fun isOpen(uri: String): Boolean

    /** Runs [block] while no export writes the PDF at [uri]; false, without running it, when its pages are still to be drawn. */
    fun withPdf(uri: String, block: () -> Unit): Boolean
}

/** [LocalFiles] over the granted folder at [treeUri]. */
class DeviceFiles(private val context: Context, private val treeUri: String) : LocalFiles {
    override val tmpDir = File(context.cacheDir, "sync").apply { mkdirs() }

    /** E.g. "Erik's Galaxy S23"; the model when the user gave it no name. */
    override val deviceName: String by lazy {
        runCatching { android.provider.Settings.Global.getString(context.contentResolver, android.provider.Settings.Global.DEVICE_NAME) }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL
    }

    override fun listTree() = LocalNoteStore.listTree(context, treeUri, recover = true)
    override fun entryAt(path: String) = LocalNoteStore.entryAt(context, treeUri, path)
    override fun modifiedOf(uri: String) = LocalNoteStore.modifiedOf(context, uri)
    override fun copyTo(uri: String, to: File) = LocalNoteStore.copyTo(context, uri, to)

    // Only the zip directory and the manifest are read, straight from the folder, however big the note.
    // The stream is not closed: that would close the descriptor the provider owns, which use() closes once.
    override fun fingerprintsOf(uri: String) = runCatching {
        context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { pfd ->
            SpknBundle.fingerprintsOf(FileInputStream(pfd.fileDescriptor).channel)
        }
    }.getOrNull()

    override fun writeNote(path: String, from: File) = LocalNoteStore.writeNote(context, treeUri, path, from)
    override fun rename(uri: String, name: String) = LocalNoteStore.rename(context, uri, name)
    override fun delete(path: String) = LocalNoteStore.deleteLocal(context, treeUri, path)
    override fun ensureDir(path: String) = LocalNoteStore.ensureDir(context, treeUri, path) != null
    override fun deleteDirIfEmpty(path: String) = LocalNoteStore.deleteDirIfEmpty(context, treeUri, path)
    override fun isOpen(uri: String) = OpenNotes.isOpen(uri)

    override fun withPdf(uri: String, block: () -> Unit): Boolean {
        PdfExports.init(context)
        if (PdfExports.isWaiting(uri)) return false
        PdfExports.locked(uri, block)
        return true
    }
}
