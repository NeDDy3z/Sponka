package com.neddy.nnotes.platform

import java.io.File

/** The host OS and CPU, named as the bundled natives are: natives/<os>-<arch>/. */
object DesktopPlatform {
    val os: String = System.getProperty("os.name").lowercase().let {
        when {
            it.startsWith("windows") -> "windows"
            it.startsWith("mac") -> "macos"
            else -> "linux"
        }
    }

    val arch: String = when (val a = System.getProperty("os.arch").lowercase()) {
        "amd64", "x86_64" -> "x64"
        "aarch64", "arm64" -> "arm64"
        else -> a
    }

    private val home = File(System.getProperty("user.home"))

    private fun env(name: String): File? = System.getenv(name)?.takeIf { it.isNotBlank() }?.let(::File)

    /** Where the app keeps what it can rebuild: XDG_CACHE_HOME, %LOCALAPPDATA% or ~/Library/Caches. */
    val cacheDir: File by lazy {
        when (os) {
            "windows" -> File(env("LOCALAPPDATA") ?: File(home, "AppData/Local"), "Sponka/cache")
            "macos" -> File(home, "Library/Caches/Sponka")
            else -> File(env("XDG_CACHE_HOME") ?: File(home, ".cache"), "Sponka")
        }
    }
}
