package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** On desktop a request runs straight away and blocks the UI until a modal file dialog closes. */
actual abstract class ActivityResultContract<I, O> {
    abstract fun run(input: I): O
}

actual abstract class ActivityResultLauncher<I> {
    actual open fun launch(input: I) = Unit
}

@Composable
actual fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ActivityResultLauncher<I> {
    val callback = rememberUpdatedState(onResult)
    return remember(contract::class) {
        object : ActivityResultLauncher<I>() {
            override fun launch(input: I) = callback.value(contract.run(input))
        }
    }
}

private fun <I, O> contract(run: (I) -> O) = object : ActivityResultContract<I, O>() {
    override fun run(input: I): O = run(input)
}

private fun dialog(mode: Int, name: String? = null, multiple: Boolean = false): List<File> {
    val d = FileDialog(null as Frame?, null, mode)
    d.isMultipleMode = multiple
    if (name != null) d.file = name
    d.isVisible = true
    return d.files.toList()
}

// shortcut: the MIME types are not turned into a file filter; every file shows.
internal actual fun createDocumentContract(mime: String): ActivityResultContract<String, Uri?> =
    contract { name -> dialog(FileDialog.SAVE, name).firstOrNull()?.toDocumentUri() }

internal actual fun openDocumentContract(): ActivityResultContract<Array<String>, Uri?> =
    contract { _ -> dialog(FileDialog.LOAD).firstOrNull()?.toDocumentUri() }

internal actual fun openDocumentsContract(): ActivityResultContract<Array<String>, List<Uri>> =
    contract { _ -> dialog(FileDialog.LOAD, multiple = true).map { it.toDocumentUri() } }

internal actual fun openTreeContract(): ActivityResultContract<Uri?, Uri?> = contract { start ->
    val chooser = javax.swing.JFileChooser(start?.toFile()).apply { fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY }
    if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) chooser.selectedFile.toDocumentUri() else null
}

// shortcut: no camera capture on desktop; the request reports nothing taken.
internal actual fun takePictureContract(): ActivityResultContract<Uri, Boolean> = contract { _ -> false }

internal actual fun requestPermissionContract(): ActivityResultContract<String, Boolean> = contract { _ -> true }

internal actual fun requestPermissionsContract(): ActivityResultContract<Array<String>, Map<String, Boolean>> =
    contract { names -> names.associateWith { true } }
