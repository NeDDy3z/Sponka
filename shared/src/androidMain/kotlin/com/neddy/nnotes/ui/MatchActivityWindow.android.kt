package com.neddy.nnotes.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.neddy.nnotes.platform.LocalPlatformContext

@Composable
internal actual fun MatchActivityWindow() {
    val view = LocalView.current
    val context = LocalPlatformContext.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (window != null) {
            @Suppress("DEPRECATION")
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            var c: android.content.Context? = context
            while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
            val host = (c as? android.app.Activity)?.window?.decorView
            val barsHidden = host?.let { ViewCompat.getRootWindowInsets(it)?.isVisible(WindowInsetsCompat.Type.statusBars()) == false } ?: false
            if (barsHidden) {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
        }
        onDispose { }
    }
}
