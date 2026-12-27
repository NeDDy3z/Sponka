package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import com.neddy.nnotes.platform.LocalPlatformContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.util.ReaderKind
import com.neddy.nnotes.platform.ReaderHtml
import com.neddy.nnotes.res.*
import com.neddy.nnotes.settings.Preferences
import com.neddy.nnotes.settings.ReaderMark
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.Palette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.json.JSONObject

/** The reader's page as the screen drives it: a WebView on Android, an offscreen Chromium on desktop. */
internal interface ReaderPageHandle {
    /** Whether the page has loaded (and been cut into pages) since the last load began. */
    val ready: Boolean
    /** Where to put the reader once a reload lands, as a fraction of the way through; null to leave it. */
    var restoreAt: Float?
    /** A script to run once the page has loaded, instead of restoring the place: going to a heading or a match. */
    var pendingScript: String?
    /** Whether a finger is on the page, which holds autoscroll. */
    val touching: Boolean
    /** The page's height, and how many of the same pixels make a millimetre, for autoscroll. */
    val heightPx: Int
    val pxPerMm: Float
    /** Turn [by] pages or spreads on from [from] (the page in view by default); past either end the script reports an edge. */
    fun turn(by: Int, from: Int? = null)
    fun showFraction(f: Float)
    fun run(script: String)
    /** Moves the page on by [px], across or down; false when it is already at the end. */
    fun scrollOn(px: Int, across: Boolean): Boolean
}

/** The page itself, laid out by the platform's browser and reporting back through the callbacks. */
@Composable
internal expect fun ReaderPageView(
    html: String,
    zip: java.util.zip.ZipFile?,
    background: Rgba,
    textZoom: Int,
    view: String,
    tapToTurn: Boolean,
    smooth: Boolean,
    curl: Boolean,
    paper: String,
    enterAt: Float?,
    inset: Int,
    cutFor: String,
    zoom: String,
    zoomLocked: Boolean,
    zoomRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier,
    onCreated: (ReaderPageHandle) -> Unit,
    onGone: () -> Unit,
    onEntered: () -> Unit,
    onEdge: (Int) -> Boolean,
    onTap: () -> Unit,
    onMove: () -> Unit,
    onPositionChange: (Int, Int) -> Unit,
    onZoom: (Float) -> Unit,
    onPinch: (String) -> Unit,
    onLink: (String) -> Unit,
)

/** A hidden page that lays out [html] as the reader would, only to count its pages. */
@Composable
internal expect fun PageCounter(html: String, zip: java.util.zip.ZipFile?, textZoom: Int, view: String, inset: Int, onGone: () -> Unit, onCount: (Int) -> Unit)

/** Opens a link tapped in the page: a [[wiki link]] in the app, a web or mail link outside it. */
internal expect fun openReaderLink(context: PlatformContext, url: String, onWikiLink: (String) -> Unit)

/** Read-only reader for Markdown, Office files, books and images, shown as offline HTML.
 * Colours, position and bookmarks are app preferences and never touch the file. */
