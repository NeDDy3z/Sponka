package com.neddy.nnotes.gl

import java.nio.ByteBuffer

// A direct buffer already lives outside the JVM heap.
internal actual fun mapSharedMemory(bytes: Int): ByteBuffer? = null

internal actual fun unmapSharedMemory(buffer: ByteBuffer) = Unit
