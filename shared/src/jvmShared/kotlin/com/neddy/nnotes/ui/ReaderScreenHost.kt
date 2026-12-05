package com.neddy.nnotes.ui

import androidx.compose.runtime.Composable

/** Read-only reader for Markdown, Office files, books and images, shown as offline HTML. */
@Composable
internal expect fun ReaderScreen(
    editor: Editor,
    file: ReaderFile,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    onWikiLink: (String) -> Unit,
)
