package com.neddy.nnotes.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.ui.platform.LocalContext
import org.xmlpull.v1.XmlPullParser
import java.io.File

actual typealias PlatformContext = android.content.Context

actual val PlatformContext.filesDir: File get() = getFilesDir()

actual val PlatformContext.cacheDir: File get() = getCacheDir()

actual val PlatformContext.applicationContext: PlatformContext get() = getApplicationContext()

actual val LocalPlatformContext: ProvidableCompositionLocal<PlatformContext> get() = LocalContext

actual object Log {
    actual fun i(tag: String, msg: String): Int = android.util.Log.i(tag, msg)
    actual fun w(tag: String, msg: String, tr: Throwable?): Int = android.util.Log.w(tag, msg, tr)
    actual fun e(tag: String, msg: String, tr: Throwable?): Int = android.util.Log.e(tag, msg, tr)
}

actual object SystemClock {
    actual fun uptimeMillis(): Long = android.os.SystemClock.uptimeMillis()
    actual fun elapsedRealtime(): Long = android.os.SystemClock.elapsedRealtime()
}

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = androidx.activity.compose.BackHandler(enabled, onBack)

actual fun newXmlPullParser(): XmlPullParser = android.util.Xml.newPullParser()

actual fun is24HourFormat(context: PlatformContext): Boolean = android.text.format.DateFormat.is24HourFormat(context)

actual typealias SharedPreferences = android.content.SharedPreferences

actual typealias SharedPreferencesEditor = android.content.SharedPreferences.Editor

actual fun PlatformContext.preferences(name: String): SharedPreferences = getSharedPreferences(name, android.content.Context.MODE_PRIVATE)

actual fun PlatformContext.openAsset(path: String): java.io.InputStream = assets.open(path)

actual fun PlatformContext.listAssets(path: String): List<String>? = assets.list(path)?.toList()
