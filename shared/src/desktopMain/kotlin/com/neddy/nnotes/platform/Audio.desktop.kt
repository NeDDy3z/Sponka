package com.neddy.nnotes.platform

import java.io.File

// shortcut: no audio decoding or recording on desktop yet; attachments show without a waveform and the mic button fails softly.
actual object AudioPeaks {
    actual fun readLater(file: File, durationMs: Int, done: (ByteArray?) -> Unit) = done(null)
    actual fun read(file: File, durationMs: Int): ByteArray? = null
}

actual object AudioRemux {
    actual fun toM4a(adts: File, out: File): Boolean = false
}

actual class AudioRecorder actual constructor(context: PlatformContext, actual val file: File) {
    actual fun start(): Boolean = false
    actual fun pause(): Boolean = false
    actual fun resume(): Boolean = false
    actual fun level(): Float = 0f
    actual fun stop() {}
}

actual object RecordingKeepAlive {
    actual fun start(context: PlatformContext) {}
    actual fun stop(context: PlatformContext) {}
    actual fun update(context: PlatformContext, state: RecordingNotice) {}
}

// shortcut: no AAC decoder on the JVM, so recordings do not play on desktop yet; the pill reports it cannot play.
actual class AudioOut actual constructor(
    context: PlatformContext,
    file: File,
    onPrepared: (AudioOut) -> Unit,
    onCompleted: (AudioOut) -> Unit,
    private val onError: (AudioOut) -> Unit,
    onInterrupted: () -> Unit,
) {
    private var released = false

    actual fun prepare() {
        Handler(mainLooper()).post { if (!released) onError(this) }
    }

    actual fun start(speed: Float): Boolean = false
    actual fun pause() {}
    actual fun quiet() {}
    actual fun seekTo(ms: Int, exact: Boolean) {}
    actual fun setSpeed(speed: Float) {}
    actual val position: Int get() = 0

    actual fun release() {
        released = true
    }
}

actual fun audioDurationMs(file: File): Int? = runCatching {
    val format = javax.sound.sampled.AudioSystem.getAudioFileFormat(file)
    if (format.frameLength <= 0 || format.format.frameRate <= 0f) null
    else (format.frameLength * 1000L / format.format.frameRate).toLong().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}.getOrNull()
