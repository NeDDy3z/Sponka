package com.neddy.nnotes

import androidx.compose.runtime.Composable
import com.neddy.nnotes.res.*
import org.jetbrains.compose.resources.stringResource

/**
 * Indeterminate spinner dialog: a turning ring, a [title], a "This may take a moment." line, and a
 * Cancel button. Shared by the "Importing…" (PDF/note copy) and "Opening note…" (off-thread read)
 * flows, neither of which has a meaningful percentage. Dismissing it (Cancel, back, or tapping
 * outside) calls [onCancel].
 */
@Composable
internal fun SpinnerDialog(title: String, onCancel: () -> Unit) {
    com.neddy.nnotes.ui.ProgressDialog(title, stringResource(Res.string.may_take_moment), onCancel = onCancel)
}
