package com.neddy.nnotes.platform

import java.awt.EventQueue
import javax.swing.Timer

/** The AWT event thread, which Compose for desktop runs on. */
actual class Looper

private val awtLooper = Looper()

actual fun mainLooper(): Looper = awtLooper

/** Runs work on the AWT event thread; call it from that thread. */
actual class Handler actual constructor(looper: Looper) {
    private val timers = HashMap<Runnable, MutableList<Timer>>()

    actual fun post(r: Runnable): Boolean = postDelayed(r, 0)

    actual fun postDelayed(r: Runnable, delayMillis: Long): Boolean {
        lateinit var timer: Timer
        timer = Timer(delayMillis.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()) {
            timers[r]?.let { it.remove(timer); if (it.isEmpty()) timers.remove(r) }
            r.run()
        }
        timer.isRepeats = false
        timers.getOrPut(r) { ArrayList(1) }.add(timer)
        timer.start()
        return true
    }

    actual fun removeCallbacks(r: Runnable) {
        timers.remove(r)?.forEach { it.stop() }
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
