package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Stroke
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Rect as SkRect
import java.io.File

/** Handwritten maths to LaTeX on device; ONNX Runtime's natives come from its Maven Central jar the first time a model is fetched. */
actual object MathOcr {
    actual sealed interface State {
        actual data object Missing : State
        actual data class Downloading actual constructor(actual val done: Long, actual val total: Long) : State
        actual data object Installed : State
        actual data class Failed actual constructor(actual val message: String) : State
    }

    actual const val DEFAULT_MODEL = "pix2text-mfr"
    actual const val RECOMMENDED_MODEL = "texteller"
    actual const val CUSTOM_LLM = "custom-llm"

    /** The API classes in the app match this version. */
    private val RUNTIME_JAR = MathModel.File(
        "onnxruntime-1.30.0.jar", 55_572_031, "57d8cedf6f0c8fd6d50ed65c17bf9939f55a4512f4a1f3e732023d258f262ac6", 55_572_031,
        "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime/1.30.0/onnxruntime-1.30.0.jar",
    )

    /** The jar's native folder for this machine; Microsoft ships none for Windows on ARM. */
    private val nativeFolder: String? = mapOf("linux-x64" to "linux-x64", "linux-arm64" to "linux-aarch64", "windows-x64" to "win-x64")["${DesktopPlatform.os}-${DesktopPlatform.arch}"]

    private val engine = object : MathEngine() {
        override val runtimeFile get() = RUNTIME_JAR.takeIf { nativeFolder != null }

        override fun runtimeReady(dir: File, file: MathModel.File) = File(dir, "native/$READY").let { it.isFile && it.readText() == file.sha256 }

        /** Keeps only this machine's libraries out of the jar. */
        override fun runtimeDownloaded(dir: File, file: MathModel.File) {
            val jar = File(dir, file.name)
            if (!jar.isFile) return
            val out = File(dir, "native").apply { mkdirs() }
            val prefix = "ai/onnxruntime/native/$nativeFolder/"
            java.util.zip.ZipFile(jar).use { zip ->
                for (e in zip.entries()) {
                    val name = e.name.removePrefix(prefix)
                    if (e.isDirectory || !e.name.startsWith(prefix) || '/' in name) continue
                    val dest = File(out, name)
                    // A library this process has loaded stays locked on Windows, even after the model is deleted.
                    if (dest.length() == e.size) continue
                    zip.getInputStream(e).use { src -> dest.outputStream().use { src.copyTo(it) } }
                }
            }
            File(out, READY).writeText(file.sha256)
            jar.delete()
        }

        override fun loadRuntime(dir: File) {
            System.setProperty("onnxruntime.native.path", File(dir, "native").path)
        }

        override fun render(strokes: List<Stroke>, bounds: Rect, input: MathModel.Input) = this@MathOcr.render(strokes, bounds, input)
    }

    private const val READY = "ready"

    actual val supported: Boolean get() = engine.supported
    actual val states: StateFlow<Map<String, State>> get() = engine.states
    actual val catalog: StateFlow<List<MathModel>> get() = engine.catalog

    actual fun installed(context: PlatformContext, id: String): MathModel? = engine.installed(context, id)
    actual fun isInstalled(context: PlatformContext, id: String): Boolean = engine.isInstalled(context, id)
    actual fun refresh(context: PlatformContext) = engine.refresh(context)
    actual fun refreshCatalog(context: PlatformContext) = engine.refreshCatalog(context)
    actual fun startDownload(context: PlatformContext, model: MathModel) = engine.startDownload(context, model)
    actual fun resume(context: PlatformContext) = engine.resume(context)
    actual fun cancelDownload(context: PlatformContext) = engine.cancelDownload(context)
    actual fun delete(context: PlatformContext, id: String) = engine.delete(context, id)
    actual fun recognize(context: PlatformContext, id: String, strokes: List<Stroke>, bounds: Rect): List<String> = engine.recognize(context, id, strokes, bounds)
    actual fun measuredSeconds(context: PlatformContext, id: String): Double? = engine.measuredSeconds(context, id)

    /** As Android's: the ink at model scale, fitted to the input, then normalized. */
    internal fun render(strokes: List<Stroke>, bounds: Rect, input: MathModel.Input): FloatArray {
        val bmp = inkBitmap(strokes, bounds, input.margin)
        val w = bmp.getWidth()
        val h = bmp.getHeight()
        val out = createBitmap(input.width, input.height)
        val canvas = out.canvas()
        val from = SkRect.makeWH(w.toFloat(), h.toFloat())
        var fitted: Pair<Int, Int>? = null
        if (input.keepAspect) {
            val fit = minOf(input.width.toFloat() / w, input.height.toFloat() / h)
            val sw = (w * fit).toInt().coerceIn(1, input.width)
            val sh = (h * fit).toInt().coerceIn(1, input.height)
            fitted = sw to sh
            canvas.clear(if (input.padding == MathModel.Padding.CENTER_BLACK) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
            val topLeft = input.padding == MathModel.Padding.TOP_LEFT_MEAN
            val x = if (topLeft) 0 else (input.width - sw) / 2
            val y = if (topLeft) 0 else (input.height - sh) / 2
            canvas.drawImageRect(bmp.image(), from, SkRect.makeXYWH(x.toFloat(), y.toFloat(), sw.toFloat(), sh.toFloat()), SamplingMode.LINEAR, null, true)
        } else {
            canvas.drawImageRect(bmp.image(), from, SkRect.makeWH(input.width.toFloat(), input.height.toFloat()), SamplingMode.LINEAR, null, true)
        }
        canvas.close()
        bmp.recycle()
        val px = IntArray(input.width * input.height) { out.getPixel(it % input.width, it / input.width) }
        out.recycle()
        return MathTokens.normalize(px, input, fitted.takeIf { input.padding == MathModel.Padding.TOP_LEFT_MEAN })
    }

    internal actual fun inkBitmap(strokes: List<Stroke>, bounds: Rect, margin: Int): Bitmap {
        val scale = minOf(160.0 / maxOf(bounds.h, bounds.w / 10.0, 1.0), 2400.0 / maxOf(bounds.w, 1.0))
        val pad = maxOf(margin, 2)
        val bmp = createBitmap((bounds.w * scale).toInt() + 2 * pad, (bounds.h * scale).toInt() + 2 * pad)
        val canvas = bmp.canvas()
        canvas.clear(0xFFFFFFFF.toInt())
        val paint = Paint().apply {
            isAntiAlias = true
            color = 0xFF000000.toInt()
            mode = PaintMode.STROKE
            strokeWidth = 4f
            strokeCap = PaintStrokeCap.ROUND
            strokeJoin = PaintStrokeJoin.ROUND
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
            val path = PathBuilder().moveTo(x(0), y(0))
            for (i in 1 until n) path.lineTo(x(i), y(i))
            canvas.drawPath(path.detach(), paint)
        }
        canvas.close()
        return bmp
    }
}
