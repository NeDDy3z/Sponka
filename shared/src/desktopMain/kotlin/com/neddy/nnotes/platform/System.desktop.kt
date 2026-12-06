package com.neddy.nnotes.platform

import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.net.URI
import org.jetbrains.skiko.SystemTheme
import org.jetbrains.skiko.currentSystemTheme

actual fun openUrl(context: PlatformContext, url: String): Boolean = runCatching {
    val uri = URI(url)
    val desktop = Desktop.getDesktop()
    when {
        uri.scheme.equals("mailto", ignoreCase = true) && desktop.isSupported(Desktop.Action.MAIL) -> desktop.mail(uri)
        desktop.isSupported(Desktop.Action.BROWSE) -> desktop.browse(uri)
        else -> ProcessBuilder("xdg-open", url).start()
    }
}.isSuccess

// skiko cannot tell on Linux, so there the desktop portal says, or GNOME's own setting when no portal runs.
actual fun systemInDarkMode(context: PlatformContext): Boolean {
    if (DesktopPlatform.os != "linux") return currentSystemTheme == SystemTheme.DARK
    val portal = runCommand(
        "gdbus", "call", "--session", "--dest", "org.freedesktop.portal.Desktop", "--object-path", "/org/freedesktop/portal/desktop",
        "--method", "org.freedesktop.portal.Settings.ReadOne", "org.freedesktop.appearance", "color-scheme",
    )
    Regex("uint32 (\\d)").find(portal.orEmpty())?.let { return it.groupValues[1] == "1" }
    return runCommand("gsettings", "get", "org.gnome.desktop.interface", "color-scheme")?.contains("prefer-dark") == true
}

private fun runCommand(vararg cmd: String): String? = runCatching {
    val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
    if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) { p.destroy(); return null }
    if (p.exitValue() != 0) null else p.inputStream.bufferedReader().readText()
}.getOrNull()

actual fun displayInfo(context: PlatformContext): DisplayInfo {
    if (GraphicsEnvironment.isHeadless()) return DisplayInfo(1920, 1080, 1.0, 96.0)
    val config = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
    val scale = config.defaultTransform.scaleX
    val bounds = config.bounds
    return DisplayInfo((bounds.width * scale).toInt(), (bounds.height * scale).toInt(), scale, Toolkit.getDefaultToolkit().screenResolution * scale)
}

// shortcut: no cheap offline check on the JVM; requests just fail when there is no network.
actual fun isOffline(context: PlatformContext): Boolean = false

actual fun appVersion(context: PlatformContext): String = System.getProperty("sponka.version") ?: ""

// Reported as true so a desktop window starts windowed: the flag only picks the fullscreen default.
actual fun deviceHasDisplayCutout(context: PlatformContext): Boolean = true

actual fun deviceShortSideDp(context: PlatformContext): Double =
    displayInfo(context).let { minOf(it.widthPx, it.heightPx) / it.density }

actual class TextApp private constructor()

actual fun textApps(context: PlatformContext): List<Pair<String, TextApp>> = emptyList()

actual fun processText(context: PlatformContext, app: TextApp, text: String) {}

actual val PlatformContext.externalFilesDir: java.io.File? get() = null

actual fun pdfPageCount(context: PlatformContext, uri: Uri): Int? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { com.tom_roush.pdfbox.pdmodel.PDDocument.load(it).use { doc -> doc.numberOfPages } }
}.getOrNull()?.takeIf { it > 0 }

// shortcut: no tablet detection on desktop, so the mouse draws by default like a finger would.
actual object DeviceCapabilities {
    actual fun hasStylus(context: PlatformContext): Boolean = false
}

actual object AppNightMode {
    actual fun follow(context: PlatformContext, appearance: String) {}
}

actual fun appStorageTreeUri(context: PlatformContext): Uri = java.io.File(context.filesDir, "notes").apply { mkdirs() }.toDocumentUri()

actual fun initPdfBox(context: PlatformContext) {}

actual fun deviceName(context: PlatformContext): String =
    runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull()?.takeIf { it.isNotBlank() } ?: System.getProperty("os.name")

actual fun appInstallStamp(context: PlatformContext): Long =
    runCatching { java.io.File(PlatformContext::class.java.protectionDomain.codeSource.location.toURI()).lastModified() }.getOrDefault(0L)

// shortcut: no share sheet on desktop, so shared text goes to the clipboard.
actual fun shareText(context: PlatformContext, text: String) = SystemClipboard.putText(context, text, "share")

