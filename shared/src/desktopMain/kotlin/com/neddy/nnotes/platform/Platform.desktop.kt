package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import org.kxml2.io.KXmlParser
import org.xmlpull.v1.XmlPullParser
import java.io.File

actual abstract class PlatformContext

/** The one desktop context: the app's own directories. */
object DesktopContext : PlatformContext()

actual val PlatformContext.filesDir: File get() = DesktopPlatform.dataDir

actual val PlatformContext.cacheDir: File get() = DesktopPlatform.cacheDir

actual val PlatformContext.applicationContext: PlatformContext get() = DesktopContext

actual val LocalPlatformContext: ProvidableCompositionLocal<PlatformContext> = staticCompositionLocalOf { DesktopContext }

actual object Log {
    actual fun i(tag: String, msg: String): Int = print("I", tag, msg, null)
    actual fun w(tag: String, msg: String, tr: Throwable?): Int = print("W", tag, msg, tr)
    actual fun e(tag: String, msg: String, tr: Throwable?): Int = print("E", tag, msg, tr)

    private fun print(level: String, tag: String, msg: String, tr: Throwable?): Int {
        System.err.println("$level/$tag: $msg")
        tr?.printStackTrace()
        return 0
    }
}

actual object SystemClock {
    actual fun uptimeMillis(): Long = System.nanoTime() / 1_000_000
    actual fun elapsedRealtime(): Long = System.nanoTime() / 1_000_000
}

// shortcut: no back on desktop yet, Escape gets wired with the window's key handling.
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) {}

actual fun newXmlPullParser(): XmlPullParser = KXmlParser().apply {
    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
}

private fun assetUrl(path: String) = DesktopContext::class.java.classLoader.getResource(path)

actual fun PlatformContext.openAsset(path: String): java.io.InputStream =
    assetUrl(path)?.openStream() ?: throw java.io.FileNotFoundException(path)

actual fun PlatformContext.listAssets(path: String): List<String>? {
    val url = assetUrl(path) ?: return null
    if (url.protocol == "file") return java.io.File(url.toURI()).list()?.toList()
    // Inside the jar: the entries one level below the folder.
    val jar = (url.openConnection() as java.net.JarURLConnection).jarFile
    val prefix = path.trimEnd('/') + "/"
    return jar.entries().asSequence().map { it.name }.filter { it.startsWith(prefix) && it.length > prefix.length }
        .map { it.substring(prefix.length).substringBefore('/') }.distinct().toList()
}
