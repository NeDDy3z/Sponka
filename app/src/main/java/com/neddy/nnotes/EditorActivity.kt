package com.neddy.nnotes

import com.neddy.nnotes.ui.glass.glassSource
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.focusable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.IntentCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.neddy.nnotes.R
import com.neddy.nnotes.platform.PdfOpenError
import com.neddy.nnotes.sync.SyncManager
import com.neddy.nnotes.ui.CanvasToastPill
import com.neddy.nnotes.ui.PillSnackbar
import com.neddy.nnotes.canvas.StylusButtonLatch
import com.neddy.nnotes.ui.DialogButton
import com.neddy.nnotes.ui.Editor
import com.neddy.nnotes.ui.importIntoNoteFile
import com.neddy.nnotes.ui.importIntoOpenNote
import com.neddy.nnotes.ui.insertImagePage
import com.neddy.nnotes.ui.colorTab
import com.neddy.nnotes.ui.keepOnlyTabs
import com.neddy.nnotes.ui.pinTab
import com.neddy.nnotes.ui.dropPreviews
import com.neddy.nnotes.ui.moveTab
import com.neddy.nnotes.ui.moveTabFirst
import com.neddy.nnotes.ui.openTabs
import com.neddy.nnotes.ui.setTabs
import com.neddy.nnotes.ui.tabIndex
import com.neddy.nnotes.ui.pairTabs
import com.neddy.nnotes.ui.setPairRatio
import com.neddy.nnotes.ui.swapTabPair
import com.neddy.nnotes.ui.tabPair
import com.neddy.nnotes.ui.tabPairSwapped
import com.neddy.nnotes.ui.unpairTab
import com.neddy.nnotes.ui.Toolbar
import com.neddy.nnotes.ui.ReadingIslands
import com.neddy.nnotes.ui.ToolbarAround
import com.neddy.nnotes.ui.PinchZoomBar
import com.neddy.nnotes.ui.RecordingBar
import com.neddy.nnotes.ui.TimersBar
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.Pencilcase
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.NnotesTheme
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How long the maths waits for the font bytes it measures with before going without. */
private const val MATH_FONT_WAIT_MS = 1500L

/** Whether the display has a camera cutout (notch/hole-punch). False below API 29, which has no
 *  cutout API; such devices fall back to fullscreen by default. Also false for a context with no
 *  display of its own, which cannot answer the question. */
internal fun deviceHasDisplayCutout(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val display = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.display
        else @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
    }.getOrNull()
    return display?.cutout != null
}

/** The whole screen's shorter side in dp, the same in any orientation, window or split; 0 if unknown. */
internal fun deviceShortSideDp(context: Context): Double {
    val metrics = runCatching {
        DisplayMetrics().also {
            @Suppress("DEPRECATION")
            context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
        }
    }.getOrNull() ?: return 0.0
    return minOf(metrics.widthPixels, metrics.heightPixels) / metrics.density.toDouble()
}

/** The standard touch action an old One UI S-Pen-button code stands in for, or -1 for anything else. */
private fun standardPenAction(action: Int): Int = when (action) {
    211 -> MotionEvent.ACTION_DOWN
    212 -> MotionEvent.ACTION_UP
    213 -> MotionEvent.ACTION_MOVE
    else -> -1
}

/** Whether this process has shown the app before: a rebuilt activity is a start only in a new process. */
private var startedInProcess = false

class EditorActivity : ComponentActivity() {

