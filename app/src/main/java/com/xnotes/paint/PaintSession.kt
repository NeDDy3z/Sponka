package com.xnotes.paint

import com.xnotes.format.PaintFile
import com.xnotes.format.PaintLayer
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

internal data class LayerInfo(val id: Int, val name: String, val visible: Boolean, val opacity: Float, val blend: String)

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

    suspend fun layers(): List<LayerInfo> = call { layers(it) }.lineSequence().filter { it.isNotEmpty() }.map { line ->
        val f = line.split('\t')
        LayerInfo(f[0].toInt(), f[1], f[2] == "1", f[3].toFloat(), f[4])
    }.toList()

    /** A snapshot to write, or null when nothing changed since [savedChanges]. */
    suspend fun snapshot(savedChanges: Long): Pair<PaintFile, Long>? = call { h ->
        val changes = changes(h)
        if (changes == savedChanges) return@call null
        val layers = layers(h).lineSequence().filter { it.isNotEmpty() }.map { line ->
            val f = line.split('\t')
            val id = f[0].toInt()
            PaintLayer(id, f[1], f[2] == "1", f[3].toDouble(), f[4], exportLayer(h, id))
        }.toList()
        PaintFile(width, height, layers, thumbnail(h, 512)) to changes
    }

    fun close() {
        executor.execute { if (h != 0L) PaintNative.destroy(h); h = 0L }
        executor.shutdown()
    }

    companion object {
        /** Opens [file] in a new session; throws when a layer cannot be read. */
        suspend fun open(file: PaintFile): PaintSession {
            val s = PaintSession(file.width, file.height)
            s.call {
                s.h = create(file.width, file.height)
                for (l in file.layers) {
                    check(loadLayer(s.h, l.id, l.name, l.visible, l.opacity.toFloat(), l.blend, l.png)) { "unreadable layer ${l.id}" }
                }
                clearHistory(s.h)
            }
            return s
        }
    }
}
