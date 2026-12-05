package com.neddy.nnotes.platform

internal actual fun loadNativeLibrary(name: String): Boolean = runCatching { System.loadLibrary(name) }.isSuccess
