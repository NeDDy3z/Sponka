package com.xnotes.platform

internal actual fun loadNativeLibrary(name: String): Boolean = runCatching { System.loadLibrary(name) }.isSuccess
