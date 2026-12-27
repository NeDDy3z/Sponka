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
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.kdroid.composetray.tray.api.Tray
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
import com.neddy.nnotes.res.*
import com.neddy.nnotes.sync.SyncManager
import com.neddy.nnotes.sync.gdrive.GoogleDriveDesktop
import com.neddy.nnotes.sync.gdrive.GoogleDriveDesktopSignIn
import com.neddy.nnotes.ui.Editor
import com.neddy.nnotes.ui.theme.NnotesTheme
import java.io.File
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The desktop app: one window on the shared editor, [args] being files to open. */
fun runDesktopApp(args: Array<String>) {
    val files = args.map { File(it).absoluteFile }.filter { it.isFile }
    val instance = SingleInstance(File(DesktopPlatform.dataDir, "instance"))
    if (!instance.claim(files)) return
    com.neddy.nnotes.Flavor.desktop = true
    com.neddy.nnotes.platform.AppLanguage.apply(com.neddy.nnotes.platform.DesktopContext)
    com.neddy.nnotes.Flavor.systemSection = { DesktopSystem.Section() }
    DesktopSystem.trackAlt()
    // Maths only: text recognition is ML Kit, which has no desktop build.
    com.neddy.nnotes.Flavor.ocr = com.neddy.nnotes.platform.MathOcr.supported
    val clientId = System.getProperty("sponka.gdrive.clientId").orEmpty()
    val clientSecret = System.getProperty("sponka.gdrive.clientSecret").orEmpty()
    // Builds without a Google OAuth client leave Google Drive out, as F-Droid does.
    if (clientId.isNotBlank() && clientSecret.isNotBlank()) {
        val drive = GoogleDriveDesktop(clientId, clientSecret)
        com.neddy.nnotes.Flavor.cloudServices = listOf(drive)
        com.neddy.nnotes.Flavor.signIn = { service, onBack, onSignedIn -> if (service === drive) GoogleDriveDesktopSignIn(drive, onBack, onSignedIn) }
    }
    application {
        val context = LocalPlatformContext.current
        val ed = remember {
            com.neddy.nnotes.platform.FontCatalog.init(context)
            com.neddy.nnotes.platform.TemplateLibrary.init(context)
            com.neddy.nnotes.ui.AudioPlayback.init(context)
            com.neddy.nnotes.ui.AudioRecording.init(context)
            if (com.neddy.nnotes.Flavor.ocr) com.neddy.nnotes.platform.MathOcr.resume(context)
            Editor(context)
        }
        var pending by remember { mutableStateOf<List<Uri>>(files.map { it.toDocumentUri() }) }
        var shown by remember { mutableStateOf(!(BACKGROUND_ARG in args && DesktopSystem.closeToTray(context))) }
        var raise by remember { mutableStateOf(0) }

        val bounds = remember { context.preferences("window") }
        val state = rememberWindowState(
            size = DpSize(bounds.getInt("w", 1280).dp, bounds.getInt("h", 860).dp),
            position = bounds.getInt("x", Int.MIN_VALUE).let { x -> if (x == Int.MIN_VALUE) WindowPosition.PlatformDefault else WindowPosition(x.dp, bounds.getInt("y", 0).dp) },
            placement = if (bounds.getBoolean("maximized", false)) WindowPlacement.Maximized else WindowPlacement.Floating,
        )
        val scope = rememberCoroutineScope()
        val saveBounds = {
            if (state.placement == WindowPlacement.Floating) {
                bounds.edit()
                    .putInt("w", state.size.width.value.toInt()).putInt("h", state.size.height.value.toInt())
                    .putInt("x", state.position.x.value.toInt()).putInt("y", state.position.y.value.toInt())
                    .putBoolean("maximized", false).apply()
            } else {
                bounds.edit().putBoolean("maximized", state.placement == WindowPlacement.Maximized).apply()
            }
        }
        // Hidden in the tray the app goes on as Android's does in the background: saved, and syncing.
        val hide: () -> Unit = {
            saveBounds()
            ed.persist()
            com.neddy.nnotes.ui.AudioPlayback.pause()
            ed.leftApp()
            SyncManager.syncOnAppClose(context)
            shown = false
        }
        val show: () -> Unit = {
            if (!shown) {
                shown = true
                ed.returnedToApp()
                SyncManager.syncOnAppOpen(context)
            }
            raise++
        }
        val quit: () -> Unit = {
            if (shown) saveBounds()
            ed.persist()
            ed.leftApp()
            ed.retire()
            com.neddy.nnotes.ui.AudioPlayback.pause()
            // Quitting ends syncing too: a close sync would only start to be cut off by the exit.
            // The saves the editor began run on this thread, so they are awaited without blocking it.
            scope.launch {
                com.neddy.nnotes.ui.RetiredEditors.inProcess.await()
                instance.release()
                com.neddy.nnotes.platform.Chromium.stop()
                exitApplication()
            }
        }
        val close = { if (DesktopSystem.closeToTray(context) && !(DesktopSystem.altDown && DesktopSystem.quitOnAltF4(context))) hide() else quit() }
        desktopExit = close
        LaunchedEffect(Unit) {
            instance.listen { more ->
                pending = pending + more.map { it.toDocumentUri() }
                show()
            }
        }
        if (DesktopSystem.trayAvailable) {
            val icon = remember {
                val bytes = DesktopSystem::class.java.getResourceAsStream("/sponka-tray.png")!!.use { it.readBytes() }
                BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap())
            }
            val openLabel = stringResource(Res.string.systray_open)
            val quitLabel = stringResource(Res.string.systray_quit)
            // Linux calls these on the tray's own thread; the editor and window belong to the UI thread.
            Tray(icon = icon, tooltip = "Sponka", primaryAction = { scope.launch { show() } }) {
                Item(openLabel) { scope.launch { show() } }
                Item(quitLabel) { scope.launch { quit() } }
            }
        }

        Window(onCloseRequest = close, state = state, visible = shown, title = "Sponka") {
            LaunchedEffect(Unit) {
                val scale = window.graphicsConfiguration.defaultTransform.scaleX
                window.minimumSize = java.awt.Dimension((640 * scale).toInt(), (480 * scale).toInt())
                // shortcut: the theme follows the system when the window gains focus, not the moment it flips; listen to the portal's SettingChanged if that matters.
                window.addWindowFocusListener(object : java.awt.event.WindowAdapter() {
                    override fun windowGainedFocus(e: java.awt.event.WindowEvent) {
                        scope.launch {
                            ed.onSystemDarkModeChanged(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.neddy.nnotes.platform.systemInDarkMode(context) })
                        }
                    }
                })
            }
            LaunchedEffect(raise) {
                if (raise == 0) return@LaunchedEffect
                state.isMinimized = false
                window.toFront()
                window.requestFocus()
            }
            var beforeFullscreen by remember { mutableStateOf(state.placement) }
            LaunchedEffect(ed.fullscreen) {
                if (ed.fullscreen) {
                    if (state.placement != WindowPlacement.Fullscreen) beforeFullscreen = state.placement
                    state.placement = WindowPlacement.Fullscreen
                } else if (state.placement == WindowPlacement.Fullscreen) {
                    state.placement = beforeFullscreen
                }
            }
            KeepScreenOn(ed, remember { mutableStateOf(0L) })
            LaunchedEffect(Unit) { SyncManager.reschedule(context) }
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                ed.restoreSession()
                if (ed.preferences.startsOn == "home") ed.leaveRestoredCanvas()
                com.neddy.nnotes.platform.PdfExports.resume()
                ready = true
                SyncManager.syncOnAppOpen(context)
                ed.prewarmBackstage()
            }
            // A new app language changes this static local, which recomposes everything (state kept), so every string is read again.
            CompositionLocalProvider(LocalAppLanguage provides com.neddy.nnotes.platform.AppLanguage.version) { NnotesTheme(ed.palette, ed.cornerStyle) {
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
                                openLastNote = ed.preferences.startsOn == "note",
                            )
                            if (ed.onboardingOpen) com.neddy.nnotes.ui.Onboarding(ed)
                        }
                        SyncStrip(ed)
                    }
                }
            } }
        }
    }
}

private val LocalAppLanguage = androidx.compose.runtime.staticCompositionLocalOf { 0 }