    // The editor owns the fullscreen state (persisted preference, default depends on the display
    // cutout); this activity just applies it to the window. Fullscreen draws edge to edge and lets
    // the swipe-in transient bars overlay (no resize), non-fullscreen insets under the bars.
    private var editor: Editor? = null
    // Files handed to us by another app ("Open with" / Share); consumed once the editor is ready.
    private var pendingImport by mutableStateOf<List<Uri>>(emptyList())
    // Pictures or a text shared to us, waiting for the note and page they go on.
    private var pendingShare by mutableStateOf<com.neddy.nnotes.ui.SharedContent?>(null)
    // A file opened from another app ("Open with"), shown as a preview until it is saved.
    private var pendingPreview by mutableStateOf<Uri?>(null)
    // Whether the editor has composed; the first frame, and with it the system splash, waits for it.
    private var launched = false

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        com.neddy.nnotes.ui.AppLanguage.applyTo(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.neddy.nnotes.platform.FontCatalog.init(this)
        com.neddy.nnotes.platform.TemplateLibrary.init(this)
        com.neddy.nnotes.ui.AudioPlayback.init(this)
        com.neddy.nnotes.ui.AudioRecording.init(this)
        if (BuildConfig.OCR) com.neddy.nnotes.platform.MathOcr.resume(this)
        setTheme(com.neddy.nnotes.R.style.Theme_Nnotes) // leave the launch theme behind
        applyFullscreen(!deviceHasDisplayCutout(this)) // provisional; reconciled once the editor loads prefs
        // The intent that started the task comes back whenever Android rebuilds it, from a saved state
        // or from Recents after the process died or the app was updated; it was handled the first time.
        val rebuilt = savedInstanceState != null || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (!rebuilt) takeIntent(intent)
        val starting = savedInstanceState == null || !startedInProcess
        startedInProcess = true
        // An editor that a destroyed activity left behind may still be saving. This activity's is
        // built once that is done; on a cold start nothing is pending and the content is set at once.
        lifecycleScope.launch {
            com.neddy.nnotes.ui.RetiredEditors.inProcess.await()
            compose(rebuilt, starting)
        }
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (launched) content.viewTreeObserver.removeOnPreDrawListener(this)
                return launched
            }
        })
    }

    private fun compose(rebuilt: Boolean, starting: Boolean) {
        setContent {
            val context = LocalContext.current
            val ed = remember { Editor(context).also { editor = it } }
            LaunchedEffect(ed.fullscreen) { applyFullscreen(ed.fullscreen) }
            KeepScreenOn(ed, userActiveAt)
            // Re-arm the periodic cloud sync to match the saved preferences.
            LaunchedEffect(Unit) { SyncManager.reschedule(context) }
            LaunchedEffect(ed.palette.desk, ed.palette.isDark) { tintSystemBars(ed.palette.desk.toComposeColor().toArgb(), light = !ed.palette.isDark) }
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                ed.restoreSession() // heavy load off-thread; the system splash stays up meanwhile
                if (!rebuilt) {
                    if (ed.shownUri?.let { com.neddy.nnotes.ui.isPreviewUri(it) } == true) ed.goHome()
                    ed.dropPreviews(context)
                }
                if (starting && ed.preferences.startsOn == "home") ed.leaveRestoredCanvas()
                com.neddy.nnotes.platform.PdfExports.resume() // PDFs the last run left with pages behind, or half copied
                ready = true
                ed.prewarmBackstage() // warm recents/explorer caches so the first backstage open is instant
            }
            NnotesTheme(ed.palette, ed.cornerStyle) {
                CompositionLocalProvider(com.neddy.nnotes.ui.LocalToolbarLook provides ed.toolbarLook, com.neddy.nnotes.ui.LocalSliderButtons provides ed.sliderButtons, com.neddy.nnotes.ui.glass.LocalGlassLook provides ed.glassLook) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (ready) {
                            EditorScreen(
                                ed,
                                fullscreen = ed.fullscreen,
                                onToggleFullscreen = ed::toggleFullscreen,
                                importUris = pendingImport,
                                onImportConsumed = { pendingImport = emptyList() },
                                shared = pendingShare.takeIf { !ed.onboardingOpen },
                                onSharedDone = { pendingShare = null },
                                previewUri = pendingPreview,
                                onPreviewConsumed = { pendingPreview = null },
                                openLastNote = starting && ed.preferences.startsOn == "note",
                            )
                            SideEffect { launched = true }
                            if (ed.onboardingOpen) com.neddy.nnotes.ui.Onboarding(ed)
                        }
                        com.neddy.nnotes.ui.EyedropperOverlay()
                        SyncStrip(ed)
                    }
                    LaunchedEffect(ready, ed.onboardingOpen, ed.browseRoot) { if (ready && !ed.onboardingOpen) ed.checkOldFiles() }
                    LaunchedEffect(ready) {
                        if (!ready) return@LaunchedEffect
                        var running = SyncManager.status.value.running
                        SyncManager.status.collect { s ->
                            if (running && !s.running && !ed.onboardingOpen) ed.checkOldFiles()
                            running = s.running
                        }
                    }
                    com.neddy.nnotes.ui.ConvertPrompt(ed)
                    com.neddy.nnotes.ui.UpdatePrompt(ed, ready, rebuilt)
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

    private val eyedropperTouch by lazy { com.neddy.nnotes.ui.EyedropperTouch(window) }
    private val superTouch: (MotionEvent) -> Boolean = { super.dispatchTouchEvent(it) }

    /** When the user last touched the screen or pressed a key, for the keep-screen-on timeout. */
    private val userActiveAt = androidx.compose.runtime.mutableLongStateOf(0L)

    override fun onUserInteraction() {
        super.onUserInteraction()
        userActiveAt.longValue = android.os.SystemClock.uptimeMillis()
    }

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
        takeIntent(intent)
    }

    private fun takeIntent(intent: Intent?) {
        if (intent?.action == com.neddy.nnotes.platform.RecordingService.ACTION_SHOW_NOTE) com.neddy.nnotes.ui.AudioRecording.showNote()
        else if (intent?.action == Intent.ACTION_VIEW) intent.data?.let { pendingPreview = it }
        else sharedContent(intent)?.let { pendingShare = it } ?: importUris(intent).takeIf { it.isNotEmpty() }?.let { pendingImport = it }
    }

    /** Pictures, or a text or link, shared to be put on a page rather than imported as a file of its own. */
    private fun sharedContent(intent: Intent?): com.neddy.nnotes.ui.SharedContent? {
        if (intent?.action != Intent.ACTION_SEND && intent?.action != Intent.ACTION_SEND_MULTIPLE) return null
        if (intent.type?.startsWith("image/") == true) {
            val one = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).takeIf { intent.action == Intent.ACTION_SEND }
            val uris = one?.let(::listOf) ?: IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            return com.neddy.nnotes.ui.SharedContent(uris).takeIf { uris.isNotEmpty() }
        }
        if (intent.type != "text/plain" || intent.hasExtra(Intent.EXTRA_STREAM)) return null
        return intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.let { com.neddy.nnotes.ui.SharedContent.ofText(it.toString(), intent.getStringExtra(Intent.EXTRA_SUBJECT)) }
    }

    // The files carried by an inbound SEND or SEND_MULTIPLE ("Share") intent: PDFs, markdown,
    // and the notes and canvases xnotes shares as octet-stream, which only their names tell apart.
    private fun importUris(intent: Intent?): List<Uri> {
        fun wanted(u: Uri) = intent?.type in IMPORT_TYPES ||
            com.neddy.nnotes.core.util.DocumentKind.isDocument(displayNameOf(contentResolver, u).orEmpty())
        return when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.takeIf(::wanted))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filter(::wanted)
            else -> emptyList()
        }
    }

    // uiMode is in configChanges, so a system dark/light flip lands here instead of recreating us.
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.neddy.nnotes.ui.AppLanguage.reapplyToApp(this)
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

    // Playback never goes on with nnotes off screen; a split window that only lost focus is still on it.
    override fun onStop() {
        super.onStop()
        com.neddy.nnotes.ui.AudioPlayback.pause()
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
            com.neddy.nnotes.platform.PdfiumDocument.trimAll()
            com.neddy.nnotes.platform.ImageDecoder.trim()
        }
        // Hiding the UI is no reason to unload a tab; only memory running low is.
        if (level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_MODERATE) {
            editor?.trimTabs()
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

@Composable
private fun EditorScreen(
    editor: Editor,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    importUris: List<Uri> = emptyList(),
    onImportConsumed: () -> Unit = {},
    shared: com.neddy.nnotes.ui.SharedContent? = null,
    onSharedDone: () -> Unit = {},
    previewUri: Uri? = null,
    onPreviewConsumed: () -> Unit = {},
    openLastNote: Boolean = false,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    // The LaTeX renderer resolves its fonts through the composition, so this is the
    // only place it can be built; the flow reaches it through MathRendering after.
    val mathDensity = LocalDensity.current
    // A formula is set one glyph run at a time, and runs like "x" and "=" recur across a note, so
    // the text measurer keeps far more layouts than its default eight.
    val mathText = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 256)
    val mathFonts = com.neddy.nnotes.platform.LatexInternals.defaultFonts()
    LaunchedEffect(mathDensity, mathText, mathFonts) {
        // The fonts come a moment before the bytes that measure them exactly; setting formulas between would set them twice.
        if (mathFonts.mainBytes == null) kotlinx.coroutines.delay(MATH_FONT_WAIT_MS)
        com.neddy.nnotes.platform.MathRendering.install(mathDensity, mathText, mathFonts)
        com.neddy.nnotes.core.model.TextItem.mathTypesetter = com.neddy.nnotes.platform.MathRendering
        editor.refreshFlowMath()
    }
    // Backstage is the root of the stack; the editor is pushed on top only when a note is open
    // (editor.noteOpen). Every launch starts on backstage.
    var backstageView by remember { mutableStateOf(com.neddy.nnotes.ui.BackstageView.HOME) }
    var showShareChooser by remember { mutableStateOf(false) }
    // A file the app lists but cannot open, tapped: only said, never opened.
    var unsupportedFile by remember { mutableStateOf<String?>(null) }
    var guardAction by remember { mutableStateOf<GuardRequest?>(null) }
    var pendingAfterSave by remember { mutableStateOf<(() -> Unit)?>(null) }
    // The pane an image was picked for, and where a long-press menu asked it to land. Held together
    // so the picker's result lands in the pane that opened it, whatever the focus does meanwhile.
    var pendingInsert by remember { mutableStateOf<PendingInsert?>(null) }
    var pendingPageInsert by remember { mutableStateOf<PendingPageInsert?>(null) }
    var pendingImagePage by remember { mutableStateOf<PendingPageInsert?>(null) }
    var pendingPagePhoto by remember { mutableStateOf<PendingPagePhoto?>(null) }
    var pendingImportInto by remember { mutableStateOf<String?>(null) }
    // The same, for the infinite canvas.
    var pendingCanvasInsert by remember { mutableStateOf<PendingInsert?>(null) }
    var pendingShareUri by remember { mutableStateOf<String?>(null) }
    var pendingSaveCopyUri by remember { mutableStateOf<String?>(null) }
    // A finished PDF render awaiting a SAF "Save as" destination (open-note / file / pages export).
    var pendingExportTemp by remember { mutableStateOf<java.io.File?>(null) }
    // In-flight PDF render; drives the progress dialog, null hides it.
    var exportProgress by remember { mutableStateOf<ExportProgress?>(null) }
    // The running export's coroutine and its own cancel flag. Each export gets a fresh flag so a new
    // export can abort the previous one (set its flag, then join it) without un-cancelling itself.
    var exportJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var exportCancel by remember { mutableStateOf<java.util.concurrent.atomic.AtomicBoolean?>(null) }
    val sharing = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    // The pane whose page indices await a SAF "Save as" destination (side-panel page export).
    var pendingExportPages by remember { mutableStateOf<PendingPages?>(null) }
    val scope = rememberCoroutineScope()
    val resolver = context.contentResolver
    val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    // Read-only files open over everything; following a [[link]] stacks another, Back pops one.
    val readerStack = remember { androidx.compose.runtime.mutableStateListOf<com.neddy.nnotes.ui.ReaderFile>() }
    // Read-only files in split slots: one beside the primary note, or two side by side over everything.
    val readerSplit = remember { androidx.compose.runtime.mutableStateListOf<com.neddy.nnotes.ui.ReaderFile>() }

    // Which pane a "Save as" writes: the focused one at the moment the picker opened.
    var savePane by remember { mutableStateOf(editor) }
    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) pendingAfterSave = null // what waited on the save is off with it
        uri?.let {
            runCatching { resolver.takePersistableUriPermission(it, rwFlags) }
            val name = displayNameOf(resolver, it)
            runCatching { resolver.openOutputStream(it, "wt")?.use { o -> savePane.save(o, it.toString(), name) } }
                .onSuccess { val p = pendingAfterSave; pendingAfterSave = null; p?.invoke() }
                .onFailure { editor.message = context.getString(R.string.err_save_note); pendingAfterSave = null }
        }
    }

    // "Save as" for a note that is a PDF: the copy is an nnotes PDF too, exported off the main thread.
    val createPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri == null) pendingAfterSave = null // what waited on the save is off with it
        uri?.let {
            runCatching { resolver.takePersistableUriPermission(it, rwFlags) }
            savePane.savePdfAs(it.toString(), displayNameOf(resolver, it)) { ok ->
                val p = pendingAfterSave
                pendingAfterSave = null
                if (ok) p?.invoke()
            }
        }
    }

    // One picked file shows the name dialog at once and the copy runs at Save. Many files skip
    // naming and import one at a time. The format is read from each picked file here.
    fun pendingOf(u: android.net.Uri): com.neddy.nnotes.ui.PendingImport {
        val name = displayNameOf(resolver, u) ?: "Document"
        val mime = runCatching { resolver.getType(u) }.getOrNull() ?: ""
        val kind = com.neddy.nnotes.ui.ImportKind.classify(name, mime)
        return com.neddy.nnotes.ui.PendingImport(kind, com.neddy.nnotes.core.util.Paths.stem(name), u.toString(), name, mime)
    }
    fun importPreview(shown: String) {
        val file = pendingOf(Uri.parse(shown))
        val markdown = file.sourceName.substringAfterLast('.', "").lowercase() in MARKDOWN_EXTENSIONS
        editor.requestImport(file.kind, file.defaultName, file.uri, file.sourceName, file.mime, markdown = markdown, pickFolder = true)
        readerStack.clear()
        backstageView = com.neddy.nnotes.ui.BackstageView.HOME
        editor.goHomeAll()
    }
    // The import reads the preview's file, so changes and a recording going on in [pane] are put into it first.
    fun savePreview(pane: Editor, shown: String) {
        if (pane.recordingUnsaved) com.neddy.nnotes.ui.AudioRecording.stop()
        if (pane.dirty) pane.saveToThen(shown) { ok -> if (ok) importPreview(shown) } else importPreview(shown)
    }
    // A preview no pane shows is a file in the reader, which has nothing of its own to save first.
    val panes = editor.openPanes
    SideEffect {
        for (pane in panes + editor) pane.savePreview = { uri -> if (pane.shownUri == uri) savePreview(pane, uri) else importPreview(uri) }
    }
    val importPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        when {
            uris.isEmpty() -> Unit
            uris.size == 1 -> pendingOf(uris[0]).let { editor.requestImport(it.kind, it.defaultName, it.uri, it.sourceName, it.mime) }
            else -> editor.requestImports(uris.map(::pendingOf))
        }
        if (uris.isNotEmpty()) {
            backstageView = com.neddy.nnotes.ui.BackstageView.HOME
            editor.goHomeAll() // land on backstage to name the single pick, or to run the batch
        }
    }
    // Exact MIME types, not image/* or text/* wildcards, which some pickers widen to unrelated files.
    val importMimeTypes = arrayOf(
        "application/pdf",
        // images
        "image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp",
        "image/svg+xml", "image/heic", "image/heif",
        // plain text / markdown / csv / html / rtf
        "text/plain", "text/markdown", "text/x-markdown",
        "text/csv", "text/comma-separated-values", "application/csv",
        "text/html", "text/rtf", "application/rtf", "text/xml", "application/xml", "application/x-tex", "text/x-tex",
        // ebook / office
        "application/epub+zip", "application/x-fictionbook+xml", "application/x-fictionbook",
        "application/x-mobipocket-ebook", "application/vnd.amazon.ebook", "application/vnd.amazon.mobi8-ebook",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/vnd.ms-powerpoint",
        "application/msword", "application/vnd.ms-excel",
        "application/vnd.oasis.opendocument.text",
    )
    // A PDF "Save as" destination. The note is already rendered into [pendingExportTemp]
    // (off-thread, behind the progress dialog), so the picker just chooses where to copy it —
    // shared by the open-note export, the explorer-file export, and side-panel page saves.
    // Explorer files exported to PDF one after another: each renders, then asks where to go, until a picker is cancelled.
    var pdfQueue by remember { mutableStateOf(emptyList<String>()) }
    var pdfQueueWaits by remember { mutableStateOf(false) }
    lateinit var nextPdfExport: () -> Unit
    val savePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        val temp = pendingExportTemp; pendingExportTemp = null
        if (temp != null) {
            if (uri != null) {
                val ok = runCatching { resolver.openOutputStream(uri)?.use { o -> temp.inputStream().use { it.copyTo(o) } } != null }.getOrDefault(false)
                editor.message = if (ok) context.getString(R.string.exported_pdf) else context.getString(R.string.err_export_pdf)
            }
            temp.delete() // discard the temp whether saved or the picker was dismissed
        }
        if (pdfQueueWaits) {
            pdfQueueWaits = false
            if (uri == null) pdfQueue = emptyList()
            nextPdfExport()
        }
    }

    // Explorer picks waiting on their destination, chosen first so a big zip streams straight to it rather than through the cache.
    var pendingPdfs by remember { mutableStateOf<PendingPdfs?>(null) }
    fun exportPicked(uri: Uri?) {
        val pending = pendingPdfs; pendingPdfs = null
        val root = editor.browseRoot
        if (uri == null || pending == null || root == null) return
        pending.onStarted()
        scope.launch {
            val r = editor.exportPdfsAsync(root, pending.picked, uri.toString())
            when {
                r.cancelled -> null
                r.found == 0 -> context.getString(R.string.no_notes_to_export)
                !r.kept -> context.getString(R.string.err_export_pdf)
                com.neddy.nnotes.ui.lonePdf(pending.picked) != null -> context.getString(R.string.exported_pdf)
                r.written < r.found -> context.getString(R.string.exported_some_pdfs, r.written, r.found)
                else -> context.resources.getQuantityString(R.plurals.exported_pdfs, r.written, r.written)
            }?.let { editor.message = it }
        }
    }
    val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { exportPicked(it) }
    val exportZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { exportPicked(it) }

    // Save a copy of an explorer file (a note or a canvas) elsewhere; several picks ask one after another, until one is cancelled.
    var saveCopyQueue by remember { mutableStateOf(emptyList<String>()) }
    lateinit var nextSaveCopy: () -> Unit
    val saveCopyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val src = pendingSaveCopyUri; pendingSaveCopyUri = null
        if (uri != null && src != null) {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { resolver.openOutputStream(uri)?.use { o -> editor.shareFileTo(src, o) } }
                    .onFailure { editor.message = context.getString(R.string.err_save_copy) }
            }
        }
        if (uri == null) saveCopyQueue = emptyList()
        nextSaveCopy()
    }

    // Save a single selected page as a PNG.
    val savePageImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        val pending = pendingExportPages; pendingExportPages = null
        val index = pending?.pages?.firstOrNull()
        if (uri != null && pending != null && index != null) {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val ok = runCatching {
                    val png = pending.editor.pageImagePng(index) ?: return@runCatching false
                    resolver.openOutputStream(uri)?.use { it.write(png) } != null
                }.getOrDefault(false)
                if (!ok) editor.message = context.getString(R.string.err_save_image)
            }
        }
    }

    // Save several selected pages as individual PNGs into a folder the user picks.
    val savePagesImagesTreeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        val pending = pendingExportPages; pendingExportPages = null
        if (treeUri != null && pending != null && pending.pages.isNotEmpty()) {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val stem = pending.editor.title
                val saved = runCatching {
                    val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        treeUri, android.provider.DocumentsContract.getTreeDocumentId(treeUri),
                    )
                    var n = 0
                    for (index in pending.pages) {
                        val png = pending.editor.pageImagePng(index) ?: continue
                        val name = "%s-p%02d.png".format(stem, index + 1)
                        val file = android.provider.DocumentsContract.createDocument(resolver, parent, "image/png", name) ?: continue
                        resolver.openOutputStream(file)?.use { it.write(png) }
                        n++
                    }
                    n
                }.getOrDefault(0)
                editor.message = if (saved > 0) context.resources.getQuantityString(R.plurals.saved_images, saved, saved) else context.getString(R.string.err_save_images)
            }
        }
    }

    val insertImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val pending = pendingInsert; pendingInsert = null
        if (pending != null) uris.forEachIndexed { i, uri ->
            runCatching {
                resolver.openInputStream(uri)?.use { s -> pending.editor.insertImageAt(s.readBytes(), pending.at, i) }
            }.onFailure { editor.message = context.getString(R.string.err_read_image) }
        }
    }

    // Recording asks for the microphone the first time, and on Android 13 and later for notifications
    // too, since the recording shows one while nnotes is off screen. Refusing notifications still records.
    // A PDF's pages are drawn again after nnotes leaves the screen, under a notification that Android 13
    // and later only show when allowed. Asked once, for the first PDF edited, and not before that note is
    // closed: a system dialog over the page would take the pen mid-stroke.
    val pdfNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { editor.pdfNotificationsAsked() }
    LaunchedEffect(editor.askPdfNotifications, editor.noteOpen) {
        if (!editor.askPdfNotifications || editor.noteOpen) return@LaunchedEffect
        val missing = android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (missing) pdfNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS) else editor.pdfNotificationsAsked()
    }
    var pendingRecordPane by remember { mutableStateOf<Editor?>(null) }
    // Notifications are asked for once a run when only they are missing; the system stops asking after two refusals anyway.
    var askedNotifications by remember { mutableStateOf(false) }
    val activity = context as? android.app.Activity
    val recordPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val pane = pendingRecordPane
        pendingRecordPane = null
        if (pane == null) return@rememberLauncherForActivityResult
        if (grants[android.Manifest.permission.RECORD_AUDIO] == true) {
            pane.startRecording()
        } else {
            // Once Android stops asking, only Settings can grant it, so the message offers the way there.
            val asks = activity?.let { androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(it, android.Manifest.permission.RECORD_AUDIO) } == true
            val settings = context.getString(R.string.mic_settings) to {
                runCatching {
                    context.startActivity(
                        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                Unit
            }
            pane.say(context.getString(R.string.err_mic_needed), if (asks) null else settings)
        }
    }

    // A recording saved out of the note: its file copied as it is, off the main thread.
    var pendingSaveAudio by remember { mutableStateOf<Pair<Editor, com.neddy.nnotes.core.model.AudioItem>?>(null) }
    val saveAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pending = pendingSaveAudio
        pendingSaveAudio = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        val (pane, item) = pending
        val file = item.audio.file
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } != null }.getOrDefault(false)
            }
            pane.say(context.getString(if (ok) R.string.audio_saved else R.string.err_save_audio))
        }
    }

    // An audio file to attach, for the pane that asked; the editor copies it off the main thread.
    var pendingAudioPane by remember { mutableStateOf<Editor?>(null) }
    val attachAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pane = pendingAudioPane
        pendingAudioPane = null
        if (uri != null && pane != null) pane.attachAudio(uri)
    }

    // A file whose pages go into the open note, from a page's menu in the side panel.
    val insertPagesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pending = pendingPageInsert; pendingPageInsert = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        val name = displayNameOf(resolver, uri) ?: "Document"
        val mime = runCatching { resolver.getType(uri) }.getOrNull() ?: ""
        scope.launch {
            if (!pending.editor.importIntoOpenNote(uri.toString(), name, mime, pending.at)) {
                editor.message = context.getString(
                    if (pending.editor.lastImportError == PdfOpenError.PASSWORD) R.string.err_pdf_password else R.string.err_read_file,
                )
            }
        }
    }

    // A file appended to a note chosen in the explorer.
    val importIntoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val note = pendingImportInto; pendingImportInto = null
        if (uri == null || note == null) return@rememberLauncherForActivityResult
        val name = displayNameOf(resolver, uri) ?: "Document"
        val mime = runCatching { resolver.getType(uri) }.getOrNull() ?: ""
        scope.launch {
            editor.message = context.getString(
                when {
                    editor.importIntoNoteFile(note, uri.toString(), name, mime) -> R.string.imported_into_note
                    editor.lastImportError == PdfOpenError.PASSWORD -> R.string.err_pdf_password
                    else -> R.string.err_read_file
                },
            )
        }
    }

    // A picked image as a page of its own.
    val imagePageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val pending = pendingImagePage; pendingImagePage = null
        if (pending == null) return@rememberLauncherForActivityResult
        scope.launch {
            uris.forEachIndexed { i, uri ->
                val name = displayNameOf(resolver, uri) ?: "image"
                if (!pending.editor.insertImagePage(uri, name, pending.at + i)) editor.message = resources.getString(R.string.err_read_image)
            }
        }
    }

    // A photo from the camera app as a page of its own, written straight into a cache file we hand it.
    val pagePhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val pending = pendingPagePhoto; pendingPagePhoto = null
        if (pending == null) return@rememberLauncherForActivityResult
        if (!taken || pending.file.length() == 0L) { pending.file.delete(); return@rememberLauncherForActivityResult }
        scope.launch {
            pending.editor.insertImagePage(android.net.Uri.fromFile(pending.file), pending.file.name, pending.page)
            pending.file.delete()
        }
    }
    fun takePagePhoto(target: Editor, page: Int) {
        val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
        val file = java.io.File.createTempFile("photo", ".jpg", dir)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingPagePhoto = PendingPagePhoto(target, file, page)
        runCatching { pagePhotoLauncher.launch(uri) }.onFailure {
            pendingPagePhoto = null
            file.delete()
            editor.message = resources.getString(R.string.err_no_camera)
        }
    }

    // Images picked for the sticker library (multi-select), stored on disk by the editor.
    val addStickersLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            runCatching { resolver.openInputStream(uri)?.use { s -> editor.addSticker(s.readBytes()) } }
                .onFailure { editor.message = context.getString(R.string.err_read_image) }
        }
    }

    // A user Helix code theme (.toml), parsed + stored by the editor.
    val importCodeThemeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }
                .getOrNull()
                ?.let { editor.importCodeTheme(it, displayNameOf(resolver, uri)) }
                ?: run { editor.message = context.getString(R.string.err_read_file) }
        }
    }

    // Whether the next template made from a picture or a PDF is a cover or a page, whichever the picker asked for.
    var pendingTemplateKind by remember { mutableStateOf(com.neddy.nnotes.core.template.TemplateKind.PAGE) }

    // A user template (.xtemplate, plain or packaged, a PDF or a picture), checked and stored in the template library.
    val importTemplateLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) editor.importTemplate(uri, pendingTemplateKind)
    }

    // A picture made into a one-image template.
    val templateFromImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) editor.templateFromImage(uri, pendingTemplateKind)
    }

    // A user font (.ttf/.otf), stored + registered by the editor.
    val importFontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }
                .getOrNull()
                ?.let { editor.importFont(it, displayNameOf(resolver, uri)) }
                ?: run { editor.message = context.getString(R.string.err_read_file) }
        }
    }

    // Grant a folder for the in-app explorer (a one-time system folder picker).
    val pickRootLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            runCatching { resolver.takePersistableUriPermission(it, rwFlags) }
            editor.updateBrowseRoot(it.toString())
        }
    }

    /** Open the "Save as" picker for [target], remembering which pane its result belongs to. */
    fun launchSaveAs(target: Editor) {
        savePane = target
        if (target.openIsPdf) createPdfLauncher.launch("${target.title}.pdf") else createLauncher.launch(target.title + com.neddy.nnotes.core.util.DocumentKind.NOTE.suffix)
    }

    fun saveOrPrompt() {
        val target = editor.active.let { it.mirrorOf ?: it }
        val uri = target.currentUri
        if (uri == null) { launchSaveAs(target); return }
        // The write is off the main thread now, so the Save-As fallback fires from its callback.
        target.saveToThen(uri) { ok -> if (!ok) launchSaveAs(target) }
    }

    // The prompt is about one pane's note, so it asks about — and saves — the pane being acted on.
    fun guarded(target: Editor = editor.active, action: () -> Unit) {
        when {
            // A canvas keeps its own autosave, and dirty/autosaveUri describe the paged buffer
            // underneath it, so asking about those here would prompt over a note nobody is looking at.
            target.canvasOpen -> action()
            target.autosaveUri != null -> action() // autosaved notes are flushed on doc-swap; no prompt
            // A preview already saved or closed: its tab and file are gone, though its clip may still have marked it changed.
            target.currentUri?.let { com.neddy.nnotes.ui.isPreviewUri(it) && editor.tabIndex(it) < 0 } == true -> action()
            target.dirty || target.recordingUnsaved -> guardAction = GuardRequest(target, action)
            else -> action()
        }
    }

    /** Close [pane]; in a split that also ends its split tab, as the split was closed on purpose. */
    fun closePane(pane: Editor) = if (pane.closeSecondView()) Unit else guarded(pane) {
        if (editor.inSplit || readerSplit.size == 1) pane.shownUri?.let(editor::unpairTab)
        pane.goHome()
    }

    /** Run [action] once every open pane has settled its unsaved changes, prompting one at a time. */
    fun guardedAll(action: () -> Unit) {
        val panes = editor.openPanes
        fun step(i: Int) {
            if (i >= panes.size) action() else guarded(panes[i]) { step(i + 1) }
        }
        step(0)
    }

    // A settings backup written where the user picks, or read and held for the go-ahead to apply it.
    var exportWithNotes by remember { mutableStateOf(false) }
    val exportSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val withNotes = exportWithNotes
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { resolver.openOutputStream(uri, "wt")?.use { editor.exportSettings(it, withNotes) } != null }.getOrDefault(false)
            }
            editor.message = context.getString(if (ok) R.string.settings_exported else R.string.err_export_settings)
        }
    }
    var pendingBackup by remember { mutableStateOf<Editor.SettingsBackup?>(null) }
    var pendingBackupUri by remember { mutableStateOf<Uri?>(null) }
    val importSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pendingBackupUri = uri
        scope.launch {
            val backup = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { resolver.openInputStream(uri)?.use { editor.readSettingsBackup(it) } }.getOrNull()
            }
            if (backup == null) editor.message = context.getString(R.string.err_import_settings) else pendingBackup = backup
        }
    }

    // A photo the camera app is taking, into a cache file handed to it, for the pane that asked.
    var pendingPhoto by remember { mutableStateOf<Pair<Editor, java.io.File>?>(null) }
    val takePhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val (pane, file) = pendingPhoto ?: return@rememberLauncherForActivityResult
        pendingPhoto = null
        scope.launch {
            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                (if (taken) runCatching { file.readBytes() }.getOrNull() else null).also { file.delete() }
            }
            if (bytes == null || bytes.isEmpty()) return@launch
            if (pane.canvasOpen) pane.infinite.insertImage(bytes) else pane.insertImageAt(bytes, null)
        }
    }

    fun takePhoto(pane: Editor) {
        val file = runCatching {
            val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
            java.io.File(dir, "photo-${System.currentTimeMillis()}.jpg")
        }.getOrNull() ?: return
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingPhoto = pane to file
        try {
            takePhotoLauncher.launch(uri)
        } catch (_: android.content.ActivityNotFoundException) {
            pendingPhoto = null
            pane.message = context.getString(R.string.err_no_camera)
        }
    }

    // An image picked for the infinite canvas: read the bytes and hand them straight over.
    val insertCanvasImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        val pending = pendingCanvasInsert; pendingCanvasInsert = null
        if (pending == null) return@rememberLauncherForActivityResult
        scope.launch {
            uris.forEachIndexed { i, uri ->
                val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { resolver.openInputStream(uri)?.use { input -> input.readBytes() } }.getOrNull()
                }
                if (bytes != null) pending.editor.infinite.insertImage(bytes, pending.at, i)
            }
        }
    }

    // Files on their way into a pane, from the tap to the note on screen.
    var opensRunning by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    /** Read the file at [uriStr] into [target]. The extension picks the surface: the two document
     *  types share the explorer but not much else. Reads off-thread behind the "Opening note…"
     *  spinner so a big embedded PDF doesn't freeze the UI. */
    suspend fun openInto(target: Editor, picked: String) {
        opensRunning++
        try {
            // Off the main thread: the provider query cost a frame on every tab switch.
            val shownName = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { displayNameOf(resolver, Uri.parse(picked)) }
            val (uriStr, name) = if (editor.preferences.autoConvert == true) editor.convertOldFile(picked, shownName) else picked to shownName
            // A read-only file never opens as a note, e.g. from a tab left by a version that did so.
            if (name != null && com.neddy.nnotes.core.util.ReaderKind.isReadable(name)) {
                readerStack.add(com.neddy.nnotes.ui.ReaderFile(uriStr, name))
            } else if (com.neddy.nnotes.core.util.DocumentKind.ofName(name ?: "") == com.neddy.nnotes.core.util.DocumentKind.CANVAS) {
                if (!target.openCanvasAsync(uriStr, name)) target.message = resources.getString(R.string.err_open_that_note)
            } else {
                target.openAsync(uriStr, name)
            }
        } finally {
            opensRunning--
        }
    }

    /** Open two picked files together, one per pane, and start the split focused on the first. */
    fun openSplit(firstUri: String, secondUri: String) {
        readerSplit.clear()
        editor.splitRatio = 0.5f
        editor.splitSwapped = false
        editor.focusPane(com.neddy.nnotes.ui.Pane.PRIMARY)
        val second = editor.secondaryPane()
        scope.launch {
            openInto(editor, firstUri)
            openInto(second, secondUri)
            // A file that would not open leaves no half-built pane behind; the other stays as it is.
            if (second.noteOpen) editor.shownUri?.let { first -> second.shownUri?.let { editor.pairTabs(first, it, editor.splitRatio) } }
            if (!second.noteOpen) {
                editor.abandonSecondary()
                editor.message = context.getString(R.string.err_open_second)
            }
        }
    }

    fun readerFileOf(uriStr: String): com.neddy.nnotes.ui.ReaderFile? =
        displayNameOf(resolver, Uri.parse(uriStr))?.takeIf { com.neddy.nnotes.core.util.ReaderKind.isReadable(it) }?.let { com.neddy.nnotes.ui.ReaderFile(uriStr, it) }

    /** Show [reader] beside the note at [noteUri] in the primary pane, closing any second note pane. */
    fun openWithReader(noteUri: String, reader: com.neddy.nnotes.ui.ReaderFile) {
        editor.secondary?.goHome()
        editor.focusPane(com.neddy.nnotes.ui.Pane.PRIMARY)
        editor.splitRatio = 0.5f
        readerSplit.clear()
        readerStack.clear()
        scope.launch {
            if (editor.currentUri?.let { editor.isSameDocument(it, noteUri) } != true) openInto(editor, noteUri)
            // A note that would not open leaves the reader on its own, full screen.
            if (!editor.noteOpen) { readerStack.add(reader); return@launch }
            readerSplit.add(reader)
            if (editor.tabIndex(reader.uri) < 0) editor.setTabs(editor.openTabs + com.neddy.nnotes.settings.OpenTab(reader.uri, reader.name))
            editor.shownUri?.let { editor.pairTabs(it, reader.uri, editor.splitRatio) }
        }
    }

    /** Open any two files side by side: two notes as panes, a note with a reader, or two readers. */
    fun openPair(firstUri: String, secondUri: String) {
        listOf(firstUri, secondUri).map { displayNameOf(resolver, Uri.parse(it)).orEmpty() }
            .firstOrNull { com.neddy.nnotes.core.util.ReaderKind.isUnsupported(it) }?.let { unsupportedFile = it; return }
        val first = readerFileOf(firstUri)
        val second = readerFileOf(secondUri)
        when {
            first != null && second != null -> { readerStack.clear(); readerSplit.clear(); readerSplit.addAll(listOf(first, second)) }
            first != null -> guardedAll { openWithReader(secondUri, first) }
            second != null -> guardedAll { openWithReader(firstUri, second) }
            else -> guardedAll { openSplit(firstUri, secondUri) }
        }
    }

    /** Bring back the split tab [pair] as it was left, with the pane of [uri] focused. */
    fun showPair(pair: Triple<String, String, Float>, uri: String, after: () -> Unit) {
        val (first, second, ratio) = pair
        // A read-only half sits beside the note, never in a pane of its own.
        val reader = listOf(first, second).firstNotNullOfOrNull { u ->
            editor.openTabs.firstOrNull { editor.isSameDocument(it.uri, u) }?.takeIf { com.neddy.nnotes.core.util.ReaderKind.isReadable(it.name) }
        }
        if (reader != null) {
            val note = if (editor.isSameDocument(reader.uri, first)) second else first
            val shown = editor.shownUri?.let { editor.isSameDocument(it, note) } == true && readerSplit.any { editor.isSameDocument(it.uri, reader.uri) }
            if (shown) after() else guardedAll { openWithReader(note, com.neddy.nnotes.ui.ReaderFile(reader.uri, reader.name)); editor.splitRatio = ratio; after() }
            return
        }
        val focus = if (editor.isSameDocument(uri, second)) com.neddy.nnotes.ui.Pane.SECONDARY else com.neddy.nnotes.ui.Pane.PRIMARY
        val firstShown = editor.noteOpen && editor.shownUri?.let { editor.isSameDocument(it, first) } == true
        val secondShown = editor.secondary?.takeIf { it.noteOpen }?.shownUri?.let { editor.isSameDocument(it, second) } == true
        if (firstShown && secondShown) { editor.focusPane(focus); after(); return }
        guardedAll {
            readerSplit.clear()
            editor.splitRatio = ratio
            editor.splitSwapped = editor.tabPairSwapped(first)
            scope.launch {
                if (!firstShown) openInto(editor, first)
                if (!editor.noteOpen) return@launch
                val pane = editor.secondaryPane()
                if (!secondShown) openInto(pane, second)
                if (pane.noteOpen) editor.focusPane(focus)
                else { editor.abandonSecondary(); editor.message = resources.getString(R.string.err_open_second) }
                after()
            }
        }
    }

    /** Open [uriStr] in the first pane; one that is half of a split tab opens with its split. */
    fun openTreeFile(uriStr: String) {
        editor.tabPair(uriStr)?.let { showPair(it, uriStr) {}; return }
        scope.launch { openInto(editor, uriStr) }
    }

    fun stemOf(uriStr: String): String =
        com.neddy.nnotes.core.util.Paths.stem(displayNameOf(resolver, Uri.parse(uriStr)) ?: "Note")

    /**
     * The kind of the stored document at [uriStr], read from its file name, falling back to a note
     * for anything unrecognizable. Every place that has to name a copy of that file goes through
     * here: spelling an extension at the call site is how an `.xcanvas` ended up shared as `.xnote`.
     */
    fun kindOf(uriStr: String): com.neddy.nnotes.core.util.DocumentKind =
        com.neddy.nnotes.core.util.DocumentKind.ofName(displayNameOf(resolver, Uri.parse(uriStr)).orEmpty())
            ?: com.neddy.nnotes.core.util.DocumentKind.NOTE

    /** What the export dialog counts for the stored document at [uriStr]: a note's pages, a canvas's items. */
    fun countingOf(uriStr: String): String = ExportProgress.countingFor(kindOf(uriStr))

    // Render a PDF off the main thread into a temp file behind a cancellable progress dialog;
    // only once it finishes does [onReady] run — opening the SAF picker or a share sheet.
    // Dismissing the dialog flips this export's cancel flag, which aborts the page loop AND the
    // write stream, so the half-written temp is discarded. A fresh export first aborts and joins any
    // previous one, so they never overlap. [shareDir] picks the cache subdir: FileProvider only
    // exposes cache/share, so shares render there; plain "save" exports use cache/export.
    fun runPdfExport(
        stem: String,
        shareDir: Boolean,
        counting: String = "page",
        render: (java.io.OutputStream, (Int, Int) -> Unit, () -> Boolean) -> Unit,
        onReady: (java.io.File) -> Unit,
    ) {
        val prevJob = exportJob
        val prevCancel = exportCancel
        val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
        exportCancel = cancel // the dialog's Cancel flips THIS export's flag
        exportProgress = ExportProgress(0, 0, counting) // show the dialog at once; the render fills in the real total
        exportJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // Abort any still-running previous export (its write stream throws on the next buffer) and
            // wait for it to fully unwind before we touch the shared temp dir — no overlapping saves.
            prevCancel?.set(true)
            prevJob?.join()
            val dir = java.io.File(context.cacheDir, if (shareDir) "share" else "export").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() } // keep only the file this export produces
            val temp = java.io.File(dir, "$stem.pdf")
            val ok = runCatching {
                java.io.FileOutputStream(temp).use { fo ->
                    // Abort the (otherwise uninterruptible) PdfBox save the moment Cancel is tapped.
                    val o = com.neddy.nnotes.platform.CancellableOutputStream(fo) { cancel.get() }
                    render(o, { done, total -> if (!cancel.get()) exportProgress = ExportProgress(done, total, counting) }, { cancel.get() })
                }
            }.isSuccess
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (exportCancel === cancel) exportProgress = null // only the latest export owns the dialog
                when {
                    cancel.get() -> temp.delete()
                    ok -> onReady(temp)
                    else -> { temp.delete(); if (exportCancel === cancel) editor.message = context.getString(R.string.err_export_pdf) }
                }
            }
        }
    }

    var askHiddenLayers by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    // Exports [pages] of an open note, or all of it, asking first about what it hides.
    fun exportOpenPdf(from: Editor, pages: List<Int>?, shareDir: Boolean, onReady: (java.io.File) -> Unit) {
        val export = { allLayers: Boolean ->
            runPdfExport(from.title, shareDir,
                render = { o, prog, cancel -> if (pages == null) from.exportPdf(o, prog, cancel, allLayers) else from.exportPagesToPdf(pages, o, prog, cancel, allLayers) },
                onReady = onReady)
        }
        if (from.hidesSomething(pages)) askHiddenLayers = export else export(from.preferences.pdfAllLayers)
    }

    nextSaveCopy = {
        saveCopyQueue.firstOrNull()?.let { src ->
            saveCopyQueue = saveCopyQueue.drop(1)
            pendingSaveCopyUri = src
            saveCopyLauncher.launch("${stemOf(src)}${kindOf(src).suffix}")
        }
    }
    nextPdfExport = {
        pdfQueue.firstOrNull()?.let { uri ->
            pdfQueue = pdfQueue.drop(1)
            runPdfExport(stemOf(uri), shareDir = false, counting = countingOf(uri),
                render = { o, prog, cancel -> editor.exportFileToPdf(uri, o, prog, cancel) },
                onReady = { temp -> pendingExportTemp = temp; pdfQueueWaits = true; savePdfLauncher.launch("${stemOf(uri)}.pdf") })
        }
    }

    fun launchShare(file: java.io.File, stem: String, mime: String) {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_named, stem)))
    }

    /**
     * Bring the pages of the PDFs among [uris] level with their notes, behind the export dialog
     * when any is behind, then run [then] off the main thread: what leaves nnotes as a PDF shows
     * what the note holds. Cancelling the dialog, or an export that fails, stops short of [then].
     * Does nothing while an earlier one runs, whose file in cache/share this one would delete.
     */
    fun freshenThen(uris: List<String>, then: suspend () -> Unit) {
        if (!sharing.compareAndSet(false, true)) return
        val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val behind = uris.filter { runCatching { editor.pdfNeedsExport(it) }.getOrDefault(false) }
            var level = true
            if (behind.isNotEmpty()) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    exportCancel = cancel
                    exportProgress = ExportProgress(0, -1, "page")
                }
                for (u in behind) {
                    if (cancel.get()) break
                    val shown = { f: Float -> if (!cancel.get()) exportProgress = ExportProgress((f * 1000).toInt().coerceIn(0, 999), -1, "page") }
                    level = editor.freshenPdf(u, shown) { cancel.get() } && level
                }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (exportCancel === cancel) exportProgress = null
                }
            }
            when {
                cancel.get() -> Unit
                !level -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { editor.message = context.getString(R.string.err_share_note) }
                else -> then()
            }
        }.invokeOnCompletion { sharing.set(false) }
    }

    fun shareFile(uriStr: String, asPdf: Boolean) {
        val stem = stemOf(uriStr)
        val kind = kindOf(uriStr)
        val pdf = kind == com.neddy.nnotes.core.util.DocumentKind.PDF
        // A PDF goes out as the file it is, its pages drawn again first when they are behind its note.
        // So does the bundle itself, which keeps the source's own extension, so a canvas is shared as a canvas.
        if (pdf || !asPdf) {
            freshenThen(listOf(uriStr)) {
                val file = runCatching {
                    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() } // keep only the file we're about to share
                    java.io.File(dir, "$stem${kind.suffix}").also { f -> java.io.FileOutputStream(f).use { o -> editor.shareFileTo(uriStr, o) } }
                }.getOrNull()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (file == null || runCatching { launchShare(file, stem, if (pdf) "application/pdf" else "application/octet-stream") }.isFailure) {
                        editor.message = context.getString(R.string.err_share_note)
                    }
                }
            }
            return
        }
        // Render with progress, then share the finished PDF (writes into cache/share for FileProvider).
        runPdfExport(stem, shareDir = true, counting = countingOf(uriStr),
            render = { o, prog, cancel -> editor.exportFileToPdf(uriStr, o, prog, cancel) },
            onReady = { temp -> runCatching { launchShare(temp, stem, "application/pdf") }.onFailure { editor.message = context.getString(R.string.err_share_note) } })
    }

    // Share several stored files at once, each as the bundle it is (no PDF render for a batch).
    fun shareFiles(uris: List<String>) {
        if (uris.isEmpty()) return
        // The PDFs among them have their pages drawn again first, where they are behind.
        freshenThen(uris) {
            val intent = runCatching {
                val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val auth = "${context.packageName}.fileprovider"
                val taken = HashSet<String>()
                val out = ArrayList<Uri>()
                var allPdf = true
                for (u in uris) {
                    val stem = stemOf(u)
                    val kind = kindOf(u)
                    if (kind != com.neddy.nnotes.core.util.DocumentKind.PDF) allPdf = false
                    val suffix = kind.suffix
                    var name = "$stem$suffix"
                    var n = 2
                    while (!taken.add(name.lowercase())) name = "$stem (${n++})$suffix"
                    val file = java.io.File(dir, name)
                    java.io.FileOutputStream(file).use { o -> editor.shareFileTo(u, o) }
                    out.add(androidx.core.content.FileProvider.getUriForFile(context, auth, file))
                }
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = if (allPdf) "application/pdf" else "application/octet-stream"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, out)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }.getOrNull()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (intent != null) context.startActivity(Intent.createChooser(intent, context.resources.getQuantityString(R.plurals.share_n_notes, uris.size, uris.size))) else editor.message = context.getString(R.string.err_share_notes)
            }
        }
    }

    // Share the selected side-panel pages: as one PDF, or as one/many PNGs (ACTION_SEND_MULTIPLE).
    fun sharePages(from: Editor, pages: List<Int>, asPdf: Boolean) {
        if (pages.isEmpty()) return
        val stem = from.title
        if (asPdf) {
            exportOpenPdf(from, pages, shareDir = true,
                onReady = { temp -> runCatching { launchShare(temp, stem, "application/pdf") }.onFailure { editor.message = context.getString(R.string.err_share_pages) } })
            return
        }
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val auth = "${context.packageName}.fileprovider"
            val intent = runCatching {
                val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val uris = ArrayList<Uri>()
                for (index in pages) {
                    val png = from.pageImagePng(index) ?: continue
                    val file = java.io.File(dir, "%s-p%02d.png".format(stem, index + 1))
                    java.io.FileOutputStream(file).use { it.write(png) }
                    uris.add(androidx.core.content.FileProvider.getUriForFile(context, auth, file))
                }
                when {
                    uris.isEmpty() -> null
                    uris.size == 1 -> Intent(Intent.ACTION_SEND).apply { type = "image/png"; putExtra(Intent.EXTRA_STREAM, uris[0]); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    else -> Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "image/png"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
            }.getOrNull()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (intent != null) context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_named, stem))) else editor.message = context.getString(R.string.err_share_pages)
            }
        }
    }

    fun savePagesAsPdf(from: Editor, pages: List<Int>) {
        if (pages.isEmpty()) return
        exportOpenPdf(from, pages, shareDir = false,
            onReady = { temp -> pendingExportTemp = temp; savePdfLauncher.launch("${from.title}.pdf") })
    }

    // One page -> a single PNG (CreateDocument); several -> a folder the user picks (one PNG per page).
    fun savePagesAsImages(from: Editor, pages: List<Int>) {
        if (pages.isEmpty()) return
        pendingExportPages = PendingPages(from, pages)
        if (pages.size == 1) savePageImageLauncher.launch("%s-p%02d.png".format(from.title, pages[0] + 1))
        else savePagesImagesTreeLauncher.launch(null)
    }

    // Every shortcut acts on the focused pane, so the same KeyActions serve both of them.
    editor.keyActions = remember {
        Editor.KeyActions(
            newNote = { guarded { editor.active.newNote() } },
            open = { backstageView = com.neddy.nnotes.ui.BackstageView.HOME; guardedAll { editor.goHomeAll() } },
            save = { saveOrPrompt() },
            saveAs = { launchSaveAs(editor.active) },
            exportPdf = {
                val from = editor.active
                exportOpenPdf(from, null, shareDir = false,
                    onReady = { temp -> pendingExportTemp = temp; savePdfLauncher.launch("${from.title}.pdf") })
            },
            preferences = { backstageView = com.neddy.nnotes.ui.BackstageView.PREFERENCES; guardedAll { editor.goHomeAll() } },
            fullscreen = onToggleFullscreen,
        )
    }

    // A window over this screen that shows messages itself takes them while it is open.
    LaunchedEffect(editor.message, editor.messageHosts) {
        if (editor.messageHosts == 0) editor.showMessage(snackbar)
    }
    // The second pane raises its own messages; surface them through the same snackbar.
    val secondaryMessage = editor.secondary?.message
    val secondaryHosts = editor.secondary?.messageHosts ?: 0
    LaunchedEffect(secondaryMessage, secondaryHosts) {
        if (secondaryMessage != null && secondaryHosts == 0) {
            snackbar.showSnackbar(secondaryMessage)
            editor.secondary?.message = null
        }
    }

    // A PDF or markdown file opened from another app ("Open with"/Share): set up a pending import
    // and land on the backstage so its name dialog appears, exactly like the in-app "Import PDF"
    // button. With no folder chosen yet, fall back to App storage so the explorer renders and the
    // note autosaves. A markdown file becomes a new note whose text it is.
    LaunchedEffect(importUris) {
        if (importUris.isEmpty()) return@LaunchedEffect
        onImportConsumed() // consume once; the body has no suspend point so it runs to completion
        val src = importUris[0]
        val name = displayNameOf(resolver, src)
        val markdown = runCatching { resolver.getType(src) }.getOrNull() in MARKDOWN_TYPES ||
            name?.substringAfterLast('.', "")?.lowercase() in MARKDOWN_EXTENSIONS
        guardedAll {
            if (editor.browseRoot == null) editor.useInternalStorage()
            when {
                importUris.size > 1 -> editor.requestImports(importUris.map(::pendingOf))
                markdown -> editor.requestImport(com.neddy.nnotes.ui.ImportKind.PDF, com.neddy.nnotes.core.util.Paths.stem(name ?: "Document"), src.toString(), sourceName = name ?: "", markdown = true)
                else -> pendingOf(src).let { editor.requestImport(it.kind, it.defaultName, it.uri, it.sourceName, it.mime) }
            }
            backstageView = com.neddy.nnotes.ui.BackstageView.HOME
            editor.goHomeAll()
        }
    }

    // In fullscreen the window runs edge to edge and the swipe-in system bars are transient, so
    // zero the content insets: otherwise their inset animates 0 -> N -> 0 and resizes the canvas,
    // forcing a re-render every time the bars hide. Non-fullscreen keeps the normal bar insets.
    // A DOCKED keyboard lifts only the open panes (the bottom format bar rides right above it) and
    // the snackbar; Home stays put and the keyboard slides over it. A floating keyboard reports no
    // inset. Insets are consumed below so inner imePadding only adds what the bars don't cover.
    val contentInsets = if (fullscreen) WindowInsets(0, 0, 0, 0) else WindowInsets.systemBars
    Scaffold(
        modifier = Modifier.onFocusChanged { editor.focusHeld = it.hasFocus },
        snackbarHost = { SnackbarHost(snackbar, Modifier.windowInsetsPadding(WindowInsets.ime.exclude(contentInsets))) { PillSnackbar(it) } },
        contentWindowInsets = contentInsets,
    ) { inner ->
        // What Preferences on Home hand back to the activity.
        val importCodeTheme = { importCodeThemeLauncher.launch(arrayOf("*/*")) }
        val importFont = { importFontLauncher.launch(arrayOf("*/*")) }
        val backup = { export: Boolean, withNotes: Boolean ->
            exportWithNotes = withNotes
            if (export) exportSettingsLauncher.launch("sponka-${if (withNotes) "backup" else "settings"}-${java.time.LocalDate.now()}.zip")
            else importSettingsLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
        }
        var preferencesOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        val tabActions = com.neddy.nnotes.ui.TabActions(editor, scope, context, readerStack, readerSplit, ::guarded, ::guardedAll, ::openInto, ::openTreeFile, ::showPair, ::openPair)
        // Read-only files can cover both panes, and the recording's note with them.
        val covered = readerStack.isNotEmpty() || readerSplit.size == 2
        fun uncover() {
            readerStack.clear()
            if (readerSplit.size == 2) readerSplit.clear()
        }
        fun openRecordingNote(uri: String) {
            preferencesOpen = false
            uncover()
            tabActions.switchTab(uri)
        }
        /** Wait until no pane is opening or closing a note, or asking about its unsaved changes. */
        suspend fun panesSettled() {
            fun settled() = opensRunning == 0 && guardAction == null && pendingAfterSave == null &&
                listOfNotNull(editor, editor.secondary).none { it.opening || it.savingNote }
            do {
                kotlinx.coroutines.yield() // what was just launched gets to start
                androidx.compose.runtime.snapshotFlow { settled() }.first { it }
                kotlinx.coroutines.yield()
            } while (!settled())
        }
        LaunchedEffect(com.neddy.nnotes.ui.AudioRecording.returnTo) {
            if (com.neddy.nnotes.ui.AudioRecording.returnTo == null) return@LaunchedEffect
            panesSettled()
            editor.settleWrites() // which may yet move the note, as a fork does
            val home = com.neddy.nnotes.ui.AudioRecording.returnTo ?: return@LaunchedEffect
            // Clearing it ends this effect, so the rest runs on its own.
            com.neddy.nnotes.ui.AudioRecording.returnTo = null
            scope.launch {
                val uri = home.uri
                val there = if (uri == null) com.neddy.nnotes.ui.AudioRecording.isShown(home)
                else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { displayNameOf(resolver, Uri.parse(uri)) } != null
                if (!there) { editor.say(resources.getString(R.string.err_recording_note_gone)); return@launch }
                if (uri == null) { preferencesOpen = false; return@launch uncover() }
                openRecordingNote(uri)
                panesSettled()
                if (com.neddy.nnotes.ui.AudioRecording.session == null && !com.neddy.nnotes.ui.AudioRecording.isShown(home)) editor.say(resources.getString(R.string.recording_waits))
            }
        }
        LaunchedEffect(com.neddy.nnotes.ui.AudioRecording.message) {
            val text = com.neddy.nnotes.ui.AudioRecording.message ?: return@LaunchedEffect
            com.neddy.nnotes.ui.AudioRecording.message = null
            editor.say(text)
        }
        Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(contentInsets)) {
            // BASE LAYER: backstage is the root of the stack — always present underneath.
            com.neddy.nnotes.ui.Backstage(
                editor = editor,
                view = backstageView,
                onSelectView = { backstageView = it },
                onExitApp = { (context as? android.app.Activity)?.finish() },
                onImportCodeTheme = importCodeTheme,
                onImportFont = importFont,
                onBackup = backup,
                onImportPdf = { importPdfLauncher.launch(importMimeTypes + arrayOf("application/octet-stream", "application/zip")) }, // .xnote/.xcanvas have no registered type
                onOpenFile = { uri ->
                    val name = displayNameOf(resolver, Uri.parse(uri)).orEmpty()
                    when {
                        com.neddy.nnotes.core.util.ReaderKind.isReadable(name) -> readerStack.add(com.neddy.nnotes.ui.ReaderFile(uri, name))
                        com.neddy.nnotes.core.util.ReaderKind.isUnsupported(name) -> unsupportedFile = name
                        else -> guarded(editor) { openTreeFile(uri) }
                    }
                },
                onPickRoot = { pickRootLauncher.launch(null) },
                // A PDF is shared as the file it is; only a note or a canvas has a second form to offer.
                onShareFile = { uri ->
                    if (kindOf(uri) == com.neddy.nnotes.core.util.DocumentKind.PDF) {
                        shareFile(uri, asPdf = false)
                    } else {
                        pendingShareUri = uri
                        showShareChooser = true
                    }
                },
                onSaveCopyFile = { uris -> saveCopyQueue = uris; nextSaveCopy() },
                onExportFilePdf = { uris -> pdfQueue = uris; nextPdfExport() },
                onOpenSplit = { first, second -> openPair(first, second) },
                onShareFiles = { uris -> shareFiles(uris) },
                onImportIntoNote = { note ->
                    pendingImportInto = note
                    importIntoLauncher.launch(importMimeTypes + arrayOf("application/octet-stream"))
                },
                onOpenBeside = { uri ->
                    editor.currentUri?.takeIf { editor.noteOpen && !editor.isSameDocument(it, uri) }?.let { first -> { openPair(first, uri) } }
                },
                onExportPdfs = { picked, name, onStarted ->
                    pendingPdfs = PendingPdfs(picked, onStarted)
                    val lone = com.neddy.nnotes.ui.lonePdf(picked)
                    if (lone != null) exportPdfLauncher.launch("${com.neddy.nnotes.core.util.DocumentKind.stripSuffix(lone.name)}.pdf")
                    else exportZipLauncher.launch("$name.zip")
                },
                onImportTemplate = { kind ->
                    pendingTemplateKind = kind
                    importTemplateLauncher.launch(arrayOf("*/*"))
                },
                onTemplateFromImage = { kind ->
                    pendingTemplateKind = kind
                    templateFromImageLauncher.launch(arrayOf("image/*"))
                },
            )

            // TOP LAYER: the open panes (toolbar + canvas each), pushed over backstage. Back acts on
            // the focused pane; its handlers live here so — composed after backstage — they win while
            // a note is open.
            val focused = editor.active
            if (focused.noteOpen) {
                editor.prefsVersion // re-read the preferences below whenever they change
                val backDisabled = focused.preferences.disableBackButton
                // Composed first so the in-note handlers below still win; it only stops Back leaving the note.
                BackHandler(enabled = backDisabled) { }
                // While a text box is open, Back commits-or-dismisses it (and hides the keyboard).
                BackHandler(enabled = focused.editingField != null) { focused.commitText() }
                // A live flow caret session ends first (flushing its typing burst).
                BackHandler(enabled = focused.flowEditingActive) { focused.flowText.endSession() }
                // A canvas text box or label being typed in is committed, as on a note.
                val canvasTyping = focused.canvasOpen && focused.infiniteOrNull?.editingField != null
                BackHandler(enabled = canvasTyping) { focused.infinite.commitText(null) }
                // Otherwise Back closes that pane (guarded for unsaved edits); the other one stays.
                BackHandler(enabled = focused.editingField == null && !focused.flowEditingActive && !canvasTyping && !backDisabled) {
                    closePane(focused)
                }
                // Read-only is left before the note is.
                BackHandler(enabled = focused.readOnly && focused.mirrorOf == null && !backDisabled) { focused.toggleReadOnly() }
            }

            val actions = PaneActions(
                fullscreen = fullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onOpenBackstage = {
                    backstageView = com.neddy.nnotes.ui.BackstageView.HOME
                    guardedAll { editor.goHomeAll() }
                },
                onClosePane = { pane -> closePane(pane) },
                onInsertImage = { pane, at ->
                    pendingInsert = PendingInsert(pane, at)
                    insertImageLauncher.launch(arrayOf("image/*"))
                },
                onInsertCanvasImage = { pane, at ->
                    pendingCanvasInsert = PendingInsert(pane, at)
                    insertCanvasImageLauncher.launch(arrayOf("image/*"))
                },
                onTakePhoto = { pane -> takePhoto(pane) },
                onShareImage = { file ->
                    runCatching { launchShare(file, file.nameWithoutExtension, "image/png") }
                        .onFailure { editor.message = context.getString(R.string.err_share_image) }
                },
                onOpenFile = { pane, uri ->
                    val reader = readerFileOf(uri)
                    if (reader != null) readerStack.add(reader) else guarded(pane) { scope.launch { openInto(pane, uri) } }
                },
                onAddStickers = { addStickersLauncher.launch(arrayOf("image/*")) },
                onInsertAudio = { pane ->
                    pendingAudioPane = pane
                    attachAudioLauncher.launch(arrayOf("audio/*", "application/ogg"))
                },
                onSaveAudio = { pane, item ->
                    pendingSaveAudio = pane to item
                    saveAudioLauncher.launch(audioFileName(item))
                },
                onShareAudio = { pane, item ->
                    scope.launch {
                        val shared = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching {
                                val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                                java.io.File(dir, audioFileName(item)).also { item.audio.file.copyTo(it, overwrite = true) }
                            }.getOrNull()
                        }
                        if (shared == null) pane.say(context.getString(R.string.err_share_audio))
                        else runCatching { launchShare(shared, item.name, audioMime(item.audio.ext)) }.onFailure { pane.say(context.getString(R.string.err_share_audio)) }
                    }
                },
                onRecordAudio = { pane ->
                    val mic = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    val wanted = buildList {
                        if (!mic) add(android.Manifest.permission.RECORD_AUDIO)
                        if (android.os.Build.VERSION.SDK_INT >= 33 &&
                            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) add(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                    if (mic && wanted.isEmpty()) {
                        pane.startRecording()
                    } else if (mic && !askedNotifications) {
                        askedNotifications = true
                        pendingRecordPane = pane
                        recordPermissions.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO) + wanted)
                    } else if (mic) {
                        pane.startRecording()
                    } else {
                        pendingRecordPane = pane
                        recordPermissions.launch(wanted.toTypedArray())
                    }
                },
                onImportTemplate = { kind ->
                    pendingTemplateKind = kind
                    importTemplateLauncher.launch(arrayOf("*/*"))
                },
                onTemplateFromImage = { kind ->
                    pendingTemplateKind = kind
                    templateFromImageLauncher.launch(arrayOf("image/*"))
                },
                onSharePages = { pane, pages, asPdf -> sharePages(pane, pages, asPdf) },
                onSavePagesAsPdf = { pane, pages -> savePagesAsPdf(pane, pages) },
                onSavePagesAsImages = { pane, pages -> savePagesAsImages(pane, pages) },
                onInsertPages = { pane, kind, at ->
                    when (kind) {
                        com.neddy.nnotes.ui.PageInsert.FILE -> {
                            pendingPageInsert = PendingPageInsert(pane, at)
                            insertPagesLauncher.launch(importMimeTypes + arrayOf("application/octet-stream"))
                        }
                        com.neddy.nnotes.ui.PageInsert.IMAGE -> {
                            pendingImagePage = PendingPageInsert(pane, at)
                            imagePageLauncher.launch(arrayOf("image/*"))
                        }
                        com.neddy.nnotes.ui.PageInsert.PHOTO -> takePagePhoto(pane, at)
                    }
                },
                onImagePage = { pane ->
                    pendingImagePage = PendingPageInsert(pane, pane.pageIndex + 1)
                    imagePageLauncher.launch(arrayOf("image/*"))
                },
            )
            LaunchedEffect(Unit) {
                if (!openLastNote || editor.noteOpen || editor.onboardingOpen || previewUri != null || shared != null || importUris.isNotEmpty()) return@LaunchedEffect
                val root = editor.browseRoot ?: return@LaunchedEffect
                val last = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { editor.recentEntries(root) }.firstOrNull() ?: return@LaunchedEffect
                if (!editor.noteOpen) openTreeFile(last.entry.documentUri)
            }
            // A file from "Open with" opens as a preview tab: a copy in the cache, since the read grant ends with the intent.
            LaunchedEffect(previewUri) {
                val src = previewUri ?: return@LaunchedEffect
                onPreviewConsumed() // consumed before any suspend point, which the key change would cancel
                scope.launch {
                    val copy = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        previewName(resolver, src)?.let { name -> com.neddy.nnotes.ui.copyToPreview(context, src, name)?.let { it.toString() to name } }
                    }
                    if (copy == null) { editor.message = resources.getString(R.string.err_open_note); return@launch }
                    val (uri, name) = copy
                    if (editor.browseRoot == null) editor.useInternalStorage()
                    // A PDF previews in the note editor, read-only.
                    val pdf = com.neddy.nnotes.core.util.DocumentKind.ofName(name) == com.neddy.nnotes.core.util.DocumentKind.PDF
                    if (editor.tabIndex(uri) < 0) editor.setTabs(editor.openTabs + com.neddy.nnotes.settings.OpenTab(uri = uri, name = name, reading = pdf))
                    tabActions.switchTab(uri)
                }
            }
            // A split reader left with no note beside it goes on alone, full screen.
            val besideFits = editor.noteOpen && editor.secondary?.noteOpen != true
            LaunchedEffect(readerSplit.size, besideFits) {
                if (readerSplit.size == 1 && !besideFits) readerStack.add(readerSplit.removeAt(0))
            }
            // The divider of a split tab on screen is kept with it, once it settles.
            val shownPair = editor.shownUri?.takeIf { editor.inSplit || (editor.noteOpen && readerSplit.size == 1) }?.let(editor::tabPair)
            LaunchedEffect(shownPair?.first, editor.splitRatio) {
                if (shownPair == null) return@LaunchedEffect
                kotlinx.coroutines.delay(400)
                editor.setPairRatio(shownPair.first, editor.splitRatio)
            }
            val tabDrop = remember { com.neddy.nnotes.ui.TabDropOut() }
            val tabStrip: @Composable () -> Unit = {
                editor.prefsVersion // re-read the preferences below whenever they change
                val tabs = editor.openTabs
                val pane = editor.active
                val reader = readerStack.lastOrNull()
                val second = editor.secondary?.takeIf { it.noteOpen }
                // Stacked panes never share a bar, so the switch is only offered side by side.
                val sideBySide = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                var openingNote by remember { mutableStateOf(false) }
                if (openingNote) {
                    com.neddy.nnotes.ui.OpenNoteDialog(editor, onDismiss = { openingNote = false }) { uri ->
                        openingNote = false
                        editor.active.openInPane?.invoke(uri)
                    }
                }
                var renamingTab by remember { mutableStateOf<com.neddy.nnotes.settings.OpenTab?>(null) }
                renamingTab?.let { tab ->
                    val readable = com.neddy.nnotes.core.util.ReaderKind.isReadable(tab.name)
                    val failed = stringResource(R.string.err_rename_note)
                    com.neddy.nnotes.ui.RenameDialog(
                        initial = if (readable) tab.name.substringBeforeLast('.') else com.neddy.nnotes.core.util.DocumentKind.stripSuffix(tab.name),
                        onDismiss = { renamingTab = null },
                        onConfirm = { name ->
                            renamingTab = null
                            val fileName = if (readable) name.trim() + "." + tab.name.substringAfterLast('.')
                            else com.neddy.nnotes.core.util.DocumentKind.renamed(name.trim(), tab.name)
                            if (!editor.renameDocument(tab.uri, fileName)) editor.message = failed
                        },
                    )
                }
                if (if (reader != null) com.neddy.nnotes.ui.tabsShown(editor) else com.neddy.nnotes.ui.stripShown(editor)) {
                    com.neddy.nnotes.ui.TabStrip(
                        tabs = tabs,
                        shown = reader?.uri ?: (pane.mirrorOf ?: pane).shownUri,
                        onScreen = reader?.let { listOf(it.uri) } ?: editor.openPanes.mapNotNull { it.shownUri },
                        same = editor::isSameDocument,
                        onSelect = { tabActions.switchTab(it.uri) },
                        onClose = { tabActions.closeTab(it.uri) },
                        onMove = { t, to -> editor.moveTab(t.uri, to) },
                        onMoveFirst = { editor.moveTabFirst(it.uri) },
                        onSplit = { tabActions.splitTab(it.uri) },
                        onSplitSelf = { pane.splitWithItself() }.takeIf { reader == null && readerSplit.isEmpty() && pane.canSplitWithItself },
                        onSwap = { lead ->
                            if (second != null && editor.tabPair(lead.uri)?.second?.let { tabActions.shownIn(it) } === second) tabActions.swapSides()
                            else editor.swapTabPair(lead.uri)
                        },
                        onUnsplit = { lead ->
                            if (second != null && editor.tabPair(lead.uri)?.second?.let { tabActions.shownIn(it) } === second) closePane(second)
                            else {
                                editor.tabPair(lead.uri)?.let { p -> readerSplit.removeAll { r -> editor.isSameDocument(r.uri, p.first) || editor.isSameDocument(r.uri, p.second) } }
                                editor.unpairTab(lead.uri)
                            }
                        },
                        onCloseSplit = second?.let { p -> { closePane(p) } },
                        onColor = { t, c -> editor.colorTab(t.uri, c) },
                        onCloseOthers = { editor.keepOnlyTabs(listOfNotNull(reader?.uri) + readerSplit.map { it.uri } + editor.openPanes.mapNotNull { it.shownUri }) },
                        onOpenNote = { openingNote = true },
                        onCreate = { editor.createRequest = it },
                        onImport = { importPdfLauncher.launch(importMimeTypes + arrayOf("application/octet-stream", "application/zip")) },
                        shareBar = editor.preferences.shareSplitToolbar.takeIf { second != null && sideBySide },
                        onShareBar = { editor.applyHomePreferences(editor.preferences.copy(shareSplitToolbar = it)) },
                        onRename = { renamingTab = it },
                        onPin = { editor.pinTab(it.uri, !it.pinned) },
                        tray = editor.tray,
                        prefs = editor.preferences,
                        onPrefs = editor::applyHomePreferences,
                        onOpenPreferences = { preferencesOpen = true },
                        drop = tabDrop,
                        onDropOut = { t, first -> tabActions.splitTab(t.uri, before = first) },
                    )
                }
                if (reader == null && pane.noteOpen && pane.oldFormatOpen) com.neddy.nnotes.ui.OldFormatBar(pane)
            }
            SplitHost(editor, actions, readerSplit, tabStrip, tabDrop, tabActions::swapSides) { file, modifier ->
                Box(modifier) {
                    androidx.compose.runtime.key(file.uri) {
                        com.neddy.nnotes.ui.ReaderScreen(editor, file, actions.fullscreen, actions.onToggleFullscreen, onClose = { editor.unpairTab(file.uri); readerSplit.remove(file) }, onWikiLink = tabActions::followWikiLink)
                    }
                }
            }

            readerStack.lastOrNull()?.let { file ->
                // A read-only file is a tab like a note, shown under the same strip.
                LaunchedEffect(file.uri) {
                    if (editor.tabIndex(file.uri) < 0) editor.setTabs(editor.openTabs + com.neddy.nnotes.settings.OpenTab(file.uri, file.name))
                }
                Column(Modifier.fillMaxSize()) {
                    tabStrip()
                    Box(Modifier.weight(1f)) {
                        androidx.compose.runtime.key(file.uri) {
                            com.neddy.nnotes.ui.ReaderScreen(
                                editor = editor,
                                file = file,
                                fullscreen = actions.fullscreen,
                                onToggleFullscreen = actions.onToggleFullscreen,
                                onClose = { readerStack.removeLastOrNull() },
                                onWikiLink = tabActions::followWikiLink,
                            )
                        }
                        // A tab dragged out of this strip splits beside the file, as over the panes.
                        val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                        com.neddy.nnotes.ui.TabDropZones(tabDrop, landscape, 0.5f)
                    }
                }
            }

            SideEffect { editor.tray.cast.covered = preferencesOpen || readerStack.isNotEmpty() }
            if (preferencesOpen) {
                com.neddy.nnotes.ui.PreferencesWindow(
                    editor, importCodeTheme, importFont, backup,
                    onOpenAbout = {
                        preferencesOpen = false
                        guardedAll {
                            readerStack.clear()
                            backstageView = com.neddy.nnotes.ui.BackstageView.ABOUT
                            editor.goHomeAll()
                        }
                    },
                    onClose = { preferencesOpen = false },
                )
            }
            TimersBar(editor.tray)
            if (shared != null) {
                LaunchedEffect(shared) {
                    preferencesOpen = false
                    if (editor.browseRoot == null) editor.useInternalStorage()
                }
                com.neddy.nnotes.ui.SharedContentDialogs(editor, shared, open = { uri, then -> uncover(); tabActions.switchTab(uri, then) }, onDone = onSharedDone)
            }
            com.neddy.nnotes.ui.AudioRecording.session?.takeIf { it.owner == null || covered }?.let { recording ->
                RecordingBar(
                    recording,
                    onOpen = { if (recording.owner != null) uncover() else recording.home.uri?.let(::openRecordingNote) ?: editor.say(resources.getString(R.string.err_recording_note_gone)) },
                    onStop = { com.neddy.nnotes.ui.AudioRecording.stop(); uncover() },
                )
            }
        }
    }
    // A PDF another app has written to since nnotes last did: which version it opens as is asked first.
    listOfNotNull(editor, editor.secondary).forEach { pane ->
        if (pane.pdfConflict != null) {
            com.neddy.nnotes.ui.SheetDialog(
                title = stringResource(R.string.pdf_changed_title),
                onDismiss = { pane.leavePdfConflict() },
                width = 360.dp,
                text = stringResource(R.string.pdf_changed_body),
                gap = 8.dp,
                foot = { com.neddy.nnotes.ui.SheetButton(stringResource(R.string.cancel), Modifier.fillMaxWidth()) { pane.leavePdfConflict() } },
            ) {
                com.neddy.nnotes.ui.DialogChoice(stringResource(R.string.pdf_changed_keep_theirs), stringResource(R.string.pdf_changed_keep_theirs_detail)) {
                    scope.launch { pane.keepTheirPdf() }
                }
                com.neddy.nnotes.ui.DialogChoice(stringResource(R.string.pdf_changed_keep_ours), stringResource(R.string.pdf_changed_keep_ours_detail)) {
                    scope.launch { pane.keepOurPdf() }
                }
            }
        }
        // The same of a PDF being made into a note: which version the note is made from.
        pane.pdfVersionQuestion?.let { asked ->
            com.neddy.nnotes.ui.SheetDialog(
                title = stringResource(if (asked.several) R.string.pdf_changed_some_title else R.string.pdf_changed_title),
                onDismiss = { pane.answerPdfVersion(null) },
                width = 360.dp,
                text = stringResource(if (asked.several) R.string.pdf_changed_notes_body else R.string.pdf_changed_note_body),
                gap = 8.dp,
                foot = { com.neddy.nnotes.ui.SheetButton(stringResource(R.string.cancel), Modifier.fillMaxWidth()) { pane.answerPdfVersion(null) } },
            ) {
                com.neddy.nnotes.ui.DialogChoice(stringResource(R.string.pdf_changed_keep_theirs), stringResource(R.string.pdf_changed_keep_theirs_detail)) {
                    pane.answerPdfVersion(com.neddy.nnotes.ui.PdfVersion.THEIRS)
                }
                com.neddy.nnotes.ui.DialogChoice(stringResource(R.string.pdf_changed_note_ours), stringResource(R.string.pdf_changed_note_ours_detail)) {
                    pane.answerPdfVersion(com.neddy.nnotes.ui.PdfVersion.OURS)
                }
            }
        }
    }
    if (showShareChooser) {
        val shareUri = pendingShareUri
        // Remembered because resolving the kind is a SAF query, and this is composition.
        val shareSuffix = remember(shareUri) {
            shareUri?.let { kindOf(it).suffix } ?: com.neddy.nnotes.core.util.DocumentKind.NOTE.suffix
        }
        val share = { asPdf: Boolean -> showShareChooser = false; pendingShareUri = null; shareUri?.let { shareFile(it, asPdf) } }
        com.neddy.nnotes.ui.SheetDialog(
            title = stringResource(R.string.share_note),
            onDismiss = { showShareChooser = false; pendingShareUri = null },
            text = stringResource(R.string.share_as, shareUri?.let { stemOf(it) } ?: ""),
            foot = {
                com.neddy.nnotes.ui.DialogButtons {
                    DialogButton(stringResource(R.string.file_of_kind, shareSuffix), com.neddy.nnotes.ui.ButtonKind.CHOICE) { share(false) }
                    DialogButton("PDF", com.neddy.nnotes.ui.ButtonKind.CHOICE) { share(true) }
                }
                com.neddy.nnotes.ui.SheetButton(stringResource(R.string.cancel), Modifier.fillMaxWidth()) { showShareChooser = false; pendingShareUri = null }
            },
        )
    }
    pendingBackup?.let { backup ->
        com.neddy.nnotes.ui.ImportBackupDialog(backup.hasNotes, onDismiss = { pendingBackup = null }) { withSettings, withNotes ->
            if (withSettings) editor.applySettingsBackup(backup)
            val uri = pendingBackupUri
            if (withNotes && uri != null) scope.launch {
                val folder = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { resolver.openInputStream(uri)?.use { editor.restoreNotes(it) } }.getOrNull()
                }
                editor.relistTree()
                editor.message = if (folder != null) resources.getString(R.string.notes_restored, folder) else resources.getString(R.string.err_restore_notes)
            }
        }
    }
    unsupportedFile?.let { name ->
        com.neddy.nnotes.ui.SheetDialog(
            title = stringResource(R.string.unsupported_file_title),
            onDismiss = { unsupportedFile = null },
            text = stringResource(R.string.unsupported_file_body, name),
            foot = { com.neddy.nnotes.ui.SheetButton(stringResource(R.string.close), Modifier.fillMaxWidth()) { unsupportedFile = null } },
        )
    }
    guardAction?.let { request ->
        val guarded = request.editor
        val action = request.action
        com.neddy.nnotes.ui.SheetDialog(
            title = stringResource(R.string.unsaved_changes),
            onDismiss = { guardAction = null },
            text = stringResource(R.string.unsaved_changes_prompt, guarded.title),
            foot = {
                com.neddy.nnotes.ui.DialogButtons {
                    DialogButton(stringResource(R.string.discard), com.neddy.nnotes.ui.ButtonKind.DISCARD) { guardAction = null; action() }
                    DialogButton(stringResource(R.string.cancel)) { guardAction = null }
                    DialogButton(stringResource(R.string.save), com.neddy.nnotes.ui.ButtonKind.CONFIRM) {
                        guardAction = null
                        val uri = guarded.currentUri
                        if (uri != null && com.neddy.nnotes.ui.isPreviewUri(uri)) {
                            savePreview(guarded, uri)
                        } else if (uri != null) {
                            // Off-thread: what the prompt was guarding runs once the bytes have landed.
                            guarded.saveToThen(uri) { action() }
                        } else {
                            pendingAfterSave = action
                            launchSaveAs(guarded)
                        }
                    }
                }
            },
        )
    }
    askHiddenLayers?.let { export ->
        com.neddy.nnotes.ui.HiddenLayersDialog(editor.preferences.pdfAllLayers, onDismiss = { askHiddenLayers = null }, onExport = export)
    }
    exportProgress?.let { p ->
        PdfExportDialog(done = p.done, total = p.total, counting = p.counting, onCancel = {
            exportCancel?.set(true) // abort this export's page loop AND its write stream
            exportProgress = null   // hide at once; the job then discards the half-written temp
        })
    }
    editor.batchExport?.let { p -> PdfBatchExportDialog(p) { editor.cancelBatchExport() } }
    // Either pane may be importing: a PDF inserted into its note.
    val importer = editor.takeIf { it.importing } ?: editor.secondary?.takeIf { it.importing }
    // Not while it waits on which version of a changed PDF to take: that dialog stands alone.
    if (importer != null && importer.pdfVersionQuestion == null) {
        // A batch counts files, so it gets a determinate ring; a single import has nothing to count.
        val batch = importer.importProgress
        if (batch != null) PdfImportBatchDialog(batch.done, batch.total) { importer.cancelImportInProgress() }
        else PdfImportDialog(
            label = importer.busyWith ?: if (importer.pendingImport?.markdown == true) R.string.importing_markdown else R.string.importing_pdf,
            onCancel = { importer.cancelImportInProgress() }, // the stream-copy stops at its next buffer
        )
    }
    // Tapping a note reads it off-thread (editor.opening). Only show the spinner once the read has run
    // long enough to matter, so opening a small note never flashes a dialog; a big PDF gets the loader.
    var showOpening by remember { mutableStateOf(false) }
    val opening = editor.opening || editor.secondary?.opening == true
    LaunchedEffect(opening) {
        if (opening) { delay(160); showOpening = opening } else showOpening = false
    }
    if (showOpening && opening) {
        SpinnerDialog(stringResource(R.string.opening_note), onCancel = {
            // Discard whichever pane's note is still being read when it returns.
            editor.cancelOpenInProgress()
            editor.secondary?.cancelOpenInProgress()
            showOpening = false // dismiss at once; opening clears as the reads unwind
        })
    }
    // A dirty note is flushed off-thread on close/pause; show the saving overlay only once the write is
    // slow enough to matter, so closing a small note never flashes a dialog.
    var showSaving by remember { mutableStateOf(false) }
    val saving = editor.savingNote || editor.secondary?.savingNote == true
    LaunchedEffect(saving) {
        if (saving) { delay(160); showSaving = saving } else showSaving = false
    }
    if (showSaving && saving) SavingDialog()
}

