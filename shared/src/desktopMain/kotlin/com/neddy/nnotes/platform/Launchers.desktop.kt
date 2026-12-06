package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** On desktop a request runs on its own thread (file dialogs block it) and reports back on the UI thread. */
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
            override fun launch(input: I) = NativeDialogs.show({ contract.run(input) }) { callback.value(it) }
        }
    }
}

private fun <I, O> contract(run: (I) -> O) = object : ActivityResultContract<I, O>() {
    override fun run(input: I): O = run(input)
}

// shortcut: the MIME types are not turned into a file filter; every file shows.
internal actual fun createDocumentContract(mime: String): ActivityResultContract<String, Uri?> =
    contract { name -> NativeDialogs.save(name)?.toDocumentUri() }

internal actual fun openDocumentContract(): ActivityResultContract<Array<String>, Uri?> =
    contract { _ -> NativeDialogs.open(multiple = false).firstOrNull()?.toDocumentUri() }

internal actual fun openDocumentsContract(): ActivityResultContract<Array<String>, List<Uri>> =
    contract { _ -> NativeDialogs.open(multiple = true).map { it.toDocumentUri() } }

internal actual fun openTreeContract(): ActivityResultContract<Uri?, Uri?> =
    contract { start -> NativeDialogs.pickFolder(start?.toFile())?.toDocumentUri() }

// shortcut: no camera capture on desktop; the request reports nothing taken.
internal actual fun takePictureContract(): ActivityResultContract<Uri, Boolean> = contract { _ -> false }

internal actual fun requestPermissionContract(): ActivityResultContract<String, Boolean> = contract { _ -> true }

internal actual fun requestPermissionsContract(): ActivityResultContract<Array<String>, Map<String, Boolean>> =
    contract { names -> names.associateWith { true } }
