package com.neddy.nnotes.platform

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.text.RecognizedLatex
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * [MathOcr] on both platforms: the model catalog, downloads and the ONNX Runtime decoding. Each
 * platform says which runtime build it fetches, how it loads it and how ink becomes pixels.
 */
internal abstract class MathEngine {

    /** The runtime download for this machine; null where no build fits. */
    protected abstract val runtimeFile: MathModel.File?

    /** True where the app ships the runtime itself. */
    protected open val runtimeBundled: Boolean get() = false

    /** Whether the runtime in [dir] is ready to load. */
    protected open fun runtimeReady(dir: File, file: MathModel.File): Boolean = File(dir, file.name).length() == file.installedSize

    /** Called once the runtime download is in [dir], before any model loads. */
    protected open fun runtimeDownloaded(dir: File, file: MathModel.File) = Unit

    /** Loads the runtime's native code from [dir]; called once, before the first session. */
    protected abstract fun loadRuntime(dir: File)

    /** [strokes] as the model's normalized CHW floats. */
    protected abstract fun render(strokes: List<Stroke>, bounds: Rect, input: MathModel.Input): FloatArray

    /** A download is under way; [name] is the model and version. */
    protected open fun downloadStarted(app: PlatformContext, name: String) = Unit

    protected open fun downloadProgress(app: PlatformContext, s: MathOcr.State.Downloading) = Unit

    protected open fun downloadEnded() = Unit

    /** Picker order, best pick first; models not listed follow by name. */
    private val ORDER = listOf("texteller", "pix2text-mfr", "pp-formulanet-l")

    private val REPO = "NeDDy3z/Sponka-Math-Models"
    private val RELEASES_API = "https://api.github.com/repos/$REPO/releases"
    private val MANIFEST = "model.json"
    private val BUNDLED = ASSETS + "math/pix2text-mfr.json"
    private val LEGACY_RUNTIME = "libonnxruntime.so"

    val supported: Boolean get() = runtimeFile != null

    @Volatile private var runtimeLoaded = false

    private val _states = MutableStateFlow<Map<String, MathOcr.State>>(emptyMap())
    val states: StateFlow<Map<String, MathOcr.State>> = _states

    private val _catalog = MutableStateFlow<List<MathModel>>(emptyList())
    val catalog: StateFlow<List<MathModel>> = _catalog

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var download: Job? = null

    /** The last cancelled download, which the next one waits out before touching the same files. */
    private var cancelled: Job? = null
    private var downloading: String? = null

    private fun root(context: PlatformContext) = File(context.filesDir, "addons/math-ocr")
    private fun runtimeDir(context: PlatformContext) = File(root(context), "runtime")
    private fun modelDir(context: PlatformContext, id: String) = File(root(context), "models/$id")
    private fun catalogFile(context: PlatformContext) = File(root(context), "catalog.json")

    /** The model being downloaded, left behind if the process dies so the next launch carries on. */
    private fun pendingFile(context: PlatformContext) = File(root(context), "downloading.json")

    private fun runtimeInstalled(context: PlatformContext) = runtimeBundled || runtimeFile?.let { runtimeReady(runtimeDir(context), it) } == true

    /** [installed] results by model id, cleared whenever this object changes the files. */
    private val installedCache = HashMap<String, MathModel?>()

    private fun filesChanged() = synchronized(installedCache) { installedCache.clear() }

    fun installed(context: PlatformContext, id: String): MathModel? = synchronized(installedCache) {
        if (id in installedCache) return installedCache[id]
        migrate(context)
        val dir = modelDir(context, id)
        val model = runCatching { MathModel.parse(JSONObject(File(dir, MANIFEST).readText())) }.getOrNull()
            ?.takeIf { m -> runtimeInstalled(context) && m.files.all { File(dir, it.name).length() == it.installedSize } }
        installedCache[id] = model
        model
    }