/** A pending "unsaved changes" prompt: the pane it asks about, and what to run once it's settled. */
private class GuardRequest(val editor: Editor, val action: () -> Unit)

/** A picked image on its way into [editor], at [at] when a long-press chose the spot. */
private class PendingInsert(val editor: Editor, val at: com.neddy.nnotes.core.geometry.Pt?)

/** Pages about to go into [editor] before page [at], once a picker or the camera returns. */
private class PendingPageInsert(val editor: Editor, val at: Int)

/** A photo being taken into [file]: for [editor]'s page [page] when set, else placed at [at]. */
private class PendingPagePhoto(val editor: Editor, val file: java.io.File, val page: Int)

/** Side-panel pages of [editor] waiting on a SAF "Save as" destination. */
private class PendingPages(val editor: Editor, val pages: List<Int>)

/** Explorer picks waiting on the file their PDFs go to; [onStarted] runs once one is chosen. */
private class PendingPdfs(val picked: List<com.neddy.nnotes.ui.BrowseEntry>, val onStarted: () -> Unit)

/**
 * A running PDF export's progress: [done] of [total], and what those are. [counting] exists because
 * a canvas has no pages to count — it exports as one, and reports the items it is drawing instead —
 * so the dialog cannot assume the unit. `total < 0` marks the final write phase, where [done] is a
 * 0..1000 permille of the output bytes.
 */
