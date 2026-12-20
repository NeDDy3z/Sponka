package com.xnotes.paint

import com.xnotes.format.PaintFile
import com.xnotes.format.PaintLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

internal data class LayerInfo(
    val id: Int,
    val name: String,
    val visible: Boolean,
    val opacity: Float,
    val blend: String,
    val alphaLock: Boolean,
    val clipped: Boolean,
)

private fun layerInfo(line: String): LayerInfo {
    val f = line.split('\t')
    return LayerInfo(f[0].toInt(), f[1], f[2] == "1", f[3].toFloat(), f[4], f[5] == "1", f[6] == "1")
}

/** One open painting. The GPU work is not thread safe, so every native call runs on this session's own thread. */
internal class PaintSession private constructor(val width: Int, val height: Int) {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "paint") }
    private val dispatcher = executor.asCoroutineDispatcher()
    private var h = 0L

    private val renderQueued = java.util.concurrent.atomic.AtomicBoolean(false)

    fun post(block: PaintNative.(Long) -> Unit) = executor.execute { if (h != 0L) PaintNative.block(h) }

    /** Draws once the queued work is done; many asks before then make one frame, so input never waits behind frames. */
    fun requestRender() {
        if (!renderQueued.compareAndSet(false, true)) return
        executor.execute {
            renderQueued.set(false)
            if (h != 0L && PaintNative.render(h)) requestRender()
        }
    }

    suspend fun <T> call(block: PaintNative.(Long) -> T): T = withContext(dispatcher) { PaintNative.block(h) }

    suspend fun layers(): List<LayerInfo> = call { layers(it) }.lineSequence().filter { it.isNotEmpty() }.map(::layerInfo).toList()

    private val saveLock = Mutex()
    private var savedChanges = 0L

    /** Hands the painting to [write] when it changed since the last save. One save at a time: a write can't be stopped halfway, and two at once would mix the file. */
    suspend fun save(write: suspend (PaintFile) -> Boolean): Boolean = saveLock.withLock {
        val (paint, changes) = snapshot() ?: return@withLock false
        write(paint).also { if (it) savedChanges = changes }
    }

    /**
     * Reads one layer at a time and encodes it off the paint thread, so strokes keep flowing during a save.
     * Null when nothing changed, or when the painting changed while it was read (the next save catches up).
     */
    private suspend fun snapshot(): Pair<PaintFile, Long>? {
        val (changes, infos) = call { changes(it) to layers(it) }
        if (changes == savedChanges) return null
        val layers = infos.lineSequence().filter { it.isNotEmpty() }.map(::layerInfo).toList().map { l ->
            // Not cancellable between the read and the encode: the encode frees the pixels.
            val png = withContext(NonCancellable) {
                val pixels = call { readLayer(it, l.id) }
                withContext(Dispatchers.Default) { PaintNative.encodeLayer(pixels, width, height) }
            }
            PaintLayer(l.id, l.name, l.visible, l.opacity.toDouble(), l.blend, png, l.alphaLock, l.clipped)
        }
        val thumbnail = call { if (changes(it) == changes) thumbnail(it, 512) else null } ?: return null
        return PaintFile(width, height, layers, thumbnail) to changes
    }

    fun close() {
        executor.execute { if (h != 0L) PaintNative.destroy(h); h = 0L }
        executor.shutdown()
    }

    companion object {
        /** Opens [file] in a new session; throws when a layer cannot be read. */
        suspend fun open(file: PaintFile): PaintSession {
            val s = PaintSession(file.width, file.height)
            try {
                s.call {
                    s.h = create(file.width, file.height)
                    for (l in file.layers) {
                        check(loadLayer(s.h, l.name, l.visible, l.opacity.toFloat(), l.blend, l.alphaLock, l.clipped, l.png)) { "unreadable layer ${l.id}" }
                    }
                    clearHistory(s.h)
                }
            } catch (e: Throwable) {
                s.close() // a cancelled or failed open would keep its thread and native memory
                throw e
            }
            return s
        }
    }
}
