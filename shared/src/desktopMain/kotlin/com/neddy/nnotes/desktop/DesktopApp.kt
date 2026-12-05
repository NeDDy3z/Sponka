package com.neddy.nnotes.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.neddy.nnotes.EditorScreen
import com.neddy.nnotes.KeepScreenOn
import com.neddy.nnotes.SyncStrip
import com.neddy.nnotes.platform.DesktopPlatform
import com.neddy.nnotes.platform.LocalPlatformContext
import com.neddy.nnotes.platform.Uri
import com.neddy.nnotes.platform.desktopExit
import com.neddy.nnotes.platform.preferences
import com.neddy.nnotes.platform.toDocumentUri
import com.neddy.nnotes.sync.SyncManager
import com.neddy.nnotes.ui.Editor
import com.neddy.nnotes.ui.theme.NnotesTheme
import java.io.File
import kotlinx.coroutines.launch

/** The desktop app: one window on the shared editor, [args] being files to open. */
fun runDesktopApp(args: Array<String>) {
    val files = args.map { File(it).absoluteFile }.filter { it.isFile }
    val instance = SingleInstance(File(DesktopPlatform.dataDir, "instance"))
    if (!instance.claim(files)) return
    application {
        val context = LocalPlatformContext.current
        val ed = remember {
            com.neddy.nnotes.platform.FontCatalog.init(context)
            com.neddy.nnotes.platform.TemplateLibrary.init(context)
            com.neddy.nnotes.ui.AudioPlayback.init(context)
            com.neddy.nnotes.ui.AudioRecording.init(context)
            Editor(context)
        }
        var pending by remember { mutableStateOf<List<Uri>>(files.map { it.toDocumentUri() }) }
        LaunchedEffect(Unit) { instance.listen { more -> pending = pending + more.map { it.toDocumentUri() } } }

        val bounds = remember { context.preferences("window") }
        val state = rememberWindowState(
            size = DpSize(bounds.getInt("w", 1280).dp, bounds.getInt("h", 860).dp),
            position = bounds.getInt("x", Int.MIN_VALUE).let { x -> if (x == Int.MIN_VALUE) WindowPosition.PlatformDefault else WindowPosition(x.dp, bounds.getInt("y", 0).dp) },
            placement = if (bounds.getBoolean("maximized", false)) WindowPlacement.Maximized else WindowPlacement.Floating,
        )
        val scope = rememberCoroutineScope()
        val close: () -> Unit = {
            if (state.placement == WindowPlacement.Floating) {
                bounds.edit()
                    .putInt("w", state.size.width.value.toInt()).putInt("h", state.size.height.value.toInt())
                    .putInt("x", state.position.x.value.toInt()).putInt("y", state.position.y.value.toInt())
                    .putBoolean("maximized", false).apply()
            } else {
                bounds.edit().putBoolean("maximized", state.placement == WindowPlacement.Maximized).apply()
            }
            ed.persist()
            ed.leftApp()
            ed.retire()
            com.neddy.nnotes.ui.AudioPlayback.pause()
            SyncManager.syncOnAppClose(context)
            // The saves the editor began run on this thread, so they are awaited without blocking it.
            scope.launch {
                com.neddy.nnotes.ui.RetiredEditors.inProcess.await()
                instance.release()
                exitApplication()
            }
        }
        desktopExit = close

        Window(onCloseRequest = close, state = state, title = "Sponka") {
            var beforeFullscreen by remember { mutableStateOf(state.placement) }
            LaunchedEffect(ed.fullscreen) {
                if (ed.fullscreen) {
                    if (state.placement != WindowPlacement.Fullscreen) beforeFullscreen = state.placement
                    state.placement = WindowPlacement.Fullscreen
                } else if (state.placement == WindowPlacement.Fullscreen) {
                    state.placement = beforeFullscreen
                }
            }
            KeepScreenOn(ed)
            LaunchedEffect(Unit) { SyncManager.reschedule(context) }
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                ed.restoreSession()
                com.neddy.nnotes.platform.PdfExports.resume()
                ready = true
                SyncManager.syncOnAppOpen(context)
                ed.prewarmBackstage()
            }
            NnotesTheme(ed.palette, ed.cornerStyle) {
                CompositionLocalProvider(
                    com.neddy.nnotes.ui.LocalToolbarLook provides ed.toolbarLook,
                    com.neddy.nnotes.ui.LocalSliderButtons provides ed.sliderButtons,
                    com.neddy.nnotes.ui.glass.LocalGlassLook provides ed.glassLook,
                    // No overlay samples the screen on desktop, so an armed eyedropper would never end.
                    com.neddy.nnotes.ui.LocalEyedropper provides false,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (ready) {
                            EditorScreen(
                                ed,
                                fullscreen = ed.fullscreen,
                                onToggleFullscreen = ed::toggleFullscreen,
                                importUris = pending,
                                onImportConsumed = { pending = emptyList() },
                            )
                            if (ed.onboardingOpen) com.neddy.nnotes.ui.Onboarding(ed)
                        }
                        SyncStrip(ed)
                    }
                }
            }
        }
    }
}