private class ExportProgress(val done: Int, val total: Int, val counting: String) {
    companion object {
        /** What a document of [kind] counts on its way out. */
        fun countingFor(kind: com.neddy.nnotes.core.util.DocumentKind): String =
            if (kind == com.neddy.nnotes.core.util.DocumentKind.CANVAS) "item" else "page"
    }
}

/** Tells [onTouch] of every touch that reaches the page itself, watched on the way in and never consumed. */
private fun Modifier.onPageTouch(editor: Editor, onTouch: () -> Unit): Modifier = pointerInput(editor) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        onTouch()
    }
}

/**
 * A tap here, or any pen stroke, lets the side panel's page selection go; a finger that scrolls or
 * pinches keeps it. Watched on the way in and never consumed, so whatever is under it still acts.
 */
private fun Modifier.endsPageSelection(editor: Editor): Modifier = pointerInput(editor) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!editor.inPageSelectionMode) return@awaitEachGesture
        if (down.type == PointerType.Stylus || down.type == PointerType.Eraser) {
            editor.clearPageSelection()
            return@awaitEachGesture
        }
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.changes.any { it.id != down.id && it.pressed }) return@awaitEachGesture
            val c = e.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
            if (!c.pressed) {
                editor.clearPageSelection()
                return@awaitEachGesture
            }
        }
    }
}

