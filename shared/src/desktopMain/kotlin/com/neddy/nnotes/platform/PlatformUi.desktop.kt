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

@Composable
actual fun okLabel(): String = javax.swing.UIManager.getString("OptionPane.okButtonText") ?: "OK"

actual val noFontPadding: androidx.compose.ui.text.PlatformTextStyle? = null

actual fun fullWindowDialog(): androidx.compose.ui.window.DialogProperties =
    androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)

@Composable
actual fun imeVisible(): Boolean = false

// shortcut: popups share their window's info here, so glass may try to read through a popup; key by layer if that shows.
@Composable
actual fun currentWindowKey(): Any = androidx.compose.ui.platform.LocalWindowInfo.current

@Composable
actual fun isLandscape(): Boolean = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.let { it.width >= it.height }
