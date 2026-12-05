package com.neddy.nnotes.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

// shortcut: no image drops onto the canvas yet; add a dragAndDropTarget with the system integration (M5).
@Composable
actual fun PagedCanvasHost(editor: Editor, modifier: Modifier) = editor.view.Host(modifier)

@Composable
actual fun InfiniteCanvasHost(canvas: InfiniteEditor, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        canvas.view.Host(Modifier.matchParentSize())
        canvas.view.failure?.let { Text(it) }
    }
}
