package com.neddy.nnotes.platform

// shortcut: desktop shows export progress only on the tile ring, no system notice; add a tray notice if wanted.
internal actual object PdfExportKeepAlive {
    actual fun start(context: PlatformContext) = Unit
    actual fun refresh(context: PlatformContext) = Unit
    actual fun idle() = Unit
}