/**
 * What a pane can ask the screen around it to do: open a SAF picker, run an export, or change the
 * window. Each callback takes the pane it is acting for, because in a split there are two of them
 * and a picker's result has to come back to the one that opened it.
 */
private class PaneActions(
    val fullscreen: Boolean,
    val onToggleFullscreen: () -> Unit,
    /** Leave for the backstage, closing every open pane. */
    val onOpenBackstage: () -> Unit,
    /** Close just this pane, leaving the other one to fill the window. */
    val onClosePane: (Editor) -> Unit,
    val onInsertImage: (Editor, com.neddy.nnotes.core.geometry.Pt?) -> Unit,
    val onInsertCanvasImage: (Editor, com.neddy.nnotes.core.geometry.Pt?) -> Unit,
    /** Take a photo with the camera app and place it like an inserted picture, on the canvas when [Editor.canvasOpen]. */
    val onTakePhoto: (Editor) -> Unit,
    val onAddStickers: () -> Unit,
    val onInsertAudio: (Editor) -> Unit,
    val onRecordAudio: (Editor) -> Unit,
    val onSaveAudio: (Editor, com.neddy.nnotes.core.model.AudioItem) -> Unit,
    val onShareAudio: (Editor, com.neddy.nnotes.core.model.AudioItem) -> Unit,
    /** Hand a PNG the pane rendered (a selection or a capture) to the share sheet. */
    val onShareImage: (java.io.File) -> Unit,
    /** Open a stored note in [Editor]'s pane, as a tap on it in the explorer would. */
    val onOpenFile: (Editor, String) -> Unit,
    val onImportTemplate: (com.neddy.nnotes.core.template.TemplateKind) -> Unit,
    val onTemplateFromImage: (com.neddy.nnotes.core.template.TemplateKind) -> Unit,
    val onSharePages: (Editor, List<Int>, Boolean) -> Unit,
    val onSavePagesAsPdf: (Editor, List<Int>) -> Unit,
    val onSavePagesAsImages: (Editor, List<Int>) -> Unit,
    val onInsertPages: (Editor, com.neddy.nnotes.ui.PageInsert, Int) -> Unit,
    /** Pick an image and add it as a page after the current one. */
    val onImagePage: (Editor) -> Unit,
)

