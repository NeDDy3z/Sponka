package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.platform.Chromium
import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.ReaderHtml
import com.neddy.nnotes.platform.openUrl
import com.neddy.nnotes.platform.readEntry
import com.neddy.nnotes.res.*
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import org.cef.CefApp
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.browser.CefMessageRouter
import org.cef.browser.OffscreenBrowser
import org.cef.callback.CefCallback
import org.cef.callback.CefQueryCallback
import org.cef.handler.CefDisplayHandlerAdapter
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefMessageRouterHandlerAdapter
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceHandler
import org.cef.handler.CefResourceHandlerAdapter
import org.cef.handler.CefResourceRequestHandler
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import org.jetbrains.compose.resources.stringResource
import org.json.JSONArray
import org.json.JSONObject

/** The page is served from here, so its book pictures are same-site and nothing else loads. */
private val PAGE_URL = ReaderHtml.BOOK_IMAGES + "~reader.html"

/** One reader page in an offscreen Chromium: the desktop side of [ReaderPageHandle], as Android's ReaderWebView without the curl and the pinch. */
private class ChromiumReaderPage(app: CefApp) : ReaderPageHandle {
    val frames = BrowserFrames()
    val cursor = mutableIntStateOf(java.awt.Cursor.DEFAULT_CURSOR)
    private val client: CefClient = app.createClient()
    private val router = CefMessageRouter.create()
    val browser = OffscreenBrowser(client, "about:blank", frames::take) { cursor.intValue = it }

    /** "scroll", "slides", or one of the page views. */
    var view = "scroll"
    var tapToTurn = false
    var onPosition: (Int, Int) -> Unit = { _, _ -> }
    var onEdge: (Int) -> Boolean = { false }
    var onTap: () -> Unit = {}
    var onMove: () -> Unit = {}
    var onZoom: (Float) -> Unit = {}
    var onLink: (String) -> Unit = {}
    var tag: String? = null
    var inset = 0
    var zoomSpec = "auto"

    /** The open book whose pictures the page asks for. */
    @Volatile var zip: ZipFile? = null
    @Volatile private var html = ""

    override var ready = false
        private set
    override var restoreAt: Float? = null
    override var pendingScript: String? = null
    override var touching = false
        private set
    override var heightPx = 1
    override val pxPerMm get() = 96 / 25.4f

    private var pages = 0
    private var pageAt = 0
    private var permille = 0
    private var canDown = false
    private var canRight = false
    private var loads = 0
    /** Chromium drops a load asked for before the browser exists, so until then only the last one is kept. */
    private var created = false
    private var pendingUrl: String? = null

    val paged get() = view != "scroll"
    private val turnsWhole get() = view == "single" || view == "double" || view == "cover"

