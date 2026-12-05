package com.neddy.nnotes.desktop

import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One running app per user: the first holds a lock in [dir] and listens on a loopback port; a later
 * start hands its file arguments to that port and quits.
 */
class SingleInstance(private val dir: File) {
    private var lock: FileLock? = null
    private var server: ServerSocket? = null

    /** True when this process is the one; otherwise [files] went to the running one. */
    fun claim(files: List<File>): Boolean {
        dir.mkdirs()
        val held = runCatching { RandomAccessFile(File(dir, "lock"), "rw").channel.tryLock() }.getOrNull()
        if (held == null) {
            // The first process may still be starting and not have written its port yet.
            repeat(FORWARD_TRIES) {
                if (runCatching { forward(File(dir, "port").readText().trim().toInt(), files) }.isSuccess) return false
                Thread.sleep(100)
            }
            return false
        }
        lock = held
        server = ServerSocket(0, 8, InetAddress.getLoopbackAddress()).also { File(dir, "port").writeText(it.localPort.toString()) }
        return true
    }

    /** Hands each later start's files to [onFiles] on the caller's thread, until the server closes. */
    suspend fun listen(onFiles: (List<File>) -> Unit) {
        val s = server ?: return
        while (!s.isClosed) {
            val files = withContext(Dispatchers.IO) {
                runCatching { s.accept().use { c -> c.getInputStream().bufferedReader().readLines().map(::File).filter { it.isFile } } }.getOrNull()
            } ?: continue
            onFiles(files)
        }
    }

    fun release() {
        runCatching { server?.close() }
        runCatching { lock?.release() }
    }

    private companion object {
        const val FORWARD_TRIES = 30
    }

    private fun forward(port: Int, files: List<File>) {
        Socket(InetAddress.getLoopbackAddress(), port).use { c ->
            c.getOutputStream().bufferedWriter().use { w -> files.forEach { w.write(it.absolutePath); w.newLine() } }
        }
    }
}
