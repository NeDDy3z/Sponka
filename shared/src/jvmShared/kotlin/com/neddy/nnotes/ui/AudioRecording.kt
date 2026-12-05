package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.applicationContext
import com.neddy.nnotes.platform.filesDir
import com.neddy.nnotes.platform.Handler
import com.neddy.nnotes.platform.mainLooper
import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.neddy.nnotes.core.model.AudioData
import com.neddy.nnotes.core.model.AudioItem
import com.neddy.nnotes.platform.AudioFiles
import com.neddy.nnotes.platform.AudioRecorder
import com.neddy.nnotes.platform.AudioRemux
import com.neddy.nnotes.platform.recordingExt
import com.neddy.nnotes.platform.RecordingKeepAlive
import com.neddy.nnotes.platform.RecordingNotice
import com.neddy.nnotes.res.*
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.sqrt

/** What a recording needs from the editor it was started in. */
interface RecordOwner {
    /** A recording id nothing in this editor's document uses yet. */
    fun freshRecordingId(): Int

    /** Place the finished recording where the view is now, as recording [rid], selected; null when nothing can take it. */
    fun placeRecording(audio: AudioData, name: String, rid: Int): AudioItem?

    /** A placed recording's .m4a is ready: [item] plays from [audio] from now on, and the note keeps it. */
    fun recordingMoved(item: AudioItem, audio: AudioData)

    /** Show [text], with [action] as a button on it. */
    fun recordingMessage(text: String, action: Pair<String, () -> Unit>? = null)

    /** Where a placed recording's files live, beside the document's other assets. */
    val recordingDir: File

    /** The document shown here, which a recording started now belongs to. */
    val recordingHome: RecordingHome
}

/** An editor that plays and records: both canvases are. */
interface AudioHost : AudioOwner, RecordOwner

/**
 * The one recording in the app, for one document. Recorded time counts only while it runs, so a
 * pause leaves no gap in the moments ink is given. It carries on with nnotes off screen, under
 * [RecordingService], and with its note closed: it then has no owner until the note is shown again.
 * Stop places it, going back to its note first when that is closed. A note never saved cannot be
 * opened again, so closing that places it too. Only Discard throws it away, and even that can be
 * undone for a few seconds.
 */
object AudioRecording {

    class Session(owner: RecordOwner, val rid: Int, val name: String, val file: File) {
        /** The editor showing the recording's document, or null while none does. */
        var owner by mutableStateOf<RecordOwner?>(owner)
            internal set
        var home by mutableStateOf(owner.recordingHome)
            internal set

        /** Recorded seconds, for the chip; it changes once a second. */
        var seconds by mutableIntStateOf(0)
            internal set
        var paused by mutableStateOf(false)
            internal set

        /** How loud the microphone is now, 0 to 1, for the menu's meter. */
        var level by mutableFloatStateOf(0f)
            internal set

        internal var accumulated = 0L
        internal var runningSince = SystemClock.elapsedRealtime()
        internal var levels = FloatArray(1024)
        internal var levelCount = 0

        /** Recorded time so far, in ms, pauses left out. */
        fun elapsedMs(): Long = accumulated + if (paused) 0L else SystemClock.elapsedRealtime() - runningSince

        internal fun addLevel(l: Float) {
            if (levelCount == levels.size) levels = levels.copyOf(levels.size * 2)
            levels[levelCount++] = l
        }
    }

    var session by mutableStateOf<Session?>(null)
        private set

    /** The note to go back to, for a recording stopped while it was closed or a tap on its notification; the screen opens it and clears this. */
    var returnTo by mutableStateOf<RecordingHome?>(null)

    /** What a recording without an owner has to say; the screen shows it and clears this. */
    var message by mutableStateOf<String?>(null)

    private const val TICK_MS = 50L

    /** Below this much free space a recording stops and is placed. */
    private const val MIN_FREE_BYTES = 100L shl 20

    /** How long a discarded recording can still be had back. */
    private const val UNDO_MS = 15_000L

