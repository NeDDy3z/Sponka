package com.neddy.nnotes.platform

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal actual fun loadNativeLibrary(name: String): Boolean =
    runCatching { System.load(extractNativeLibrary(name).path) }
        .onFailure { System.err.println("Cannot load native library $name: $it") }
        .isSuccess

/**
 * Copies the bundled natives/<os>-<arch>/ library [name] out of the classpath into the cache, under its
 * SHA-256, and returns it. A copy already there is reused only when its bytes still hash the same.
 */
internal fun extractNativeLibrary(name: String): File {
    val file = System.mapLibraryName(name)
    val resource = "/natives/${DesktopPlatform.os}-${DesktopPlatform.arch}/$file"
    val bytes = PdfiumNative::class.java.getResourceAsStream(resource)?.use { it.readBytes() }
        ?: error("$resource is not bundled")
    val sha = sha256(bytes)
    val dir = File(DesktopPlatform.cacheDir, "natives/$sha")
    val out = File(dir, file)
    if (out.isFile && sha256(out.readBytes()) == sha) return out
    dir.mkdirs()
    val tmp = File.createTempFile(file, ".part", dir)
    try {
        tmp.writeBytes(bytes)
        Files.move(tmp.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (e: java.io.IOException) {
        // Windows will not replace a DLL that another instance extracted and loaded meanwhile.
        if (!out.isFile || sha256(out.readBytes()) != sha) throw e
    } finally {
        tmp.delete()
    }
    return out
}

private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