/** A recording's file name when it leaves the app: its name, made safe for any folder, and its format. */
private fun audioFileName(item: com.neddy.nnotes.core.model.AudioItem): String {
    val stem = item.name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().ifEmpty { "recording" }.take(96)
    return "$stem.${item.audio.ext}"
}

/** The type another app is told a recording's file is. */
private fun audioMime(ext: String): String = when (ext.lowercase()) {
    "m4a", "mp4" -> "audio/mp4"
    "aac" -> "audio/aac"
    "mp3" -> "audio/mpeg"
    "ogg" -> "audio/ogg"
    "opus" -> "audio/opus"
    "flac" -> "audio/flac"
    "wav" -> "audio/wav"
    "amr" -> "audio/amr"
    "3gp" -> "audio/3gpp"
    "webm" -> "audio/webm"
    else -> "audio/*"
}

/** Neither pane of a split may be squeezed below this share of the split axis. */
private const val MIN_PANE_RATIO = 0.18f

/** How wide the divider is to a finger. Mostly empty around the line, so it is easy to catch. */
private val DIVIDER = 16.dp

/** The line drawn down the middle of the divider, the same weight as a pane's focus line. */
private val DIVIDER_LINE = 2.dp

/** The hairline along the top of each split pane, in the accent over the focused one. */
private val FOCUS_LINE = 2.dp

/**
 * Makes the open panes opaque to touch. Compose stops hit-testing lower siblings once a higher one
 * is hit, so this node — hit anywhere over the panes — keeps a tap that no child handled from
 * reaching the backstage composed underneath. It never consumes, so children still see every event.
 */
private val SwallowTouches = Modifier.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial)
    }
}

/**
 * Lays the open panes over the backstage. Both open is a split: side by side in landscape, stacked
 * in portrait, with a draggable divider between them. One open is that pane full-screen, and none
 * leaves the backstage showing.
 *
 * The panes are placed by offset and size inside one Box rather than by a Row that becomes a Column,
 * so a pane keeps its composition node — and with it its canvas view, raster caches and GL context —
 * when the split opens, closes or the device turns.
 *
 * Side by side, the panes share one bar along the window's edge, holding the focused pane's tools,
 * and one layer of in-window menus over it all. Stacked, each pane keeps a bar of its own.
 */
