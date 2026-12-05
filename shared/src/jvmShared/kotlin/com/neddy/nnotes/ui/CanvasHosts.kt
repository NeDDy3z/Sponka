package com.neddy.nnotes.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The open note's canvas surface, taking images dropped on it. */
@Composable
expect fun PagedCanvasHost(editor: Editor, modifier: Modifier)

/** The infinite canvas's surfaces, taking images dropped on them. */
@Composable
expect fun InfiniteCanvasHost(canvas: InfiniteEditor, modifier: Modifier)
