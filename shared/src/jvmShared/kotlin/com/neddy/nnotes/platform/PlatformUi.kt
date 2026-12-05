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
