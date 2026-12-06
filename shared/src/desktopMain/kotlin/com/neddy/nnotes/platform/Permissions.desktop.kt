package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap

actual fun permissionApplies(p: AppPermission): Boolean = false

actual fun permissionGranted(context: PlatformContext, p: AppPermission): Boolean = true

@Composable
actual fun rememberPermissionRequest(): (AppPermission) -> Unit = {}

actual fun openAppSettings(context: PlatformContext) {}

@Composable
actual fun rememberFolderPicker(onPicked: (Uri?) -> Unit): () -> Unit {
    val callback = androidx.compose.runtime.rememberUpdatedState(onPicked)
    return { NativeDialogs.show({ NativeDialogs.pickFolder(null)?.toDocumentUri() }) { callback.value(it) } }
}

/** Compose resources read strings for the JVM's default locale, so the app language is that locale. */
actual object AppLanguage {
    private val system: java.util.Locale = java.util.Locale.getDefault()

    /** Bumped on a change, for the window to rebuild its content in the new language. */
    var version by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    actual val supported: Boolean get() = true
    actual fun current(context: PlatformContext): String? = context.preferences("app").getString("language", null)

    actual fun set(context: PlatformContext, tag: String?) {
        context.preferences("app").edit().putString("language", tag).apply()
        apply(context)
        version++
    }

    /** Makes the saved language the JVM's; at startup, before anything reads a string. */
    fun apply(context: PlatformContext) {
        java.util.Locale.setDefault(current(context)?.let(java.util.Locale::forLanguageTag) ?: system)
    }
}

actual fun appIcon(context: PlatformContext): ImageBitmap? =
    runCatching { context.openAsset("icon.png").use { org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() } }.getOrNull()

actual val AppPermission.systemName: String get() = name

actual fun shouldExplainPermission(context: PlatformContext, p: AppPermission): Boolean = false
