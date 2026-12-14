package com.xnotes.ui

import android.content.Context
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.format.PaintCodec
import com.xnotes.paint.LayerInfo
import com.xnotes.paint.PaintNative
import com.xnotes.paint.PaintSession
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min

private enum class PaintTool { BRUSH, ERASER, FILL, PICK }

private val BLENDS = listOf("normal", "multiply", "screen", "overlay", "darken", "lighten", "add")

/** The default size of a new painting: the screen's, in pixels, held upright. */
internal fun screenPaintSize(context: Context): Pair<Int, Int> {
    val m = context.resources.displayMetrics
    return min(m.widthPixels, m.heightPixels) to maxOf(m.widthPixels, m.heightPixels)
}

@Composable
internal fun PaintSizeChips(size: Pair<Int, Int>, onPick: (Pair<Int, Int>) -> Unit) {
    val context = LocalContext.current
    val options = listOf(stringResource(R.string.paint_size_screen) to screenPaintSize(context), "2048 x 2048" to (2048 to 2048), "4096 x 4096" to (4096 to 4096))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
        for ((label, value) in options) ModeChip(label, size == value) { onPick(value) }
    }
}

/** A `.spkp` painting, edited pixel by pixel through the ProCraft engine; saves itself 1.2 s after the last change. */
@Composable
internal fun PaintScreen(editor: Editor, file: ReaderFile, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<PaintSession?>(null) }
    var failed by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(PaintTool.BRUSH) }
    var color by remember { mutableStateOf(Rgba(0, 0, 0)) }
    var brushSize by remember { mutableStateOf(12f) }
    var opacity by remember { mutableStateOf(1f) }
    var layers by remember { mutableStateOf(emptyList<LayerInfo>()) }
    var selected by remember { mutableIntStateOf(0) }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    var colorOpen by remember { mutableStateOf(false) }
    var sizeOpen by remember { mutableStateOf(false) }
    var layersOpen by remember { mutableStateOf(false) }
    var edits by remember { mutableIntStateOf(0) }
    val view = remember { floatArrayOf(0f, 0f, 1f) } // panX, panY, zoom

    LaunchedEffect(file.uri) {
        session = runCatching {
            val paint = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(android.net.Uri.parse(file.uri))!!.use { PaintCodec.read(it) }
            }
            PaintSession.open(paint)
        }.getOrElse { failed = true; null }
    }

    suspend fun refresh(s: PaintSession) {
        layers = s.layers()
        selected = s.call { selectedLayer(it) }
        canUndo = s.call { canUndo(it) }
        canRedo = s.call { canRedo(it) }
    }

    fun changed() { edits++ }

    var savedChanges by remember { mutableStateOf(0L) }
    suspend fun save(s: PaintSession) {
        val (paint, changes) = s.snapshot(savedChanges) ?: return
        val ok = withContext(Dispatchers.IO) {
            val temp = java.io.File.createTempFile("paint", ".spkp", editor.saveTmpDir)
            try {
                temp.outputStream().use { PaintCodec.write(paint, it) }
                com.xnotes.core.util.copyOver(temp, 64 * 1024) { context.contentResolver.openOutputStream(android.net.Uri.parse(file.uri), "wt") }
            } finally {
                temp.delete()
            }
        }
        if (ok) { savedChanges = changes; editor.invalidateThumb(file.uri) }
    }

    LaunchedEffect(session, edits) {
        val s = session ?: return@LaunchedEffect
        refresh(s)
        if (edits == 0) return@LaunchedEffect
        delay(1200)
        save(s)
    }

    DisposableEffect(session) {
        val s = session
        onDispose {
            if (s != null) editor.autosaveScope.launch { runCatching { save(s) }; s.close() }
        }
    }

    LaunchedEffect(session, tool, color, brushSize, opacity) {
        val argb = (color.a shl 24) or (color.r shl 16) or (color.g shl 8) or color.b
        session?.post { setTool(it, if (tool == PaintTool.ERASER) PaintNative.TOOL_ERASER else PaintNative.TOOL_BRUSH, argb, brushSize, opacity) }
    }

    Box(Modifier.fillMaxSize().background(LocalPalette.current.desk.toComposeColor())) {
        val s = session
        when {
            failed -> Text(stringResource(R.string.paint_open_failed), color = LocalPalette.current.text.toComposeColor(), modifier = Modifier.align(Alignment.Center))
            s != null -> AndroidView(
                factory = { ctx ->
                    PaintSurface(ctx, s, view, toolOf = { tool }, colorOf = { color }, onPicked = { color = it }, onChanged = ::changed)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        FileReadingIslands(
            paintTitle(file.name),
            awake = true,
            held = true,
            start = 0.dp,
            onClose = onClose,
            home = {},
            actions = {
                ToolbarIcon(XnotesIcons.undo, stringResource(R.string.undo), enabled = canUndo) { scope.launch { s?.call { undo(it) }; s?.requestRender(); changed() } }
                ToolbarIcon(XnotesIcons.redo, stringResource(R.string.redo), enabled = canRedo) { scope.launch { s?.call { redo(it) }; s?.requestRender(); changed() } }
                ToolbarIcon(XnotesIcons.layers, stringResource(R.string.paint_layers), active = layersOpen) { layersOpen = !layersOpen }
            },
            bottom = {
                ToolbarIcon(XnotesIcons.brush, stringResource(R.string.paint_brush), active = tool == PaintTool.BRUSH) { if (tool == PaintTool.BRUSH) sizeOpen = !sizeOpen else tool = PaintTool.BRUSH }
                ToolbarIcon(XnotesIcons.eraser, stringResource(R.string.paint_eraser), active = tool == PaintTool.ERASER) { if (tool == PaintTool.ERASER) sizeOpen = !sizeOpen else tool = PaintTool.ERASER }
                ToolbarIcon(XnotesIcons.bucket, stringResource(R.string.paint_fill), active = tool == PaintTool.FILL) { tool = PaintTool.FILL }
                ToolbarIcon(XnotesIcons.eyedropper, stringResource(R.string.paint_pick), active = tool == PaintTool.PICK) { tool = PaintTool.PICK }
                Rule()
                Swatch(color.toComposeColor(), active = colorOpen) { colorOpen = !colorOpen }
                ToolbarIcon(XnotesIcons.sliders, stringResource(R.string.paint_size), active = sizeOpen) { sizeOpen = !sizeOpen }
            },
        )
        if (colorOpen) ColorPickerPopup(color, emptyList(), onDismiss = { colorOpen = false }) { color = it }
        if (sizeOpen) PaintPanel(Modifier.align(Alignment.BottomCenter)) {
            SliderRow(stringResource(R.string.paint_size), brushSize, 1f..200f, step = 1f, suffix = " px") { brushSize = it }
            SliderRow(stringResource(R.string.paint_opacity), opacity * 100f, 1f..100f, step = 1f, suffix = " %") { opacity = it / 100f }
        }
        if (layersOpen && s != null) PaintPanel(Modifier.align(Alignment.TopEnd)) {
            fun op(block: PaintNative.(Long) -> Unit) = scope.launch { s.call(block); s.requestRender(); changed() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PopupTitle(stringResource(R.string.paint_layers))
                Box(Modifier.weight(1f))
                val name = stringResource(R.string.paint_layer_n, layers.size)
                ToolbarIcon(XnotesIcons.plus, stringResource(R.string.paint_add_layer)) { op { addLayer(it, name) } }
            }
            for (l in layers.asReversed()) LayerRow(
                l,
                selected = l.id == selected,
                onSelect = { op { selectLayer(it, l.id) } },
                onVisible = { op { setLayerVisible(it, l.id, !l.visible) } },
                onOpacity = { v -> op { setLayerOpacity(it, l.id, v) } },
                onBlend = { b -> op { setLayerBlend(it, l.id, b) } },
                onMove = { d -> op { moveLayer(it, l.id, d) } },
                onDelete = if (layers.size > 1) ({ op { deleteLayer(it, l.id) } }) else null,
            )
        }
    }
}

private fun paintTitle(name: String) = com.xnotes.core.util.DocumentKind.stripSuffix(name)

@Composable
private fun PaintPanel(modifier: Modifier, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Column(
        modifier
            .padding(horizontal = 12.dp, vertical = 72.dp)
            .width(300.dp)
            .background(palette.surface.toComposeColor(), androidx.compose.material3.MaterialTheme.shapes.medium)
            .border(1.dp, palette.border.toComposeColor(), androidx.compose.material3.MaterialTheme.shapes.medium)
            .padding(12.dp),
    ) { content() }
}

@Composable
private fun LayerRow(
    l: LayerInfo,
    selected: Boolean,
    onSelect: () -> Unit,
    onVisible: () -> Unit,
    onOpacity: (Float) -> Unit,
    onBlend: (String) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val palette = LocalPalette.current
    var blendOpen by remember { mutableStateOf(false) }
    var opacity by remember(l.opacity) { mutableStateOf(l.opacity) }
    Column(
        Modifier
            .background(if (selected) palette.selectionBackground.toComposeColor() else palette.surface.toComposeColor(), androidx.compose.material3.MaterialTheme.shapes.small)
            .clickable(onClick = onSelect)
            .padding(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ToolbarIcon(if (l.visible) XnotesIcons.eye else XnotesIcons.eyeOff, stringResource(R.string.paint_visible), onClick = onVisible)
            Text(l.name, color = (if (selected) palette.selectionForeground else palette.text).toComposeColor(), fontSize = 14.sp, modifier = Modifier.weight(1f))
            Box {
                Text(
                    l.blend,
                    color = palette.textDim.toComposeColor(),
                    fontSize = 12.sp,
                    modifier = Modifier.clickable { blendOpen = true }.padding(6.dp),
                )
                DropdownMenu(expanded = blendOpen, onDismissRequest = { blendOpen = false }) {
                    for (b in BLENDS) MenuItem(b) { blendOpen = false; onBlend(b) }
                }
            }
            ToolbarIcon(XnotesIcons.arrowUp, stringResource(R.string.paint_move_up)) { onMove(1) }
            ToolbarIcon(XnotesIcons.arrowDown, stringResource(R.string.paint_move_down)) { onMove(-1) }
            if (onDelete != null) ToolbarIcon(XnotesIcons.trash, stringResource(R.string.delete), onClick = onDelete)
        }
        if (selected) SliderRow(stringResource(R.string.paint_opacity), opacity * 100f, 0f..100f, step = 1f, suffix = " %", onChangeFinished = { onOpacity(opacity) }) { opacity = it / 100f }
    }
}

/** The canvas: one finger or the pen paints with the current tool, two fingers pan and zoom. */
private class PaintSurface(
    context: Context,
    private val session: PaintSession,
    private val view: FloatArray,
    private val toolOf: () -> PaintTool,
    private val colorOf: () -> Rgba,
    private val onPicked: (Rgba) -> Unit,
    private val onChanged: () -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {
    private var fitted = false
    private var stroking = false
    private var pinch: FloatArray? = null // last midX, midY, distance

    init { holder.addCallback(this) }

    override fun surfaceCreated(holder: SurfaceHolder) {}

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (!fitted) {
            val zoom = 0.92f * min(width / session.width.toFloat(), height / session.height.toFloat())
            view[0] = (width - session.width * zoom) / 2
            view[1] = (height - session.height * zoom) / 2
            view[2] = zoom
            fitted = true
        }
        val surface = holder.surface
        val (px, py, z) = Triple(view[0], view[1], view[2])
        session.post { setWindow(it, surface, width, height); setView(it, px, py, z) }
        session.requestRender()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        // The window must be let go of before this returns, or the GPU keeps drawing into a dead surface.
        kotlinx.coroutines.runBlocking { session.call { setWindow(it, null, 0, 0) } }
    }

    private fun cx(x: Float) = (x - view[0]) / view[2]
    private fun cy(y: Float) = (y - view[1]) / view[2]

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.pointerCount >= 2 && e.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) {
            // shortcut: a stroke the first finger began stays on the canvas when the second lands; cancel it if it bothers users.
            if (stroking) { session.post { strokeEnd(it) }; stroking = false; onChanged() }
            gesture(e)
            return true
        }
        pinch = null
        val tool = toolOf()
        val tilt = e.getAxisValue(MotionEvent.AXIS_TILT)
        val pen = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        fun pressure(p: Float) = if (pen) p else 1f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (tool == PaintTool.BRUSH || tool == PaintTool.ERASER) {
                val (x, y, p, t) = listOf(cx(e.x), cy(e.y), pressure(e.pressure), e.eventTime.toFloat())
                session.post { strokeBegin(it, x, y, p, tilt, t.toLong()) }
                session.requestRender()
                stroking = true
            }
            MotionEvent.ACTION_MOVE -> if (stroking) {
                val n = e.historySize
                val pts = FloatArray((n + 1) * 3)
                val times = LongArray(n + 1)
                for (i in 0 until n) {
                    pts[i * 3] = cx(e.getHistoricalX(i)); pts[i * 3 + 1] = cy(e.getHistoricalY(i)); pts[i * 3 + 2] = pressure(e.getHistoricalPressure(i))
                    times[i] = e.getHistoricalEventTime(i)
                }
                pts[n * 3] = cx(e.x); pts[n * 3 + 1] = cy(e.y); pts[n * 3 + 2] = pressure(e.pressure)
                times[n] = e.eventTime
                session.post { h ->
                    for (i in 0..n) strokeMove(h, pts[i * 3], pts[i * 3 + 1], pts[i * 3 + 2], tilt, times[i])
                }
                session.requestRender()
            }
            MotionEvent.ACTION_UP -> when {
                stroking -> { session.post { strokeEnd(it) }; session.requestRender(); stroking = false; onChanged() }
                tool == PaintTool.FILL -> {
                    val c = colorOf()
                    val argb = (c.a shl 24) or (c.r shl 16) or (c.g shl 8) or c.b
                    val (x, y) = cx(e.x) to cy(e.y)
                    session.post { fill(it, x, y, argb) }
                    session.requestRender()
                    onChanged()
                }
                tool == PaintTool.PICK -> {
                    val (x, y) = cx(e.x) to cy(e.y)
                    session.post { h ->
                        val argb = pick(h, x, y)
                        post { onPicked(Rgba((argb shr 16) and 255, (argb shr 8) and 255, argb and 255)) }
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> if (stroking) { session.post { strokeEnd(it) }; session.requestRender(); stroking = false; onChanged() }
        }
        return true
    }

    private fun gesture(e: MotionEvent) {
        val mx = (e.getX(0) + e.getX(1)) / 2
        val my = (e.getY(0) + e.getY(1)) / 2
        val d = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
        val last = pinch
        if (last != null && e.actionMasked == MotionEvent.ACTION_MOVE) {
            val scale = (d / last[2]).coerceIn(0.5f, 2f)
            val zoom = (view[2] * scale).coerceIn(0.05f, 32f)
            val k = zoom / view[2]
            view[0] = mx - (last[0] - view[0]) * k
            view[1] = my - (last[1] - view[1]) * k
            view[2] = zoom
            val (px, py, z) = Triple(view[0], view[1], view[2])
            session.post { setView(it, px, py, z) }
            session.requestRender()
        }
        pinch = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) null else floatArrayOf(mx, my, d)
    }
}