    // Chromium calls back on its own thread; the page's state and the reader's are only touched on the UI thread.
    init {
        client.addDisplayHandler(object : CefDisplayHandlerAdapter() {
            override fun onTitleChange(browser: CefBrowser?, title: String?) = onUi { pagesReported(title) }
        })
        client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
            override fun onAfterCreated(browser: CefBrowser?) = onUi {
                created = true
                this@ChromiumReaderPage.browser.setZoomLevel(zoomLevel)
                pendingUrl?.let { this@ChromiumReaderPage.browser.loadURL(it) }
                pendingUrl = null
            }
        })
        client.addLoadHandler(object : CefLoadHandlerAdapter() {
            override fun onLoadEnd(browser: CefBrowser?, frame: CefFrame?, httpStatusCode: Int) {
                if (frame?.isMain != true || frame.url?.startsWith(PAGE_URL) != true) return
                onUi {
                    run(bridge())
                    // A scroll has no pages to count, so it lands once laid out; pages land when the script reports them.
                    if (view == "scroll") javax.swing.Timer(80) { landed() }.apply { isRepeats = false }.start()
                }
            }
        })
        client.addRequestHandler(object : CefRequestHandlerAdapter() {
            // Only the page itself loads in the frame; a link goes to the app through the bridge instead.
            override fun onBeforeBrowse(browser: CefBrowser?, frame: CefFrame?, request: CefRequest, userGesture: Boolean, isRedirect: Boolean) =
                !request.url.startsWith(PAGE_URL)

            override fun getResourceRequestHandler(
                browser: CefBrowser?, frame: CefFrame?, request: CefRequest, isNavigation: Boolean, isDownload: Boolean, requestInitiator: String?, disableDefaultHandling: BoolRef?,
            ): CefResourceRequestHandler = resources
        })
        router.addHandler(object : CefMessageRouterHandlerAdapter() {
            override fun onQuery(browser: CefBrowser?, frame: CefFrame?, queryId: Long, request: String, persistent: Boolean, callback: CefQueryCallback): Boolean {
                callback.success("")
                onUi { heard(request) }
                return true
            }
        }, true)
        client.addMessageRouter(router)
        browser.createImmediately()
    }

    // File and network access stay off: the page and a book's pictures are all that load.
    private val resources = object : CefResourceRequestHandlerAdapter() {
        override fun onBeforeResourceLoad(browser: CefBrowser?, frame: CefFrame?, request: CefRequest) = !request.url.startsWith(ReaderHtml.BOOK_IMAGES)

        override fun getResourceHandler(browser: CefBrowser?, frame: CefFrame?, request: CefRequest): CefResourceHandler? {
            val url = request.url.substringBefore('#')
            if (url.substringBefore('?') == PAGE_URL) return Served(html.toByteArray(), "text/html")
            val path = decodedOrAsIs(url.removePrefix(ReaderHtml.BOOK_IMAGES))
            // The book may be closed while the page is still asking; it then gets no picture.
            val bytes = runCatching { zip?.readEntry(path) }.getOrNull() ?: return Served(ByteArray(0), "text/plain", 404)
            return Served(bytes, java.net.URLConnection.guessContentTypeFromName(path) ?: "image/*")
        }
    }

    private var zoomLevel = 0.0

    /** Chromium's zoom; one set before the browser exists is applied once it does. */
    fun zoom(level: Double) {
        zoomLevel = level
        if (created) browser.setZoomLevel(level)
    }

    fun load(page: String) {
        html = page
        loads++
        val url = "$PAGE_URL?$loads"
        if (created) browser.loadURL(url) else pendingUrl = url
    }

    fun close() {
        client.removeMessageRouter(router)
        router.dispose()
        browser.close(true)
        client.dispose()
    }

    fun pageCount(): Int = pages.coerceAtLeast(1)

    fun showPage(page: Int) = run("window.R&&R.go(${page.coerceIn(0, pageCount() - 1)})")

    override fun turn(by: Int, from: Int?) = run("window.R&&R.turn($by${from?.let { ",$it" } ?: ""})")

    override fun showFraction(f: Float) {
        if (paged) showPage((f * (pageCount() - 1)).roundToInt())
        else run("scrollTo(0,${f.coerceIn(0f, 1f)}*Math.max(0,document.documentElement.scrollHeight-innerHeight))")
    }

    /** How far through the reader is, from 0 to 1. */
    fun fraction(): Float = if (paged) (if (pageCount() > 1) pageAt.toFloat() / (pageCount() - 1) else 0f) else permille / PERMILLE.toFloat()

    override fun run(script: String) = browser.executeJavaScript(script, PAGE_URL, 0)

    override fun scrollOn(px: Int, across: Boolean): Boolean {
        if (if (across) !canRight else !canDown) return false
        run(if (across) "scrollBy($px,0)" else "scrollBy(0,$px)")
        return true
    }

    /** A new page is loading: its pages are not counted yet. */
    fun reset() { pages = 0; pageAt = 0; ready = false }

    fun applyZoom(spec: String) {
        zoomSpec = spec
        queryZoom(JSONObject.quote(spec))
    }

    private fun queryZoom(spec: String = "") = run("window.cefQuery&&cefQuery({request:'zoom|'+JSON.stringify(window.R&&R.zoom?R.zoom($spec):null)})")

    /** The page has loaded: go where a pending script or the restore asks. */
    private fun landed() {
        if (ready) return
        ready = true
        val script = pendingScript
        pendingScript = null
        val f = restoreAt
        restoreAt = null
        if (script != null) run(script) else f?.let { showFraction(it) }
    }

    /** The page script's "count|page" report, with "|edge|n" when a turn ran past either end. */
    private fun pagesReported(title: String?) {
        val parts = title?.split('|')?.map { it.toIntOrNull() ?: return } ?: return
        if (parts.size < 2) return
        pages = parts[0].coerceAtLeast(1); pageAt = parts[1].coerceIn(0, pages - 1)
        onPosition(pageAt, pages)
        if (!ready) landed()
        if (parts.size >= 4) onEdge(parts[2])
        queryZoom()
    }

    /** What the bridge reports: a press, a drag, a click, the scroll, a link, the zoom or a pull past an end. */
    private fun heard(message: String) {
        val m = message.split('|', limit = 2)
        val arg = m.getOrElse(1) { "" }
        when (m[0]) {
            "down" -> touching = true
            "up" -> touching = false
            "move" -> onMove()
            "edge" -> arg.toIntOrNull()?.let { onEdge(it) }
            "link" -> onLink(arg)
            "zoom" -> runCatching { JSONArray(arg).getDouble(0).toFloat() }.getOrNull()?.let(onZoom)
            "tap" -> {
                val (x, w) = arg.split('|').map { it.toFloatOrNull() ?: return }
                // Turning whole pages or slides, a click near either side turns; anywhere else shows or hides the islands.
                val edge = (w - inset) / 4f
                val turns = (turnsWhole || view == "slides") && tapToTurn
                when {
                    turns && x < inset + edge -> turn(-1)
                    turns && x > w - edge -> turn(1)
                    else -> onTap()
                }
            }
            "pos" -> {
                val p = arg.split('|')
                permille = p.getOrNull(0)?.toIntOrNull() ?: 0
                canDown = p.getOrNull(1) == "1"
                canRight = p.getOrNull(2) == "1"
                if (!paged) onPosition(permille.coerceIn(0, PERMILLE), PERMILLE)
            }
        }
    }

    /** Clicks, drags, the wheel and the keys, as the page tells them. Paged on paper, the wheel and the arrow keys turn whole pages
     * unless zoomed in far enough to pan; scrolling, the wheel pulled on past either end opens the next or the previous part. */
    private fun bridge() = """
        (function(){if(window.__sponka)return;window.__sponka=1;
        var q=function(s){window.cefQuery&&cefQuery({request:s})},whole=${turnsWhole},across=${view == "horizontal"},x0=0,y0=0,down=false,last=0;
        var far=function(e){return Math.abs(e.clientX-x0)+Math.abs(e.clientY-y0)>6;};
        addEventListener('mousedown',function(e){down=true;x0=e.clientX;y0=e.clientY;q('down');},true);
        addEventListener('mouseup',function(){down=false;q('up');},true);
        addEventListener('mousemove',function(e){if(down&&far(e))q('move');},true);
        addEventListener('click',function(e){
          var a=e.target.closest&&e.target.closest('a[href]');
          if(a){var h=a.getAttribute('href');
            if(h.charAt(0)==='#'){if(!document.getElementById(decodeURIComponent(h.slice(1)))){e.preventDefault();q('link|about:blank'+h);}return;}
            e.preventDefault();
            if(/^[a-z][a-z0-9+.-]*:/i.test(h))q('link|'+h);else if(h.indexOf('#')>=0)q('link|about:blank'+h.slice(h.indexOf('#')));
            return;}
          if(!far(e)&&getSelection().isCollapsed)q('tap|'+e.clientX+'|'+innerWidth);
        },true);
        var de=document.documentElement;
        var pos=function(){var m=de.scrollHeight-innerHeight,mx=de.scrollWidth-innerWidth;q('pos|'+(m>0?Math.round(scrollY*1000/m):0)+'|'+(scrollY<m-1?1:0)+'|'+(scrollX<mx-1?1:0));};
        addEventListener('scroll',pos,{passive:true});addEventListener('resize',pos);pos();
        var pans=function(){var z=window.R&&R.zoom&&R.zoom();return z&&z[1];};
        addEventListener('wheel',function(e){
          q('move');var d=across?(e.deltaX||e.deltaY):e.deltaY,now=Date.now();
          if(whole&&!pans()){e.preventDefault();if(d&&now-last>350){last=now;R.turn(d>0?1:-1);}return;}
          if(across&&!whole&&!e.deltaX&&e.deltaY){e.preventDefault();scrollBy(e.deltaY,0);}
          if(whole||!d||now-last<800)return;
          var end=across?(d>0?scrollX>=de.scrollWidth-innerWidth-1:scrollX<=0):(d>0?scrollY>=de.scrollHeight-innerHeight-1:scrollY<=0);
          if(end){last=now;q('edge|'+(d>0?1:-1));}
        },{passive:false});
        addEventListener('keydown',function(e){
          if(!whole||pans()||e.ctrlKey||e.altKey||e.metaKey)return;
          var k=e.key,d=k==='ArrowRight'||k==='ArrowDown'||k==='PageDown'||k===' '?1:k==='ArrowLeft'||k==='ArrowUp'||k==='PageUp'?-1:0;
          if(d){e.preventDefault();R.turn(d);}
        },true);
        })();
    """.trimIndent()
}

