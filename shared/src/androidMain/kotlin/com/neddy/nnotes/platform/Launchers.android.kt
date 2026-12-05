package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable

actual typealias ActivityResultContract<I, O> = androidx.activity.result.contract.ActivityResultContract<I, O>

actual typealias ActivityResultLauncher<I> = androidx.activity.result.ActivityResultLauncher<I>

@Composable
actual fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ActivityResultLauncher<I> =
    androidx.activity.compose.rememberLauncherForActivityResult(contract, onResult)


internal actual fun createDocumentContract(mime: String): ActivityResultContract<String, Uri?> = androidx.activity.result.contract.ActivityResultContracts.CreateDocument(mime)
internal actual fun openDocumentContract(): ActivityResultContract<Array<String>, Uri?> = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
internal actual fun openDocumentsContract(): ActivityResultContract<Array<String>, List<Uri>> = androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
internal actual fun openTreeContract(): ActivityResultContract<Uri?, Uri?> = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
internal actual fun takePictureContract(): ActivityResultContract<Uri, Boolean> = androidx.activity.result.contract.ActivityResultContracts.TakePicture()
internal actual fun requestPermissionContract(): ActivityResultContract<String, Boolean> = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
internal actual fun requestPermissionsContract(): ActivityResultContract<Array<String>, Map<String, Boolean>> = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
