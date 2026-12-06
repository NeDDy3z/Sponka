package com.neddy.nnotes.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.neddy.nnotes.Flavor
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.res.*
import java.io.File
import kotlinx.coroutines.flow.StateFlow

/** Handwritten maths to LaTeX on device, with models downloaded from the Sponka-Math-Models releases. */
actual object MathOcr {

    actual sealed interface State {
        actual data object Missing : State
        actual data class Downloading actual constructor(actual val done: Long, actual val total: Long) : State
        actual data object Installed : State
        actual data class Failed actual constructor(actual val message: String) : State
    }

    actual const val DEFAULT_MODEL = "pix2text-mfr"

    /** The one the picker marks as recommended. */
    actual const val RECOMMENDED_MODEL = "texteller"

    /** The picker's last option: an LLM behind an API the user sets up, see [MathLlm]. */
    actual const val CUSTOM_LLM = "custom-llm"

    private const val REPO = "NeDDy3z/Sponka-Math-Models"
    private const val RUNTIME = "https://github.com/$REPO/releases/download/onnxruntime-v1.30.0/"
    private const val RUNTIME_LIB = "libonnxruntime.so"

    /** ONNX Runtime 1.30.0's core library, matching the bridge in the APK, per CPU type. */
    private val RUNTIME_FILES = mapOf(
        "arm64-v8a" to MathModel.File(RUNTIME_LIB, 12_381_936, "e5eefba49721afb5b17d55f7d8eb16ec0f64c384c6ff08d49950393fcf086f24", 32_990_480, RUNTIME + "libonnxruntime-1.30.0-arm64-v8a.so.gz"),
        "armeabi-v7a" to MathModel.File(RUNTIME_LIB, 11_179_985, "081ce89dd67b4c5e664e4a24695b3826e43c15c91d55ea817714998394a89c85", 23_311_344, RUNTIME + "libonnxruntime-1.30.0-armeabi-v7a.so.gz"),
        "x86_64" to MathModel.File(RUNTIME_LIB, 14_373_545, "104769accac47a9459de4355c693048b6e80408a21449fc892c874b5054cba62", 39_348_488, RUNTIME + "libonnxruntime-1.30.0-x86_64.so.gz"),
    )

    private val engine = object : MathEngine() {
        /** The runtime build this process can load: its own bitness, the device's preferred CPU type. */
        override val runtimeFile: MathModel.File? by lazy {
            val abis = if (android.os.Process.is64Bit()) android.os.Build.SUPPORTED_64_BIT_ABIS else android.os.Build.SUPPORTED_32_BIT_ABIS
            abis.firstNotNullOfOrNull { RUNTIME_FILES[it] }
        }

        override val runtimeBundled get() = Flavor.mathRuntimeBundled

        override fun loadRuntime(dir: File) = System.load(File(dir, RUNTIME_LIB).path)

        override fun render(strokes: List<Stroke>, bounds: Rect, input: MathModel.Input) = this@MathOcr.render(strokes, bounds, input)

        override fun downloadStarted(app: PlatformContext, name: String) {
            downloadName = name
            lastProgress = null
            shownPercent = -1
            startService(app)
        }

        override fun downloadProgress(app: PlatformContext, s: State.Downloading) = notifyProgress(app, s)

        override fun downloadEnded() {
            service?.finish()
        }
    }

    /** False on a CPU type with no runtime build; Preferences then says so instead of offering it. */
    actual val supported: Boolean get() = engine.supported

    /** Per model id; a model missing from the map is [State.Missing]. */
    actual val states: StateFlow<Map<String, State>> get() = engine.states

    /** Every model known here, newest version of each: from the repo, the cached listing, installed copies and the APK. */
    actual val catalog: StateFlow<List<MathModel>> get() = engine.catalog

    /** The installed copy of model [id], read from its own model.json, or null when it is not all here. */
    actual fun installed(context: PlatformContext, id: String): MathModel? = engine.installed(context, id)

    actual fun isInstalled(context: PlatformContext, id: String): Boolean = engine.isInstalled(context, id)

    /** Sync [states] and [catalog] with what is on disk; a download in flight is left to report itself. */
    actual fun refresh(context: PlatformContext) = engine.refresh(context)

    /** Ask the repo for its releases and cache their model.json files; offline, the cache simply stays. */
    actual fun refreshCatalog(context: PlatformContext) = engine.refreshCatalog(context)

    /** Downloads [model] and the runtime if missing, into .part files, then swaps them in together. A failed update keeps the old version. */
    actual fun startDownload(context: PlatformContext, model: MathModel) = engine.startDownload(context, model)

    /** Carry on with a download the app was closed during; call at launch. */
    actual fun resume(context: PlatformContext) = engine.resume(context)

    actual fun cancelDownload(context: PlatformContext) = engine.cancelDownload(context)

    /** Remove model [id]; the runtime goes too once no model is left. Training data stays. */
    actual fun delete(context: PlatformContext, id: String) = engine.delete(context, id)

    /** Reads [strokes] as LaTeX readings, best first, or none. Blocks, so call off the main thread. */
    actual fun recognize(context: PlatformContext, id: String, strokes: List<Stroke>, bounds: Rect): List<String> = engine.recognize(context, id, strokes, bounds)

    /** Average seconds per formula measured here, or null before the first one. */
    actual fun measuredSeconds(context: PlatformContext, id: String): Double? = engine.measuredSeconds(context, id)

    // --- the service that keeps a download going with the app closed ---

    internal const val NOTIFICATION_ID = 43
    private const val CHANNEL = "math_download"

    @Volatile private var service: MathDownloadService? = null
    @Volatile private var downloadName = ""
    @Volatile private var shownPercent = -1
    @Volatile private var lastProgress: State.Downloading? = null

    private fun startService(app: PlatformContext) {
        if (service != null) return
        // Refused when the app is already in the background; the download then goes on while the process lives.
        runCatching { ContextCompat.startForegroundService(app, Intent(app, MathDownloadService::class.java)) }
    }

    internal fun attached(s: MathDownloadService) {
        service = s
        if (states.value.values.none { it is State.Downloading }) s.finish()
    }

    internal fun detached(s: MathDownloadService) {
        if (service === s) service = null
    }

    private fun notifyProgress(app: PlatformContext, s: State.Downloading) {
        lastProgress = s
        val percent = if (s.total > 0) (s.done * 100 / s.total).toInt() else 0
        if (percent == shownPercent) return
        shownPercent = percent
        val svc = service ?: return
        runCatching { app.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(svc)) }
    }

    internal fun notification(context: PlatformContext): Notification {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, str(Res.string.math_download_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            )
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val p = lastProgress
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(str(Res.string.math_download_title, downloadName))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(open)
        if (p != null && p.total > 0) b.setProgress(1000, (p.done * 1000 / p.total).toInt(), false) else b.setProgress(0, 0, true)
        return b.build()
    }

    // --- image ---

    /** Draws strokes black on white at the scale models read best, then fits them to the model input as normalized CHW floats. */
    private fun render(strokes: List<Stroke>, bounds: Rect, input: MathModel.Input): FloatArray {
        val bmp = inkBitmap(strokes, bounds, input.margin)
        val w = bmp.width
        val h = bmp.height
        var fitted: Pair<Int, Int>? = null
        val sized = if (input.keepAspect) {
            val fit = minOf(input.width.toFloat() / w, input.height.toFloat() / h)
            val sw = (w * fit).toInt().coerceIn(1, input.width)
            val sh = (h * fit).toInt().coerceIn(1, input.height)
            fitted = sw to sh
            val small = Bitmap.createScaledBitmap(bmp, sw, sh, true)
            Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply {
                    drawColor(if (input.padding == MathModel.Padding.CENTER_BLACK) Color.BLACK else Color.WHITE)
                    if (input.padding == MathModel.Padding.TOP_LEFT_MEAN) drawBitmap(small, 0f, 0f, null)
                    else drawBitmap(small, ((input.width - sw) / 2).toFloat(), ((input.height - sh) / 2).toFloat(), null)
                }
                small.recycle()
            }
        } else {
            Bitmap.createScaledBitmap(bmp, input.width, input.height, true)
        }
        bmp.recycle()
        val px = IntArray(input.width * input.height)
        sized.getPixels(px, 0, input.width, 0, 0, input.width, input.height)
        sized.recycle()
        return MathTokens.normalize(px, input, fitted.takeIf { input.padding == MathModel.Padding.TOP_LEFT_MEAN })
    }

    /** [strokes] black on white, glyphs about 160 px tall, with [margin] px of white around. */
    internal actual fun inkBitmap(strokes: List<Stroke>, bounds: Rect, margin: Int): Bitmap {
        val scale = minOf(160.0 / maxOf(bounds.h, bounds.w / 10.0, 1.0), 2400.0 / maxOf(bounds.w, 1.0))
        val pad = maxOf(margin, 2) // at least half the 4 px line, so edge strokes are not cut
        val w = (bounds.w * scale).toInt() + 2 * pad
        val h = (bounds.h * scale).toInt() + 2 * pad
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (s in strokes) {
            val n = s.sampleCount
            if (n == 0) continue
            fun x(i: Int) = ((s.xAt(i) - bounds.left) * scale + pad).toFloat()
            fun y(i: Int) = ((s.yAt(i) - bounds.top) * scale + pad).toFloat()
            if (n == 1) {
                canvas.drawPoint(x(0), y(0), paint)
                continue
            }
            val path = Path().apply { moveTo(x(0), y(0)) }
            for (i in 1 until n) path.lineTo(x(i), y(i))
            canvas.drawPath(path, paint)
        }
        return bmp
    }
}