private fun onUi(block: () -> Unit) = javax.swing.SwingUtilities.invokeLater(block)

/** A whole response handed to Chromium at once. */
private class Served(private val bytes: ByteArray, private val mime: String, private val status: Int = 200) : CefResourceHandlerAdapter() {
    private var at = 0

    override fun open(request: CefRequest?, handleRequest: BoolRef, callback: CefCallback?): Boolean {
        handleRequest.set(true)
        return true
    }

    override fun getResponseHeaders(response: CefResponse, responseLength: IntRef, redirectUrl: StringRef?) {
        response.status = status
        response.mimeType = mime
        if (mime.startsWith("text/")) response.setHeaderByName("Content-Type", "$mime; charset=utf-8", true)
        responseLength.set(bytes.size)
    }

    override fun read(dataOut: ByteArray, bytesToRead: Int, bytesRead: IntRef, callback: org.cef.callback.CefResourceReadCallback?): Boolean {
        val n = minOf(bytesToRead, bytes.size - at)
        if (n <= 0) { bytesRead.set(0); return false }
        System.arraycopy(bytes, at, dataOut, 0, n)
        at += n
        bytesRead.set(n)
        return true
    }
}

/** Chromium's zoom level for a text size in percent: each level is 20% larger. */
// shortcut: zooms the whole page, where Android's textZoom scales only the text; switch to CSS font scaling if layouts suffer.
private fun zoomLevel(textZoom: Int) = ln(textZoom / 100.0) / ln(1.2)

