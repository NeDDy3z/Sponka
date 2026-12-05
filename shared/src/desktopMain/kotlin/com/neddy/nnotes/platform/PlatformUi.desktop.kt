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