actual fun readerPdfFirstPage(context: PlatformContext, uri: Uri, heightPx: Int): Bitmap? = runCatching {
    val file = uri.toFile() ?: return null
    PdfiumDocument.open(file).use { doc ->
        val size = doc.pageSizes(0, 1, PdfPriority.THUMBNAIL) ?: return null
        if (size.size < 2 || size[0] <= 0f || size[1] <= 0f) return null
        val h = heightPx.coerceIn(1, 4096)
        val w = (h * size[0] / size[1]).toInt().coerceIn(1, 4096)
        val bmp = createBitmap(w, h)
        bmp.eraseColor(0xFFFFFFFF.toInt())
        if (!doc.render(com.neddy.nnotes.core.model.PdfKey.of(0, 0), bmp, w, h, 0, 0, PdfPriority.THUMBNAIL)) return null
        bmp
    }
}.getOrNull()

actual fun hardwareModel(): String = "Desktop ${System.getProperty("os.arch")}"

actual fun systemDescription(): String =
    "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})"

// shortcut: English only; use ICU4J's RelativeDateTimeFormatter if desktop gets translated dates.
actual fun relativeTime(timeMs: Long, nowMs: Long, minResolutionMs: Long): String {
    val ago = (nowMs - timeMs).coerceAtLeast(0)
    val steps = listOf(86_400_000L to "day", 3_600_000L to "hour", 60_000L to "minute", 1000L to "second")
    for ((ms, unit) in steps) {
        if (ms < minResolutionMs && ms != steps.first().first) break
        val n = ago / ms
        if (n >= 1) return "$n $unit${if (n == 1L) "" else "s"} ago"
    }
    return if (minResolutionMs >= 86_400_000L) "Today" else "Just now"
}

// shortcut: one medium date + short time pattern for every skeleton.
actual fun formatDateSkeleton(skeleton: String, atMs: Long): String =
    java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM, java.time.format.FormatStyle.SHORT)
        .withLocale(java.util.Locale.getDefault())
        .format(java.time.Instant.ofEpochMilli(atMs).atZone(java.time.ZoneId.systemDefault()))

actual fun htmlToText(html: String): String {
    val kit = javax.swing.text.html.HTMLEditorKit()
    val doc = kit.createDefaultDocument()
    kit.read(java.io.StringReader(html), doc, 0)
    return doc.getText(0, doc.length)
}

actual fun longPressTimeoutMs(): Long = 500L

private val spacingAccents = mapOf('`'.code to 0x300, 0xB4 to 0x301, '^'.code to 0x302, '~'.code to 0x303, 0xA8 to 0x308)

actual fun deadChar(accent: Int, ch: Int): Int {
    val combining = spacingAccents[accent] ?: accent
    val s = java.text.Normalizer.normalize(String(Character.toChars(ch)) + String(Character.toChars(combining)), java.text.Normalizer.Form.NFC)
    return if (s.codePointCount(0, s.length) == 1) s.codePointAt(0) else 0
}

actual fun lowerThreadPriority() {
    Thread.currentThread().priority = Thread.MIN_PRIORITY
}

actual fun memoryStats(): (String) -> Long {
    val rt = Runtime.getRuntime()
    val heapKb = (rt.totalMemory() - rt.freeMemory()) / 1024
    return { key -> if (key == "summary.java-heap" || key == "summary.total-pss") heapKb else 0L }
}

actual fun argon2id(password: ByteArray, salt: ByteArray, iterations: Int, memoryKib: Int, parallelism: Int, length: Int): ByteArray {
    val params = org.bouncycastle.crypto.params.Argon2Parameters.Builder(org.bouncycastle.crypto.params.Argon2Parameters.ARGON2_id)
        .withVersion(org.bouncycastle.crypto.params.Argon2Parameters.ARGON2_VERSION_13)
        .withSalt(salt)
        .withIterations(iterations)
        .withMemoryAsKB(memoryKib)
        .withParallelism(parallelism)
        .build()
    val out = ByteArray(length)
    org.bouncycastle.crypto.generators.Argon2BytesGenerator().apply { init(params) }.generateBytes(password, out)
    return out
}

actual fun releaseTreeAccess(context: PlatformContext, uri: String) = Unit

// shortcut: no share sheet on desktop; the files' folder opens so they can be dragged elsewhere.
actual fun shareOut(context: PlatformContext, files: List<java.io.File>, mime: String, title: String) {
    val dir = files.firstOrNull()?.parentFile ?: return
    Desktop.getDesktop().open(dir)
}

/** Set by the app to its window close, which saves first; exiting the process directly would not. */
var desktopExit: () -> Unit = { kotlin.system.exitProcess(0) }

actual fun exitApp(context: PlatformContext) = desktopExit()
