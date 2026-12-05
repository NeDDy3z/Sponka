package com.neddy.nnotes.ui

import com.neddy.nnotes.core.util.ReaderKind
import com.neddy.nnotes.settings.Preferences

/** Slide decks: their slides are pages already, so they scroll with each slide counted as a page. */
internal val READER_SLIDE_KINDS = setOf(ReaderKind.PPTX, ReaderKind.PPT, ReaderKind.ODP)

/** Files that bring their own page size and margins. */
internal val READER_DOC_KINDS = setOf(ReaderKind.DOCX, ReaderKind.ODT)

/** How [file] is shown: a deck as slides and a book a page at a time; else its own choice, else documents their pages, else the default for all files. */
internal fun readerViewOf(p: Preferences, file: ReaderFile): String {
    val kind = ReaderKind.ofName(file.name)
    if (kind in READER_SLIDE_KINDS) return "slides"
    if (ReaderKind.isBook(file.name)) return "single"
    return p.readerFileViews[file.name] ?: if (kind in READER_DOC_KINDS) "vertical" else p.readerView
}
