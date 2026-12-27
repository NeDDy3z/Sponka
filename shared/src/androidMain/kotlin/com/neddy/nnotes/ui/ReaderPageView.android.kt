package com.neddy.nnotes.ui

import android.annotation.SuppressLint
import com.neddy.nnotes.platform.PlatformContext
import android.content.Intent
import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.neddy.nnotes.canvas.keepEdgesForCurl
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.platform.ReaderHtml
import com.neddy.nnotes.platform.readEntry
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.abs
import kotlin.math.roundToInt
import org.json.JSONObject

/** A WebView that reports the reader's position: scroll depth, or the page in view when paged.
 * In paged views the page script reports the page through the page title. */
internal class ReaderWebView(context: PlatformContext) : WebView(context), ReaderPageHandle {
    /** "scroll", "slides", or one of the page views. */
    var view = "scroll"
    var onPosition: (Int, Int) -> Unit = { _, _ -> }

    /** Hears a page turn run past the first or the last page, -1 or 1; true when another part loads for it. */
    var onEdge: (Int) -> Boolean = { false }

    /** Where to put the reader once a reload lands, as a fraction of the way through; null to leave it. */
    override var restoreAt: Float? = null

    /** A script to run once the page has loaded, instead of restoring the place: going to a heading or a match. */
    override var pendingScript: String? = null

    /** Whether the page has loaded (and been cut into pages) since the last load began. */
    override var ready = false
        private set

    /** How much of the page's left the side panel covers, in dp, which the page leaves free. */
    var inset = 0

    /** Whether a finger is on the page, which holds autoscroll. */
    override var touching = false

    private var pages = 0
    private var pageAt = 0

    /** The open book whose pictures the page asks for. */
    var zip: java.util.zip.ZipFile? = null

    /** A book's picture from [zip], or null to let any other request through to the blocked network. */
    fun bookImage(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        if (!url.startsWith(ReaderHtml.BOOK_IMAGES)) return null
        val path = Uri.decode(url.removePrefix(ReaderHtml.BOOK_IMAGES))
        // The book may be closed while the page is still asking; it then gets no picture.
        val bytes = runCatching { zip?.readEntry(path) }.getOrNull()
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(path.substringAfterLast('.').lowercase())
        return WebResourceResponse(mime ?: "image/*", null, bytes?.inputStream())
    }

    val paged get() = view != "scroll"

    override val heightPx get() = height

    override val pxPerMm get() = resources.displayMetrics.ydpi / 25.4f

    override fun run(script: String) = evaluateJavascript(script, null)

    override fun scrollOn(px: Int, across: Boolean): Boolean {
        if (if (across) !canScrollHorizontally(1) else !canScrollVertically(1)) return false
        if (across) scrollBy(px, 0) else scrollBy(0, px)
        return true
    }

    /** Whether pages only turn whole, by a tap or a swipe, rather than scroll. */
    val turnsWhole get() = view == "single" || view == "double" || view == "cover"

    private val rangeY get() = computeVerticalScrollRange()

    fun pageCount(): Int = pages.coerceAtLeast(1)

    fun pageNow(): Int = pageAt

    fun showPage(page: Int) = evaluateJavascript("window.R&&R.go(${page.coerceIn(0, pageCount() - 1)})", null)

    /** Turn [by] pages or spreads on from [from] (the page in view by default); past either end the script reports an edge. */
    override fun turn(by: Int, from: Int?) {
        // A tap or key rolls the page over only once the page script has turned, so the last page never rolls and comes back.
        if (from == null && abs(by) == 1 && startCurl(by, null)) {
            curlAuto = true
            return
        }
        evaluateJavascript("window.R&&R.turn($by${from?.let { ",$it" } ?: ""})", null)
    }

    fun showPermille(p: Int) = scrollTo(0, ((rangeY - height).coerceAtLeast(0).toLong() * p / PERMILLE).toInt())

    /** How far through the reader is, from 0 to 1. */
    fun fraction(): Float =
        if (paged) (if (pageCount() > 1) pageAt.toFloat() / (pageCount() - 1) else 0f)
        else (rangeY - height).let { max -> if (max <= 0) 0f else scrollY.toFloat() / max }

    override fun showFraction(f: Float) {
        if (paged) showPage((f * (pageCount() - 1)).roundToInt()) else showPermille((f * PERMILLE).roundToInt())
    }

    /** A new page is loading: its pages are not counted yet. */
    fun reset() { pages = 0; pageAt = 0; ready = false; loads++ }

