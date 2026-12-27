package com.neddy.nnotes.cast

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.neddy.nnotes.core.model.Page
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.platform.AndroidRenderer
import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.res.*
import com.neddy.nnotes.ui.Editor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import kotlin.coroutines.resume
import kotlin.math.roundToInt

actual val castSupported: Boolean = true

/** Casts the note in front to browsers on the local network, as the whole page or as it is on screen. */
@Stable
actual class Cast actual constructor(private val context: PlatformContext, private val pane: () -> Editor) {

    /** What a browser opens to watch, or null while nothing is cast. */
    actual var url by mutableStateOf<String?>(null)
        private set

    actual var viewers by mutableIntStateOf(0)
        private set

    /** The last [start] found no network to cast on. */
    actual var failed by mutableStateOf(false)
        private set

    /** The page in view, whole, instead of what the screen shows. An infinite canvas is always cast as shown. */
    actual var wholePage by mutableStateOf(true)

    /** Something that is not the note covers it, so viewers keep the last frame. */
    actual var covered = false

    private var server: CastServer? = null
    private var job: Job? = null

    actual fun start() {
        stop()
        val host = localAddress()
        val server = CastServer(CastServer.viewerPage(str(Res.string.cast_ended), str(Res.string.cast_viewer_hint))) { viewers = it }
        failed = host == null || try {
            server.start(host)
            false
        } catch (_: IOException) {
            true
        }
        if (failed || host == null) return
        this.server = server
        url = "http://${host.hostAddress}:${server.port}"
        job = CoroutineScope(Dispatchers.Main).launch { run(server) }
    }

    actual fun stop() {
        job?.cancel()
        job = null
        server?.stop()
        server = null
        url = null
        failed = false
        lastPage = null
        pageBitmap = null
    }

    private suspend fun run(server: CastServer) {
        var shown: Bitmap? = null
        while (true) {
            val editor = pane()
            if (viewers > 0 && !covered && editor.noteOpen) {
                val frame = if (wholePage && !editor.canvasOpen) page(editor) else screen(editor)
                if (frame != null) withContext(Dispatchers.Default) {
                    if (shown?.sameAs(frame) != true) {
                        val jpeg = ByteArrayOutputStream().also { frame.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                        server.show(jpeg.toByteArray())
                        shown = frame
                    }
                }
            }
            delay(FRAME_MS)
        }
    }

    // --- the whole page ---

    /** What the last page frame was of; the same again needs no new one. */
    private data class PageShot(val page: Page, val content: Int, val thumbs: Int, val rotation: Int, val inkPoints: Int)

    private var lastPage: PageShot? = null
    private var pageBitmap: Bitmap? = null

    private suspend fun page(editor: Editor): Bitmap? {
        val state = editor.state
        val index = state.currentPageIndex()
        val page = state.document.pages.getOrNull(index) ?: return null
        val live = editor.controller.liveInk?.takeIf { it.first == index }?.second?.let { Stroke(it) }
        val shot = PageShot(page, editor.contentVersion, editor.pdfThumbTick, state.rotationDeg, live?.sampleCount ?: 0)
        val last = lastPage
        if (shot == last) return null
        val base = pageBitmap?.takeIf { shot.copy(inkPoints = 0) == last?.copy(inkPoints = 0) }
            ?: editor.castPage(page, LONG_PX) ?: return null
        pageBitmap = base
        lastPage = shot
        if (live == null) return base
        val scale = base.width / state.displayW(page)
        return withContext(Dispatchers.Default) {
            base.copy(Bitmap.Config.ARGB_8888, true).also { out ->
                val r = AndroidRenderer(Canvas(out))
                r.scale(scale, scale)
                state.applyPageTransform(r, page)
                live.paint(r)
            }
        }
    }

    // --- what the screen shows ---

    private val main = Handler(Looper.getMainLooper())

    private suspend fun screen(editor: Editor): Bitmap? {
        lastPage = null
        val canvas = editor.infiniteOrNull?.takeIf { editor.canvasOpen }
        val area: View = canvas?.surfaces?.root ?: editor.surfaces.root
        val window = window() ?: return null
        if (!area.isShown || area.windowVisibility != View.VISIBLE) return null
        // Only what the toolbar leaves uncovered.
        val clear = canvas?.viewport?.let { clear(area, it.insetLeft, it.insetTop, it.insetRight, it.insetBottom) }
            ?: editor.state.let { clear(area, it.insetLeft, it.insetTop, it.insetRight, it.insetBottom) }
        if (clear.width() <= 0 || clear.height() <= 0) return null
        val at = IntArray(2).also(area::getLocationInWindow)
        val inWindow = Rect(clear).apply { offset(at[0], at[1]) }
        val scale = (LONG_PX.toFloat() / maxOf(clear.width(), clear.height())).coerceAtMost(1f)
        fun blank() = Bitmap.createBitmap((clear.width() * scale).roundToInt().coerceAtLeast(1), (clear.height() * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)

        val top = blank()
        if (!copied { PixelCopy.request(window, inWindow, top, it, main) }) return null
        // The infinite canvas is a surface of its own, showing through the hole the window leaves for it.
        val out = if (canvas == null) top else {
            val under = blank()
            if (!copied { PixelCopy.request(canvas.view, clear, under, it, main) }) return null
            Canvas(under).drawBitmap(top, 0f, 0f, null)
            under
        }
        // Ink in the front buffer is a layer no copy of the window has.
        val r = AndroidRenderer(Canvas(out))
        r.scale(scale.toDouble(), scale.toDouble())
        r.translate(-clear.left.toDouble(), -clear.top.toDouble())
        if (canvas != null) canvas.paintFrontInk(r) else editor.controller.paintFrontInk(r)
        return out
    }

    private fun clear(area: View, left: Double, top: Double, right: Double, bottom: Double) =
        Rect(left.roundToInt(), top.roundToInt(), area.width - right.roundToInt(), area.height - bottom.roundToInt())

    private suspend fun copied(request: (PixelCopy.OnPixelCopyFinishedListener) -> Unit): Boolean = suspendCancellableCoroutine { done ->
        try {
            request { done.resume(it == PixelCopy.SUCCESS) }
        } catch (_: IllegalArgumentException) { // the window or the surface is gone
            done.resume(false)
        }
    }

    private fun window(): Window? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return c.window
            c = c.baseContext
        }
        return null
    }

    private companion object {
        const val LONG_PX = 1920
        const val JPEG_QUALITY = 85
        const val FRAME_MS = 40L

        /** This device's address on the network it shares with others, Wi-Fi before any other. */
        fun localAddress(): InetAddress? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .sortedBy { !it.name.startsWith("wlan") }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        }.getOrNull()
    }
}
