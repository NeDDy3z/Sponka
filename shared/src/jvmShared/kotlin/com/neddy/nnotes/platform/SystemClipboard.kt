package com.neddy.nnotes.platform

/** What the system clipboard is holding, in the terms this app cares about: an image. */
expect object SystemClipboard {
    /** Whether the clip declares an image, asked cheaply enough for a touch. */
    fun hasImage(context: PlatformContext): Boolean

    /** Whether the clip declares text, asked as cheaply as [hasImage]. */
    fun hasText(context: PlatformContext): Boolean

    /** Make [bmp] the clip as a PNG; false when that failed. */
    fun putImage(context: PlatformContext, bmp: Bitmap, label: String): Boolean

    /** The declared image's bytes, or copied SVG source. May block, so never call it on the main thread. */
    fun imageBytes(context: PlatformContext): ByteArray?

    /** Make [text] the clip, with [html] as its rich form when given. */
    fun putText(context: PlatformContext, text: String, label: String, html: String? = null)

    /** The clip as text, or null when it holds none. */
    fun text(context: PlatformContext): String?

    /** The clip's rich HTML form, or null when it has none. */
    fun html(context: PlatformContext): String?
}
