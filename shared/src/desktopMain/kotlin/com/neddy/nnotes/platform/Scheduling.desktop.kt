package com.neddy.nnotes.platform

import java.awt.EventQueue
import javax.swing.Timer

/** The AWT event thread, which Compose for desktop runs on. */
actual class Looper

private val awtLooper = Looper()

actual fun mainLooper(): Looper = awtLooper

actual fun onMainThread(): Boolean = EventQueue.isDispatchThread()

/** Runs work on the AWT event thread; callable from any thread. */
actual class Handler actual constructor(looper: Looper) {
    private val timers = HashMap<Runnable, MutableList<Timer>>()

    actual fun post(r: Runnable): Boolean = postDelayed(r, 0)

    actual fun postDelayed(r: Runnable, delayMillis: Long): Boolean {
        lateinit var timer: Timer
        timer = Timer(delayMillis.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()) {
            val live = synchronized(timers) { timers[r]?.let { it.remove(timer).also { _ -> if (it.isEmpty()) timers.remove(r) } } ?: false }
            if (live) r.run()
        }
        timer.isRepeats = false
        synchronized(timers) { timers.getOrPut(r) { ArrayList(1) }.add(timer) }
        timer.start()
        return true
    }

    actual fun postAtTime(r: Runnable, uptimeMillis: Long): Boolean = postDelayed(r, uptimeMillis - SystemClock.uptimeMillis())

    actual fun removeCallbacks(r: Runnable) {
        synchronized(timers) { timers.remove(r) }?.forEach { it.stop() }
    }
}

actual fun interface FrameCallback {
    actual fun doFrame(frameTimeNanos: Long)
}

/** Calls frame callbacks once each on the next ~60 Hz tick of the AWT event thread. */
// shortcut: a fixed 16 ms timer, not the display's vsync; drive it from the window's frame clock if motion stutters.
actual class Choreographer {
    private val pending = LinkedHashSet<FrameCallback>()
    private val tick = Timer(16) {
        val now = System.nanoTime()
        val due = pending.toList()
        pending.clear()
        due.forEach { it.doFrame(now) }
        if (pending.isEmpty()) (it.source as Timer).stop()
    }.apply { isRepeats = true }

    actual fun postFrameCallback(callback: FrameCallback) {
        pending.add(callback)
        if (!tick.isRunning) tick.start()
    }

    actual fun removeFrameCallback(callback: FrameCallback) {
        pending.remove(callback)
    }
}

private val awtChoreographer by lazy { check(EventQueue.isDispatchThread()); Choreographer() }

actual fun choreographer(): Choreographer = awtChoreographer

actual val sdkInt: Int get() = Int.MAX_VALUE
