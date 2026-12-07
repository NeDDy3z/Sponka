package com.neddy.nnotes.platform

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.EnumProgress
import org.cef.CefApp
import org.cef.CefSettings

/** The Chromium the reader shows files in, fetched (~145 MB) into the app's data the first time a file is read. */
object Chromium {
    sealed interface State {
        data object Idle : State
        /** [percent] is 0 to 100, or negative while not known. */
        data class Installing(val percent: Float) : State
        data class Ready(val app: CefApp) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val installDir get() = File(DesktopPlatform.dataDir, "chromium")

    /** The download's size, roughly, as the reader tells it. */
    const val DOWNLOAD_MB = 145

    /** Whether Chromium was fetched before, so starting it needs no download. */
    val installed: Boolean get() = File(installDir, "install.lock").isFile

    /** Shuts Chromium down, as JCEF asks before the app exits. */
    fun stop() { (_state.value as? State.Ready)?.app?.dispose() }

    /** Installs and starts Chromium unless it is already, or on its way; a failed start may be tried again. */
    @Synchronized
    fun start() {
        if (_state.value is State.Installing || _state.value is State.Ready) return
        _state.value = State.Installing(-1f)
        scope.launch {
            _state.value = runCatching {
                val builder = CefAppBuilder()
                builder.setInstallDir(installDir)
                builder.setProgressHandler { step, percent ->
                    if (step == EnumProgress.DOWNLOADING || step == EnumProgress.EXTRACTING) _state.value = State.Installing(percent)
                }
                builder.cefSettings.windowless_rendering_enabled = true
                builder.addJcefArgs("--no-first-run")
                if (DesktopPlatform.os == "linux") builder.addJcefArgs("--ozone-platform=x11")
                builder.cefSettings.log_severity = CefSettings.LogSeverity.LOGSEVERITY_DISABLE
                // Its own profile, not Chromium's default, which another app's Chromium may hold.
                builder.cefSettings.root_cache_path = File(DesktopPlatform.cacheDir, "chromium").path
                State.Ready(builder.build())
            }.getOrElse { State.Failed(it.message ?: it.javaClass.simpleName) }
        }
    }
}
