package com.neddy.nnotes.platform

import java.io.File

/** Prints reader HTML to an A4 PDF with real text, keeping the reader's look. */
expect object ReaderPrint {
    suspend fun toPdf(context: PlatformContext, html: String, landscape: Boolean, out: File): Boolean

    /** Loads the print engine ahead of a [toPdf], on the main thread. */
    fun warmUp(context: PlatformContext)
}
