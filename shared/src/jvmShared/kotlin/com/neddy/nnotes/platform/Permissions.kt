package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** What the app asks the user for. */
enum class AppPermission { MICROPHONE, NOTIFICATIONS }

/** Whether the platform asks for [p] at all. */
expect fun permissionApplies(p: AppPermission): Boolean

/** Whether [p] is granted; true where the platform does not ask for it. */
expect fun permissionGranted(context: PlatformContext, p: AppPermission): Boolean

/** Asks for a permission with the system dialog. */
@Composable
expect fun rememberPermissionRequest(): (AppPermission) -> Unit

/** Opens the system's settings page for this app. */
expect fun openAppSettings(context: PlatformContext)

/** Lets the user pick a folder to keep notes in; [onPicked] gets its tree URI, or null when cancelled. */
@Composable
expect fun rememberFolderPicker(onPicked: (Uri?) -> Unit): () -> Unit

/** The app's language where the system lets an app pick its own; else it follows the system. */
expect object AppLanguage {
    val supported: Boolean

    /** The picked language, or null when it follows the system. */
    fun current(context: PlatformContext): String?

    /** Picks [tag]'s language, or the system's when null. */
    fun set(context: PlatformContext, tag: String?)
}

/** The app's launcher icon. */
expect fun appIcon(context: PlatformContext): ImageBitmap?

/** The name the system knows [this] permission by, as a permission request's results are keyed. */
expect val AppPermission.systemName: String

/** Whether the system would still ask for [p]; false once only Settings can grant it. */
expect fun shouldExplainPermission(context: PlatformContext, p: AppPermission): Boolean
