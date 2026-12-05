package com.neddy.nnotes.platform

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.core.content.ContextCompat
import java.io.File

actual class AudioOut actual constructor(
    context: PlatformContext,
    private val file: File,
    onPrepared: (AudioOut) -> Unit,
    onCompleted: (AudioOut) -> Unit,
    private val onError: (AudioOut) -> Unit,
    private val onInterrupted: () -> Unit,
) {
    private val app = context.applicationContext
    private val main = Handler(mainLooper())
    private val mp = MediaPlayer()
    private var focus: AudioFocusRequest? = null
    private var noisyOn = false

    /** Headphones pulled out: stop talking out loud. */
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: PlatformContext?, intent: Intent?) = onInterrupted()
    }

    init {
        mp.setAudioAttributes(ATTRIBUTES)
        mp.setOnPreparedListener { onPrepared(this) }
        mp.setOnCompletionListener { onCompleted(this) }
        mp.setOnErrorListener { _, _, _ ->
            onError(this)
            true
        }
    }

    actual fun prepare() {
        try {
            mp.setDataSource(app, android.net.Uri.fromFile(file))
            mp.prepareAsync()
        } catch (_: Exception) {
            onError(this)
        }
    }

    actual fun start(speed: Float): Boolean {
        if (!requestFocus()) return false
        mp.start()
        // Set after start: on some versions setting a speed while paused starts playback by itself.
        setSpeed(speed)
        listenForNoisy(true)
        return true
    }

    actual fun pause() {
        runCatching { mp.pause() }
    }

    actual fun quiet() {
        focus?.let { app.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(it) }
        listenForNoisy(false)
    }

    actual fun seekTo(ms: Int, exact: Boolean) {
        runCatching { mp.seekTo(ms.toLong(), if (exact) MediaPlayer.SEEK_CLOSEST else MediaPlayer.SEEK_PREVIOUS_SYNC) }
    }

    actual fun setSpeed(speed: Float) {
        runCatching { mp.playbackParams = mp.playbackParams.setSpeed(speed) }
    }

    actual val position: Int get() = mp.currentPosition

    actual fun release() {
        quiet()
        runCatching { mp.release() }
    }

    private fun requestFocus(): Boolean {
        val am = app.getSystemService(AudioManager::class.java) ?: return true
        val req = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(ATTRIBUTES)
            .setOnAudioFocusChangeListener { change -> if (change < 0) main.post { onInterrupted() } }
            .build()
            .also { focus = it }
        return am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun listenForNoisy(on: Boolean) {
        if (on == noisyOn) return
        noisyOn = on
        if (on) {
            ContextCompat.registerReceiver(app, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            runCatching { app.unregisterReceiver(noisy) }
        }
    }

    private companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}
