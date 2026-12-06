package com.neddy.nnotes.platform

import com.neddy.nnotes.core.model.AudioData
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executors
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import javax.sound.sampled.TargetDataLine
import kotlin.math.abs
import kotlin.math.sqrt

// shortcut: desktop records and plays WAV only; AAC notes made on Android report they cannot play until a decoder is added.
actual val recordingExt: String = "wav"

/** Speech quality, about 1.9 MB a minute. */
private val RECORDING = AudioFormat(16_000f, 16, 1, true, false)

private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "audio-desktop").apply { isDaemon = true } }

actual object AudioPeaks {
    actual fun readLater(file: File, durationMs: Int, done: (ByteArray?) -> Unit) {
        val main = Handler(mainLooper())
        worker.execute { val peaks = read(file, durationMs); main.post { done(peaks) } }
    }

    actual fun read(file: File, durationMs: Int): ByteArray? = runCatching {
        pcm16(AudioSystem.getAudioInputStream(file)).use { stream ->
            val frames = stream.frameLength.takeIf { it > 0 } ?: return null
            val frameSize = stream.format.frameSize
            val bins = AudioData.PEAK_BINS
            val levels = FloatArray(bins)
            val buf = ByteArray(frameSize * 4096)
            var frame = 0L
            while (true) {
                val n = stream.read(buf)
                if (n <= 0) break
                var i = 0
                while (i + 1 < n) {
                    val b = ((frame * bins) / frames).toInt().coerceAtMost(bins - 1)
                    levels[b] = maxOf(levels[b], abs(sample(buf, i)) / 32768f)
                    i += frameSize
                    frame++
                }
            }
            // As Android shapes them: the loudest slice fills the bar, quiet speech still shows.
            val top = levels.max()
            if (top > 0f) for (i in levels.indices) levels[i] = sqrt(levels[i] / top)
            AudioData.peaksOf(levels, bins, bins)
        }
    }.getOrNull()
}

actual object AudioRemux {
    actual fun toM4a(adts: File, out: File): Boolean = false
}

/** The first channel of the little-endian 16-bit frame at [i]. */
private fun sample(buf: ByteArray, i: Int): Int = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xff)).toShort().toInt()

/** [stream] as signed little-endian 16-bit PCM, which is what the readers here walk. */
private fun pcm16(stream: AudioInputStream): AudioInputStream {
    val f = stream.format
    if (f.encoding == AudioFormat.Encoding.PCM_SIGNED && f.sampleSizeInBits == 16 && !f.isBigEndian) return stream
    val target = AudioFormat(f.sampleRate, 16, f.channels, true, false)
    return AudioSystem.getAudioInputStream(target, stream)
}

/** Microphone to a WAV file whose header is kept right after every chunk, so a cut-short file still plays. */
actual class AudioRecorder actual constructor(context: PlatformContext, actual val file: File) {
    @Volatile private var line: TargetDataLine? = null
    @Volatile private var loudest = 0f
    private var pump: Thread? = null

    actual fun start(): Boolean = open()
    actual fun pause(): Boolean = true.also { close() }
    actual fun resume(): Boolean = open()

    actual fun level(): Float = loudest.also { loudest = 0f }

    actual fun stop() = close()

    private fun open(): Boolean {
        if (line != null) return true
        val l = runCatching { AudioSystem.getTargetDataLine(RECORDING).apply { open(RECORDING); start() } }.getOrNull() ?: return false
        val out = runCatching { WavAppender(file, RECORDING) }.getOrElse {
            l.close()
            return false
        }
        line = l
        pump = Thread({ record(l, out) }, "audio-record").apply { start() }
        return true
    }

    private fun record(l: TargetDataLine, out: WavAppender) = out.use {
        val buf = ByteArray(RECORDING.frameSize * 1600) // 100 ms
        while (true) {
            val n = l.read(buf, 0, buf.size)
            if (n <= 0) break
            out.append(buf, n)
            var m = 0
            for (i in 0 until n - 1 step 2) m = maxOf(m, abs(sample(buf, i)))
            loudest = maxOf(loudest, m / 32768f)
        }
    }

    private fun close() {
        val l = line ?: return
        line = null
        l.stop()
        l.close()
        pump?.join(2000)
        pump = null
    }
}

/** Appends PCM to a WAV file, starting one when [file] is empty and keeping its sizes right as it grows. */
internal class WavAppender(file: File, format: AudioFormat) : AutoCloseable {
    private val raf = RandomAccessFile(file, "rw")

