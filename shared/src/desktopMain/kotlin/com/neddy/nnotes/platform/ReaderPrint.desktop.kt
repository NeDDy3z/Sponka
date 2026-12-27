package com.neddy.nnotes.platform

import java.io.File

// shortcut: no HTML print engine on desktop, so reader documents cannot be saved as PDF; add one (e.g. openhtmltopdf) if asked.
actual object ReaderPrint {
    actual suspend fun toPdf(context: PlatformContext, html: String, landscape: Boolean, out: File): Boolean = false

    actual fun warmUp(context: PlatformContext) = Unit
}
