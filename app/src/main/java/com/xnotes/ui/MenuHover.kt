package com.xnotes.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput

internal fun PointerType.canHoverMenu(): Boolean = when (this) {
    PointerType.Stylus, PointerType.Eraser, PointerType.Mouse -> true
    else -> false
}

/**
 * Give named rows the same passive pointer feedback as icon tooltips. Never
 * consume motion or invoke a click, and don't brighten a selected or disabled row.
 */
@Composable
internal fun Modifier.menuHover(tint: Color, enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val hovered = remember { mutableStateOf(false) }
    return pointerInput(hovered) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    when (event.type) {
                        PointerEventType.Enter -> {
                            hovered.value = event.changes.any { !it.pressed && it.type.canHoverMenu() }
                        }
                        PointerEventType.Exit, PointerEventType.Press, PointerEventType.Scroll -> {
                            hovered.value = false
                        }
                    }
                }
            }
        } finally {
            hovered.value = false
        }
    }.drawBehind { if (hovered.value) drawRect(tint) }
}