/** Shows [content] once Chromium runs; until then offers to fetch it, or tells how far that has got. */
@Composable
private fun WithChromium(content: @Composable (CefApp) -> Unit) {
    val state by Chromium.state.collectAsState()
    val palette = LocalPalette.current
    when (val s = state) {
        is Chromium.State.Ready -> content(s.app)
        // A file opened again after Chromium was fetched starts it without asking.
        Chromium.State.Idle -> if (Chromium.installed) SideEffect { Chromium.start() } else Column(
            Modifier.fillMaxSize().background(palette.bg.toComposeColor()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(Res.string.reader_engine_needed, Chromium.DOWNLOAD_MB), color = palette.text.toComposeColor(), fontSize = 15.sp)
            TextButton(onClick = Chromium::start) { Text(stringResource(Res.string.download)) }
        }
        is Chromium.State.Installing -> ReaderMessage(
            stringResource(Res.string.math_download_title, "Chromium") + if (s.percent >= 0) " ${s.percent.roundToInt()}%" else "", palette,
        )
        is Chromium.State.Failed -> Column(
            Modifier.fillMaxSize().background(palette.bg.toComposeColor()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(Res.string.math_model_download_failed, s.message), color = palette.text.toComposeColor(), fontSize = 15.sp)
            TextButton(onClick = Chromium::start) { Text(stringResource(Res.string.retry)) }
        }
    }
}

