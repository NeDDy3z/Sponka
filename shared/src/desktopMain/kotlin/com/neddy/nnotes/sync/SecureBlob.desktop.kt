package com.neddy.nnotes.sync

import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.filesDir
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

// shortcut: a file only the user can read, not the OS keyring; move to libsecret / DPAPI when credentials need more.
actual class SecureBlob actual constructor(context: PlatformContext, prefsName: String, keyAlias: String, entry: String) {
    private val file = File(context.filesDir, "secure/$prefsName-$entry")

    actual fun save(plaintext: String) {
        file.parentFile.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText("")
        runCatching { Files.setPosixFilePermissions(tmp.toPath(), PosixFilePermissions.fromString("rw-------")) }
        tmp.writeText(plaintext)
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    actual fun load(): String? = runCatching { file.readText() }.getOrNull()

    actual fun clear() {
        file.delete()
    }
}
