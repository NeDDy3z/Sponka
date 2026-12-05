package com.neddy.nnotes.gl

import android.os.SharedMemory
import android.system.ErrnoException
import com.neddy.nnotes.platform.VersionCodes
import com.neddy.nnotes.platform.sdkInt
import java.nio.ByteBuffer

internal actual fun mapSharedMemory(bytes: Int): ByteBuffer? {
    if (sdkInt < VersionCodes.O_MR1) return null
    return try {
        SharedMemory.create("nnotes-geometry", bytes).use { it.mapReadWrite() }
    } catch (e: ErrnoException) {
        null
    }
}

internal actual fun unmapSharedMemory(buffer: ByteBuffer) {
    if (sdkInt >= VersionCodes.O_MR1) SharedMemory.unmap(buffer)
}
