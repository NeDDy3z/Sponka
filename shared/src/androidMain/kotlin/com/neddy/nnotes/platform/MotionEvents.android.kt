package com.neddy.nnotes.platform

import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.RequestDisallowInterceptTouchEvent
import androidx.compose.ui.input.pointer.pointerInteropFilter

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.motionEvents(onEvent: (MotionEvent) -> Boolean): Modifier = composed {
    // Claimed on down, or a scrolling parent takes the stroke over and cancels it after a few pixels.
    val keep = remember { RequestDisallowInterceptTouchEvent() }
    pointerInteropFilter(keep) { e ->
        if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) keep(true)
        onEvent(e)
    }
}