    // --- page zoom ---
    // Pages on paper zoom as a whole in the page script (R.zoom); a scroll and a deck flow, and zoom as the WebView does.

    /** Whether the page script zooms the pages, rather than the WebView. */
    val zoomsPages get() = paged && view != "slides"

    /** The zoom the page script was last asked for: "auto", "page", "width", "height" or a scale. */
    var zoomSpec = "auto"
    var zoomLocked = false
    var zoomRange = 0.12f..16f

    /** The pages' scale now, and whether a whole page's spread is larger than the screen, so a drag pans it rather than turns. */
    var pageZoom = 1f
        private set
    var pannable = false
        private set
    var onZoom: (Float) -> Unit = {}

    /** A pinch set the zoom to this scale. */
    var onPinch: (String) -> Unit = {}

    fun applyZoom(spec: String) {
        zoomSpec = spec
        evaluateJavascript("window.R&&R.zoom?R.zoom(${JSONObject.quote(spec)}):null", ::readZoom)
    }

    fun queryZoom() = evaluateJavascript("window.R&&R.zoom?R.zoom():null", ::readZoom)

    private fun readZoom(json: String?) {
        val a = runCatching { org.json.JSONArray(json) }.getOrNull() ?: return
        pageZoom = a.getDouble(0).toFloat()
        pannable = a.getBoolean(1)
        onZoom(pageZoom)
    }

