package com.xnotes

import com.xnotes.platform.deviceHasDisplayCutout
import com.xnotes.platform.cacheDir
import com.xnotes.platform.VersionCodes
import com.xnotes.platform.sdkInt
import android.content.Context
import com.xnotes.platform.PlatformContext
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.ComponentActivity
import com.xnotes.platform.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import com.xnotes.platform.LocalPlatformContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.IntentCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.xnotes.canvas.StylusButtonLatch
import com.xnotes.platform.PdfOpenError
import com.xnotes.res.*
import org.jetbrains.compose.resources.StringResource
import com.xnotes.sync.SyncManager
import com.xnotes.ui.CanvasToastPill
import com.xnotes.ui.DialogButton
import com.xnotes.ui.Editor
import com.xnotes.ui.Pencilcase
import com.xnotes.ui.PinchZoomBar
import com.xnotes.ui.ReadingIslands
import com.xnotes.ui.Toolbar
import com.xnotes.ui.ToolbarAround
import com.xnotes.ui.colorTab
import com.xnotes.ui.glass.glassSource
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.importIntoNoteFile
import com.xnotes.ui.importIntoOpenNote
import com.xnotes.ui.insertImagePage
import com.xnotes.ui.keepOnlyTabs
import com.xnotes.ui.moveTab
import com.xnotes.ui.moveTabFirst
import com.xnotes.ui.openTabs
import com.xnotes.ui.pairTabs
import com.xnotes.ui.setPairRatio
import com.xnotes.ui.setTabs
import com.xnotes.ui.swapTabPair
import com.xnotes.ui.tabIndex
import com.xnotes.ui.tabPair
import com.xnotes.ui.tabPairSwapped
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.XnotesTheme
import com.xnotes.ui.theme.toComposeColor
import com.xnotes.ui.unpairTab
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource


/** The standard touch action an old One UI S-Pen-button code stands in for, or -1 for anything else. */
private fun standardPenAction(action: Int): Int = when (action) {
    211 -> MotionEvent.ACTION_DOWN
    212 -> MotionEvent.ACTION_UP
    213 -> MotionEvent.ACTION_MOVE
    else -> -1
}

class EditorActivity : ComponentActivity() {

