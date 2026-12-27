package com.neddy.nnotes.platform

import kotlinx.coroutines.channels.awaitClose
import android.os.Build
import android.content.Intent
import android.content.res.Configuration
import android.net.ConnectivityManager
import androidx.core.content.pm.PackageInfoCompat
import android.content.Context
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager

actual fun openUrl(context: PlatformContext, url: String): Boolean = runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url).normalizeScheme()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

actual fun systemInDarkMode(context: PlatformContext): Boolean =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

actual fun displayInfo(context: PlatformContext): DisplayInfo {
    val m = context.resources.displayMetrics
    return DisplayInfo(m.widthPixels, m.heightPixels, m.density.toDouble(), m.xdpi.toDouble())
}

actual fun isOffline(context: PlatformContext): Boolean =
    context.getSystemService(ConnectivityManager::class.java)?.activeNetwork == null

actual fun appVersion(context: PlatformContext): String = runCatching {
    val pi = context.packageManager.getPackageInfo(context.packageName, 0)
    "${pi.versionName} (${PackageInfoCompat.getLongVersionCode(pi)})"
}.getOrDefault("")

/** Whether the display has a camera cutout (notch/hole-punch). False below API 29, which has no
 *  cutout API; such devices fall back to fullscreen by default. Also false for a context with no
 *  display of its own, which cannot answer the question. */
actual fun deviceHasDisplayCutout(context: PlatformContext): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val display = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.display
        else @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
    }.getOrNull()
    return display?.cutout != null
}

/** The whole screen's shorter side in dp, the same in any orientation, window or split; 0 if unknown. */
actual fun deviceShortSideDp(context: PlatformContext): Double {
    val metrics = runCatching {
        DisplayMetrics().also {
            @Suppress("DEPRECATION")
            context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
        }
    }.getOrNull() ?: return 0.0
    return minOf(metrics.widthPixels, metrics.heightPixels) / metrics.density.toDouble()
}

actual typealias TextApp = android.content.ComponentName

actual fun textApps(context: PlatformContext): List<Pair<String, TextApp>> {
    val pm = context.packageManager
    val query = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
    val found = if (Build.VERSION.SDK_INT >= 33) {
        pm.queryIntentActivities(query, android.content.pm.PackageManager.ResolveInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(query, 0)
    }
    return found.map { it.loadLabel(pm).toString() to android.content.ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
}

actual fun processText(context: PlatformContext, app: TextApp, text: String) {
    val intent = Intent(Intent.ACTION_PROCESS_TEXT)
        .setType("text/plain")
        .setComponent(app)
        .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
        .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
    runCatching { context.startActivity(intent) }
}

actual val PlatformContext.externalFilesDir: java.io.File? get() = getExternalFilesDir(null)

actual fun pdfPageCount(context: PlatformContext, uri: Uri): Int? = runCatching {
    context.contentResolver.openFileDescriptor(uri, "r")?.let { pfd -> android.graphics.pdf.PdfRenderer(pfd).use { it.pageCount } }
}.getOrNull()?.takeIf { it > 0 }

actual fun appStorageTreeUri(context: PlatformContext): Uri = AppStorageDocumentsProvider.treeUri(context)

actual fun initPdfBox(context: PlatformContext) = com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context.applicationContext)

actual fun deviceName(context: PlatformContext): String =
    runCatching { android.provider.Settings.Global.getString(context.contentResolver, android.provider.Settings.Global.DEVICE_NAME) }
        .getOrNull()?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL

actual fun batteryStates(context: PlatformContext): kotlinx.coroutines.flow.Flow<BatteryState?> = kotlinx.coroutines.flow.callbackFlow {
    // Plugged rather than charging: the system reports charging only seconds after the cable goes in.
    fun read(i: Intent?) {
        val level = i?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1) ?: -1
        trySend(if (level < 0 || scale <= 0) null else BatteryState(level * 100 / scale, i!!.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0))
    }
    val receiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) = read(i)
    }
    // The broadcast is sticky, so registering hands back the current state at once.
    read(androidx.core.content.ContextCompat.registerReceiver(context, receiver, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED))
    awaitClose { context.unregisterReceiver(receiver) }
}

actual fun appInstallStamp(context: PlatformContext): Long = java.io.File(context.applicationInfo.sourceDir).lastModified()

actual fun shareText(context: PlatformContext, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

actual fun systemDescription(): String = "Android ${android.os.Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

actual fun hardwareModel(): String = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"

actual fun relativeTime(timeMs: Long, nowMs: Long, minResolutionMs: Long): String =
    android.text.format.DateUtils.getRelativeTimeSpanString(timeMs, nowMs, minResolutionMs).toString()

actual fun formatDateSkeleton(skeleton: String, atMs: Long): String {
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), skeleton)
    return android.text.format.DateFormat.format(pattern, atMs).toString()
}

actual fun htmlToText(html: String): String =
    android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_LEGACY).toString()

actual fun longPressTimeoutMs(): Long = android.view.ViewConfiguration.getLongPressTimeout().toLong()

actual fun deadChar(accent: Int, ch: Int): Int = android.view.KeyCharacterMap.getDeadChar(accent, ch)

actual fun lowerThreadPriority() = android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)

actual fun memoryStats(): (String) -> Long {
    val info = android.os.Debug.MemoryInfo()
    android.os.Debug.getMemoryInfo(info)
    return { key -> info.getMemoryStat(key)?.toLongOrNull() ?: 0L }
}

actual fun argon2id(password: ByteArray, salt: ByteArray, iterations: Int, memoryKib: Int, parallelism: Int, length: Int): ByteArray =
    com.lambdapioneer.argon2kt.Argon2Kt().hash(
        mode = com.lambdapioneer.argon2kt.Argon2Mode.ARGON2_ID,
        password = password,
        salt = salt,
        tCostInIterations = iterations,
        mCostInKibibyte = memoryKib,
        parallelism = parallelism,
        hashLengthInBytes = length,
        version = com.lambdapioneer.argon2kt.Argon2Version.V13,
    ).rawHashAsByteArray()

actual fun releaseTreeAccess(context: PlatformContext, uri: String) {
    context.contentResolver.releasePersistableUriPermission(
        android.net.Uri.parse(uri),
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    )
}

actual fun shareOut(context: PlatformContext, files: List<java.io.File>, mime: String, title: String) {
    val uris = ArrayList(files.map { contentUriFor(context, it) })
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    send.type = mime
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, title))
}

actual fun exitApp(context: PlatformContext) {
    (context as? android.app.Activity)?.finish()
}