    private val pinch = android.view.ScaleGestureDetector(context, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
            if (!zoomsPages || zoomLocked || !ready) return true
            val z = (pageZoom * d.scaleFactor).coerceIn(zoomRange)
            if (z == pageZoom) return true
            pageZoom = z
            val spec = String.format(java.util.Locale.ROOT, "%.4f", z)
            applyZoom(spec)
            onPinch(spec)
            return true
        }
    })

    /** Feeds [e] to the pinch; true while two fingers zoom the pages, which then neither scroll nor turn them. */
    fun pinching(e: MotionEvent): Boolean {
        if (!zoomsPages) return false
        pinch.onTouchEvent(e)
        return pinch.isInProgress || e.pointerCount > 1
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        keepEdgesForCurl(curl)
        if (ready) postDelayed({ queryZoom() }, 250)
    }

    // --- page curl ---
    // The page turns at once; the old screen is a bitmap that rolls over the drawn new one.

    /** Whole pages roll over like paper (the page curl preference). */
    var curl = false
        set(v) {
            if (field != v) keepEdgesForCurl(v)
            field = v
        }

    /** The colour of a page's back. */
    var paper = android.graphics.Color.WHITE

    private val pageCurl = com.neddy.nnotes.canvas.PageCurl()
    private var curlOld: com.neddy.nnotes.canvas.PageCurl.View? = null
    private var curlNew: com.neddy.nnotes.canvas.PageCurl.View? = null
    private var curlForward = true
    private var curlProgress = 0f
    private var curlGrab = 0.62f
    private var curlLift = 0f
    private var curlFrom = 0
    private var curlLoads = 0
    private var loads = 0
    private var curlTicket = 0
    private var captureTicket = 0
    /** The turn is asked of the page script; the screen it turns to is not caught yet. */
    private var curlWaits = false
    /** The turn ran into another part, which is loading; until it lands nothing has moved yet. */
    private var curlLoading = false
    /** A tap or key began the curl: it rolls over by itself once the new page is caught. */
    private var curlAuto = false
    /** The turn was let go short: the page goes back to [curlFrom], from [revertLoads] loads on when it crossed into another part. */
    private var curlReverting = false
    private var revertAsked = false
    private var revertLoads = -1
    private var curlAnim: android.animation.ValueAnimator? = null
    /** How fast the finger rolls the page on (positive) or back (negative), in turns a second. */
    private var curlSpeed = 0f
    private var curlDragAt = 0L
    private var capturing = false

    /** Begin a curl turning [by] (1 or -1), held at [grabY] or, with none, a little below the middle. False when pages do not curl. */
    fun startCurl(by: Int, grabY: Float?): Boolean {
        if (!curl || !turnsWhole || !ready || width == 0 || height == 0) return false
        endCurlNow()
        curlForward = by > 0
        curlFrom = pageAt
        curlLoads = loads
        curlGrab = grabY?.let { it / height } ?: 0.62f
        curlLift = 0f
        curlProgress = 0f
        curlDragged = 0f
        curlSpeed = 0f
        curlDragAt = android.os.SystemClock.uptimeMillis()
        curlWaits = true
        curlLoading = false
        curlAuto = false
        val ticket = ++curlTicket
        readBox { rects ->
            if (ticket != curlTicket) return@readBox
            curlOld = com.neddy.nnotes.canvas.PageCurl.View(capture(), rects)
            evaluateJavascript("window.R&&R.turn($by)", null)
            // Past the file's first or last page nothing turns: the page settles back. A part still loading gets longer.
            fun giveUp() {
                if (ticket == curlTicket && curlWaits && !curlMoved()) {
                    curlWaits = false
                    settleCurl(false)
                }
            }
            postDelayed({ if (!curlLoading) giveUp() }, 450)
            postDelayed(::giveUp, 5000)
            invalidate()
        }
        return true
    }

    /** The finger is at [x], moved [dx], [dy] from where it went down: the sheet's free edge follows it. */
    fun dragCurl(x: Float, dx: Float, dy: Float) {
        if (curlAnim != null) return
        val dragged = if ((dx < 0) == curlForward) abs(dx) / width else 0f
        val target = if (dragged > 0f) curlUnder(x) else 0f
        val now = android.os.SystemClock.uptimeMillis()
        val dt = (now - curlDragAt).coerceAtLeast(1L) / 1000f
        // The flick is the finger's speed, in screen widths a second, not the eased roll's.
        curlSpeed = curlSpeed * 0.5f + (dragged - curlDragged) / dt * 0.5f
        curlDragAt = now
        curlDragged = dragged
        // Eased in, so a grab mid-page rolls from the edge to the finger over a few frames rather than jumping.
        curlProgress += (target - curlProgress) * 0.4f
        curlLift = dy / height
        invalidate()
    }

    /** How far the finger has dragged the turn's way, in screen widths. */
    private var curlDragged = 0f

    /** The progress that puts the turning sheet's free edge at [x], as PageCurl draws it. */
    private fun curlUnder(x: Float): Float {
        val pages = curlOld?.pages.orEmpty()
        val spread = pages.size == 2
        val sheet = when {
            spread -> if (curlForward) pages[1] else pages[0]
            else -> pages.reduceOrNull { a, b -> android.graphics.RectF(a).apply { union(b) } } ?: android.graphics.RectF(0f, 0f, width.toFloat(), height.toFloat())
        }
        val w = sheet.width().coerceAtLeast(1f)
        val p = when {
            curlForward -> (sheet.right - x) / (2 * w)
            spread -> (x - sheet.left) / (2 * w)
            else -> (x - sheet.left + w) / (2 * w)
        }
        return p.coerceIn(0f, 1f)
    }

    /** The finger lifted: a flick turns the page, or uncurls it when flicked back.
     * A finger that stopped turns it once it has dragged a fifth of the screen. */
    fun releaseCurl() {
        val speed = if (android.os.SystemClock.uptimeMillis() - curlDragAt > 150) 0f else curlSpeed
        val on = when {
            speed < -0.4f -> false
            speed > 0.4f -> curlDragged > 0.02f
            else -> curlDragged > 0.2f
        }
        settleCurl(on && (curlWaits || curlMoved()))
    }

    fun settleCurl(turnOver: Boolean) {
        curlAnim?.cancel()
        val to = if (turnOver) 1f else 0f
        val ticket = curlTicket
        curlAnim = android.animation.ValueAnimator.ofFloat(curlProgress, to).apply {
            duration = (150 + 280 * abs(to - curlProgress)).toLong().coerceIn(150L, 420L)
            interpolator = android.view.animation.DecelerateInterpolator(1.4f)
            addUpdateListener { curlProgress = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (ticket != curlTicket || curlAnim !== animation) return
                    curlAnim = null
                    if (turnOver) {
                        if (!curlWaits) clearCurl()
                    } else {
                        curlReverting = true
                        curlReport()
                        postDelayed({ if (ticket == curlTicket) clearCurl() }, 1500)
                    }
                }
            })
            start()
        }
    }

    /** Whether the page script has left the page the curl began on. */
    private fun curlMoved(): Boolean =
        if (revertLoads >= 0) !(loads > revertLoads && pageAt == curlFrom) else pageAt != curlFrom || loads != curlLoads

    /** The page script reported where it is: catch the screen turned to, or take a short turn back. */
    private fun curlReport() {
        if (curlOld == null || !ready) return
        val moved = curlMoved()
        when {
            curlReverting && !moved -> if (!curlWaits) captureSoon { clearCurl() } else Unit
            curlReverting -> if (!revertAsked) {
                revertAsked = true
                curlWaits = false
                if (loads != curlLoads) {
                    revertLoads = loads
                    onEdge(if (curlForward) -1 else 1)
                } else showPage(curlFrom)
            }
            curlWaits && moved -> captureSoon { v ->
                curlNew = v
                curlWaits = false
                when {
                    curlAuto -> { curlAuto = false; settleCurl(true) }
                    curlProgress >= 1f && curlAnim == null -> clearCurl()
                    else -> invalidate()
                }
            }
        }
    }

    private fun clearCurl() {
        curlTicket++
        curlAnim?.cancel()
        curlAnim = null
        curlOld = null
        curlNew = null
        curlWaits = false
        curlLoading = false
        curlAuto = false
        curlReverting = false
        revertAsked = false
        revertLoads = -1
        pageCurl.release()
        invalidate()
    }

    /** Land a curl still running at once, as it was going. */
    private fun endCurlNow() {
        curlAnim?.end()
        if (curlOld != null) clearCurl()
    }

    /** Catch the screen once the WebView has drawn what the page script just did. */
    private fun captureSoon(then: (com.neddy.nnotes.canvas.PageCurl.View) -> Unit) {
        val ticket = ++captureTicket
        postVisualStateCallback(ticket.toLong(), object : VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (requestId.toInt() != captureTicket) return
                readBox { rects -> if (ticket == captureTicket) then(com.neddy.nnotes.canvas.PageCurl.View(capture(), rects)) }
            }
        })
    }

    /** The screen as the WebView draws it now. */
    private fun capture(): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.translate(-scrollX.toFloat(), -scrollY.toFloat())
        capturing = true
        try { draw(c) } finally { capturing = false }
        return bmp
    }

    /** Where the spread in view shows its pages, in view px; empty when the page script cannot tell. */
    private fun readBox(then: (List<android.graphics.RectF>) -> Unit) =
        evaluateJavascript("window.R&&R.box?R.box():[]") { json ->
            val d = resources.displayMetrics.density
            val rects = runCatching {
                val all = org.json.JSONArray(json)
                (0 until all.length()).mapNotNull { i ->
                    val r = all.getJSONArray(i)
                    android.graphics.RectF(r.getDouble(0).toFloat() * d, r.getDouble(1).toFloat() * d, r.getDouble(2).toFloat() * d, r.getDouble(3).toFloat() * d)
                        .takeIf { it.intersect(0f, 0f, width.toFloat(), height.toFloat()) }
                }
            }.getOrDefault(emptyList())
            then(rects)
        }

    /** The page has loaded: go where a pending script or the restore asks. */
    fun landed() {
        if (ready) return
        ready = true
        val script = pendingScript
        pendingScript = null
        val f = restoreAt
        restoreAt = null
        if (script != null) evaluateJavascript(script, null) else f?.let { showFraction(it) }
    }

    /** The page script's "count|page" report, with "|edge|n" when a turn ran past either end. */
    fun pagesReported(title: String?) {
        val parts = title?.split('|')?.map { it.toIntOrNull() ?: return } ?: return
        if (parts.size < 2) return
        pages = parts[0].coerceAtLeast(1); pageAt = parts[1].coerceIn(0, pages - 1)
        onPosition(pageAt, pages)
        if (!ready) landed()
        if (parts.size >= 4) {
            val loading = onEdge(parts[2])
            // Past the file's very end nothing loads: a curl waiting on it settles back at once.
            if (curlWaits && !curlReverting) {
                if (loading) curlLoading = true
                else { curlWaits = false; settleCurl(false) }
            }
        }
        curlReport()
        queryZoom()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        // The curl covers the whole view; the WebView still draws beneath, so it keeps reporting what it shows.
        val old = curlOld
        if (old != null && !capturing) {
            canvas.save()
            canvas.translate(scrollX.toFloat(), scrollY.toFloat())
            pageCurl.draw(canvas, old, curlNew, curlForward, curlProgress, curlGrab, curlLift, paper)
            canvas.restore()
        }
        // Each frame may follow a scroll or a relayout; the callback only changes state when the numbers do.
        if (!paged) {
            val max = rangeY - height
            onPosition(if (max <= 0) 0 else (scrollY.toLong() * PERMILLE / max).toInt().coerceIn(0, PERMILLE), PERMILLE)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun ReaderPageView(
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
) {
    val onZoomNow = rememberUpdatedState(onZoom)
    val onPinchNow = rememberUpdatedState(onPinch)
    val onLinkNow = rememberUpdatedState(onLink)
    val onTapNow = rememberUpdatedState(onTap)
    val onMoveNow = rememberUpdatedState(onMove)
    val onPositionNow = rememberUpdatedState(onPositionChange)
    val onEdgeNow = rememberUpdatedState(onEdge)
    val tapToTurnNow = rememberUpdatedState(tapToTurn)
    val smoothNow = rememberUpdatedState(smooth)
    val onGoneNow = rememberUpdatedState(onGone)
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            ReaderWebView(ctx).apply {
                // Wrapping its content, a WebView measures 100vh by the content, which breaks the pages.
                layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                // File access and the network stay off. Scripts run only for the page script: the page's
                // policy blocks any script that has not its key, so whatever a file brings stays inert.
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                this.onPosition = { a, n -> onPositionNow.value(a, n) }
                this.onEdge = { onEdgeNow.value(it) }
                this.onZoom = { onZoomNow.value(it) }
                this.onPinch = { onPinchNow.value(it) }
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onReceivedTitle(view: WebView, title: String?) = pagesReported(title)
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) = bookImage(request)

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        // A page may not navigate on its own (a Markdown file's meta refresh), only on a tap.
                        if (request.hasGesture()) onLinkNow.value(request.url.toString())
                        return true
                    }

                    override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                        onGoneNow.value()
                        return true
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        // A scroll has no pages to count, so it lands once laid out; the same text after a colour
                        // or layout change keeps about the same place. Pages land when the script reports them.
                        if (this@apply.view == "scroll") view.postDelayed({ landed() }, 80)
                    }
                }
                val slop = ViewConfiguration.get(ctx).scaledTouchSlop
                var downX = 0f
                var downY = 0f
                var downPage = 0
                var swiping = false
                var curling = false
                // A pinch ends the gesture's swipe: the finger left behind neither turns nor pulls the next part.
                var pinched = false
                var moved = false
                var atTop = false
                var atBottom = false
                val taps = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                        // Turning whole pages or slides, a tap near either side turns; anywhere else shows or hides the islands.
                        val left = inset * resources.displayMetrics.density
                        val edge = (width - left) / 4f
                        val turns = (turnsWhole || view == "slides") && tapToTurnNow.value
                        when {
                            turns && e.x < left + edge -> turn(-1)
                            turns && e.x > width - edge -> turn(1)
                            else -> onTapNow.value()
                        }
                        return false
                    }
                })
                @SuppressLint("ClickableViewAccessibility")
                setOnTouchListener { v, e ->
                    if (pinching(e)) {
                        // The first finger's press is let go, so lifting it after the pinch fires no tap or link and leaves no half-slid page.
                        if (!pinched) {
                            MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }.also { taps.onTouchEvent(it); v.onTouchEvent(it) }.recycle()
                            if (swiping && !curling) turn(0, downPage)
                        }
                        if (curling) { curling = false; settleCurl(false) }
                        swiping = false
                        pinched = true
                        return@setOnTouchListener true
                    }
                    taps.onTouchEvent(e)
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            touching = true
                            downX = e.x; downY = e.y; swiping = false; pinched = false; moved = false; downPage = pageNow()
                            atTop = if (view == "horizontal") !canScrollHorizontally(-1) else !canScrollVertically(-1)
                            atBottom = if (view == "horizontal") !canScrollHorizontally(1) else !canScrollVertically(1)
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = e.x - downX
                            if (!moved && (abs(dx) > slop || abs(e.y - downY) > slop)) { moved = true; onMoveNow.value() }
                            if (turnsWhole && !pannable && !pinched && !swiping && abs(dx) > slop && abs(dx) > abs(e.y - downY)) {
                                swiping = true
                                curling = startCurl(if (dx < 0) 1 else -1, downY)
                                // Without the slide, the page under the finger lets go of the press, so no link fires on lifting.
                                if (!smoothNow.value) MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }.also { v.onTouchEvent(it) }.recycle()
                            }
                            if (curling) dragCurl(e.x, dx, e.y - downY)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            touching = false
                            if (curling) {
                                curling = false
                                if (e.actionMasked == MotionEvent.ACTION_UP) releaseCurl() else settleCurl(false)
                            } else if (e.actionMasked == MotionEvent.ACTION_UP && !pinched) when {
                                swiping -> {
                                    // The page followed the finger; a short drag springs back, a longer one turns from where it began.
                                    val dx = e.x - downX
                                    turn(if (abs(dx) < slop * 3) 0 else if (dx < 0) 1 else -1, downPage)
                                }
                                // Scrolling, a pull on past either end of the part opens the next or the previous one.
                                !turnsWhole && atBottom && (if (view == "horizontal") downX - e.x else downY - e.y) > slop * 4 -> onEdgeNow.value(1)
                                !turnsWhole && atTop && (if (view == "horizontal") e.x - downX else e.y - downY) > slop * 4 -> onEdgeNow.value(-1)
                            }
                        }
                    }
                    when {
                        !turnsWhole || pannable -> false
                        // Sliding, the page follows the finger, but lifting it never flings on past the turn.
                        smoothNow.value -> if (swiping && e.actionMasked == MotionEvent.ACTION_UP) {
                            MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }.also { v.onTouchEvent(it) }.recycle()
                            true
                        } else false
                        // Without the slide, the WebView never scrolls itself: pages only turn whole.
                        else -> swiping || e.actionMasked == MotionEvent.ACTION_MOVE
                    }
                }
                onCreated(this)
            }
        },
        update = { wv ->
            wv.zip = zip
            wv.setBackgroundColor(background.toComposeColor().toArgb())
            wv.curl = curl
            wv.paper = runCatching { android.graphics.Color.parseColor(paper) }.getOrDefault(background.toComposeColor().toArgb())
            if (wv.settings.textZoom != textZoom) wv.settings.textZoom = textZoom
            wv.settings.setSupportZoom(view == "scroll" || view == "slides")
            wv.zoomLocked = zoomLocked
            wv.zoomRange = zoomRange
            // Pages are cut for one text size, so a new size cuts them again.
            val tag = if (view == "scroll") "$view|${html.hashCode()}" else "$view|$textZoom|$cutFor|${html.hashCode()}"
            if (wv.tag != tag) {
                wv.restoreAt = enterAt ?: if (wv.tag != null) wv.fraction() else null
                onEntered()
                wv.tag = tag
                wv.view = view
                wv.reset()
                wv.inset = inset
                wv.zoomSpec = zoom
                wv.loadDataWithBaseURL(null, html.replaceFirst("<body", "<body data-inset=\"$inset\" data-zoom=\"$zoom\""), "text/html", "utf-8", null)
            } else {
                if (wv.inset != inset) {
                    wv.inset = inset
                    wv.evaluateJavascript("window.R&&R.inset($inset)", null)
                }
                if (wv.zoomSpec != zoom) wv.applyZoom(zoom)
            }
        },
        onRelease = { it.destroy() },
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun PageCounter(html: String, zip: java.util.zip.ZipFile?, textZoom: Int, view: String, inset: Int, onGone: () -> Unit, onCount: (Int) -> Unit) {
    val onCountNow = rememberUpdatedState(onCount)
    val onGoneNow = rememberUpdatedState(onGone)
    AndroidView(
        modifier = Modifier.fillMaxSize().alpha(0f),
        factory = { ctx ->
            ReaderWebView(ctx).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onReceivedTitle(view: WebView, title: String?) = pagesReported(title)
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) = bookImage(request)

                    override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                        onGoneNow.value()
                        return true
                    }
                }
            }
        },
        update = { wv ->
            wv.zip = zip
            if (wv.settings.textZoom != textZoom) wv.settings.textZoom = textZoom
            val tag = "$view|$textZoom|$inset|${html.hashCode()}"
            if (wv.tag != tag) {
                wv.tag = tag
                wv.view = view
                wv.reset()
                var reported = false
                wv.onPosition = { _, n -> if (!reported) { reported = true; onCountNow.value(n) } }
                wv.loadDataWithBaseURL(null, html.replaceFirst("<body", "<body data-inset=\"$inset\""), "text/html", "utf-8", null)
            }
        },
        onRelease = { it.destroy() },
    )
}

internal actual fun openReaderLink(context: PlatformContext, url: String, onWikiLink: (String) -> Unit) {
    val uri = Uri.parse(url)
    when (uri.scheme?.lowercase()) {
        ReaderHtml.WIKI_SCHEME -> onWikiLink(Uri.decode(uri.schemeSpecificPart.orEmpty()))
        "http", "https", "mailto", "tel" -> runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
