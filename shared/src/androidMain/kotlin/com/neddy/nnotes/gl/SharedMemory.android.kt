package com.neddy.nnotes.gl

import android.os.Build
import android.os.SharedMemory
import android.system.ErrnoException
import java.nio.ByteBuffer

internal actual fun mapSharedMemory(bytes: Int): ByteBuffer? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
    return try {
        SharedMemory.create("nnotes-geometry", bytes).use { it.mapReadWrite() }
    } catch (e: ErrnoException) {
        null
    }
}

internal actual fun unmapSharedMemory(buffer: ByteBuffer) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) SharedMemory.unmap(buffer)
}
