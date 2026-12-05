package com.neddy.nnotes.platform

actual typealias MotionEvent = android.view.MotionEvent

actual typealias KeyEvent = android.view.KeyEvent

actual fun androidx.compose.ui.input.key.KeyEvent.platformKeyEvent(): KeyEvent = nativeKeyEvent
