package com.neddy.nnotes.platform

// android.os.Handler, Looper and android.view.Choreographer on Android; the main thread and
// its frame clock on desktop.

expect class Looper

expect fun mainLooper(): Looper

/** Whether the caller runs on the main (UI) thread. */
expect fun onMainThread(): Boolean

expect class Handler(looper: Looper) {
    fun post(r: Runnable): Boolean
    fun postDelayed(r: Runnable, delayMillis: Long): Boolean
    /** Runs [r] at [uptimeMillis] on [SystemClock.uptimeMillis]'s clock. */
    fun postAtTime(r: Runnable, uptimeMillis: Long): Boolean
    fun removeCallbacks(r: Runnable)
}

expect fun interface FrameCallback {
    fun doFrame(frameTimeNanos: Long)
}

expect class Choreographer {
    fun postFrameCallback(callback: FrameCallback)
    fun removeFrameCallback(callback: FrameCallback)
}

/** The calling thread's choreographer, which must be the main thread. */
expect fun choreographer(): Choreographer

/** Build.VERSION.SDK_INT on Android; desktop passes every API level check. */
expect val sdkInt: Int

/** The android.os.Build.VERSION_CODES shared code compares [sdkInt] with. */
object VersionCodes {
    const val O_MR1 = 27
    const val Q = 29
    const val R = 30
    const val S = 31
    const val TIRAMISU = 33
}
