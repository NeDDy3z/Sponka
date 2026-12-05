package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable

/** What a launcher asks the system for and what comes back: androidx's ActivityResultContract on Android. */
expect abstract class ActivityResultContract<I, O>

/** Starts a [ActivityResultContract]'s request; its result goes to the callback it was made with. */
expect abstract class ActivityResultLauncher<I> {
    open fun launch(input: I)
}

@Composable
expect fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ActivityResultLauncher<I>

/** androidx's ActivityResultContracts, as functions each platform can make. */
@Suppress("FunctionName")
object ActivityResultContracts {
    /** Asks where to save a new document of [mime]; the input is the suggested name. */
    fun CreateDocument(mime: String): ActivityResultContract<String, Uri?> = createDocumentContract(mime)

    /** Asks for one document of the given MIME types. */
    fun OpenDocument(): ActivityResultContract<Array<String>, Uri?> = openDocumentContract()

    fun OpenMultipleDocuments(): ActivityResultContract<Array<String>, List<Uri>> = openDocumentsContract()

    /** Asks for a folder, starting at the input when there is one. */
    fun OpenDocumentTree(): ActivityResultContract<Uri?, Uri?> = openTreeContract()

    /** Takes a photo into the input URI; true once one was saved. */
    fun TakePicture(): ActivityResultContract<Uri, Boolean> = takePictureContract()

    fun RequestPermission(): ActivityResultContract<String, Boolean> = requestPermissionContract()

    fun RequestMultiplePermissions(): ActivityResultContract<Array<String>, Map<String, Boolean>> = requestPermissionsContract()
}

internal expect fun createDocumentContract(mime: String): ActivityResultContract<String, Uri?>
internal expect fun openDocumentContract(): ActivityResultContract<Array<String>, Uri?>
internal expect fun openDocumentsContract(): ActivityResultContract<Array<String>, List<Uri>>
internal expect fun openTreeContract(): ActivityResultContract<Uri?, Uri?>
internal expect fun takePictureContract(): ActivityResultContract<Uri, Boolean>
internal expect fun requestPermissionContract(): ActivityResultContract<String, Boolean>
internal expect fun requestPermissionsContract(): ActivityResultContract<Array<String>, Map<String, Boolean>>
