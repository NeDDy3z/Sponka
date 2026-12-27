package com.neddy.nnotes.cast

import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.ui.Editor

/** Whether this platform can cast; the tray and toolbar leave the tool out where it can't. */
expect val castSupported: Boolean

/** Casts the note in front to browsers on the local network, as the whole page or as it is on screen. */
expect class Cast(context: PlatformContext, pane: () -> Editor) {
    /** What a browser opens to watch, or null while nothing is cast. */
    var url: String?
        private set
    var viewers: Int
        private set

    /** The last [start] found no network to cast on. */
    var failed: Boolean
        private set

    /** The page in view, whole, instead of what the screen shows. An infinite canvas is always cast as shown. */
    var wholePage: Boolean

    /** Something that is not the note covers it, so viewers keep the last frame. */
    var covered: Boolean
    fun start()
    fun stop()
}