@Composable
internal fun ReaderScreen(
    editor: Editor,
    file: ReaderFile,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    onWikiLink: (String) -> Unit,
) {
    val context = LocalPlatformContext.current
    val appPalette = LocalPalette.current
    val prefs = remember(editor.prefsVersion) { editor.preferences }
    val view = readerViewOf(prefs, file)
    val paged = view != "scroll"
    val slides = view == "slides"
    // A book fills the screen as an e-reader's page, at its own size.
    val book = ReaderKind.isBook(file.name)
    // A workbook shows one sheet at a time, picked from tabs at the bottom.
    val workbook = ReaderKind.ofName(file.name).let { it == ReaderKind.XLSX || it == ReaderKind.XLS }
    // The page script is the only one the page lets run, by this key.
    val nonce = remember(file.uri) { java.util.UUID.randomUUID().toString().replace("-", "") }
    val (colors, look) = remember(prefs.readerTheme, prefs.readerCustomPaper, prefs.readerCustomText, prefs.readerPaperLook, appPalette) {
        readerTheme(editor, prefs, appPalette)
    }
    // Disable back button covers the back swipe too; Back is still taken so it can't leave the app.
    BackHandler { if (!prefs.disableBackButton) onClose() }

    // The file and its parts are read off the main thread; a book in smaller parts, so each lays out quickly.
    val loaded by produceState<Pair<ReaderContent, List<String>>?>(null, file.uri) {
        var read: ReaderContent? = null
        // The book's zip is closed however this ends, even when the reader is left while it still loads.
        try {
            value = withContext(Dispatchers.IO) {
                // Cutting a huge file into parts can run out of memory as reading it can.
                runCatching {
                    cachedReaderHtmlBody(context, editor, file, readerLabels(context), serveImages = true)?.let {
                        read = it
                        it to when {
                            book -> ReaderHtml.pageChunks(it.body, BOOK_PART, longest = 100_000)
                            workbook -> ReaderHtml.sheetParts(it.body)
                            else -> ReaderHtml.pageChunks(it.body)
                        }
                    }
                }.getOrNull() ?: (ReaderContent.Failed to listOf(""))
            }
            awaitCancellation()
        } finally { (read as? ReaderContent.Html)?.zip?.close() }
    }
    val content = loaded?.first

    var webView by remember { mutableStateOf<ReaderPageHandle?>(null) }
    // The islands: a tap shows or hides them, moving the page hides them.
    var awake by remember(file.uri) { mutableStateOf(true) }
    var panelOpen by remember { mutableStateOf(false) }
    // The side panel opens and shuts with a note's, and like a note's it opens on its first tab.
    var sideTab by remember { mutableStateOf(FileSideTab.CONTENTS) }
    val side = sideTab.takeIf { editor.sidebarVisible }
    fun toggleSide() {
        if (!editor.sidebarVisible) sideTab = FileSideTab.CONTENTS
        editor.sidebarVisible = !editor.sidebarVisible
    }
    val floating = LocalToolbarLook.current.floating
    // What the side panel covers of the left, its margins too while it floats.
    val sideRoom = when {
        side == null -> 0.dp
        floating -> READER_SIDE_PANEL_WIDTH.dp + ISLAND_MARGIN * 2
        else -> READER_SIDE_PANEL_WIDTH.dp
    }
    var autoscroll by remember(file.uri) { mutableStateOf(false) }
    // The pages' zoom (see ReaderWebView.applyZoom) and their scale now; a scroll or a deck has none.
    var zoomSpec by remember(file.uri) { mutableStateOf("auto") }
    var zoomNow by remember(file.uri) { mutableFloatStateOf(1f) }
    var zoomLocked by remember { mutableStateOf(false) }
    val zoomRange = (if (prefs.minZoomEnabled) prefs.minZoomPercent / 100f else 0.12f).let { lo ->
        lo..(if (prefs.maxZoomEnabled) prefs.maxZoomPercent / 100f else 16f).coerceAtLeast(lo)
    }
    fun setZoom(spec: String) { zoomSpec = spec.toFloatOrNull()?.let { String.format(java.util.Locale.ROOT, "%.4f", it.coerceIn(zoomRange)) } ?: spec }
    // New limits pull the zoom inside them at once, as a note's do.
    LaunchedEffect(zoomRange) { if (zoomNow !in zoomRange) setZoom("$zoomNow") }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubTo by remember { mutableStateOf<Int?>(null) }
    // Paged, the page in view of [count] in the part shown; else how far down, in thousandths.
    var at by remember(file.uri) { mutableIntStateOf(0) }
    var count by remember(file.uri) { mutableIntStateOf(1) }
    // How far through the whole file the reader is, from 0 to 1.
    var bookAt by remember(file.uri) { mutableFloatStateOf(prefs.readerPositions[file.name] ?: 0f) }
    // A file is shown a part at a time, since laying it all out at once takes the WebView long.
    val chunks = loaded?.second ?: listOf("")
    var chunk by remember(file.uri) { mutableIntStateOf(0) }
    // Where the next load opens, as a fraction of what it shows; null keeps the place as it was.
    var enterAt by remember { mutableStateOf<Float?>(null) }
    // A deck counts its slides across all parts: where each part's first slide falls, and how many in all.
    val slideStarts = remember(chunks) { chunks.runningFold(0) { n, c -> n + SLIDE_TAG.findAll(c).count() } }
    val paper = if (book) "screen" else readerPaper(prefs)
    val sheetNames = remember(chunks) { if (workbook && chunks.size > 1) chunks.map(ReaderHtml::sheetName) else emptyList() }
    var pageBox by remember { mutableStateOf(IntSize.Zero) }
    // Other pages are counted part by part on a hidden page, then the whole file counts them like a deck its slides.
    // The screen's size cuts pages only on "screen" paper; on a set paper size a fullscreen or side panel toggle keeps the count.
    var partPages by remember(chunks, view, paper, prefs.readerTextZoom, if (paper == "screen") "$sideRoom|$pageBox" else "") { mutableStateOf(emptyList<Int>()) }
    // Counting waits for the page in view, so the first page is not slowed by the count beside it.
    var shown by remember(file.uri) { mutableStateOf(false) }
    // A file too big for the WebView kills its renderer; the reader then says so rather than the app crashing.
    var rendererGone by remember(file.uri) { mutableStateOf(false) }
    val counted = slides || (paged && partPages.size == chunks.size)
    val starts = remember(slides, slideStarts, partPages) { if (slides) slideStarts else partPages.runningFold(0, Int::plus) }
    // Pages in the whole file as the reader lays it out now; 0 while not known.
    val pages = when { counted -> starts.last(); paged && chunks.size == 1 -> count; else -> 0 }
    // Where the part shown starts in the file's spreads, so a double or cover view pairs its pages as the whole file does.
    val first = if (counted && (view == "double" || view == "cover")) starts[chunk.coerceIn(0, chunks.lastIndex)].let { if (view == "cover" && it > 0) 2 - it % 2 else it % 2 } else 0
    val firstNow = rememberUpdatedState(first)
    /** Go to [f] of the whole file; [live] (while scrubbing) loads another part only once the one shown is ready, so a drag never queues loads. */
    fun showBook(f: Float, live: Boolean = false) {
        val (target, within) = if (counted) {
            val total = starts.last()
            val slide = (f.coerceIn(0f, 1f) * (total - 1).coerceAtLeast(0)).roundToInt()
            val k = starts.dropLast(1).indexOfLast { it <= slide }.coerceAtLeast(0)
            val n = starts[k + 1] - starts[k]
            k to if (n > 1) (slide - starts[k]) / (n - 1f) else 0f
        } else {
            val t = f.coerceIn(0f, 1f) * chunks.size
            val k = t.toInt().coerceAtMost(chunks.lastIndex)
            k to (t - k).coerceAtMost(1f)
        }
        val wv = webView
        when {
            wv == null -> { enterAt = within; chunk = target }
            target == chunk && wv.ready -> wv.showFraction(within)
            // The part is still loading: it lands where the finger is now.
            target == chunk -> { wv.restoreAt = within; if (enterAt != null) enterAt = within }
            !live || wv.ready -> { enterAt = within; chunk = target }
        }
    }
    /** Run [script] in part [part]: at once when it is shown, else once it has loaded. */
    fun inPart(part: Int, script: String) {
        val wv = webView ?: return
        if (part == chunk && wv.ready) wv.run(script)
        else if (part == chunk) wv.pendingScript = script
        else { wv.pendingScript = script; enterAt = 0f; chunk = part }
    }
    // The file opens where it was left, once its parts are known.
    var opened by remember(file.uri) { mutableStateOf(false) }
    if (!opened && content is ReaderContent.Html) {
        opened = true
        prefs.readerPositions[file.name]?.let { showBook(it) }
    }
    var shownView by remember { mutableStateOf(view) }
    if (shownView != view && content is ReaderContent.Html) {
        shownView = view
        enterAt = (bookAt * chunks.size - chunk).coerceIn(0f, 1f)
    }
    // Where the reader got to is kept a moment after it stops moving, and on leaving, so it follows the file to other devices.
    fun savePosition() {
        val now = editor.preferences
        if (content !is ReaderContent.Html || abs((now.readerPositions[file.name] ?: -1f) - bookAt) < 0.0005f) return
        editor.applyHomePreferences(now.copy(readerPositions = (now.readerPositions - file.name + (file.name to bookAt)).trimmed()))
    }
    LaunchedEffect(bookAt) { delay(2500); savePosition() }
    val saveNow = rememberUpdatedState { savePosition() }
    DisposableEffect(file.uri) { onDispose { saveNow.value() } }

    val marks = prefs.readerMarks[file.name].orEmpty()
    fun setMarks(next: List<ReaderMark>) {
        val now = editor.preferences
        editor.applyHomePreferences(now.copy(readerMarks = if (next.isEmpty()) now.readerMarks - file.name else now.readerMarks + (file.name to next)))
    }

    // Autoscroll moves the page on at the chosen speed, on into the next part at the end of one. Whole
    // pages turn instead, each held as long as scrolling a screen's height would take; a slide is held 10 s at the default speed.
    val speed = prefs.autoScrollSpeed
    LaunchedEffect(autoscroll, speed, view) {
        if (!autoscroll) return@LaunchedEffect
        val turning = view == "slides" || view == "single" || view == "double" || view == "cover"
        var last = 0L
        var carry = 0f
        var held = 0f
        while (true) {
            withFrameNanos { t ->
                val wv = webView
                if (last != 0L && wv != null && wv.ready && wv.touching) held = 0f
                if (last != 0L && wv != null && wv.ready && !wv.touching) {
                    val px = speed / 10f * wv.pxPerMm * (t - last) / 1e9f
                    if (turning) {
                        held += if (slides) speed * (t - last) / 1e9f else px
                        if (held >= if (slides) SLIDE_HOLD else wv.heightPx.toFloat()) {
                            held = 0f
                            if (spreadOf(view, firstNow.value + at) < spreadOf(view, firstNow.value + count - 1) || chunk < chunks.lastIndex) wv.turn(1) else autoscroll = false
                        }
                    } else {
                        carry += px
                        val step = carry.toInt()
                        carry -= step
                        if (wv.scrollOn(step, across = view == "horizontal")) Unit
                        else if (chunk < chunks.lastIndex && sheetNames.isEmpty()) {
                            enterAt = 0f; chunk++
                        } else autoscroll = false
                    }
                }
                last = t
            }
        }
    }

    // The side panel lies over the page, which makes room for it itself (R.inset): reflowing and finding its place
    // again happen in one go inside the page, where resizing the WebView shows the old layout shifted for a few frames.
    Box(Modifier.fillMaxSize().background(appPalette.bg.toComposeColor())) {
        Box(Modifier.fillMaxSize()) {
            side?.let { tab ->
                ReaderSidePanel(
                    // Above the page, and touches on it never reach the page.
                    // Below a docked bar; floating, it floats like the bar along the whole left side and the islands move beside it.
                    modifier = Modifier.zIndex(1f).then(if (floating) Modifier.padding(ISLAND_MARGIN).barPill() else Modifier.padding(top = topIslandsRoom())).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                    tab = tab,
                    onTab = { sideTab = it },
                    parts = chunks,
                    at = bookAt,
                    marks = marks,
                    onAddMark = { label -> setMarks(marks + ReaderMark(bookAt, label)) },
                    onRenameMark = { m, label -> setMarks(marks.map { if (it == m) it.copy(label = label) else it }) },
                    onRemoveMark = { m -> setMarks(marks - m) },
                    placeOf = { f -> if (pages > 0) str(Res.string.page_n, (f * (pages - 1)).roundToInt() + 1) else "${(f * 100).roundToInt()}%" },
                    onHeading = { h -> inPart(h.part, "window.R&&R.heading(${h.index})") },
                    onMark = { m -> showBook(m.at) },
                    onHit = { h, q -> inPart(h.part, "window.R&&R.find(${JSONObject.quote(q)},${h.nth})") },
                )
            }
            Box(Modifier.fillMaxSize().onSizeChanged { pageBox = it }) {
                when (val c = if (rendererGone) ReaderContent.Failed else content) {
                    null -> {
                        // Like a note opening: only a read slow enough to notice shows the spinner.
                        var slow by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { delay(160); slow = true }
                        if (slow) com.neddy.nnotes.SpinnerDialog(stringResource(Res.string.loading), onCancel = onClose)
                    }
                    ReaderContent.Failed -> ReaderMessage(stringResource(Res.string.reader_open_failed), appPalette)
                    is ReaderContent.Html -> {
                        val part = chunk.coerceIn(0, chunks.lastIndex)
                        if (shown && paged && !slides && chunks.size > 1 && partPages.size < chunks.size) {
                            val next = partPages.size
                            // Colours and the paper look change no page's size, so a theme change does not count again.
                            val countPage = remember(c, view, next, paper) { ReaderHtml.readerPage(chunks[next], colors, view, paper, nonce, look, c.wide, false, book) }
                            PageCounter(countPage, c.zip, prefs.readerTextZoom, view, sideRoom.value.roundToInt(), onGone = { rendererGone = true }) { n -> if (partPages.size == next) partPages = partPages + n }
                        }
                        // A curl is the turn's animation, so the page script turns at once under it.
                        val curl = prefs.pageCurl && prefs.readerTurnAnimation && (view == "single" || view == "double" || view == "cover")
                        val smooth = prefs.readerTurnAnimation && !curl
                        val html = remember(c, colors, look, view, part, paper, smooth, first) {
                            ReaderHtml.readerPage(chunks[part], colors, view, paper, nonce, look, c.wide, smooth, book).replaceFirst("<body", "<body data-first=\"$first\"")
                        }
                        // Pages cut to the screen are cut for its width less the side panel, so either changing cuts them again.
                        val ownPages = remember(chunks, part) { "<article class=\"doc\" data-page=" in chunks[part] }
                        val cutFor = if (paged && !slides && paper == "screen" && !ownPages) "${sideRoom.value}|$pageBox" else ""
                        ReaderPageView(
                            html, c.zip, appPalette.bg, prefs.readerTextZoom, view, prefs.readerTapToTurn, smooth, curl, colors.background, enterAt, sideRoom.value.roundToInt(), cutFor,
                            zoomSpec, zoomLocked || book, zoomRange,
                            modifier = Modifier.fillMaxSize(),
                            onCreated = { webView = it },
                            onGone = { rendererGone = true },
                            onEntered = { enterAt = null },
                            onEdge = { d ->
                                val next = part + d
                                (sheetNames.isEmpty() && next in chunks.indices).also { if (it) { enterAt = if (d > 0) 0f else 1f; chunk = next } }
                            },
                            onTap = { awake = !awake },
                            onMove = { awake = false },
                            onPositionChange = { a, n ->
                                shown = true
                                at = a
                                count = n
                                bookAt = when {
                                    counted -> (starts[part] + a) / (starts.last() - 1).coerceAtLeast(1).toFloat()
                                    !paged -> (part + a / n.toFloat()) / chunks.size
                                    // The last page of the last part is the whole way through.
                                    n <= 1 -> (part + if (part == chunks.lastIndex) 1f else 0f) / chunks.size
                                    else -> (part + a / (n - 1f)) / chunks.size
                                }.coerceIn(0f, 1f)
                            },
                            onZoom = { zoomNow = it; if (it !in zoomRange) setZoom("$it") },
                            onPinch = { zoomSpec = it },
                        ) { url ->
                            // A link inside the book may lead to a part not loaded yet.
                            val id = decodedOrAsIs(url.substringAfter("about:blank#", ""))
                            if (!url.startsWith("about:blank#")) openReaderLink(context, url, onWikiLink)
                            else if (id.isNotEmpty()) {
                                val idAttr = Regex("\\sid\\s*=\\s*[\"']${Regex.escape(id)}[\"']")
                                chunks.indexOfFirst { idAttr.containsMatchIn(it) }.takeIf { it >= 0 }?.let { inPart(it, "window.R&&R.anchor(${JSONObject.quote(id)})") }
                            }
                        }
                    }
                }
            }
        }
        // The islands are app chrome like the note reader's; only the file under them follows the reader's theme.
        FileReadingIslands(
            file.name,
            awake,
            held = panelOpen || scrubbing,
            start = sideRoom,
            onClose = onClose,
            home = {
                ToolbarIcon(NnotesIcons.sidebar, stringResource(Res.string.side_panel), active = side != null, shortcut = Keys.SIDEBAR) { toggleSide() }
            },
            actions = {
                ToolbarIcon(NnotesIcons.search, stringResource(Res.string.find_in_page), active = side == FileSideTab.SEARCH) {
                    if (side == FileSideTab.SEARCH) editor.sidebarVisible = false else { sideTab = FileSideTab.SEARCH; editor.sidebarVisible = true }
                }
                val pageNow = if (counted) starts.getOrElse(chunk) { 0 } + at else at
                val controls = FileControls(
                    page = pageNow,
                    pages = if (paged) pages else 0,
                    prev = { webView?.turn(-1) },
                    next = { webView?.turn(1) },
                    goTo = { n -> if (pages > 1) showBook(n / (pages - 1f)) },
                    zoom = if (paged && !slides && !book && content is ReaderContent.Html) (zoomNow * 100).roundToInt() else null,
                    zoomLocked = zoomLocked,
                    setZoom = ::setZoom,
                    toggleZoomLock = { zoomLocked = !zoomLocked },
                )
                // The home explorer converts it, so the reader and any open notes shut to show its name prompt.
                val convert = { editor.readerToConvert = file; onClose(); editor.goHomeAll() }
                FileReaderSettingsButton(editor, file, fullscreen, onToggleFullscreen, autoscroll, { autoscroll = it }, controls, convert) { panelOpen = it }
            },
        ) {
            val scrub = Modifier.weight(1f).padding(horizontal = SCRUBBER_ROOM)
            // The thumb slides freely and, let go, snaps to the nearest slide, or page when the file is one part.
            // A file in several parts snaps once the hidden page has counted all its parts.
            val steps = when {
                counted -> starts.last() - 1
                paged && chunks.size == 1 -> count - 1
                else -> PERMILLE
            }.coerceAtLeast(1)
            val scrubber = @Composable {
                // The scrubber spans the whole file, across its parts, and moves the page as it slides.
                PageScrubber(
                    scrubTo ?: (bookAt * PERMILLE).roundToInt(), PERMILLE, emptyList(), scrubbing,
                    onScrub = { scrubbing = true; scrubTo = it; showBook(it / PERMILLE.toFloat(), live = true) },
                    onLetGo = {
                        scrubbing = false
                        // The thumb snaps where it was let go rather than flicking back until the page reports.
                        scrubTo?.let { bookAt = (it / PERMILLE.toFloat() * steps).roundToInt() / steps.toFloat(); showBook(bookAt) }
                        scrubTo = null
                    },
                    modifier = scrub,
                )
            }
            if (sheetNames.isNotEmpty()) {
                Row(Modifier.weight(1f).dragHorizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sheetNames.forEachIndexed { i, name ->
                        PanelChip(name, selected = i == chunk) { if (i != chunk) { enterAt = 0f; chunk = i } }
                    }
                }
            } else if (paged) {
                // Slides, and pages once counted, are numbered through the whole file.
                ToolbarIcon(NnotesIcons.prev, stringResource(Res.string.previous_page), enabled = at > 0 || chunk > 0) { webView?.turn(-1) }
                // The slide or page under the thumb is known before its part loads.
                val slideNow = (scrubTo?.let { (it / PERMILLE.toFloat() * steps).roundToInt() } ?: (starts.getOrElse(chunk) { 0 } + at)).coerceIn(0, (starts.last() - 1).coerceAtLeast(0))
                // Until its parts are counted, a file in several parts shows how far through it is instead.
                val label = when {
                    counted -> "${slideNow + 1} " + stringResource(Res.string.page_of_count, starts.last())
                    chunks.size > 1 -> "${(scrubTo ?: (bookAt * PERMILLE).roundToInt()) / 10}%"
                    else -> "${at + 1} " + stringResource(Res.string.page_of_count, count)
                }
                Label(label, Modifier.widthIn(min = 64.dp))
                scrubber()
                ToolbarIcon(NnotesIcons.next, stringResource(Res.string.next_page), enabled = spreadOf(view, first + at) < spreadOf(view, first + count - 1) || chunk < chunks.lastIndex) { webView?.turn(1) }
            } else {
                Label("${(scrubTo ?: (bookAt * PERMILLE).roundToInt()) / 10}%", Modifier.padding(start = 12.dp).widthIn(min = 44.dp))
                scrubber()
            }
        }
    }
}

