package com.neddy.nnotes.platform

import java.io.File

/** Reads an attached file's waveform, [com.neddy.nnotes.core.model.AudioData.PEAK_BINS] slices of it. */
expect object AudioPeaks {
    /** Read [file]'s waveform off the main thread and hand it to [done] there; null when it cannot be decoded. */
    fun readLater(file: File, durationMs: Int, done: (ByteArray?) -> Unit)
    fun read(file: File, durationMs: Int): ByteArray?
}

/** Rewraps a recording's AAC frames as an .m4a without decoding them. */
expect object AudioRemux {
    fun toM4a(adts: File, out: File): Boolean
}

/** The file type [AudioRecorder] writes: "aac" frames that get rewrapped as .m4a, or a format kept as it is. */
expect val recordingExt: String

/** The microphone into [file] as AAC frames that each stand alone, so a cut-short recording still plays. */
expect class AudioRecorder(context: PlatformContext, file: File) {
    val file: File

    /** Start, or start again after a stop, appending to [file]. False when the microphone cannot be had. */
    fun start(): Boolean
    fun pause(): Boolean
    fun resume(): Boolean

    /** The input level now, 0 to 1. */
    fun level(): Float
    fun stop()
}

/** What the recording notice shows. */
class RecordingNotice(val title: String, val elapsedMs: Long, val paused: Boolean)

/** Keeps a recording going with the app in the background, and shows its notice with pause and stop. */
expect object RecordingKeepAlive {
    fun start(context: PlatformContext)
    fun stop(context: PlatformContext)
    fun update(context: PlatformContext, state: RecordingNotice)
}

/**
 * One audio file played, holding the system's audio focus while it plays. [onInterrupted] comes
 * when something else takes the audio or headphones are pulled out. Callbacks arrive on the main thread.
 */
expect class AudioOut(
    context: PlatformContext,
    file: File,
    onPrepared: (AudioOut) -> Unit,
    onCompleted: (AudioOut) -> Unit,
    onError: (AudioOut) -> Unit,
    onInterrupted: () -> Unit,
) {
    /** Starts loading; [onPrepared] or [onError] follows. */
    fun prepare()

    /** Plays at [speed]; false when the audio focus was refused. */
    fun start(speed: Float): Boolean
    fun pause()

    /** Gives the audio focus back, as when playback stops. */
    fun quiet()

    /** Jumps to [ms]; [exact] lands on it rather than on the nearest frame. */
    fun seekTo(ms: Int, exact: Boolean)
    fun setSpeed(speed: Float)
    val position: Int
    fun release()
}

/** How long [file] plays, in ms, or null when it holds no audio the platform can read. */
expect fun audioDurationMs(file: java.io.File): Int?