    fun isInstalled(context: PlatformContext, id: String): Boolean =
        if (id == MathOcr.CUSTOM_LLM) MathLlm.ready(context) else supported && installed(context, id) != null

    fun refresh(context: PlatformContext) {
        migrate(context)
        val known = LinkedHashMap<String, MathModel>()
        fun offer(m: MathModel) {
            val have = known[m.id]
            if (have == null || MathModel.newer(m.version, have.version)) known[m.id] = m
        }
        bundled(context)?.let(::offer)
        runCatching { JSONArray(catalogFile(context).readText()) }.getOrNull()?.let { arr ->
            for (i in 0 until arr.length()) runCatching { MathModel.parse(arr.getJSONObject(i)) }.getOrNull()?.let(::offer)
        }
        root(context).resolve("models").listFiles()?.forEach { dir -> installed(context, dir.name)?.let(::offer) }
        _catalog.value = known.values.sortedWith(compareBy({ ORDER.indexOf(it.id).let { i -> if (i < 0) ORDER.size else i } }, { it.name.lowercase() }))
        val states = HashMap(_states.value)
        for (id in known.keys) {
            if (states[id] is MathOcr.State.Downloading && id == downloading) continue
            if (states[id] is MathOcr.State.Failed) continue
            states[id] = if (isInstalled(context, id)) MathOcr.State.Installed else MathOcr.State.Missing
        }
        _states.value = states
    }

    fun refreshCatalog(context: PlatformContext) {
        val app = context.applicationContext
        scope.launch {
            runCatching {
                val releases = JSONArray(get(RELEASES_API, json = true))
                val out = JSONArray()
                val seen = HashSet<String>()
                for ((_, manifest, assets) in MathModel.releaseAssets(releases)) {
                    val model = MathModel.withUrls(JSONObject(get(manifest)), assets)
                    if (seen.add(model.getString("id"))) out.put(model)
                }
                root(app).mkdirs()
                catalogFile(app).writeText(out.toString())
            }
            refresh(app)
        }
    }

    private fun get(url: String, json: Boolean = false): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        if (json) conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun bundled(context: PlatformContext): MathModel? =
        runCatching { MathModel.parse(JSONObject(context.openAsset(BUNDLED).bufferedReader().use { it.readText() })) }.getOrNull()

    /** Moves pix2text-mfr files from the old add-on folder into the model's own folder, so they are not downloaded again. */
    private fun migrate(context: PlatformContext) {
        val root = root(context)
        val old = File(root, "encoder_model.onnx")
        if (!old.exists()) return
        val dir = modelDir(context, MathOcr.DEFAULT_MODEL).apply { mkdirs() }
        for (name in listOf("encoder_model.onnx", "decoder_model.onnx", "tokenizer.json")) File(root, name).renameTo(File(dir, name))
        runtimeDir(context).mkdirs()
        File(root, LEGACY_RUNTIME).renameTo(File(runtimeDir(context), LEGACY_RUNTIME))
        bundled(context)?.let { File(dir, MANIFEST).writeText(it.json.toString()) }
    }