internal const val PERMILLE = 1000

/** A link's or a path's %-escapes decoded; as it is when they are malformed, as a stray "%" leaves them. */
internal fun decodedOrAsIs(s: String): String = runCatching { java.net.URLDecoder.decode(s.replace("+", "%2B"), Charsets.UTF_8) }.getOrDefault(s)

/** The spread [page] is on, as the page script counts them (spreadOf). */
private fun spreadOf(view: String, page: Int) = when (view) { "double" -> page / 2; "cover" -> (page + 1) / 2; else -> page }

/** The characters a book's part gathers short chapters up to, so each loads quickly; a chapter is only cut past the usual size. */
private const val BOOK_PART = 30_000


/** A slide's hold in autoscroll, in speed x seconds: 200 is 10 s at the default speed, 2 s at the fastest. */
private const val SLIDE_HOLD = 200f

private val SLIDE_TAG = Regex("<section class=\"slide\"")

/** The newest few hundred entries, so per-file maps in the synced settings stay small. */
private fun <V> Map<String, V>.trimmed(): Map<String, V> = if (size <= 300) this else entries.toList().takeLast(300).associate { it.key to it.value }

/** The paper a flowing file is paged on, in cm as "width height top right bottom left", or "screen". */
private fun readerPaper(p: Preferences): String {
    val (w, h, m) = when (p.readerPageFormat) {
        "a6" -> Triple(10.5, 14.8, 1.2)
        "a5" -> Triple(14.8, 21.0, 1.6)
        "a4" -> Triple(21.0, 29.7, 2.2)
        "letter" -> Triple(21.6, 27.9, 2.2)
        else -> return "screen"
    }
    val (pw, ph) = if (p.readerLandscape) h to w else w to h
    return "$pw $ph $m $m $m $m"
}

