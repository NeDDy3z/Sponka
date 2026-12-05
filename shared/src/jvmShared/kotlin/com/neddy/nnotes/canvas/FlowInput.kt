package com.neddy.nnotes.canvas

import com.neddy.nnotes.core.text.TextFlow

/** Bridges the flow text caret session to the platform's text input (IME, composition, paste). */
expect class FlowInput(view: CanvasView, session: FlowTextController, flow: () -> TextFlow) {
    val sessionActive: Boolean
    fun startSession()

    /** Keeps the soft keyboard down while true, as while a maths panel types instead. */
    var imeSuppressed: Boolean
    fun endSession()

    /** Brings the platform's copy of the text back in step with the model after an edit it did not make. */
    fun reconcile(restart: Boolean = true)
    var onPaste: () -> Unit
    var onCommitPaste: (CharSequence) -> Boolean
    var onBackspaceSpecial: () -> Boolean
    var onForwardDeleteSpecial: () -> Boolean
}
