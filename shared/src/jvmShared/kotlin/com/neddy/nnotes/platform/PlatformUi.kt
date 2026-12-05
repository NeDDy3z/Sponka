package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.PopupProperties

/** A short notice outside the app's own UI: a Toast on Android. */
expect fun showToast(context: PlatformContext, text: String, long: Boolean = false)

/** Whether a hardware keyboard is there to press the shortcuts chrome names. */
@Composable
expect fun hardwareKeyboardAttached(): Boolean

/** Keeps the screen on while in the composition. */
@Composable
expect fun KeepScreenOn()

/** A popup that is never focusable or touchable, so the pen hovers and taps straight through it. */
expect val passThroughPopup: PopupProperties

/** The window's width in dp: LocalConfiguration's screenWidthDp on Android. */
@Composable
expect fun screenWidthDp(): Int

/** Changes when the configuration (locale, size) does: LocalConfiguration on Android. */
@Composable
expect fun configurationKey(): Any

/** The platform's own "OK" label. */
@Composable
expect fun okLabel(): String

/** Text style without the font's extra top and bottom padding, where the platform adds it. */
expect val noFontPadding: androidx.compose.ui.text.PlatformTextStyle?

/** Dialog properties for a full-window dialog drawing behind the system bars. */
expect fun fullWindowDialog(): androidx.compose.ui.window.DialogProperties

/** Whether the on-screen keyboard is showing. */
@Composable
expect fun imeVisible(): Boolean

/** Identifies the window this composition draws in: a popup or dialog is a window of its own. */
@Composable
expect fun currentWindowKey(): Any

/** Whether the window is wider than tall. */
@Composable
expect fun isLandscape(): Boolean
