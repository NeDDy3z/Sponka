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

actual fun systemInDarkMode(context: PlatformContext): Boolean = currentSystemTheme == SystemTheme.DARK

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

actual fun deviceHasDisplayCutout(context: PlatformContext): Boolean = false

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

// shortcut: no battery reading on desktop, the tray bar just leaves it out.
actual fun batteryState(context: PlatformContext): BatteryState? = null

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
