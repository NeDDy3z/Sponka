package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.text.TextFlow

/** Desktop typing reaches flow text as key events through [CanvasView.onKey], so there is no IME mirror to keep. */
// shortcut: no IME composition (CJK input methods) on desktop; bridge Compose's PlatformTextInputSession if needed.
actual class FlowInput actual constructor(view: CanvasView, private val session: FlowTextController, flow: () -> TextFlow) {
    actual val sessionActive: Boolean get() = session.active
    actual fun startSession() = Unit
    actual var imeSuppressed = false
    actual fun endSession() = Unit
    actual fun reconcile(restart: Boolean) = Unit
    actual var onPaste: () -> Unit = {}
    actual var onCommitPaste: (CharSequence) -> Boolean = { false }
    actual var onBackspaceSpecial: () -> Boolean = { false }
    actual var onForwardDeleteSpecial: () -> Boolean = { false }
}
