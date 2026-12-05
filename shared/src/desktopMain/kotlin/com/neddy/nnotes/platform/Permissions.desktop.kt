package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import javax.swing.JFileChooser

actual fun permissionApplies(p: AppPermission): Boolean = false

actual fun permissionGranted(context: PlatformContext, p: AppPermission): Boolean = true

@Composable
actual fun rememberPermissionRequest(): (AppPermission) -> Unit = {}

actual fun openAppSettings(context: PlatformContext) {}

// A modal Swing dialog on the UI thread: it runs its own event loop, so the window keeps painting.
@Composable
actual fun rememberFolderPicker(onPicked: (Uri?) -> Unit): () -> Unit = {
    val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
    onPicked(if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.toDocumentUri() else null)
}

// shortcut: desktop follows the system language; CMP reads strings for the JVM's default locale only.
actual object AppLanguage {
    actual val supported: Boolean get() = false
    actual fun current(context: PlatformContext): String? = null
    actual fun set(context: PlatformContext, tag: String?) {}
}

actual fun appIcon(context: PlatformContext): ImageBitmap? =
    runCatching { context.openAsset("icon.png").use { org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() } }.getOrNull()

actual val AppPermission.systemName: String get() = name

actual fun shouldExplainPermission(context: PlatformContext, p: AppPermission): Boolean = false