    /** Downloads [model] and the runtime if missing, into .part files, then swaps them in together. A failed update keeps the old version. */
    fun startDownload(context: PlatformContext, model: MathModel) {
        if (download?.isActive == true) return
        val app = context.applicationContext
        val runtime = runtimeFile ?: return
        val previous = download ?: cancelled
        cancelled = null
        downloading = model.id
        val dir = modelDir(app, model.id)
        val jobs = buildList {
            if (!runtimeInstalled(app)) add(runtimeDir(app) to runtime)
            for (f in model.files) add(dir to f)
        }
        val total = jobs.sumOf { it.second.size }
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            // A cancelled download may still be stuck in a read; let it finish before touching the same files.
            previous?.join()
            val self = coroutineContext[Job]
            val mine = { download === self }
            fun report(s: MathOcr.State) {
                if (!mine()) return
                _states.value = _states.value + (model.id to s)
                if (s is MathOcr.State.Downloading) downloadProgress(app, s)
            }
            var done = 0L
            val ready = ArrayList<Pair<File, File>>()
            try {
                root(app).mkdirs()
                pendingFile(app).writeText(model.json.toString())
                for ((target, f) in jobs) {
                    target.mkdirs()
                    val out = File(target, f.name)
                    val part = File(target, f.name + ".part")
                    if (out.length() == f.installedSize && (f.installedSize != f.size || sha256(out) == f.sha256)) { done += f.size; continue }
                    if (f.installedSize == f.size && part.length() == f.size && sha256(part) == f.sha256) { ready += part to out; done += f.size; continue }
                    val url = f.url ?: error("${f.name} has no download link")
                    val digest = MessageDigest.getInstance("SHA-256")
                    val gzipped = f.installedSize != f.size
                    // A plain file cut off earlier (app killed, network gone) goes on from where it stopped.
                    val have = if (!gzipped && part.length() in 1 until f.size) part.length() else 0L
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.instanceFollowRedirects = true
                    conn.connectTimeout = 20_000
                    conn.readTimeout = 30_000
                    if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
                    try {
                        val resumed = have > 0 && conn.responseCode == 206
                        if (conn.responseCode != 200 && !resumed) error("HTTP ${conn.responseCode}")
                        if (resumed) {
                            hash(part, digest)
                            done += have
                        }
                        val hashed = java.security.DigestInputStream(conn.inputStream, digest)
                        val counted = object : java.io.FilterInputStream(hashed) {
                            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { n ->
                                if (n > 0) {
                                    done += n
                                    report(MathOcr.State.Downloading(done, total))
                                }
                            }
                        }
                        val input = if (f.installedSize != f.size) java.util.zip.GZIPInputStream(counted, 64 * 1024) else counted
                        input.use { src ->
                            java.io.FileOutputStream(part, resumed).use { dst ->
                                val buf = ByteArray(64 * 1024)
                                while (isActive) {
                                    val n = src.read(buf)
                                    if (n < 0) break
                                    dst.write(buf, 0, n)
                                }
                                // Whatever gunzip left unread still counts toward the checksum.
                                while (isActive && counted.read(buf) >= 0) Unit
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                    if (!isActive) return@launch
                    val sha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (sha != f.sha256 || part.length() != f.installedSize) {
                        part.delete()
                        error("${f.name} is corrupt, try again")
                    }
                    ready += part to out
                }
                synchronized(lock) {
                    release()
                    File(dir, MANIFEST).delete()
                    for ((part, out) in ready) {
                        out.delete()
                        part.renameTo(out)
                    }
                    if (jobs.any { it.second === runtime }) runtimeDownloaded(runtimeDir(app), runtime)
                    File(dir, MANIFEST).writeText(model.json.toString())
                    filesChanged()
                }
                report(MathOcr.State.Installed)
            } catch (e: Exception) {
                report(MathOcr.State.Failed(e.message ?: e.javaClass.simpleName))
            } finally {
                if (mine()) {
                    downloading = null
                    pendingFile(app).delete()
                    downloadEnded()
                }
            }
        }
        download = job
        _states.value = _states.value + (model.id to MathOcr.State.Downloading(0, total))
        job.start()
        downloadStarted(app, "${model.name} ${model.version}")
    }

    fun resume(context: PlatformContext) {
        val app = context.applicationContext
        scope.launch {
            // A runtime downloaded before it was bundled is dead weight now.
            if (runtimeBundled) runtimeDir(app).deleteRecursively()
            if (download?.isActive == true) return@launch
            val model = runCatching { MathModel.parse(JSONObject(pendingFile(app).readText())) }.getOrNull() ?: return@launch
            startDownload(app, model)
        }
    }

    /** A kept file is re-checked so an update with same-sized files still fetches; gzipped ones are trusted by size. */
    private fun sha256(f: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        hash(f, digest)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun hash(f: File, digest: MessageDigest) {
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
    }

    fun cancelDownload(context: PlatformContext) {
        download?.cancel()
        cancelled = download
        download = null
        val id = downloading
        downloading = null
        pendingFile(context).delete()
        downloadEnded()
        root(context).walkTopDown().filter { it.name.endsWith(".part") }.forEach { it.delete() }
        if (id != null) _states.value = _states.value - id
        refresh(context)
    }

    fun delete(context: PlatformContext, id: String) {
        if (downloading == id) cancelDownload(context)
        val app = context.applicationContext
        _states.value = _states.value - id
        // Off the main thread: a recognition in progress holds the model until it finishes.
        val stopping = cancelled
        scope.launch {
            stopping?.join()
            synchronized(lock) { release() }
            modelDir(app, id).deleteRecursively()
            if (root(app).resolve("models").listFiles().isNullOrEmpty()) runtimeDir(app).deleteRecursively()
            filesChanged()
            refresh(app)
        }
    }

    // --- recognition ---

    private class Loaded(val model: MathModel, val sessions: List<OrtSession>, val vocab: Map<Int, String>) {
        fun close() = sessions.forEach { it.close() }
    }

    private val lock = Any()
    private var loaded: Loaded? = null
    private var idle: Job? = null

    /** Free the model; it stays loaded a minute after each use, since loading a big one takes seconds. */
    private fun release() {
        idle?.cancel()
        loaded?.close()
        loaded = null
    }

    private fun load(context: PlatformContext, id: String): Loaded {
        loaded?.let { if (it.model.id == id) return it }
        release()
        val model = installed(context, id) ?: error("$id is not downloaded")
        val dir = modelDir(context, id)
        if (!runtimeLoaded && !runtimeBundled) {
            loadRuntime(runtimeDir(context))
            runtimeLoaded = true
        }
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
            // KleidiAI's SME kernels trap (SIGILL) where a CPU reports SME it cannot run, as
            // emulators on SME hosts do; the plain kernels are plenty here.
            addConfigEntry("mlas.disable_kleidiai", "1")
        }
        val graphs = if (model.pipeline == "end-to-end") listOf(model.onnx.model) else listOf(model.onnx.encoder, model.onnx.decoder)
        val sessions = graphs.map { env.createSession(File(dir, it).path, opts) }
        return Loaded(model, sessions, MathTokens.vocab(JSONObject(File(dir, "tokenizer.json").readText()))).also { loaded = it }
    }

    fun recognize(context: PlatformContext, id: String, strokes: List<Stroke>, bounds: Rect): List<String> {
        if (id == MathOcr.CUSTOM_LLM) return MathLlm.recognize(context, strokes, bounds)
        val start = System.nanoTime()
        val out = synchronized(lock) {
            idle?.cancel()
            val l = load(context, id)
            try {
                val ids = if (l.model.pipeline == "end-to-end") listOf(runWhole(l, strokes, bounds)) else beamSearch(l, strokes, bounds)
                ids.map { RecognizedLatex.clean(MathTokens.decode(it, l.vocab, l.model.tokenizer, l.model.decode.skipBelow)) }
                    .filter { it.isNotBlank() }
                    .distinct()
            } finally {
                idle = scope.launch {
                    delay(60_000)
                    synchronized(lock) { release() }
                }
            }
        }
        recordSpeed(context, id, (System.nanoTime() - start) / 1e9)
        return out
    }

    private fun runWhole(l: Loaded, strokes: List<Stroke>, bounds: Rect): List<Long> {
        val env = OrtEnvironment.getEnvironment()
        val i = l.model.input
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(render(strokes, bounds, i)), longArrayOf(1, i.channels.toLong(), i.height.toLong(), i.width.toLong())).use { image ->
            l.sessions[0].run(mapOf(l.model.onnx.pixels to image)).use { out ->
                val t = out[0] as OnnxTensor
                val buf = t.longBuffer
                List(buf.remaining()) { buf.get(it) }.dropWhile { it == l.model.decode.bos }.takeWhile { it != l.model.decode.eos }
            }
        }
    }

    private class Beam(val ids: List<Long>, val score: Double)

    /** Up to `beam` token sequences, best first; all live beams run as one decoder batch per step. */
    private fun beamSearch(l: Loaded, strokes: List<Stroke>, bounds: Rect): List<List<Long>> {
        val env = OrtEnvironment.getEnvironment()
        val m = l.model
        val i = m.input
        val (enc, dec) = l.sessions
        val width = m.decode.beam
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(render(strokes, bounds, i)), longArrayOf(1, i.channels.toLong(), i.height.toLong(), i.width.toLong())).use { image ->
            enc.run(mapOf(m.onnx.pixels to image)).use { encoded ->
                val hidden = encoded[0] as OnnxTensor
                val shape = hidden.info.shape
                val one = FloatArray(hidden.floatBuffer.remaining()).also { hidden.floatBuffer.get(it) }
                var tiled: Pair<Int, OnnxTensor>? = null
                var alive = listOf(Beam(listOf(m.decode.bos), 0.0))
                val done = ArrayList<Beam>()
                try {
                    while (alive.isNotEmpty() && alive[0].ids.size < m.decode.maxTokens && done.size < width) {
                        val b = alive.size
                        if (tiled?.first != b) {
                            tiled?.second?.close()
                            val all = FloatArray(one.size * b).also { a -> for (k in 0 until b) one.copyInto(a, k * one.size) }
                            tiled = b to OnnxTensor.createTensor(env, FloatBuffer.wrap(all), longArrayOf(b.toLong(), shape[1], shape[2]))
                        }
                        val steps = alive[0].ids.size
                        val flat = LongArray(b * steps).also { a -> alive.forEachIndexed { k, beam -> beam.ids.forEachIndexed { j, id -> a[k * steps + j] = id } } }
                        val next = OnnxTensor.createTensor(env, LongBuffer.wrap(flat), longArrayOf(b.toLong(), steps.toLong())).use { ids ->
                            dec.run(mapOf(m.onnx.ids to ids, m.onnx.hidden to tiled!!.second)).use { out ->
                                val logits = out[0] as OnnxTensor
                                MathTokens.extend(logits.floatBuffer, logits.info.shape[2].toInt(), alive.map { it.score }, steps, width)
                            }
                        }
                        val grown = ArrayList<Beam>()
                        // Only an end token among the step's top picks finishes a reading, as in standard beam search.
                        for ((rank, c) in next.withIndex()) {
                            val (k, token, score) = c
                            if (token == m.decode.eos) { if (rank < width) done += Beam(alive[k].ids, score) }
                            else if (grown.size < width) grown += Beam(alive[k].ids + token, score)
                        }
                        alive = grown
                    }
                } finally {
                    tiled?.second?.close()
                }
                // Longer readings gather more negative log-probability; dividing by length keeps them in the race.
                // Unfinished readings only fill in when too few ended.
                val byScore = compareByDescending<Beam> { it.score / it.ids.size }
                (done.sortedWith(byScore) + alive.sortedWith(byScore)).take(width).map { it.ids.drop(1) }
            }
        }
    }

    // --- speed on this device ---

    private fun speedFile(context: PlatformContext, id: String) = File(modelDir(context, id), "speed.json")

    private fun recordSpeed(context: PlatformContext, id: String, seconds: Double) {
        runCatching {
            val f = speedFile(context, id)
            val o = runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject())
            val n = o.optInt("n", 0)
            val avg = (o.optDouble("avg", 0.0) * n + seconds) / (n + 1)
            f.writeText(JSONObject().put("n", n + 1).put("avg", avg).toString())
        }
    }

    fun measuredSeconds(context: PlatformContext, id: String): Double? =
        runCatching { JSONObject(speedFile(context, id).readText()).getDouble("avg") }.getOrNull()
}