    // The editor owns the fullscreen state (persisted preference, default depends on the display
    // cutout); this activity just applies it to the window. Fullscreen draws edge to edge and lets
    // the swipe-in transient bars overlay (no resize), non-fullscreen insets under the bars.
    private var editor: Editor? = null
    // Files handed to us by another app ("Open with" / Share); consumed once the editor is ready.
    private var pendingImport by mutableStateOf<List<Uri>>(emptyList())
    // Whether the editor has composed; the first frame, and with it the system splash, waits for it.
    private var launched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.xnotes.platform.FontCatalog.init(this)
        com.xnotes.platform.TemplateLibrary.init(this)
        com.xnotes.ui.AudioPlayback.init(this)
        com.xnotes.ui.AudioRecording.init(this)
        if (Flavor.ocr) com.xnotes.platform.MathOcr.resume(this)
        setTheme(com.xnotes.R.style.Theme_Xnotes) // leave the launch theme behind
        applyFullscreen(!deviceHasDisplayCutout(this)) // provisional; reconciled once the editor loads prefs
        // The intent that started the task comes back whenever Android rebuilds it, from a saved state
        // or from Recents after the process died or the app was updated; it was handled the first time.
        val rebuilt = savedInstanceState != null || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (!rebuilt) pendingImport = importUris(intent)
        // An editor that a destroyed activity left behind may still be saving. This activity's is
        // built once that is done; on a cold start nothing is pending and the content is set at once.
        lifecycleScope.launch {
            com.xnotes.ui.RetiredEditors.inProcess.await()
            compose(rebuilt)
        }
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (launched) content.viewTreeObserver.removeOnPreDrawListener(this)
                return launched
            }
        })
    }

    private fun compose(rebuilt: Boolean) {
        setContent {
            val context = LocalPlatformContext.current
            val ed = remember { Editor(context).also { editor = it } }
            LaunchedEffect(ed.fullscreen) { applyFullscreen(ed.fullscreen) }
            KeepScreenOn(ed)
            // Re-arm the periodic cloud sync to match the saved preferences.
            LaunchedEffect(Unit) { SyncManager.reschedule(context) }
            LaunchedEffect(ed.palette.desk, ed.palette.isDark) { tintSystemBars(ed.palette.desk.toComposeColor().toArgb(), light = !ed.palette.isDark) }
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                ed.restoreSession() // heavy load off-thread; the system splash stays up meanwhile
                com.xnotes.platform.PdfExports.resume() // PDFs the last run left with pages behind, or half copied
                ready = true
                ed.prewarmBackstage() // warm recents/explorer caches so the first backstage open is instant
            }
            XnotesTheme(ed.palette, ed.cornerStyle) {
                CompositionLocalProvider(com.xnotes.ui.LocalToolbarLook provides ed.toolbarLook, com.xnotes.ui.LocalSliderButtons provides ed.sliderButtons, com.xnotes.ui.glass.LocalGlassLook provides ed.glassLook) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (ready) {
                            EditorScreen(
                                ed,
                                fullscreen = ed.fullscreen,
                                onToggleFullscreen = ed::toggleFullscreen,
                                importUris = pendingImport,
                                onImportConsumed = { pendingImport = emptyList() },
                            )
                            SideEffect { launched = true }
                            if (ed.onboardingOpen) com.xnotes.ui.Onboarding(ed)
                        }
                        com.xnotes.ui.EyedropperOverlay()
                        SyncStrip(ed)
                    }
                    Flavor.updatePrompt(ed, ready, rebuilt)
                }
            }
        }
    }

    // Stylus side-button keys (Bluetooth/USI pens report the button only this way) are caught here,
    // before Compose focus routing, so the controller sees both press and release regardless of
    // which view holds focus. Other keys fall through to the normal dispatch.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // The pen writes in whichever pane has the focus, so its button keys go to that pane too.
        if (editor?.active?.onStylusButtonKey(event) == true) return true
        if (editor?.active?.onVolumeKey(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    private val eyedropperTouch by lazy { com.xnotes.ui.EyedropperTouch(window) }
    private val superTouch: (MotionEvent) -> Boolean = { super.dispatchTouchEvent(it) }

    // Older Samsung builds (seen on a Tab S6 Lite, Android 13; gone by Android 15) tag a stylus
    // stroke made with the S-Pen button held with proprietary action codes instead of DOWN/MOVE/UP,
    // so the view tree never opens a touch target and the whole stroke is dropped. Rewrite them
    // here, the last point they are intact, and dispatch normally. A no-op on every other device.
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        StylusButtonLatch.clicks.onTouch(ev) // a side-button press with the pen tip down is a hold, never a click
        val standard = standardPenAction(ev.actionMasked)
        if (standard < 0 || ev.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) {
            return eyedropperTouch.dispatch(ev, superTouch)
        }
        val rewritten = MotionEvent.obtain(ev)
        rewritten.action = standard
        try {
            return eyedropperTouch.dispatch(rewritten, superTouch)
        } finally {
            rewritten.recycle()
        }
    }

    // A file arriving while we're already running: singleTask reuses this instance via onNewIntent.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        importUris(intent).takeIf { it.isNotEmpty() }?.let { pendingImport = it }
    }

    // The files carried by an inbound VIEW ("Open with"), SEND or SEND_MULTIPLE ("Share") intent: PDFs, markdown,
    // and the notes and canvases xnotes shares as octet-stream, which only their names tell apart.
    private fun importUris(intent: Intent?): List<Uri> {
        fun wanted(u: Uri) = intent?.type in IMPORT_TYPES ||
            com.xnotes.core.util.DocumentKind.isDocument(displayNameOf(contentResolver, u).orEmpty())
        return when (intent?.action) {
            // Only the import filters take VIEW, but a task started by another build's filters keeps its intent.
            Intent.ACTION_VIEW -> listOfNotNull(intent.data?.takeIf { (intent.type ?: runCatching { contentResolver.getType(it) }.getOrNull()) in IMPORT_TYPES })
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.takeIf(::wanted))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filter(::wanted)
            else -> emptyList()
        }
    }

    // uiMode is in configChanges, so a system dark/light flip lands here instead of recreating us.
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val night = newConfig.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        editor?.onSystemDarkModeChanged(night == android.content.res.Configuration.UI_MODE_NIGHT_YES)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) StylusButtonLatch.releaseKey() // a held pen key's key-up may not come back to this window
        if (hasFocus && editor?.fullscreen == true) applyFullscreen(true) // re-hide transient bars after they swipe in
    }

    override fun onStart() {
        super.onStart()
        editor?.returnedToApp()
        SyncManager.syncOnAppOpen(this)
    }

    override fun onPause() {
        super.onPause()
        editor?.persist()
    }

    override fun onDestroy() {
        editor?.retire() // the next activity waits for the saves this one began on pause
        super.onDestroy()
    }

    // Playback never goes on with xnotes off screen; a split window that only lost focus is still on it.
    override fun onStop() {
        super.onStop()
        com.xnotes.ui.AudioPlayback.pause()
        // The last moment Android lets a foreground service start, which a PDF's export runs under.
        editor?.leftApp()
        if (!isChangingConfigurations) SyncManager.syncOnAppClose(this)
    }

    @Suppress("DEPRECATION") // RUNNING_* still arrive below Android 14
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // The canvas keeps its rendered pages, so PDFium's pages and glyph caches and the decoded
        // images can go while the UI is hidden; they load again when something new is drawn.
        if (level >= TRIM_MEMORY_UI_HIDDEN || level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL) {
            com.xnotes.platform.PdfiumDocument.trimAll()
            com.xnotes.platform.ImageDecoder.trim()
        }
    }

    /** The status and navigation bars in the theme's desk colour, which Android 15 and later already show behind them. */
    private fun tintSystemBars(color: Int, light: Boolean) {
        @Suppress("DEPRECATION")
        window.statusBarColor = color
        @Suppress("DEPRECATION")
        window.navigationBarColor = color
        WindowInsetsControllerCompat(window, window.decorView).run {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    private fun applyFullscreen(fullscreen: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (fullscreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