/** CSS hex of an ARGB colour. */
private fun hex(argb: Int) = String.format("#%06x", argb and 0xffffff)

/** [a] moved [t] of the way to [b], both ARGB. */
private fun mix(a: Int, b: Int, t: Float): Int {
    fun ch(s: Int) = (((a shr s) and 0xff) * (1 - t) + ((b shr s) and 0xff) * t).roundToInt() shl s
    return ch(16) or ch(8) or ch(0)
}

private fun luma(argb: Int) = (((argb shr 16) and 0xff) * 299 + ((argb shr 8) and 0xff) * 587 + (argb and 0xff) * 114) / 1000

/** Colours for the reader's theme, including how a document's white pages and book paper follow it.
 * What sits behind the content always keeps the app's own theme. */
private fun readerTheme(editor: Editor, p: Preferences, app: Palette): Pair<ReaderHtml.Colors, ReaderHtml.Look> {
    val accent = Rgba.toHex(app.accent)
    fun preset(paper: Int, text: Int) = ReaderHtml.Colors(hex(paper), hex(text), hex(mix(text, paper, 0.4f)), accent, hex(mix(paper, text, 0.08f)), hex(mix(paper, text, 0.2f)))
    val colors = when (p.readerTheme) {
        "light" -> readerColors(if (app.isDark) editor.readerPalette(false) else app)
        "dark" -> readerColors(if (app.isDark) app else editor.readerPalette(true))
        "sepia" -> preset(0xF4ECD8, 0x5B4636)
        "gray" -> preset(0x56575B, 0xEEEEEE)
        "black" -> preset(0x000000, 0xD4D4D4)
        "custom" -> preset(p.readerCustomPaper, p.readerCustomText)
        else -> readerColors(app)
    }
    val dark = luma(colors.background.removePrefix("#").toInt(16)) < 128
    // The reading themes give a document's pages their own paper and text, as any other file; light and dark only tint the white page.
    val docPaper = p.readerTheme in setOf("sepia", "gray", "black", "custom")
    return colors to ReaderHtml.Look(
        around = Rgba.toHex(app.bg),
        docFilter = if (dark && !docPaper) "invert(.88) hue-rotate(180deg)" else "",
        imageFilter = if (dark && !docPaper) "invert(1) hue-rotate(180deg)" else "",
        paperLook = ReaderHtml.paperLookCss(p.readerPaperLook),
        docPaper = docPaper,
    )
}

@Composable
internal fun ReaderMessage(message: String, palette: Palette) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, color = palette.text.toComposeColor(), fontSize = 15.sp)
    }
}
