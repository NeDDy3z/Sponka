package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.PopupProperties

// shortcut: logs only, show it in the window once the desktop shell has a snackbar host.
actual fun showToast(context: PlatformContext, text: String, long: Boolean) {
    Log.i("Toast", text)
}

@Composable
actual fun hardwareKeyboardAttached(): Boolean = true

@Composable
actual fun KeepScreenOn() {}

actual val passThroughPopup = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false)

@Composable
actual fun screenWidthDp(): Int {
    val density = androidx.compose.ui.platform.LocalDensity.current
    return with(density) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp().value.toInt() }
}

@Composable
actual fun configurationKey(): Any = java.util.Locale.getDefault()
