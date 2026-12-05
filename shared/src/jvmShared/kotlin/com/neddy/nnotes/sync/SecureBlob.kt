package com.neddy.nnotes.sync

import com.neddy.nnotes.platform.PlatformContext

/** One string kept away from plain settings, for credentials. */
expect class SecureBlob(context: PlatformContext, prefsName: String, keyAlias: String, entry: String = "session") {
    fun save(plaintext: String)
    fun load(): String?
    fun clear()
}