@Composable
private fun ChromiumBox(page: ChromiumReaderPage, modifier: Modifier, visible: Boolean = true) {
    val density = LocalDensity.current.density
    DisposableEffect(page) { onDispose { page.close() } }
    if (visible) {
        BrowserView(page.browser, page.frames, modifier.pointerHoverIcon(PointerIcon(java.awt.Cursor(page.cursor.intValue))))
    } else {
        // Laid out as the reader would be, never drawn.
        Box(modifier.onSizeChanged { page.browser.resize((it.width / density).toInt(), (it.height / density).toInt(), density.toDouble()) })
    }
}

@Composable
internal actual fun ReaderPageView(
    html: String,
    zip: ZipFile?,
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
) = WithChromium { app ->
    val density = LocalDensity.current.density
    val onEdgeNow = rememberUpdatedState(onEdge)
    val onTapNow = rememberUpdatedState(onTap)
    val onMoveNow = rememberUpdatedState(onMove)
    val onPositionNow = rememberUpdatedState(onPositionChange)
    val onZoomNow = rememberUpdatedState(onZoom)
    val onLinkNow = rememberUpdatedState(onLink)
    val page = remember(app) {
        ChromiumReaderPage(app).apply {
            this.onEdge = { onEdgeNow.value(it) }
            this.onTap = { onTapNow.value() }
            this.onMove = { onMoveNow.value() }
            this.onPosition = { a, n -> onPositionNow.value(a, n) }
            this.onZoom = { onZoomNow.value(it) }
            this.onLink = { onLinkNow.value(it) }
            onCreated(this)
        }
    }
    SideEffect {
        page.zip = zip
        page.tapToTurn = tapToTurn
        page.zoom(zoomLevel(textZoom))
        // Pages are cut for one text size, so a new size cuts them again.
        val tag = if (view == "scroll") "$view|${html.hashCode()}" else "$view|$textZoom|$cutFor|${html.hashCode()}"
        if (page.tag != tag) {
            page.restoreAt = enterAt ?: if (page.tag != null) page.fraction() else null
            onEntered()
            page.tag = tag
            page.view = view
            page.reset()
            page.inset = inset
            page.zoomSpec = zoom
            page.load(html.replaceFirst("<body", "<body data-inset=\"$inset\" data-zoom=\"$zoom\""))
        } else {
            if (page.inset != inset) {
                page.inset = inset
                page.run("window.R&&R.inset($inset)")
            }
            if (page.zoomSpec != zoom) page.applyZoom(zoom)
        }
    }
    ChromiumBox(page, modifier.background(background.toComposeColor()).onSizeChanged { page.heightPx = (it.height / density).toInt() })
}

@Composable
internal actual fun PageCounter(html: String, zip: ZipFile?, textZoom: Int, view: String, inset: Int, onGone: () -> Unit, onCount: (Int) -> Unit) = WithChromium { app ->
    val onCountNow = rememberUpdatedState(onCount)
    val page = remember(app) { ChromiumReaderPage(app) }
    SideEffect {
        page.zip = zip
        page.zoom(zoomLevel(textZoom))
        val tag = "$view|$textZoom|$inset|${html.hashCode()}"
        if (page.tag != tag) {
            page.tag = tag
            page.view = view
            page.reset()
            var reported = false
            page.onPosition = { _, n -> if (!reported) { reported = true; onCountNow.value(n) } }
            page.load(html.replaceFirst("<body", "<body data-inset=\"$inset\""))
        }
    }
    ChromiumBox(page, Modifier.fillMaxSize(), visible = false)
}

internal actual fun openReaderLink(context: PlatformContext, url: String, onWikiLink: (String) -> Unit) {
    val scheme = url.substringBefore(':', "").lowercase()
    when (scheme) {
        ReaderHtml.WIKI_SCHEME -> onWikiLink(decodedOrAsIs(url.substringAfter(':')))
        "http", "https", "mailto", "tel" -> openUrl(context, url)
    }
}
