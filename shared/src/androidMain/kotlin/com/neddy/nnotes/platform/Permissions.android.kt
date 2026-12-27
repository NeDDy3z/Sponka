package com.neddy.nnotes.platform

import android.os.Build
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap

private fun manifest(p: AppPermission) = when (p) {
    AppPermission.MICROPHONE -> Manifest.permission.RECORD_AUDIO
    AppPermission.NOTIFICATIONS -> Manifest.permission.POST_NOTIFICATIONS
}

// Before Android 13 notifications need no permission.
actual fun permissionApplies(p: AppPermission): Boolean = p != AppPermission.NOTIFICATIONS || Build.VERSION.SDK_INT >= 33

actual fun permissionGranted(context: PlatformContext, p: AppPermission): Boolean =
    !permissionApplies(p) || ContextCompat.checkSelfPermission(context, manifest(p)) == PackageManager.PERMISSION_GRANTED

@Composable
actual fun rememberPermissionRequest(): (AppPermission) -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return { launcher.launch(manifest(it)) }
}

actual fun openAppSettings(context: PlatformContext) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
    runCatching { context.startActivity(intent) }
}

@Composable
actual fun rememberFolderPicker(onPicked: (Uri?) -> Unit): () -> Unit {
    val context = LocalPlatformContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        onPicked(uri)
    }
    return { launcher.launch(null) }
}

actual object AppLanguage {
    actual val supported: Boolean get() = Build.VERSION.SDK_INT >= 33

    actual fun current(context: PlatformContext): String? =
        if (Build.VERSION.SDK_INT < 33) null
        else context.getSystemService(android.app.LocaleManager::class.java).applicationLocales.get(0)?.toLanguageTag()

    actual fun set(context: PlatformContext, tag: String?) {
        if (Build.VERSION.SDK_INT < 33) return
        context.getSystemService(android.app.LocaleManager::class.java).applicationLocales =
            if (tag == null) android.os.LocaleList.getEmptyLocaleList() else android.os.LocaleList.forLanguageTags(tag)
    }
}

actual fun appIcon(context: PlatformContext): ImageBitmap? =
    context.packageManager.getApplicationIcon(context.packageName).toBitmap().asImageBitmap()

actual val AppPermission.systemName: String get() = manifest(this)

actual fun shouldExplainPermission(context: PlatformContext, p: AppPermission): Boolean =
    (context as? android.app.Activity)?.let { androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(it, manifest(p)) } == true