    init {
        if (raf.length() < HEADER) {
            raf.setLength(0)
            val rate = format.sampleRate.toInt()
            val block = format.frameSize
            raf.write("RIFF".toByteArray()); int(36); raf.write("WAVEfmt ".toByteArray()); int(16)
            short(1); short(format.channels); int(rate); int(rate * block); short(block); short(format.sampleSizeInBits)
            raf.write("data".toByteArray()); int(0)
        }
        raf.seek(raf.length())
    }

    fun append(bytes: ByteArray, n: Int) {
        raf.write(bytes, 0, n)
        val end = raf.length()
        raf.seek(4); int((end - 8).toInt())
        raf.seek(40); int((end - HEADER).toInt())
        raf.seek(end)
    }

    override fun close() = raf.close()

    private fun int(v: Int) = raf.writeInt(Integer.reverseBytes(v))
    private fun short(v: Int) = raf.writeShort(java.lang.Short.reverseBytes(v.toShort()).toInt())

    private companion object {
        const val HEADER = 44L
    }
}

actual object RecordingKeepAlive {
    actual fun start(context: PlatformContext) {}
    actual fun stop(context: PlatformContext) {}
    actual fun update(context: PlatformContext, state: RecordingNotice) {}
}

/** Streams a WAV or AIFF to the default output, one thread per run from [position]; pause and seek end the run. */
// shortcut: normal speed only, no interruption reports; add a time-stretcher if speed matters on desktop.
actual class AudioOut actual constructor(
    context: PlatformContext,
    private val file: File,
    private val onPrepared: (AudioOut) -> Unit,
    private val onCompleted: (AudioOut) -> Unit,
    private val onError: (AudioOut) -> Unit,
    onInterrupted: () -> Unit,
) {
    private val main = Handler(mainLooper())
    @Volatile private var released = false
    @Volatile private var line: SourceDataLine? = null
    @Volatile private var runFromMs = 0
    @Volatile private var pausedAtMs = 0
    @Volatile private var run: Thread? = null

    actual fun prepare() {
        worker.execute {
            val ok = runCatching { AudioSystem.getAudioInputStream(file).use { pcm16(it) } }.isSuccess
            main.post { if (!released) if (ok) onPrepared(this) else onError(this) }
        }
    }

    actual fun start(speed: Float): Boolean {
        if (run != null) return true
        val from = pausedAtMs
        runFromMs = from
        val t = Thread({ play(from) }, "audio-play")
        run = t
        t.start()
        return true
    }

    actual fun pause() {
        pausedAtMs = position
        halt()
    }

    actual fun quiet() = Unit

    actual fun seekTo(ms: Int, exact: Boolean) {
        val playing = run != null
        halt()
        pausedAtMs = ms.coerceAtLeast(0)
        if (playing) start(1f)
    }

    actual fun setSpeed(speed: Float) = Unit

    actual val position: Int
        get() = line?.let { runFromMs + (it.microsecondPosition / 1000).toInt() } ?: pausedAtMs

    actual fun release() {
        released = true
        halt()
    }

    private fun halt() {
        val t = run ?: return
        synchronized(this) {
            run = null
            line?.close() // unblocks the write the run may be waiting in
        }
        t.join(1000)
    }

    private fun play(fromMs: Int) {
        val me = Thread.currentThread()
        var l: SourceDataLine? = null
        var finished = false
        try {
            pcm16(AudioSystem.getAudioInputStream(file)).use { stream ->
                val f = stream.format
                stream.skipNBytes((fromMs * f.frameRate / 1000).toLong() * f.frameSize)
                val opened = AudioSystem.getSourceDataLine(f).apply { open(f); start() }
                l = opened
                synchronized(this) {
                    if (run !== me) return // halted while the line was opening
                    line = opened
                }
                val buf = ByteArray(f.frameSize * 2048)
                while (opened.isOpen) {
                    val n = stream.read(buf)
                    if (n <= 0) {
                        opened.drain()
                        finished = opened.isOpen
                        break
                    }
                    opened.write(buf, 0, n)
                }
            }
        } catch (_: Exception) {
            // Closed by a pause or seek, or the file stopped reading.
        } finally {
            if (finished) pausedAtMs = position
            l?.close()
            synchronized(this) { if (line === l) line = null }
        }
        if (run === me) main.post {
            if (run !== me) return@post
            run = null
            if (!released) if (finished) onCompleted(this) else onError(this)
        }
    }
}

actual fun audioDurationMs(file: File): Int? = runCatching {
    val format = AudioSystem.getAudioFileFormat(file)
    if (format.frameLength <= 0 || format.format.frameRate <= 0f) null
    else (format.frameLength * 1000L / format.format.frameRate).toLong().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}.getOrNull()
