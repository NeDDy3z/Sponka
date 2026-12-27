package com.neddy.nnotes.platform

/** Opens [url] (web or mail) in the system's own app; false when nothing could. */
expect fun openUrl(context: PlatformContext, url: String): Boolean

/** Whether the system is in dark mode right now. */
expect fun systemInDarkMode(context: PlatformContext): Boolean

/** The display: its size in pixels, pixels per dp, and pixels per inch across. */
class DisplayInfo(val widthPx: Int, val heightPx: Int, val density: Double, val xdpi: Double)

expect fun displayInfo(context: PlatformContext): DisplayInfo

/** Whether there is no network at all, so a request need not be tried. */
expect fun isOffline(context: PlatformContext): Boolean

/** The app's version as About shows it, e.g. "1.2.3 (45)"; empty when unknown. */
expect fun appVersion(context: PlatformContext): String

/** Whether the display has a camera cutout (notch or hole-punch). */
expect fun deviceHasDisplayCutout(context: PlatformContext): Boolean

/** The whole screen's shorter side in dp, the same in any orientation, window or split; 0 if unknown. */
expect fun deviceShortSideDp(context: PlatformContext): Double

/** An app that acts on selected text ("Translate", "Search" and the like). */
expect class TextApp

/** The apps that act on selected text: label and app. */
expect fun textApps(context: PlatformContext): List<Pair<String, TextApp>>

/** Hands [text] to [app] read-only, as a read-only text field would. */
expect fun processText(context: PlatformContext, app: TextApp, text: String)

/** Shared app storage the user can reach from outside, when the platform has it. */
expect val PlatformContext.externalFilesDir: java.io.File?

/** How many pages the PDF at [uri] has, read from its header without loading it; null when it can't be opened. IO. */
expect fun pdfPageCount(context: PlatformContext, uri: Uri): Int?

/** Whether a stylus has been seen on this device, so finger drawing can default off. */
expect object DeviceCapabilities {
    fun hasStylus(context: PlatformContext): Boolean
}

/** Keeps the system-drawn parts of the app (dialogs, pickers) in the app's own light or dark. */
expect object AppNightMode {
    fun follow(context: PlatformContext, appearance: String)
}

/** The app's own storage as a browse root, for users who grant no folder. */
expect fun appStorageTreeUri(context: PlatformContext): Uri

/** Readies PDFBox's resources (fonts, glyph lists) before first use. */
expect fun initPdfBox(context: PlatformContext)

/** How the conflict records name this device, e.g. "Erik's Galaxy S23"; the model when the user gave it no name. */
expect fun deviceName(context: PlatformContext): String

/** The battery's charge in percent and whether it is charging; null without a battery. */
class BatteryState(val level: Int, val charging: Boolean)

expect fun batteryStates(context: PlatformContext): kotlinx.coroutines.flow.Flow<BatteryState?>

/** When the installed app last changed, to know when bundled files need copying out again. */
expect fun appInstallStamp(context: PlatformContext): Long

/** Offers [text] to other apps through the system's share sheet. */
expect fun shareText(context: PlatformContext, text: String)

/** A PDF's first page [heightPx] tall on white, for an explorer tile; null when the file will not open. */
expect fun readerPdfFirstPage(context: PlatformContext, uri: Uri, heightPx: Int): Bitmap?

/** The OS and its version, for bug reports: "Android 14 (API 34)". */
expect fun systemDescription(): String

/** The maker and model, for bug reports. */
expect fun hardwareModel(): String

/** [timeMs] relative to [nowMs], like "2 days ago", no finer than [minResolutionMs]. */
expect fun relativeTime(timeMs: Long, nowMs: Long, minResolutionMs: Long): String

/** [atMs] in the locale's best pattern for the date [skeleton], like "dMMMjjmm". */
expect fun formatDateSkeleton(skeleton: String, atMs: Long): String

/** The plain text of an HTML fragment. */
expect fun htmlToText(html: String): String

/** How long a press is held before it counts as a long press. */
expect fun longPressTimeoutMs(): Long

/** [ch] with the dead key [accent] applied through the keyboard layout, or 0 when they don't compose. */
expect fun deadChar(accent: Int, ch: Int): Int

/** Lowers the calling thread to background priority. */
expect fun lowerThreadPriority()

/** A snapshot of memory stats by Debug.MemoryInfo key, in KB, 0 for any it lacks. Slow: walks /proc. */
expect fun memoryStats(): (String) -> Long

/** Argon2id (v1.3) of [password] and [salt]. */
expect fun argon2id(password: ByteArray, salt: ByteArray, iterations: Int, memoryKib: Int, parallelism: Int, length: Int): ByteArray

/** Gives up the lasting access granted to the folder tree [uri]. */
expect fun releaseTreeAccess(context: PlatformContext, uri: String)

/** Offers [files] to other apps: the system share sheet titled [title]. */
expect fun shareOut(context: PlatformContext, files: List<java.io.File>, mime: String, title: String)

/** Closes the app's window. */
expect fun exitApp(context: PlatformContext)