@Composable
private fun SplitHost(
    editor: Editor,
    actions: PaneActions,
    readers: List<com.neddy.nnotes.ui.ReaderFile>,
    tabStrip: @Composable () -> Unit,
    tabDrop: com.neddy.nnotes.ui.TabDropOut,
    onSwap: () -> Unit,
    reader: @Composable (com.neddy.nnotes.ui.ReaderFile, Modifier) -> Unit,
) {
    val second = editor.secondary
    // One reader takes the second slot beside the note; two cover both panes, which stay composed underneath.
    val besideReader = readers.singleOrNull()?.takeIf { editor.noteOpen && second?.noteOpen != true }
    val readerPair = readers.takeIf { it.size == 2 }
    var readerPairRatio by remember { mutableStateOf(0.5f) }
    val split = editor.noteOpen && (second?.noteOpen == true || besideReader != null)
    // A pane that closed on its own leaves the other one full-screen; once neither is open the
    // second editor is released, freeing its canvas and GL surfaces.
    LaunchedEffect(editor.noteOpen, second?.noteOpen) {
        if (second != null && !second.noteOpen) editor.releaseClosedSecondary()
    }
    if (!editor.noteOpen && second?.noteOpen != true && readerPair == null) return

    val sideBySide = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // Only two notes side by side share a bar; a reader beside a note keeps the note's own.
    editor.prefsVersion // re-read the preferences below whenever they change
    val shared = editor.preferences.shareSplitToolbar && split && sideBySide && second?.noteOpen == true
    val splitBar = remember { com.neddy.nnotes.ui.SplitBar() }
    val firstSeat = remember(splitBar) { com.neddy.nnotes.ui.SplitSeat(splitBar, first = true) }
    val secondSeat = remember(splitBar) { com.neddy.nnotes.ui.SplitSeat(splitBar, first = false) }
    val window = androidx.compose.ui.platform.LocalView.current
    val sharedMenus = remember(window) { com.neddy.nnotes.ui.glass.GlassMenus(window) }
    val ratio = editor.splitRatio.coerceIn(MIN_PANE_RATIO, 1f - MIN_PANE_RATIO)
    Column(Modifier.fillMaxSize().then(SwallowTouches)) {
        if (readerPair == null) tabStrip()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().imePadding()) {
            val fullW = maxWidth
            val fullH = maxHeight
            val full = if (sideBySide) fullW else fullH
            // Panes fill the split axis. The divider floats over the seam, so no gap shows beside the toolbars.
            val firstExtent = if (split) full * ratio else full
            val secondExtent = if (split) full - firstExtent else full

            /** Sizes a pane to [extent] along the split axis and the whole window across it. */
            fun paneSize(extent: Dp) = Modifier.size(
                if (sideBySide) extent else fullW,
                if (sideBySide) fullH else extent,
            )

            /** Offsets a pane [along] the split axis from the top-left of the editor area. */
            fun paneOffset(along: Dp) = Modifier.offset(
                x = if (sideBySide) along else 0.dp,
                y = if (sideBySide) 0.dp else along,
            )

            // Swapped, the second pane takes the first place and the first pane the second.
            // Both panes always carry an offset, even 0: dropping it on a swap left the pane on the left deaf to touch.
            val swapped = split && editor.splitSwapped && second?.noteOpen == true
            if (editor.noteOpen) {
                EditorPane(
                    editor = editor,
                    app = editor,
                    actions = actions,
                    closable = split,
                    seat = (if (swapped) secondSeat else firstSeat).takeIf { shared },
                    menus = sharedMenus.takeIf { shared },
                    modifier = if (swapped) paneOffset(firstExtent).then(paneSize(secondExtent)) else paneOffset(0.dp).then(paneSize(firstExtent)),
                )
            }
            if (second?.noteOpen == true) {
                EditorPane(
                    editor = second,
                    app = editor,
                    actions = actions,
                    closable = split,
                    seat = (if (swapped) firstSeat else secondSeat).takeIf { shared },
                    menus = sharedMenus.takeIf { shared },
                    modifier = if (swapped) paneOffset(0.dp).then(paneSize(firstExtent)) else paneOffset(if (split) firstExtent else 0.dp).then(paneSize(secondExtent)),
                )
            }
            if (besideReader != null) reader(besideReader, paneOffset(firstExtent).then(paneSize(secondExtent)))
            // Composed last so it sits over both panes and catches the drag before either of them.
            if (split) {
                SplitDivider(
                    sideBySide = sideBySide,
                    extentPx = with(LocalDensity.current) { full.toPx() },
                    ratio = editor.splitRatio,
                    onRatio = { editor.splitRatio = it },
                    onSwap = onSwap.takeIf { second?.noteOpen == true },
                    modifier = paneOffset((firstExtent - DIVIDER / 2).coerceAtLeast(0.dp))
                        .then(paneSize(DIVIDER)),
                )
            }
            if (readerPair != null) {
                val pairFirst = full * readerPairRatio.coerceIn(MIN_PANE_RATIO, 1f - MIN_PANE_RATIO)
                Box(Modifier.fillMaxSize().then(SwallowTouches)) {
                    reader(readerPair[0], paneSize(pairFirst))
                    reader(readerPair[1], paneOffset(pairFirst).then(paneSize(full - pairFirst)))
                    SplitDivider(
                        sideBySide = sideBySide,
                        extentPx = with(LocalDensity.current) { full.toPx() },
                        ratio = readerPairRatio,
                        onRatio = { readerPairRatio = it },
                        modifier = paneOffset((pairFirst - DIVIDER / 2).coerceAtLeast(0.dp)).then(paneSize(DIVIDER)),
                    )
                }
            }
            // Two readers cover both notes, so the bar of the notes under them stays away too.
            if (shared && readerPair == null) {
                val active = editor.active
                val reading = !active.canvasOpen && active.readOnly
                // Fading away for a read-only pane, the bar keeps the tools it last showed.
                var last by remember { mutableStateOf(active) }
                SideEffect { if (!reading) last = active }
                val shown = if (reading && last.noteOpen) last else active
                com.neddy.nnotes.ui.SplitToolbar(
                    splitBar,
                    bar = {
                        key(shown) {
                            CompositionLocalProvider(com.neddy.nnotes.ui.glass.LocalGlassMenus provides sharedMenus.takeUnless { shown.canvasOpen }) {
                                PaneBar(shown, actions, closable = true)
                            }
                        }
                    },
                    reading = reading || com.neddy.nnotes.ui.toolbarAway(editor),
                    onPlace = editor::placeToolbar,
                    // Below the panes' focus lines, which a split tab stands in for.
                    modifier = Modifier.padding(top = if (editor.shownUri?.let(editor::tabPair) == null) FOCUS_LINE else 0.dp),
                )
                com.neddy.nnotes.ui.glass.GlassMenuLayer(sharedMenus)
            }
            if (readerPair == null) com.neddy.nnotes.ui.TabDropZones(tabDrop, sideBySide, if (split) ratio else 0.5f)
        }
    }
}

/** The bar of [editor]'s document: the canvas's own on a canvas, the note's on a note. */
@Composable
private fun PaneBar(editor: Editor, actions: PaneActions, closable: Boolean) {
    val onClose = if (closable) ({ actions.onClosePane(editor) }) else null
    if (editor.canvasOpen) {
        // The canvas is drawn by OpenGL, which glass cannot see through, so its chrome stays solid.
        CompositionLocalProvider(com.neddy.nnotes.ui.glass.LocalGlassLook provides com.neddy.nnotes.ui.glass.GlassLook()) {
            com.neddy.nnotes.ui.InfiniteToolbar(
                editor.infinite,
                fullscreen = actions.fullscreen,
                onToggleFullscreen = actions.onToggleFullscreen,
                onOpenBackstage = actions.onOpenBackstage,
                onInsertImage = { actions.onInsertCanvasImage(editor, null) },
                onClosePane = onClose,
                onInsertAudio = { actions.onInsertAudio(editor) },
                onRecordAudio = { actions.onRecordAudio(editor) },
                onTakePhoto = { actions.onTakePhoto(editor) },
                owner = editor,
            )
        }
    } else {
        Box(Modifier.endsPageSelection(editor)) {
            Toolbar(
                editor,
                fullscreen = actions.fullscreen,
                onToggleFullscreen = actions.onToggleFullscreen,
                onOpenBackstage = actions.onOpenBackstage,
                onInsertImage = { actions.onInsertImage(editor, null) },
                onAddStickers = actions.onAddStickers,
                onClosePane = onClose,
                onImportTemplate = { actions.onImportTemplate(com.neddy.nnotes.core.template.TemplateKind.PAGE) },
                onInsertAudio = { actions.onInsertAudio(editor) },
                onRecordAudio = { actions.onRecordAudio(editor) },
                onTakePhoto = { actions.onTakePhoto(editor) },
                onImagePage = { actions.onImagePage(editor) },
            )
        }
    }
}

/**
 * One pane: its toolbar over its canvas, with the menus and overlays that belong to that document.
 * A paged note and an infinite canvas get different chrome, since the paged toolbar is mostly pages,
 * viewing modes and text, none of which mean anything on a canvas.
 *
 * [app] is the primary editor, which owns the split; [editor] is this pane's own. Touching anywhere
 * in the pane gives it the focus, so the keyboard and the file actions follow the pen. With a
 * [seat], the window draws the bar across the split and [menus] over both panes.
 */
@Composable
private fun EditorPane(
    editor: Editor,
    app: Editor,
    actions: PaneActions,
    closable: Boolean,
    seat: com.neddy.nnotes.ui.SplitSeat? = null,
    menus: com.neddy.nnotes.ui.glass.GlassMenus? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val activity = LocalActivity.current as ComponentActivity
    val focusRequester = remember { FocusRequester() }
    val focused = app.active === editor
    val chrome = remember(editor) { com.neddy.nnotes.ui.ReadingChrome() }
    val barAway = com.neddy.nnotes.ui.toolbarAway(app)
    SideEffect { editor.openInPane = { uri -> actions.onOpenFile(editor, uri) } }
    // This pane owns the keyboard while it is the focused one; (re)grab it as that changes.
    LaunchedEffect(focused, editor.noteOpen) {
        if (focused && editor.noteOpen) runCatching { focusRequester.requestFocus() }
    }
    // Focus that lands nowhere (a field closing, a tab switch, a return to the app) comes back here.
    val focusLost = LocalWindowInfo.current.isWindowFocused && !app.focusHeld
    LaunchedEffect(focused, editor.noteOpen, focusLost) {
        if (focused && editor.noteOpen && focusLost) runCatching { focusRequester.requestFocus() }
    }
    // A touch on the page takes the keyboard back from a field, unless the page is taking typing itself.
    val pageTakesKeys = {
        val canvas = editor.canvasOpen
        val typing = if (canvas) editor.infinite.editingField != null || editor.infinite.surfaces.hasFocus()
        else editor.editingField != null || editor.surfaces.hasFocus()
        if (!typing) runCatching { focusRequester.requestFocus() }
    }
    val takeFocus = Modifier.pointerInput(editor) {
        awaitPointerEventScope {
            while (true) {
                // Initial pass and never consumed: the pane notices the touch, the canvas still gets it.
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press) app.focusPane(editor.pane)
            }
        }
    }
    // The colour a swatch drag carries rides over the whole pane, toolbar and page alike.
    val hostView = androidx.compose.ui.platform.LocalView.current
    Box(modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.desk.toComposeColor())
                .then(takeFocus)
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { ke ->
                    // A field in an in-window menu (e.g. the hex colour) gets its own keys, Backspace included.
                    val menuField = editor.editingField == null && hostView.findFocus() is android.widget.EditText
                    ke.type == KeyEventType.KeyDown && !menuField && editor.handleKeyDown(ke.nativeKeyEvent)
                },
        ) {
            val onClose = if (closable) ({ actions.onClosePane(editor) }) else null
            // In a split, a hairline over the toolbar marks the pane the pen and the keyboard are in; a split tab marks it itself.
            if (closable && app.shownUri?.let(app::tabPair) == null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(FOCUS_LINE)
                        .background((if (focused) palette.accent else palette.border).toComposeColor()),
                )
            }
            val bar: @Composable () -> Unit = { PaneBar(editor, actions, closable) }
            if (editor.canvasOpen) {
                val canvas = editor.infinite
                // The canvas is drawn by OpenGL, which glass cannot see through, so its chrome stays solid.
                CompositionLocalProvider(com.neddy.nnotes.ui.glass.LocalGlassLook provides com.neddy.nnotes.ui.glass.GlassLook()) {
                ToolbarAround(bar, onCover = canvas::setToolbarCover, onPlace = app::placeToolbar, seat = seat, hidden = barAway) { floatingBar ->
                    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
                        AndroidView(
                            factory = {
                                detached(canvas.surfaces).acceptImageDrops(activity) { bytes, x, y ->
                                    canvas.insertImage(bytes, canvas.viewport.viewportToContent(com.neddy.nnotes.core.geometry.Pt(x, y)))
                                }
                            },
                            modifier = Modifier.fillMaxSize().onPageTouch(editor, pageTakesKeys),
                            update = { canvas.view.publish() },
                        )
                        canvas.editingField?.let { field ->
                            com.neddy.nnotes.ui.TextEditorOverlay(canvas, field)
                        }
                        floatingBar()
                        com.neddy.nnotes.ui.SelectionMenu(
                            canvas,
                            layout = editor.selectionBarLayout,
                            onSaveAudio = { actions.onSaveAudio(editor, it) },
                            onShareAudio = { actions.onShareAudio(editor, it) },
                            onShareImage = actions.onShareImage,
                        )
                        com.neddy.nnotes.ui.CropOverlay(canvas)
                        com.neddy.nnotes.ui.TextStyleBar(canvas)
                        com.neddy.nnotes.ui.LongPressMenu(canvas, onInsertImageAt = { c -> actions.onInsertCanvasImage(editor, c) })
                        com.neddy.nnotes.ui.CanvasDebugOverlay(canvas)
                        com.neddy.nnotes.ui.AngleReadoutPill(canvas)
                        com.neddy.nnotes.ui.MinimapLandingMark(canvas)
                        PinchZoomBar(canvas, editor.showZoomBar, editor.favoriteZooms, canvas::setZoom, editor::toggleFavoriteZoom)
                        if (editor.showPencilcase) {
                            Pencilcase(
                                editor.pencilcase,
                                canSave = canvas.tool in com.neddy.nnotes.core.tools.PencilcaseItem.TOOLS,
                                onSave = { canvas.pencilcaseSnapshot()?.let(editor::addToPencilcase) },
                                onPick = canvas::armPencilcase,
                                selected = canvas.pencilcaseArmed,
                                canPick = { it.tool != com.neddy.nnotes.core.tools.Tool.TABLE && it.tool != com.neddy.nnotes.core.tools.Tool.MARKUP },
                                onRemove = editor::removeFromPencilcase,
                                onMove = editor::movePencilcaseItem,
                                onRename = editor::renamePencilcaseItem,
                                popupHost = canvas,
                                onEdit = editor::updatePencilcaseItem,
                                widthMark = editor.pencilcaseWidthMark,
                            )
                        }
                        CanvasToastPill(canvas)
                    }
                }
                }
            } else {
                // The format bar runs along the bottom of the resized column, so right over the soft keyboard.
                val strip: @Composable () -> Unit = {
                    Column {
                        com.neddy.nnotes.ui.TextFormatBar(editor)
                        com.neddy.nnotes.ui.MathKeyboardPanel(editor)
                    }
                }
                val islands: @Composable BoxScope.() -> Unit = {
                    ReadingIslands(
                        editor,
                        chrome,
                        fullscreen = actions.fullscreen,
                        onToggleFullscreen = actions.onToggleFullscreen,
                        onImportTemplate = { actions.onImportTemplate(com.neddy.nnotes.core.template.TemplateKind.PAGE) },
                        onHome = actions.onOpenBackstage,
                        onClose = onClose,
                        refocus = { runCatching { focusRequester.requestFocus() } },
                        focused = seat == null || focused,
                    )
                }
                // Glass in this pane sees the page view through its backdrop.
                val glassShown = com.neddy.nnotes.ui.glass.LocalGlassLook.current.shown
                val backdrop = com.neddy.nnotes.ui.glass.rememberGlassBackdrop()
                val paneWindow = androidx.compose.ui.platform.LocalView.current
                val ownMenus = remember(paneWindow) { com.neddy.nnotes.ui.glass.GlassMenus(paneWindow) }
                val glassMenus = menus ?: ownMenus
                CompositionLocalProvider(
                    com.neddy.nnotes.ui.glass.LocalGlassBackdrop provides backdrop.takeIf { glassShown },
                    com.neddy.nnotes.ui.glass.LocalGlassMenus provides glassMenus,
                ) {
                ToolbarAround(bar, onCover = editor::setToolbarCover, onPlace = app::placeToolbar, strip = strip, reading = editor.readOnly, islands = islands, seat = seat, hidden = barAway) { floatingBar ->
                    val panel: @Composable (Modifier) -> Unit = { m ->
                        com.neddy.nnotes.ui.SidePanel(
                            editor,
                            onSharePages = { pages, asPdf -> actions.onSharePages(editor, pages, asPdf) },
                            onSavePagesAsPdf = { pages -> actions.onSavePagesAsPdf(editor, pages) },
                            onSavePagesAsImages = { pages -> actions.onSavePagesAsImages(editor, pages) },
                            onInsertPages = { kind, at -> actions.onInsertPages(editor, kind, at) },
                            onImportTemplate = actions.onImportTemplate,
                            onTemplateFromImage = actions.onTemplateFromImage,
                            modifier = m,
                        )
                    }
                    val page: @Composable (Modifier) -> Unit = { m ->
                        Box(modifier = m.fillMaxHeight().clipToBounds().endsPageSelection(editor)) {
                            Box(Modifier.fillMaxSize().then(if (glassShown) Modifier.glassSource(backdrop) else Modifier)) {
                                AndroidView(
                                    factory = {
                                        detached(editor.surfaces).acceptImageDrops(activity) { bytes, x, y ->
                                            editor.insertImageAt(bytes, editor.state.viewportToContent(com.neddy.nnotes.core.geometry.Pt(x, y)))
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize().onPageTouch(editor, pageTakesKeys),
                                    update = { editor.view.requestRender() }, // repaint on (re)attach so a push never flashes blank
                                )
                            }
                            editor.editingField?.let { field ->
                                com.neddy.nnotes.ui.TextEditorOverlay(editor, field)
                            }
                            floatingBar()
                            com.neddy.nnotes.ui.SelectionMenu(
                                editor,
                                layout = editor.selectionBarLayout,
                                onSaveAudio = { actions.onSaveAudio(editor, it) },
                                onShareAudio = { actions.onShareAudio(editor, it) },
                                onShareImage = actions.onShareImage,
                            )
                            com.neddy.nnotes.ui.CropOverlay(editor)
                            com.neddy.nnotes.ui.ScreenshotMenu(editor, onShare = actions.onShareImage)
                            com.neddy.nnotes.ui.MathChoicesStrip(editor)
                            com.neddy.nnotes.ui.TextStyleBar(editor)
                            com.neddy.nnotes.ui.LongPressMenu(editor, onInsertImageAt = { c -> actions.onInsertImage(editor, c) })
                            com.neddy.nnotes.ui.FlowEditMenu(editor)
                            com.neddy.nnotes.ui.PdfSelectionMenu(editor)
                            com.neddy.nnotes.ui.MarkupNotePeek(editor)
                            com.neddy.nnotes.ui.MarkupMenu(editor)
                            com.neddy.nnotes.ui.MarkupNoteDialog(editor)
                            com.neddy.nnotes.ui.SlashMenu(editor)
                            com.neddy.nnotes.ui.EmojiMenu(editor)
                            com.neddy.nnotes.ui.FlowTableMenu(editor)
                            com.neddy.nnotes.ui.TableChrome(editor)
                            PinchZoomBar(editor, editor.showZoomBar, editor.favoriteZooms, editor::setZoom, editor::toggleFavoriteZoom)
                            if (editor.showPencilcase && !editor.readOnly) {
                                Pencilcase(
                                    editor.pencilcase,
                                    canSave = editor.tool in com.neddy.nnotes.core.tools.PencilcaseItem.TOOLS,
                                    onSave = { editor.pencilcaseSnapshot()?.let(editor::addToPencilcase) },
                                    onPick = editor::armPencilcase,
                                    selected = editor.pencilcaseArmed,
                                    canPick = { it.tool != com.neddy.nnotes.core.tools.Tool.MARKUP || editor.hasPdf },
                                    onRemove = editor::removeFromPencilcase,
                                    onMove = editor::movePencilcaseItem,
                                    onRename = editor::renamePencilcaseItem,
                                    popupHost = editor,
                                    onEdit = editor::updatePencilcaseItem,
                                widthMark = editor.pencilcaseWidthMark,
                                )
                            }
                            LinkBackPill(editor)
                            CanvasToastPill(editor)
                        }
                    }
                    // The panel follows the toolbar: floating beside a floating bar, docked beside a docked one.
                    // Docked, it lies over the page's left edge and the pages keep clear of it as they do of the bar.
                    val floatingPanel = com.neddy.nnotes.ui.LocalToolbarLook.current.floating
                    val panelPx = if (!floatingPanel && editor.sidebarVisible) with(LocalDensity.current) { editor.sidePanelWidthDp.dp.toPx().toDouble() } else 0.0
                    SideEffect { editor.setPanelCover(panelPx) }
                    Box(Modifier.fillMaxSize()) {
                        page(Modifier.fillMaxWidth())
                        if (editor.sidebarVisible) {
                            val clear = Modifier.padding(com.neddy.nnotes.ui.LocalToolbarCover.current)
                            panel(if (floatingPanel) clear.padding(8.dp) else clear)
                        }
                        if (menus == null) com.neddy.nnotes.ui.glass.GlassMenuLayer(glassMenus)
                    }
                }
                }
            }
        }
        com.neddy.nnotes.ui.ColorDropOverlay(if (editor.canvasOpen) editor.infinite else editor)
    }
}

