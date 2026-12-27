package com.neddy.nnotes.cast

import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.ui.Editor

// shortcut: casting is Android only, as it copies the screen; render the page through Skia to bring it here.
actual val castSupported: Boolean = false

actual class Cast actual constructor(context: PlatformContext, pane: () -> Editor) {
    actual var url: String? = null
        private set
    actual var viewers = 0
        private set
    actual var failed = false
        private set
    actual var wholePage = true
    actual var covered = false
    actual fun start() = Unit
    actual fun stop() = Unit
}
