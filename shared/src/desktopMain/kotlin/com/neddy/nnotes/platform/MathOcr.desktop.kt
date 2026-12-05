package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Stroke
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathBuilder

// shortcut: no on-device maths models on desktop (no ONNX runtime wired in), add onnxruntime's JVM jar if users want it.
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
    actual val supported: Boolean get() = false
    actual val states: StateFlow<Map<String, State>> = MutableStateFlow(emptyMap())
    actual val catalog: StateFlow<List<MathModel>> = MutableStateFlow(emptyList())

    actual fun installed(context: PlatformContext, id: String): MathModel? = null
    actual fun isInstalled(context: PlatformContext, id: String): Boolean = false
    actual fun refresh(context: PlatformContext) {}
    actual fun refreshCatalog(context: PlatformContext) {}
    actual fun startDownload(context: PlatformContext, model: MathModel) {}
    actual fun resume(context: PlatformContext) {}
    actual fun cancelDownload(context: PlatformContext) {}
    actual fun delete(context: PlatformContext, id: String) {}

    // shortcut: the custom LLM reader lives in Android code until MathLlm moves to shared code.
    actual fun recognize(context: PlatformContext, id: String, strokes: List<Stroke>, bounds: Rect): List<String> = emptyList()

    actual fun measuredSeconds(context: PlatformContext, id: String): Double? = null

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
