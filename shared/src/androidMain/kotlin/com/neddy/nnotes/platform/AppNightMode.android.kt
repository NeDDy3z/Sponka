package com.neddy.nnotes.platform

import android.os.Build
import android.app.UiModeManager

/** Tells Android 12 and later the app's own light or dark choice, so the next launch screen opens in it. */
actual object AppNightMode {
    private var told: String? = null

    actual fun follow(context: PlatformContext, appearance: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || appearance == told) return
        told = appearance
        val mode = when (appearance) {
            "light" -> UiModeManager.MODE_NIGHT_NO
            "dark", "oled" -> UiModeManager.MODE_NIGHT_YES
            else -> UiModeManager.MODE_NIGHT_AUTO // "system": no override, the device decides
        }
        context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode)
    }
}
