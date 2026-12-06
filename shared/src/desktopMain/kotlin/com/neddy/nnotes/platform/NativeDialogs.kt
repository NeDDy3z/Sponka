package com.neddy.nnotes.platform

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import org.lwjgl.util.tinyfd.TinyFileDialogs

/**
 * The system's own file and folder dialogs (GTK/KDE through zenity or kdialog, Explorer, Finder).
 * Swing's are the fallback: its folder chooser hands back "<folder>/<folder>" when the folder was opened before Open.
 */
internal object NativeDialogs {
    private val busy = AtomicBoolean(false)

    // Without one of these tinyfd falls back to a terminal prompt, which a desktop app cannot show.
    private val native: Boolean by lazy {
        DesktopPlatform.os != "linux" || listOf("zenity", "kdialog", "qarma", "matedialog", "yad").any { tool ->
            System.getenv("PATH").orEmpty().split(File.pathSeparator).any { File(it, tool).canExecute() }
        }
    }

    /** Runs [dialog] off the UI thread, so the window keeps painting, and hands its result to [onResult] on the UI thread. A second request while one is open is ignored. */
    fun <T> show(dialog: () -> T, onResult: (T) -> Unit) {
        if (!busy.compareAndSet(false, true)) return
        Thread({
            val out = runCatching(dialog)
            SwingUtilities.invokeLater {
                busy.set(false)
                onResult(out.getOrThrow())
            }
        }, "file-dialog").apply { isDaemon = true }.start()
    }

    fun pickFolder(start: File?): File? =
        if (native) TinyFileDialogs.tinyfd_selectFolderDialog(null as CharSequence?, start?.path ?: home())?.let(::File)
        else onUiThread {
            val chooser = JFileChooser(start).apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
        }

    fun open(multiple: Boolean): List<File> =
        if (native) {
            TinyFileDialogs.tinyfd_openFileDialog(null as CharSequence?, home() + File.separator, null, null, multiple)
                ?.split('|')?.filter { it.isNotEmpty() }?.map(::File).orEmpty()
        } else {
            awtDialog(FileDialog.LOAD, null, multiple)
        }

    fun save(name: String): File? =
        if (native) TinyFileDialogs.tinyfd_saveFileDialog(null as CharSequence?, File(home(), name).path, null, null)?.let(::File)
        else awtDialog(FileDialog.SAVE, name, false).firstOrNull()

    private fun home() = System.getProperty("user.home")

    private fun awtDialog(mode: Int, name: String?, multiple: Boolean): List<File> = onUiThread {
        val d = FileDialog(null as Frame?, null, mode)
        d.isMultipleMode = multiple
        if (name != null) d.file = name
        d.isVisible = true
        d.files.toList()
    }

    private fun <T> onUiThread(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var out: Result<T>? = null
        SwingUtilities.invokeAndWait { out = runCatching(block) }
        return out!!.getOrThrow()
    }
}
