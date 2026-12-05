package com.neddy.nnotes.platform

import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.MathOrigin
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.stroke.Sample
import com.neddy.nnotes.core.text.MathCorrections
import com.neddy.nnotes.core.text.MathTrainingData
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolConfig
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Training data of the math models. Settings backups carry it and cloud sync merges it.
 * Deleting or switching a model never touches it. */
object MathTraining {

    private var data: MathTrainingData? = null

    fun file(context: PlatformContext) = File(context.filesDir, "math-training/training.json")

    @Synchronized
    private fun data(context: PlatformContext): MathTrainingData = data ?: run {
        val f = file(context)
        val loaded = runCatching { MathTrainingData.fromJson(JSONObject(f.readText())) }.getOrNull() ?: MathTrainingData()
        data = loaded
        loaded
    }

    @Synchronized
    private fun save(context: PlatformContext) {
        val f = file(context)
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeText(data(context).toJson().toString())
        tmp.renameTo(f)
    }

    @Synchronized
    fun corrections(context: PlatformContext, model: String): MathCorrections = data(context).corrections(model)

    @Synchronized
    fun trainedCount(context: PlatformContext, model: String): Int = data(context).trainedCount(model)

    @Synchronized
    fun sessions(context: PlatformContext): List<MathTrainingData.Session> = data(context).sessions()

    @Synchronized
    fun unlearnedCount(context: PlatformContext, model: String): Int = data(context).unlearned(model).size

    /** A formula the model made went from [from] to [to] (an edit, or its undo). */
    @Synchronized
    fun relearn(context: PlatformContext, origin: MathOrigin, from: String, to: String) {
        val d = data(context)
        d.unlearnUsage(origin.model, origin.raw, from)
        d.learnUsage(origin.model, origin.raw, to)
        save(context)
    }

    fun newSession(): String = UUID.randomUUID().toString()

    /** One at a time: recognition holds the model lock anyway, and samples keep their order. */
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** Recognize a training formula and [record] it in the background, even if the training screen closes. */
    fun trainLater(context: PlatformContext, model: String, session: String, latex: String, strokes: List<Stroke>, bounds: Rect) {
        val app = context.applicationContext
        worker.launch {
            val raw = runCatching { MathOcr.recognize(app, model, strokes, bounds).firstOrNull() }.getOrNull()
            record(app, model, session, latex, strokes, bounds, raw?.takeIf { it.isNotBlank() })
        }
    }

    /** In training run [session], the user wrote [latex] as [strokes]; model [model] read it as [raw], or failed (kept for later). */
    @Synchronized
    fun record(context: PlatformContext, model: String, session: String, latex: String, strokes: List<Stroke>, bounds: Rect, raw: String?) {
        val id = UUID.randomUUID().toString()
        val xy = strokes.map { s -> DoubleArray(s.sampleCount * 2) { i -> if (i % 2 == 0) s.xAt(i / 2) else s.yAt(i / 2) } }
        val d = data(context)
        d.add(MathTrainingData.Sample(id, session, System.currentTimeMillis(), latex, xy, doubleArrayOf(bounds.x, bounds.y, bounds.w, bounds.h)))
        if (raw != null) d.learned(model, id, raw)
        save(context)
    }

    @Synchronized
    fun deleteSession(context: PlatformContext, session: String) {
        data(context).deleteSession(session)
        save(context)
    }

    @Synchronized
    fun deleteAll(context: PlatformContext) {
        data(context).deleteAll()
        save(context)
    }

    /** Take in another copy of the training data (a backup, or another device's), keeping both sides. */
    @Synchronized
    fun merge(context: PlatformContext, json: JSONObject) {
        data(context).merge(MathTrainingData.fromJson(json))
        save(context)
    }

    @Synchronized
    fun json(context: PlatformContext): JSONObject = data(context).toJson()

    /** Teach model [model] from every kept formula it has not learned yet; blocks, call off the main thread. */
    fun trainFromSamples(context: PlatformContext, model: String, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }) {
        val todo = synchronized(this) { data(context).unlearned(model) }
        try {
            for ((i, s) in todo.withIndex()) {
                val strokes = s.xy.map { a -> Stroke(Tool.PEN, ToolConfig(), (0 until a.size / 2).map { Sample(a[2 * it], a[2 * it + 1], 1.0) }) }
                val b = s.bounds
                MathOcr.recognize(context, model, strokes, Rect(b[0], b[1], b[2], b[3])).firstOrNull()?.let { raw ->
                    synchronized(this) { data(context).learned(model, s.id, raw) }
                }
                onProgress(i + 1, todo.size)
            }
        } finally {
            if (todo.isNotEmpty()) synchronized(this) { save(context) }
        }
    }
}
