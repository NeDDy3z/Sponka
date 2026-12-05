package com.neddy.nnotes.platform

actual typealias Looper = android.os.Looper

actual fun mainLooper(): Looper = android.os.Looper.getMainLooper()

actual fun onMainThread(): Boolean = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()

actual typealias Handler = android.os.Handler

actual typealias FrameCallback = android.view.Choreographer.FrameCallback

actual typealias Choreographer = android.view.Choreographer

actual fun choreographer(): Choreographer = android.view.Choreographer.getInstance()

actual val sdkInt: Int get() = android.os.Build.VERSION.SDK_INT