    /** A recording left behind whose note never opened again is let go after this long. */
    private const val KEEP_LEFT_MS = 30L * 24 * 60 * 60 * 1000

    private var app: PlatformContext? = null
    private var recorder: AudioRecorder? = null
    private val main = Handler(mainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "audio-remux") }
    private var ticks = 0
    private var discarded: Session? = null
    private val forget = Runnable { dropDiscarded() }

    private val screens = RecordingScreens<RecordOwner> { it.recordingHome }

    private val tick = object : Runnable {
        override fun run() {
            val s = session ?: return
            if (s.paused) return
            val l = recorder?.level() ?: 0f
            s.level = l
            s.addLevel(l)
            val sec = (s.elapsedMs() / 1000).toInt()
            if (sec != s.seconds) {
                s.seconds = sec
                followHome()
            }
            if (++ticks % 100 == 0 && lowOnSpace()) {
                stop()
                s.owner.recordingMessage(app?.let { str(Res.string.err_storage_low) } ?: return)
                return
            }
            main.postDelayed(this, TICK_MS)
        }
    }

    fun init(context: PlatformContext) {
        app = context.applicationContext
        val cutoff = System.currentTimeMillis() - KEEP_LEFT_MS
        val files = dir(context).listFiles().orEmpty().associateBy { it.name }
        val live = listOfNotNull(session, discarded).mapTo(HashSet()) { it.file.nameWithoutExtension }
        for (name in RecordingHome.expired(files.mapValues { it.value.lastModified() }, live, cutoff)) files[name]?.delete()
    }

    /** Where recordings in progress are written; nothing else lives there. */
    fun dir(context: PlatformContext): File = File(context.filesDir, "recordings").apply { mkdirs() }

    /** Start recording for [owner]. False, with a message, when the microphone cannot be had. */
    fun start(owner: RecordOwner): Boolean {
        if (session != null) return false
        val ctx = app ?: return false
        AudioPlayback.close()
        dropDiscarded()
        val now = System.currentTimeMillis()
        val file = File(dir(ctx), "rec-$now.$recordingExt")
        val r = AudioRecorder(ctx, file)
        if (!r.start()) {
            file.delete()
            owner.recordingMessage(str(Res.string.err_record_failed))
            return false
        }
        recorder = r
        val s = Session(owner, owner.freshRecordingId(), defaultName(ctx, now), file)
        session = s
        screens.show(owner)
        writeSidecar(s.file, s.home.key, s.rid, s.name)
        ticks = 0
        RecordingKeepAlive.start(ctx)
        main.removeCallbacks(tick)
        main.post(tick)
        return true
    }

    fun pause() {
        val s = session ?: return
        if (s.paused) return
        recorder?.pause()
        s.accumulated = s.elapsedMs()
        s.paused = true
        s.level = 0f
        main.removeCallbacks(tick)
        notifyChange()
    }

    fun resume() {
        val s = session ?: return
        if (!s.paused) return
        val r = recorder ?: AudioRecorder(app ?: return, s.file).also { recorder = it }
        if (!r.resume()) {
            s.owner.recordingMessage(app?.let { str(Res.string.err_record_failed) } ?: return)
            return
        }
        s.runningSince = SystemClock.elapsedRealtime()
        s.paused = false
        main.removeCallbacks(tick)
        main.post(tick)
        notifyChange()
    }

    fun toggle() {
        if (session?.paused == true) resume() else pause()
    }

    /** Stop and place the recording where its editor's view is now, or have its note opened, which [recover]s it. */
    fun stop() {
        val s = end() ?: return
        val owner = s.owner
        if (owner != null) place(s, owner) else returnTo = s.home
    }

    /** Have the recording's note opened, for a tap on the notification. */
    fun showNote() {
        returnTo = session?.home ?: return
    }

    /** Whether the document of [home] is on screen. */
    fun isShown(home: RecordingHome): Boolean = screens.showing(home.key) != null

    /** Whether a recording, running or left behind, belongs to the document of [key]. */
    fun waitsFor(key: String): Boolean = app?.let { ctx -> sidecars(ctx).any { (_, o) -> o.optString("key") == key } } == true

    /**
     * [owner] shows the document going by [keys] from now on: a recording of it, running or just
     * discarded, is [owner]'s again at once, so no ink goes unstamped. One left behind waits for
     * [recover]. [shown] is false for a document read but not on screen.
     */
    fun opened(owner: RecordOwner, keys: List<String>, shown: Boolean = true) {
        screens.opened(owner, keys, shown)
        if (!shown) return
        for (s in listOfNotNull(session, discarded)) if (s.home.boundTo(keys, s.owner)) s.owner = owner
    }

    /**
     * [owner]'s document goes off screen, and the editor is about to hold another. Its recording
     * goes on without an owner; one of a note that was never saved is placed now instead, unless
     * [owner] itself is [gone] with it.
     */
    fun leave(owner: RecordOwner, gone: Boolean = false) {
        screens.left(owner)
        discarded?.takeIf { it.owner === owner }?.let {
            setHome(it, it.home.follow(owner.recordingHome))
            it.owner = null
            if (!it.home.outlivesScreen) dropDiscarded()
        }
        val s = session?.takeIf { it.owner === owner } ?: return
        followHome()
        if (s.home.outlivesScreen || gone) s.owner = screens.showing(s.home.key) else stop()
    }

    /** Take up what the recorded document is called now: it may have been saved, renamed or forked since. */
    fun followHome() {
        val s = session ?: return
        setHome(s, s.home.follow(s.owner?.recordingHome ?: return))
    }

    /**
     * A document or folder went [from] one document key [to] another, now titled [newTitle] if that
     * changed: its recordings go with it. [uriOf] opens a document by its new key. Any thread.
     */
    fun documentMoved(from: String, to: String, newTitle: String?, uriOf: (String) -> String?) {
        val follow = Runnable {
            returnTo = returnTo?.let { it.moved(from, to, newTitle, uriOf) ?: it }
            for (s in listOfNotNull(session, discarded)) s.home.moved(from, to, newTitle, uriOf)?.let { setHome(s, it) }
            for ((_, o) in sidecars(app ?: return@Runnable)) {
                val key = RecordingHome.movedKey(o.optString("key"), from, to) ?: continue
                writeSidecar(File(dir(app ?: return@Runnable), o.optString("file")), key, o.optInt("rid", 0), o.optString("name"))
            }
        }
        if (Looper.myLooper() == main.looper) follow.run() else main.post(follow)
    }

    private fun setHome(s: Session, home: RecordingHome) {
        val rekeyed = home.key != s.home.key
        val renamed = home.title != s.home.title
        if (home != s.home) s.home = home
        if (renamed && s === session) notifyChange()
        // A discarded recording has no sidecar until Undo.
        if (rekeyed && s === session) writeSidecar(s.file, home.key, s.rid, s.name)
    }

    private fun tell(owner: RecordOwner?, text: String) {
        if (owner != null) owner.recordingMessage(text) else message = text
    }

    /** Throw the recording away, though Undo on the message brings it back, paused, for a few seconds. */
    fun discard() {
        val s = end() ?: return
        dropDiscarded()
        // Not found again after a crash: it was thrown away, the file only waits for Undo.
        sidecarOf(s.file).delete()
        discarded = s
        main.postDelayed(forget, UNDO_MS)
        val ctx = app ?: return
        s.owner.recordingMessage(str(Res.string.recording_discarded), str(Res.string.undo) to { restore() })
    }

    /** The app is being closed under the recording: close the file as it stands, for the next open of its note. */
    fun abandon() {
        end()
    }

    /** The moment an item [owner] adds now is given: while it records there and is not paused. */
    fun markFor(owner: RecordOwner): com.neddy.nnotes.core.model.SyncMark? {
        val s = session ?: return null
        if (s.owner !== owner || s.paused) return null
        return com.neddy.nnotes.core.model.SyncMark(s.rid, s.elapsedMs().coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    /** Give [items], just added by [owner], the moment of the recording running there; a pill never syncs. */
    fun stamp(owner: RecordOwner, items: List<com.neddy.nnotes.core.model.CanvasItem>) {
        if (items.isEmpty()) return
        val mark = markFor(owner) ?: return
        for (item in items) if (item !is AudioItem && item.sync == null) item.sync = mark
    }

    /** What the notification shows, or null with nothing recording. */
    fun notice(): RecordingNotice? {
        val s = session ?: return null
        return RecordingNotice(s.owner.recordingTitle, s.elapsedMs(), s.paused)
    }

    private fun restore() {
        val s = discarded ?: return
        main.removeCallbacks(forget)
        discarded = null
        if (session != null) return dropFile(s)
        val ctx = app ?: return
        recorder = null
        s.paused = true
        session = s
        writeSidecar(s, s.owner.recordingKey)
        RecordingKeepAlive.start(ctx)
    }

    /** Close the recorder and the session, leaving the file whole. */
    private fun end(): Session? {
        val s = session ?: return null
        followHome()
        main.removeCallbacks(tick)
        if (!s.paused) s.accumulated = s.elapsedMs()
        s.paused = true
        recorder?.stop()
        recorder = null
        session = null
        app?.let { RecordingKeepAlive.stop(it) }
        return s
    }

    private fun place(s: Session, owner: RecordOwner) {
        val duration = s.accumulated.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        if (!s.file.exists() || s.file.length() == 0L || duration <= 0) return dropFile(s)
        val adts = moveOut(s.file, owner.recordingDir) ?: return
        sidecarOf(s.file).delete()
        val item = s.owner.placeRecording(AudioData(adts, recordingExt, duration, peaksOf(s)), s.name, s.rid) ?: return
        if (recordingExt == "aac") toM4a(s.owner, item, adts)
    }

    /** Moved beside the note's other assets, so the recordings folder only ever holds ones in progress. */
    private fun moveOut(file: File, dir: File): File? {
        val adts = runCatching { File.createTempFile("aud", ".$recordingExt", dir) }.getOrNull() ?: return null
        if (!file.renameTo(adts)) {
            if (runCatching { file.copyTo(adts, overwrite = true) }.isFailure) {
                adts.delete()
                return null
            }
            file.delete()
        }
        return adts
    }

    /** Copy [adts] into an .m4a off the main thread, and hand it to [item] if it still plays from [adts]. */
    private fun toM4a(owner: RecordOwner, item: AudioItem, adts: File) {
        worker.execute {
            val m4a = File.createTempFile("aud", null, adts.parentFile)
            val ok = AudioRemux.toM4a(adts, m4a)
            val exact = if (ok) AudioFiles.durationOf(m4a) else null
            main.post {
                // The .aac left behind goes with the launch purge.
                if (!ok || exact == null || item.audio.file !== adts) {
                    m4a.delete()
                    return@post
                }
                owner.recordingMoved(item, AudioData(m4a, "m4a", exact, item.audio.peaks))
            }
        }
    }

    /**
     * Place what a crash, a swipe or a Stop with its note closed left for the document [owner] [opened],
     * as if Stop had been pressed when it ended: where the view is, with the ink written during it still
     * tied to it. A recording still going is never touched, and one whose document is left before it is
     * read stays for the next time.
     */
    fun recover(owner: RecordOwner) {
        val ctx = app ?: return
        val keys = screens.takeKeys(owner) ?: return
        val dir = dir(ctx)
        for ((side, o) in sidecars(ctx)) {
            if (o.optString("key") !in keys) continue
            val file = File(dir, o.optString("file"))
            if (file == session?.file) continue
            if (!file.exists() || file.length() == 0L) {
                side.delete()
                file.delete()
                continue
            }
            val rid = o.optInt("rid", 0)
            val name = o.optString("name").ifBlank { str(Res.string.recording) }
            val adts = moveOut(file, owner.recordingDir) ?: continue
            worker.execute {
                val duration = AudioFiles.durationOf(file)
                main.post {
                    if (duration == null || duration <= 0) {
                        adts.delete()
                        return@post
                    }
                    val audio = AudioData(adts, recordingExt, duration, ByteArray(0))
                    val item = owner.placeRecording(audio, name, rid) ?: return@post
                    com.neddy.nnotes.platform.AudioPeaks.readLater(adts, duration) { peaks ->
                        main.post {
                            if (item.audio.file === adts || item.audio.peaks.isEmpty()) {
                                owner.recordingMoved(item, item.audio.withPeaks(peaks ?: ByteArray(AudioData.PEAK_BINS) { 40 }))
                            }
                        }
                    }
                    if (recordingExt == "aac") toM4a(owner, item, adts)
                }
            }
        }
    }

    private fun placeLeft(owner: RecordOwner, file: File, side: File, name: String, rid: Int, duration: Int) {
        val adts = moveOut(file, owner.recordingDir) ?: return
        side.delete()
        val item = owner.placeRecording(AudioData(adts, "aac", duration, ByteArray(0)), name, rid) ?: return
        com.neddy.nnotes.platform.AudioPeaks.readLater(adts, duration) { peaks ->
            main.post {
                if (item.audio.file === adts || item.audio.peaks.isEmpty()) {
                    owner.recordingMoved(item, item.audio.withPeaks(peaks ?: ByteArray(AudioData.PEAK_BINS) { 40 }))
                }
            }
        }
        toM4a(owner, item, adts)
    }

    /** Every sidecar in the recordings folder with what it says; one that cannot be read is deleted. */
    private fun sidecars(context: Context): List<Pair<File, org.json.JSONObject>> =
        dir(context).listFiles { f -> f.name.endsWith(SIDECAR) }.orEmpty().mapNotNull { side ->
            val o = runCatching { org.json.JSONObject(side.readText()) }.getOrNull()
            if (o == null) side.delete()
            o?.let { side to it }
        }

    private const val SIDECAR = ".json"

    private fun sidecarOf(file: File) = File(file.parentFile, file.nameWithoutExtension + SIDECAR)

    /** What finds the recording in [file] again without its session: its note, its id, its name. Replaced whole, so it is never half written. */
    private fun writeSidecar(file: File, key: String, rid: Int, name: String) {
        val o = org.json.JSONObject()
            .put("key", key)
            .put("file", file.name)
            .put("rid", rid)
            .put("name", name)
        val side = sidecarOf(file)
        val temp = File(side.path + ".tmp")
        runCatching {
            temp.writeText(o.toString())
            temp.renameTo(side)
        }
    }

    private fun peaksOf(s: Session): ByteArray {
        val n = s.levelCount
        if (n == 0) return ByteArray(AudioData.PEAK_BINS)
        val top = (0 until n).maxOf { s.levels[it] }
        val shaped = FloatArray(n) { if (top > 0f) sqrt(s.levels[it] / top) else 0f }
        return AudioData.peaksOf(shaped, n)
    }

    private fun dropDiscarded() {
        main.removeCallbacks(forget)
        discarded?.let { dropFile(it) }
        discarded = null
    }

    private fun dropFile(s: Session) {
        s.file.delete()
        sidecarOf(s.file).delete()
    }

    private fun notifyChange() {
        val ctx = app ?: return
        notice()?.let { RecordingKeepAlive.update(ctx, it) }
    }

    private fun lowOnSpace(): Boolean = runCatching {
        (app ?: return false).filesDir.usableSpace < MIN_FREE_BYTES
    }.getOrDefault(false)

    private fun defaultName(context: PlatformContext, at: Long): String {
        return com.neddy.nnotes.platform.formatDateSkeleton("dMMMjjmm", at)
            .ifBlank { str(Res.string.recording) }
    }
}