/**
 * The handle over the seam between two split panes. Dragging it moves the boundary along the split
 * axis, keeping both panes at least [MIN_PANE_RATIO] of it; double-tapping puts it back in the
 * middle. Only the line is painted — the margin either side of it is what the finger catches, and it
 * stays transparent so the panes it lies over show through.
 */
@Composable
private fun SplitDivider(
    sideBySide: Boolean,
    extentPx: Float,
    ratio: Float,
    onRatio: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onSwap: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    // A long press offers what else the seam can do: trade the panes' sides.
    var menu by remember { mutableStateOf(false) }
    var pressAt by remember { mutableStateOf(androidx.compose.ui.unit.IntOffset.Zero) }
    val swapNow = rememberUpdatedState(onSwap)
    // Read inside the long-lived drag gesture, which does not restart as the ratio moves.
    val ratioNow = rememberUpdatedState(ratio)
    val onRatioNow = rememberUpdatedState(onRatio)
    var dragged by remember { mutableStateOf(0f) }
    Box(
        modifier = modifier
            .pointerInput(sideBySide, extentPx) {
                detectDragGestures(
                    onDragStart = { dragged = ratioNow.value },
                    onDrag = { change, drag ->
                        change.consume()
                        if (extentPx <= 0f) return@detectDragGestures
                        val along = if (sideBySide) drag.x else drag.y
                        dragged = (dragged + along / extentPx).coerceIn(MIN_PANE_RATIO, 1f - MIN_PANE_RATIO)
                        onRatioNow.value(dragged)
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onRatioNow.value(0.5f) },
                    onLongPress = { at ->
                        if (swapNow.value != null) {
                            pressAt = androidx.compose.ui.unit.IntOffset(at.x.toInt(), at.y.toInt())
                            menu = true
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        // The line itself: thin, in the border colour, and running the whole way, so only the focus
        // line along the top is accent. Stacked, the lower pane's focus line is the seam, so none is
        // drawn over it. The empty margin either side is what the finger actually catches.
        if (sideBySide) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = (DIVIDER - DIVIDER_LINE) / 2)
                    .clip(RoundedCornerShape(DIVIDER_LINE / 2))
                    .background(palette.border.toComposeColor()),
            )
        }
        // The menu opens where the line was held, not at the end of the line.
        Box(Modifier.align(Alignment.TopStart).offset { pressAt }) {
            com.neddy.nnotes.ui.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                com.neddy.nnotes.ui.MenuItem(stringResource(R.string.swap_sides), if (sideBySide) com.neddy.nnotes.ui.icons.NnotesIcons.flipHorizontal else com.neddy.nnotes.ui.icons.NnotesIcons.flipVertical) {
                    menu = false
                    swapNow.value?.invoke()
                }
            }
        }
    }
}

/**
 * Hands a reused View back to [AndroidView]. A pane's canvas can move to a fresh composition node
 * when the split opens or closes, and the new node parents the view itself, so it has to leave the
 * old parent first rather than throw.
 */
private fun <T : android.view.View> detached(view: T): T =
    view.also { (it.parent as? android.view.ViewGroup)?.removeView(it) }

/** Takes images dragged in from other apps (Samsung Smart Select's pin, a gallery) and inserts each at the drop point. */
private fun <T : android.view.View> T.acceptImageDrops(activity: ComponentActivity, insert: (ByteArray, Double, Double) -> Unit): T = apply {
    setOnDragListener { _, event ->
        when (event.action) {
            android.view.DragEvent.ACTION_DRAG_STARTED -> event.clipDescription?.hasMimeType("image/*") == true
            android.view.DragEvent.ACTION_DROP -> {
                val clip = event.clipData
                val uris = clip?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }.orEmpty()
                if (uris.isEmpty()) return@setOnDragListener false
                val permissions = activity.requestDragAndDropPermissions(event)
                val x = event.x.toDouble()
                val y = event.y.toDouble()
                activity.lifecycleScope.launch {
                    for (uri in uris) {
                        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { activity.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                        }
                        if (bytes != null) insert(bytes, x, y)
                    }
                    permissions?.release()
                }
                true
            }
            else -> true
        }
    }
}

/**
 * "Exporting to PDF…" dialog shown while a (possibly large) note is flattened to a PDF off the main
 * thread. An animated spinner runs through the preparing/page phases (where there's no meaningful
 * percentage), then a determinate ring fills 0→100% during the final write. Dismissing it (Cancel,
 * back, or tapping outside) aborts the export via [onCancel].
 */
@Composable
private fun PdfExportDialog(done: Int, total: Int, counting: String, onCancel: () -> Unit) {
    // Only the final PDF write has a meaningful, moving percentage (reported as byte progress with
    // total = -1, done a 0..1000 permille). Preparing and the page phase sit at 0% (the page loop is
    // near-instant on the common path), so show an animated spinner there instead of a frozen 0% ring,
    // and switch to the determinate ring + percentage once writing begins.
    val writing = total < 0
    val fraction = if (writing) (done / 1000f).coerceIn(0f, 1f) else 0f
    com.neddy.nnotes.ui.ProgressDialog(
        title = stringResource(R.string.exporting_pdf),
        detail = when {
            writing -> stringResource(R.string.writing_pdf)
            total == 0 -> stringResource(R.string.preparing)
            done < total -> stringResource(if (counting == "item") R.string.export_item_progress else R.string.export_page_progress, done, total)
            else -> pluralStringResource(if (counting == "item") R.plurals.export_writing_items else R.plurals.export_writing_pages, total, total)
        },
        fraction = fraction.takeIf { writing },
        inRing = "${(fraction * 100).roundToInt()}%",
        onCancel = onCancel,
    )
}

/**
 * Indeterminate spinner dialog: a turning ring, a [title], a "This may take a moment." line, and a
 * Cancel button. Shared by the "Importing…" (PDF/note copy) and "Opening note…" (off-thread read)
 * flows, neither of which has a meaningful percentage. Dismissing it (Cancel, back, or tapping
 * outside) calls [onCancel].
 */
@Composable
internal fun SpinnerDialog(title: String, onCancel: () -> Unit) {
    com.neddy.nnotes.ui.ProgressDialog(title, stringResource(R.string.may_take_moment), onCancel = onCancel)
}

/**
 * Non-cancelable "Saving your notes…" dialog shown while a dirty note is flushed off the main thread
 * on close or pause, so quitting a large note shows progress instead of a frozen (ANR) screen.
 */
@Composable
private fun SavingDialog() {
    com.neddy.nnotes.ui.ProgressDialog(stringResource(R.string.saving_notes), stringResource(R.string.may_take_moment), onCancel = null)
}

/**
 * Indeterminate "Importing PDF…"/"Importing note…" dialog shown while a picked PDF (or `.xnote`) is
 * streamed into a new note off the main thread. Import has no natural page-by-page progress — the
 * cost is copying the (possibly large) source bytes — so it shows an animated spinner.
 */
@Composable
private fun PdfImportDialog(label: Int, onCancel: () -> Unit) = SpinnerDialog(stringResource(label), onCancel)

/**
 * Determinate "Importing PDFs…" dialog for a multi-file import: a ring filled by files finished plus
 * a running "%d of %d imported" line, so the count stays visible for the whole batch. Cancel stops
 * after the file in flight and keeps the ones already imported.
 */
@Composable
private fun PdfImportBatchDialog(done: Int, total: Int, onCancel: () -> Unit) {
    com.neddy.nnotes.ui.ProgressDialog(
        title = stringResource(R.string.importing_pdfs),
        detail = stringResource(R.string.import_progress, done, total),
        fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f,
        inRing = "$done/$total",
        onCancel = onCancel,
    )
}

/**
 * Progress of an export of explorer picks. It keeps the screen on, since a sleeping device stalls a
 * long batch, and ignores taps beside it, so a stray one can't throw the export away.
 */
@Composable
private fun PdfBatchExportDialog(p: com.neddy.nnotes.platform.PdfBatch.Progress, onCancel: () -> Unit) {
    val canvas = com.neddy.nnotes.core.util.DocumentKind.ofName(p.name) == com.neddy.nnotes.core.util.DocumentKind.CANVAS
    val step = when {
        p.total < 0 || (p.total > 0 && p.done >= p.total) -> stringResource(R.string.export_writing_short)
        p.total > 0 -> stringResource(if (canvas) R.string.export_item_progress else R.string.export_page_progress, p.done + 1, p.total)
        else -> null
    }
    com.neddy.nnotes.ui.ProgressDialog(
        title = stringResource(if (p.count == 1) R.string.exporting_pdf else R.string.exporting_pdfs),
        detail = if (p.count == 0) stringResource(R.string.preparing)
        else listOfNotNull(com.neddy.nnotes.core.util.DocumentKind.stripSuffix(p.name), step).joinToString(" · "),
        fraction = p.fraction.takeIf { p.count != 0 },
        inRing = if (p.count > 1) "${p.index + 1}/${p.count}" else "${(p.fraction * 100).roundToInt()}%",
        dismissOnClickOutside = false,
        keepScreenOn = true,
        onCancel = onCancel,
    )
}

/**
 * Holds the screen awake while the app is open, or only while a sync runs, as Preferences say.
 * With a timeout set, the hold lets go that many minutes after the last touch ([activeAt]).
 */
@Composable
private fun KeepScreenOn(editor: Editor, activeAt: androidx.compose.runtime.State<Long>) {
    val syncing = SyncManager.status.collectAsState().value.running
    editor.prefsVersion // re-read the preferences below whenever they change
    val prefs = editor.preferences
    var expired by remember { mutableStateOf(false) }
    LaunchedEffect(activeAt.value, prefs.keepScreenOn, prefs.keepScreenOnMinutes) {
        expired = false
        if (prefs.keepScreenOn && prefs.keepScreenOnMinutes > 0) {
            kotlinx.coroutines.delay(prefs.keepScreenOnMinutes * 60_000L)
            expired = true
        }
    }
    val keepOn = (prefs.keepScreenOn && !expired) || (prefs.syncKeepScreenOn && syncing)
    val view = androidx.compose.ui.platform.LocalView.current
    SideEffect { view.keepScreenOn = keepOn }
}

/** A thin bar along the top of an open note or canvas while a cloud sync runs; fills as files are done. */
@Composable
private fun BoxScope.SyncStrip(editor: Editor) {
    val status = SyncManager.status.collectAsState().value
    // Home shows its progress at the foot of the sidebar instead.
    if (!status.running || !editor.noteOpen) return
    val accent = com.neddy.nnotes.ui.theme.LocalPalette.current.accent.toComposeColor()
    val modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(2.dp)
    if (status.total > 0) {
        androidx.compose.material3.LinearProgressIndicator(
            progress = { status.done.toFloat() / status.total }, modifier = modifier, color = accent,
            trackColor = androidx.compose.ui.graphics.Color.Transparent, drawStopIndicator = {},
        )
    } else {
        androidx.compose.material3.LinearProgressIndicator(modifier = modifier, color = accent, trackColor = androidx.compose.ui.graphics.Color.Transparent)
    }
}

/** After following a document link: a back arrow and the previous note's title, tapping it goes back. */
@Composable
private fun BoxScope.LinkBackPill(editor: Editor) {
    editor.title // recompose when another note opens
    val back = editor.linkBack?.takeIf { it.to == editor.currentUri } ?: return
    val palette = LocalPalette.current
    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(com.neddy.nnotes.ui.LocalToolbarCover.current)
            .padding(start = 8.dp, top = 8.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(palette.surface.toComposeColor())
            .border(1.dp, palette.border.toComposeColor(), androidx.compose.foundation.shape.CircleShape)
            .clickable { editor.followLinkBack() }
            .padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NnotesIcons.prev, contentDescription = null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(back.title, color = palette.text.toComposeColor(), fontSize = 12.sp, maxLines = 1)
    }
}

/** Queries the storage provider for a document's user-visible file name, if available. */
/** The types "Open with" and Share hand over for markdown, and its usual extensions. */
private val MARKDOWN_TYPES = setOf("text/markdown", "text/x-markdown")
private val MARKDOWN_EXTENSIONS = setOf("md", "markdown")

/** What the import filters take: a PDF becomes a note on its pages, markdown a note of its text. */
private val IMPORT_TYPES = MARKDOWN_TYPES + "application/pdf" + "text/plain"

/** The name a file from "Open with" previews under, with an extension from its type when its name has none; null if it can't be shown. */
private fun previewName(resolver: android.content.ContentResolver, uri: Uri): String? {
    fun shown(name: String) = com.neddy.nnotes.core.util.ReaderKind.isReadable(name) ||
        com.neddy.nnotes.core.util.DocumentKind.ofName(name) == com.neddy.nnotes.core.util.DocumentKind.PDF
    val name = displayNameOf(resolver, uri) ?: uri.lastPathSegment ?: return null
    if (shown(name)) return name
    val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(runCatching { resolver.getType(uri) }.getOrNull()) ?: return null
    return "$name.$ext".takeIf(::shown)
}

private fun displayNameOf(resolver: android.content.ContentResolver, uri: Uri): String? = runCatching {
    resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (i >= 0) c.getString(i) else null
        } else null
    }
}.getOrNull()
