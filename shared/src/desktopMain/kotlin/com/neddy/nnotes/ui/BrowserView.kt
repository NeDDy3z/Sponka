package com.neddy.nnotes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.remember
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.nio.ByteBuffer
import org.cef.browser.OffscreenBrowser
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** The last frame an [OffscreenBrowser] painted, as Compose state. */
internal class BrowserFrames {
    val image = mutableStateOf<ImageBitmap?>(null)

    // shortcut: a new image per frame; reuse a pair of pixel buffers if scrolling ever stutters.
    fun take(frame: ByteBuffer, width: Int, height: Int) {
        val bytes = ByteArray(width * height * 4)
        frame.duplicate().apply { rewind() }.get(bytes)
        image.value = Image.makeRaster(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL), bytes, width * 4).toComposeImageBitmap()
    }
}

/** Draws [browser]'s frames and hands it the pointer and the keys, with Compose free to draw over it. */
@Composable
internal fun BrowserView(browser: OffscreenBrowser, frames: BrowserFrames, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val focus = remember { FocusRequester() }
    Canvas(
        modifier
            .onSizeChanged { browser.resize((it.width / density).toInt(), (it.height / density).toInt(), density.toDouble()) }
            .focusRequester(focus)
            .onFocusChanged { browser.setFocus(it.isFocused) }
            .focusable()
            .onKeyEvent { e ->
                val native = e.nativeKeyEvent as? java.awt.event.KeyEvent ?: return@onKeyEvent false
                browser.key(native)
                // Chromium gets every key; shortcuts and Escape still reach the app.
                !(e.isCtrlPressed || e.isAltPressed || e.isMetaPressed || e.key == Key.Escape)
            }
            .pointerInput(browser) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val native = event.nativeEvent as? MouseEvent ?: continue
                        val at = event.changes.firstOrNull()?.position ?: continue
                        val x = (at.x / density).toInt()
                        val y = (at.y / density).toInt()
                        if (event.type == PointerEventType.Press) focus.requestFocus()
                        if (native is MouseWheelEvent) {
                            browser.wheel(MouseWheelEvent(browser.eventSource(), native.id, native.`when`, native.modifiersEx, x, y, x, y, native.clickCount, false, native.scrollType, native.scrollAmount, native.wheelRotation, native.preciseWheelRotation))
                        } else {
                            browser.mouse(MouseEvent(browser.eventSource(), native.id, native.`when`, native.modifiersEx, x, y, native.clickCount, native.isPopupTrigger, native.button))
                        }
                        if (event.type != PointerEventType.Move) event.changes.forEach { it.consume() }
                    }
                }
            },
    ) {
        frames.image.value?.let { drawImage(it) }
    }
}
