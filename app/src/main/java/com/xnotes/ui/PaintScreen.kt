package com.xnotes.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xnotes.R
import com.xnotes.canvas.ResizeMath
import com.xnotes.core.geometry.Pt
import com.xnotes.core.model.Rgba
import com.xnotes.core.model.ShapeItem
import com.xnotes.core.shapes.PathRole
import com.xnotes.core.vector.PathFlattener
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
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

private enum class PaintTool { BRUSH, SMUDGE, ERASER, FILL, PICK, SHAPE, SELECT }

private enum class PaintMenu { TOOL, COLOR, LAYERS }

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

private fun ByteArray.image(): ImageBitmap? = BitmapFactory.decodeByteArray(this, 0, size)?.asImageBitmap()

/** What the canvas draws over the pixels: the shape being dragged, the selection's outline and how far it was moved. */
private class PaintOverlay {
    var viewTick by mutableIntStateOf(0)
    var shape by mutableStateOf<ShapeItem?>(null)
    var shapeTick by mutableIntStateOf(0)
    /** Canvas points, x, y pairs; closed. */
    var outline by mutableStateOf<FloatArray?>(null)
    var selected by mutableStateOf(false)
    var moved by mutableStateOf<Matrix?>(null)
    var movedTick by mutableIntStateOf(0)
}

/** A `.spkp` painting, edited pixel by pixel through the ProCraft engine; saves itself 1.2 s after the last change. */
@Composable
internal fun PaintScreen(editor: Editor, file: ReaderFile, onClose: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("paint_tools", Context.MODE_PRIVATE) }
    var session by remember { mutableStateOf<PaintSession?>(null) }
    var failed by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(PaintTool.BRUSH) }
    var color by remember { mutableStateOf(Rgba(0, 0, 0)) }
    var brush by remember { mutableStateOf(prefs.getString("brush", null) ?: "Round Pen") }
    var brushSize by remember { mutableFloatStateOf(prefs.getFloat("size", 12f)) }
    var opacity by remember { mutableFloatStateOf(prefs.getFloat("opacity", 1f)) }
    var stabilization by remember { mutableFloatStateOf(prefs.getFloat("stabilization", 0f)) }
    var lasso by remember { mutableStateOf(prefs.getBoolean("lasso", false)) }
    var layers by remember { mutableStateOf(emptyList<LayerInfo>()) }
    var thumbs by remember { mutableStateOf(emptyMap<Int, ImageBitmap>()) }
    var selected by remember { mutableIntStateOf(0) }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<PaintMenu?>(null) }
    var edits by remember { mutableIntStateOf(0) }
    val view = remember { floatArrayOf(0f, 0f, 1f) } // panX, panY, zoom
    val overlay = remember { PaintOverlay() }
    val previews = remember { mutableStateMapOf<String, ImageBitmap>() }
    val brushSets = remember {
        PaintNative.brushes().lineSequence().filter { it.isNotEmpty() }.map { it.substringBefore('\t') to it.substringAfter('\t') }
            .groupBy({ it.first }, { it.second }).toList()
    }

    val openKey = remember { Any() }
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

    suspend fun save(s: PaintSession) {
        val saved = s.save { paint ->
            withContext(Dispatchers.IO) {
                // A file removed or no longer granted must not crash the app; the painting stays open and unsaved.
                runCatching {
                    val temp = java.io.File.createTempFile("paint", ".spkp", editor.saveTmpDir)
                    try {
                        temp.outputStream().use { PaintCodec.write(paint, it) }
                        com.xnotes.core.util.copyOver(temp, 64 * 1024) { context.contentResolver.openOutputStream(android.net.Uri.parse(file.uri), "wt") }
                    } finally {
                        temp.delete()
                    }
                }.getOrDefault(false)
            }
        }
        if (saved) editor.invalidateThumb(file.uri)
    }

    LaunchedEffect(session, edits) {
        val s = session ?: return@LaunchedEffect
        refresh(s)
        if (edits == 0) return@LaunchedEffect
        delay(1200)
        save(s)
    }

    LaunchedEffect(session, layers, menu) {
        val s = session ?: return@LaunchedEffect
        if (menu != PaintMenu.LAYERS) return@LaunchedEffect
        thumbs = s.call { h -> layers.associate { it.id to layerThumbnail(h, it.id, 96).image() }.filterValues { it != null }.mapValues { it.value!! } }
    }

    DisposableEffect(session) {
        val s = session
        // Sync leaves a file alone while it is open here, so a pulled copy can't be overwritten by the next save.
        com.xnotes.sync.OpenNotes.set(openKey, file.uri)
        onDispose {
            if (s == null) {
                com.xnotes.sync.OpenNotes.set(openKey, null)
                return@onDispose
            }
            // a move left open would save its lifted pixels as a layer of their own
            if (overlay.moved != null) s.post { transformEnd(it, true) }
            editor.autosaveScope.launch {
                runCatching { save(s) }
                s.close()
                com.xnotes.sync.OpenNotes.set(openKey, null)
            }
        }
    }

    LaunchedEffect(session, tool, color, brush, brushSize, opacity, stabilization) {
        val kind = when (tool) {
            PaintTool.ERASER -> PaintNative.TOOL_ERASER
            PaintTool.SMUDGE -> PaintNative.TOOL_SMUDGE
            else -> PaintNative.TOOL_BRUSH
        }
        session?.post { setTool(it, kind, brush, color.toArgb(), brushSize, opacity, stabilization) }
        prefs.edit().putString("brush", brush).putFloat("size", brushSize).putFloat("opacity", opacity).putFloat("stabilization", stabilization).apply()
    }

    fun op(block: PaintNative.(Long) -> Unit) {
        val s = session ?: return
        scope.launch { s.call(block); s.requestRender(); changed() }
    }

    fun endMove(commit: Boolean) {
        overlay.moved = null
        overlay.outline = null
        overlay.selected = false
        op { transformEnd(it, commit) }
    }

    Column(Modifier.fillMaxSize().background(palette.desk.toComposeColor())) {
        val s = session
        // The painting keeps its bar on top, whatever edge the note toolbar was moved to.
        androidx.compose.runtime.CompositionLocalProvider(LocalToolbarLook provides LocalToolbarLook.current.copy(position = com.xnotes.settings.ToolbarPosition.TOP, floating = false)) {
            ToolbarFrame(
                armed = tool,
                trailing = {
                    val moving = overlay.moved != null
                    ToolbarIcon(XnotesIcons.undo, stringResource(R.string.undo), enabled = canUndo && !moving) { op { undo(it) } }
                    ToolbarIcon(XnotesIcons.redo, stringResource(R.string.redo), enabled = canRedo && !moving) { op { redo(it) } }
                    Box {
                        ToolbarIcon(XnotesIcons.layers, stringResource(R.string.paint_layers), active = menu == PaintMenu.LAYERS) {
                            menu = if (menu == PaintMenu.LAYERS) null else PaintMenu.LAYERS
                        }
                        if (menu == PaintMenu.LAYERS && s != null) LayersMenu(layers, thumbs, selected, onDismiss = { menu = null }, op = ::op)
                    }
                    BarEndGap()
                },
            ) {
                ToolbarIcon(XnotesIcons.close, stringResource(R.string.close), onClick = onClose)
                Label(com.xnotes.core.util.DocumentKind.stripSuffix(file.name), Modifier.widthIn(max = 160.dp))
                Separator()

                @Composable
                fun ToolButton(t: PaintTool, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, popup: (@Composable () -> Unit)?) {
                    val armed = tool == t
                    Box {
                        ToolbarIcon(icon, label, active = armed, glideKey = t, hint = if (armed && popup != null) stringResource(R.string.tip_tap_for_settings) else null) {
                            if (armed && popup != null) {
                                menu = if (menu == PaintMenu.TOOL) null else PaintMenu.TOOL
                            } else {
                                tool = t
                                menu = null
                            }
                        }
                        if (armed && menu == PaintMenu.TOOL && popup != null) popup()
                    }
                }

                val brushMenu = @Composable { title: String ->
                    BrushMenu(
                        title, s, brushSets, brush, color, brushSize, opacity, stabilization, previews,
                        onBrush = { brush = it },
                        onSize = { brushSize = it },
                        onOpacity = { opacity = it },
                        onStabilization = { stabilization = it },
                        onDismiss = { menu = null },
                    )
                }
                val brushLabel = stringResource(R.string.paint_brush)
                val smudgeLabel = stringResource(R.string.paint_smudge)
                val eraserLabel = stringResource(R.string.paint_eraser)
                ToolButton(PaintTool.BRUSH, XnotesIcons.brush, brushLabel) { brushMenu(brushLabel) }
                ToolButton(PaintTool.SMUDGE, XnotesIcons.smudge, smudgeLabel) { brushMenu(smudgeLabel) }
                ToolButton(PaintTool.ERASER, XnotesIcons.eraser, eraserLabel) { brushMenu(eraserLabel) }
                ToolButton(PaintTool.FILL, XnotesIcons.bucket, stringResource(R.string.paint_fill), null)
                ToolButton(PaintTool.PICK, XnotesIcons.eyedropper, stringResource(R.string.paint_pick), null)
                ToolButton(PaintTool.SHAPE, XnotesIcons.shape, stringResource(R.string.tool_shape)) { ShapeConfigPopup(editor) { menu = null } }
                ToolButton(PaintTool.SELECT, if (lasso) XnotesIcons.lasso else XnotesIcons.select, stringResource(R.string.tool_select)) {
                    ToolMenu(stringResource(R.string.tool_select), onDismiss = { menu = null }) {
                        MenuCard(listOf<MenuGroup>({
                            MenuSegmented(listOf(stringResource(R.string.paint_select_rect), stringResource(R.string.paint_select_lasso)), if (lasso) 1 else 0) {
                                lasso = it == 1
                                prefs.edit().putBoolean("lasso", lasso).apply()
                            }
                            Spacer(Modifier.height(10.dp))
                        }))
                    }
                }
                Separator()
                Box {
                    Swatch(color.toComposeColor(), active = menu == PaintMenu.COLOR) { menu = if (menu == PaintMenu.COLOR) null else PaintMenu.COLOR }
                    if (menu == PaintMenu.COLOR) ColorPickerPopup(color, emptyList(), onDismiss = { menu = null }) { color = it }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                failed -> Text(stringResource(R.string.paint_open_failed), color = palette.text.toComposeColor(), modifier = Modifier.align(Alignment.Center))
                s != null -> {
                    AndroidView(
                        factory = { ctx ->
                            PaintSurface(
                                ctx, s, view, overlay,
                                toolOf = { tool },
                                lassoOf = { lasso },
                                colorOf = { color },
                                sizeOf = { brushSize },
                                shapeOf = { editor.hostShapeConfig },
                                snapOf = { editor.snapHeldToShapes },
                                onPicked = { color = it },
                                onChanged = ::changed,
                            )
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    OverlayCanvas(overlay, view, palette.accent.toComposeColor())
                }
            }
            if (overlay.selected || overlay.moved != null) Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).floatingBar().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (overlay.moved != null) {
                    ToolbarIcon(XnotesIcons.close, stringResource(R.string.cancel)) { endMove(false) }
                    ToolbarIcon(XnotesIcons.check, stringResource(R.string.apply)) { endMove(true) }
                } else {
                    ToolbarIcon(XnotesIcons.pan, stringResource(R.string.paint_transform)) {
                        val sess = s ?: return@ToolbarIcon
                        scope.launch { if (sess.call { transformBegin(it) }) { overlay.moved = Matrix(); sess.requestRender() } }
                    }
                    ToolbarIcon(XnotesIcons.trash, stringResource(R.string.clear)) { op { clearSelected(it) } }
                    ToolbarIcon(XnotesIcons.deselectAll, stringResource(R.string.paint_deselect)) {
                        overlay.selected = false
                        overlay.outline = null
                        s?.post { deselect(it) }
                        s?.requestRender()
                    }
                }
            }
        }
    }
}

@Composable
private fun BrushMenu(
    title: String,
    session: PaintSession?,
    sets: List<Pair<String, List<String>>>,
    brush: String,
    color: Rgba,
    size: Float,
    opacity: Float,
    stabilization: Float,
    previews: MutableMap<String, ImageBitmap>,
    onBrush: (String) -> Unit,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onStabilization: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    var set by remember { mutableStateOf(sets.firstOrNull { brush in it.second }?.first ?: sets.firstOrNull()?.first.orEmpty()) }
    ToolMenu("$title - $brush", onDismiss = onDismiss, width = 320.dp) {
        var current by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(session, brush, color) {
            current = session?.call { brushPreview(it, brush, color.toArgb(), 600, 112) }?.image()
        }
        BrushPreviewBox(current, Modifier.fillMaxWidth().height(56.dp))
        MenuCard(listOf<MenuGroup>({
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 10.dp, top = 10.dp, end = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((name, _) in sets) ModeChip(name, name == set) { set = name }
            }
            // shortcut: tile previews are rendered on first view and kept for the session; persist them if opening a set feels slow.
            FlowRow(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = 3) {
                val ink = palette.text.toArgb()
                for (name in sets.firstOrNull { it.first == set }?.second.orEmpty()) {
                    LaunchedEffect(session, name) {
                        if (name !in previews) session?.call { brushPreview(it, name, ink, 280, 84) }?.image()?.let { previews[name] = it }
                    }
                    val on = name == brush
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.small)
                            .background(if (on) palette.selectionBackground.toComposeColor() else Color.Transparent)
                            .then(if (on) Modifier.border(1.5.dp, palette.accent.toComposeColor(), MaterialTheme.shapes.small) else Modifier)
                            .clickable { onBrush(name) }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BrushPreviewBox(previews[name], Modifier.fillMaxWidth().height(28.dp), framed = false)
                        Text(
                            name,
                            color = (if (on) palette.selectionForeground else palette.textDim).toComposeColor(),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }))
        MenuCard(listOf<MenuGroup>(
            { MenuSlider(stringResource(R.string.paint_size), size, 1f..400f) { onSize(it) } },
            { MenuSlider(stringResource(R.string.paint_opacity), opacity * 100f, 1f..100f) { onOpacity(it / 100f) } },
            { MenuSlider(stringResource(R.string.caption_stabilization), stabilization * 100f, 0f..100f) { onStabilization(it / 100f) } },
        ))
    }
}

@Composable
private fun BrushPreviewBox(image: ImageBitmap?, modifier: Modifier, framed: Boolean = true) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.small
    Box(
        modifier
            .then(if (framed) Modifier.clip(shape).background(Color.White).border(1.dp, palette.border.toComposeColor(), shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) Image(image, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun LayersMenu(
    layers: List<LayerInfo>,
    thumbs: Map<Int, ImageBitmap>,
    selected: Int,
    onDismiss: () -> Unit,
    op: (PaintNative.(Long) -> Unit) -> Unit,
) {
    val newName = stringResource(R.string.paint_layer_n, layers.size)
    var renaming by remember { mutableStateOf<LayerInfo?>(null) }
    ToolMenu(
        stringResource(R.string.paint_layers),
        onDismiss = onDismiss,
        width = 320.dp,
        action = { ToolbarIcon(XnotesIcons.plus, stringResource(R.string.paint_add_layer)) { op { addLayer(it, newName) } } },
    ) {
        val top = layers.asReversed()
        MenuCard(top.mapIndexed<LayerInfo, MenuGroup> { i, l ->
            {
                LayerRow(
                    l,
                    thumbs[l.id],
                    selected = l.id == selected,
                    canMergeDown = i < top.size - 1,
                    canDelete = layers.size > 1,
                    onRename = { renaming = l },
                    op = op,
                )
            }
        })
    }
    renaming?.let { l ->
        RenameDialog(
            initial = l.name,
            title = stringResource(R.string.paint_rename_layer),
            onConfirm = { name -> renaming = null; op { renameLayer(it, l.id, name) } },
            onDismiss = { renaming = null },
        )
    }
}

@Composable
private fun LayerRow(
    l: LayerInfo,
    thumb: ImageBitmap?,
    selected: Boolean,
    canMergeDown: Boolean,
    canDelete: Boolean,
    onRename: () -> Unit,
    op: (PaintNative.(Long) -> Unit) -> Unit,
) {
    val palette = LocalPalette.current
    var opacity by remember(l.opacity) { mutableFloatStateOf(l.opacity) }
    Column(Modifier.background(if (selected) palette.selectionBackground.toComposeColor() else Color.Transparent)) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).clickable { op { selectLayer(it, l.id) } }.padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val shape = MaterialTheme.shapes.extraSmall
            Box(Modifier.size(40.dp).clip(shape).background(Color.White).border(1.dp, palette.border.toComposeColor(), shape)) {
                if (thumb != null) Image(thumb, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(
                    l.name,
                    color = (if (selected) palette.selectionForeground else palette.text).toComposeColor(),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val tags = listOfNotNull(
                    l.blend.takeIf { it != "normal" }?.replaceFirstChar { it.uppercase() },
                    stringResource(R.string.paint_alpha_lock).takeIf { l.alphaLock },
                    stringResource(R.string.paint_clipping).takeIf { l.clipped },
                )
                if (tags.isNotEmpty()) Text(tags.joinToString(", "), color = palette.textDim.toComposeColor(), fontSize = 11.sp, maxLines = 1)
            }
            ToolbarIcon(if (l.visible) XnotesIcons.eye else XnotesIcons.eyeOff, stringResource(R.string.paint_visible)) { op { setLayerVisible(it, l.id, !l.visible) } }
            LayerActions(l, canMergeDown, canDelete, onRename, op)
        }
        if (selected) MenuSlider(stringResource(R.string.paint_opacity), opacity * 100f, 0f..100f, child = true, onChangeFinished = { op { setLayerOpacity(it, l.id, opacity) } }) { opacity = it / 100f }
    }
}

@Composable
private fun LayerActions(l: LayerInfo, canMergeDown: Boolean, canDelete: Boolean, onRename: () -> Unit, op: (PaintNative.(Long) -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var blends by remember { mutableStateOf(false) }
    Box {
        ToolbarIcon(XnotesIcons.more, stringResource(R.string.more)) { open = true; blends = false }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun act(block: PaintNative.(Long) -> Unit) { open = false; op(block) }
            if (blends) {
                MenuBack(stringResource(R.string.paint_blend)) { blends = false }
                MenuDivider()
                for (b in BLENDS) ChoiceMenuItem(selected = b == l.blend, onClick = { act { setLayerBlend(it, l.id, b) } }) { fg ->
                    Text(b.replaceFirstChar { it.uppercase() }, color = fg)
                }
            } else {
                MenuItem(stringResource(R.string.rename), XnotesIcons.rename) { open = false; onRename() }
                MenuItem(stringResource(R.string.duplicate), XnotesIcons.duplicate) { act { duplicateLayer(it, l.id) } }
                MenuItem(stringResource(R.string.paint_merge_down), XnotesIcons.arrowDown, enabled = canMergeDown) { act { mergeDown(it, l.id) } }
                MenuItem(stringResource(R.string.paint_clear_layer), XnotesIcons.eraser) { act { clearLayer(it, l.id) } }
                MenuDivider()
                MenuItem(stringResource(R.string.paint_flip_h), XnotesIcons.flipHorizontal) { act { flipLayer(it, l.id, true) } }
                MenuItem(stringResource(R.string.paint_flip_v), XnotesIcons.flipVertical) { act { flipLayer(it, l.id, false) } }
                MenuDivider()
                MenuItem(stringResource(R.string.paint_blend), XnotesIcons.contrast, more = true) { blends = true }
                MenuItem(stringResource(R.string.paint_alpha_lock), if (l.alphaLock) XnotesIcons.check else XnotesIcons.lock) { act { setLayerAlphaLock(it, l.id, !l.alphaLock) } }
                MenuItem(stringResource(R.string.paint_clipping), if (l.clipped) XnotesIcons.check else XnotesIcons.link) { act { setLayerClipped(it, l.id, !l.clipped) } }
                MenuDivider()
                MenuItem(stringResource(R.string.paint_move_up), XnotesIcons.arrowUp) { act { moveLayer(it, l.id, 1) } }
                MenuItem(stringResource(R.string.paint_move_down), XnotesIcons.arrowDown) { act { moveLayer(it, l.id, -1) } }
                if (canDelete) {
                    MenuDivider()
                    MenuItem(stringResource(R.string.delete), XnotesIcons.trash, danger = true) { act { deleteLayer(it, l.id) } }
                }
            }
        }
    }
}

/** The shape being dragged and the selection's marching outline, in screen space over the canvas. */
@Composable
private fun OverlayCanvas(overlay: PaintOverlay, view: FloatArray, accent: Color) {
    Canvas(Modifier.fillMaxSize()) {
        overlay.viewTick; overlay.shapeTick; overlay.movedTick
        val (px, py, z) = Triple(view[0], view[1], view[2])
        fun screen(x: Double, y: Double) = Offset((x * z + px).toFloat(), (y * z + py).toFloat())
        overlay.shape?.let { shape ->
            for (p in shape.paths()) for (c in p.contours) {
                val pts = PathFlattener.flatten(c, 0.5 / z)
                val path = Path()
                pts.forEachIndexed { i, pt -> screen(pt.x, pt.y).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
                if (c.closed) path.close()
                drawPath(path, accent, style = Stroke(2.dp.toPx()))
            }
        }
        val outline = overlay.outline ?: return@Canvas
        val pts = outline.copyOf()
        overlay.moved?.mapPoints(pts)
        val path = Path()
        for (i in pts.indices step 2) screen(pts[i].toDouble(), pts[i + 1].toDouble()).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) }
        path.close()
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        drawPath(path, Color.White, style = Stroke(2.dp.toPx()))
        drawPath(path, Color.Black, style = Stroke(1.dp.toPx(), pathEffect = dash))
    }
}

/** The canvas: one finger or the pen uses the current tool, two fingers pan and zoom (or turn what is being moved). */
private class PaintSurface(
    context: Context,
    private val session: PaintSession,
    private val view: FloatArray,
    private val overlay: PaintOverlay,
    private val toolOf: () -> PaintTool,
    private val lassoOf: () -> Boolean,
    private val colorOf: () -> Rgba,
    private val sizeOf: () -> Float,
    private val shapeOf: () -> com.xnotes.core.tools.ShapeConfig,
    private val snapOf: () -> Boolean,
    private val onPicked: (Rgba) -> Unit,
    private val onChanged: () -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {
    private var fitted = false
    private var stroking = false
    private var pinch: FloatArray? = null // last x0, y0, x1, y1
    private var anchor = Pt.ZERO
    private var drag: FloatArray? = null // last x, y of a one finger move
    private val draft = ArrayList<Float>()
    private val slop = 4 * resources.displayMetrics.density
    private var dwellAt = floatArrayOf(0f, 0f)
    private val dwell = Runnable {
        if (stroking && snapOf()) {
            session.post { snapStroke(it) }
            session.requestRender()
        }
    }

    init { holder.addCallback(this) }

    override fun surfaceCreated(holder: SurfaceHolder) {}

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (!fitted) {
            val zoom = 0.92f * min(width / session.width.toFloat(), height / session.height.toFloat())
            view[0] = (width - session.width * zoom) / 2
            view[1] = (height - session.height * zoom) / 2
            view[2] = zoom
            fitted = true
            overlay.viewTick++
        }
        val surface = holder.surface
        val (px, py, z) = Triple(view[0], view[1], view[2])
        session.post { setWindow(it, surface, width, height); setView(it, px, py, z) }
        session.requestRender()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        removeCallbacks(dwell)
        // The window must be let go of before this returns, or the GPU keeps drawing into a dead surface.
        kotlinx.coroutines.runBlocking { session.call { setWindow(it, null, 0, 0) } }
    }

    private fun cx(x: Float) = (x - view[0]) / view[2]
    private fun cy(y: Float) = (y - view[1]) / view[2]

    private fun endStroke() {
        removeCallbacks(dwell)
        session.post { strokeEnd(it) }
        session.requestRender()
        stroking = false
        onChanged()
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val moved = overlay.moved
        if (moved != null) return move(e, moved)
        if (e.pointerCount >= 2 && e.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) {
            // shortcut: a stroke the first finger began stays on the canvas when the second lands; cancel it if it bothers users.
            if (stroking) endStroke()
            overlay.shape = null
            draft.clear()
            gesture(e)
            return true
        }
        pinch = null
        val pen = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        when (toolOf()) {
            PaintTool.BRUSH, PaintTool.SMUDGE, PaintTool.ERASER -> paint(e, pen)
            PaintTool.SHAPE -> shape(e)
            PaintTool.SELECT -> select(e)
            PaintTool.FILL -> if (e.actionMasked == MotionEvent.ACTION_UP) {
                val argb = colorOf().toArgb()
                val (x, y) = cx(e.x) to cy(e.y)
                session.post { fill(it, x, y, argb) }
                session.requestRender()
                onChanged()
            }
            PaintTool.PICK -> if (e.actionMasked == MotionEvent.ACTION_UP) {
                val (x, y) = cx(e.x) to cy(e.y)
                session.post { h ->
                    val argb = pick(h, x, y)
                    post { onPicked(Rgba((argb shr 16) and 255, (argb shr 8) and 255, argb and 255)) }
                }
            }
        }
        return true
    }

    private fun paint(e: MotionEvent, pen: Boolean) {
        val tilt = e.getAxisValue(MotionEvent.AXIS_TILT)
        fun pressure(p: Float) = if (pen) p else 1f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val (x, y, p) = Triple(cx(e.x), cy(e.y), pressure(e.pressure))
                val time = e.eventTime
                session.post { strokeBegin(it, x, y, p, tilt, time) }
                session.requestRender()
                stroking = true
                dwellAt = floatArrayOf(e.x, e.y)
                postDelayed(dwell, SNAP_DWELL_MS)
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
                if (hypot(e.x - dwellAt[0], e.y - dwellAt[1]) > slop) {
                    dwellAt = floatArrayOf(e.x, e.y)
                    removeCallbacks(dwell)
                    postDelayed(dwell, SNAP_DWELL_MS)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (stroking) endStroke()
        }
    }

    // shortcut: dashed, neon and corner-placed (free polygon) shapes draw as plain dragged outlines in a painting.
    private fun shape(e: MotionEvent) {
        val at = Pt(cx(e.x).toDouble(), cy(e.y).toDouble())
        val cfg = shapeOf()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                anchor = at
                overlay.shape = cfg.startShape(at, colorOf(), sizeOf().toDouble())
            }
            MotionEvent.ACTION_MOVE -> overlay.shape?.let { s ->
                val (start, end) = ResizeMath.drawnFrame(s, anchor, at, cfg.perfect, cfg.fromCentre)
                s.start = start
                s.end = end
                cfg.followDrag(s)
                overlay.shapeTick++
            }
            MotionEvent.ACTION_UP -> {
                val s = overlay.shape ?: return
                overlay.shape = null
                if (s.start.distanceTo(s.end) * view[2] < slop) return
                val outline = colorOf().toArgb()
                val fills = ArrayList<Pair<FloatArray, Int>>()
                val strokes = ArrayList<FloatArray>()
                for (p in s.paths()) for (c in p.contours) {
                    val pts = PathFlattener.flatten(c, 0.5).let { if (c.closed && it.size > 2) it + it.first() else it }
                    val xy = FloatArray(pts.size * 2) { i -> (if (i % 2 == 0) pts[i / 2].x else pts[i / 2].y).toFloat() }
                    val fill = if (p.role == PathRole.HEAD_FILLED) outline else s.fillRgba?.toArgb()
                    if (p.role.fills && fill != null && c.closed) fills += xy to fill
                    if (p.role.strokes) strokes += xy
                }
                session.post { h ->
                    for ((xy, argb) in fills) fillPolygon(h, xy, argb)
                    for (xy in strokes) strokePath(h, xy)
                }
                session.requestRender()
                onChanged()
            }
            MotionEvent.ACTION_CANCEL -> overlay.shape = null
        }
    }

    private fun select(e: MotionEvent) {
        val (x, y) = cx(e.x) to cy(e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                draft.clear()
                draft += x; draft += y
                anchor = Pt(x.toDouble(), y.toDouble())
            }
            MotionEvent.ACTION_MOVE -> {
                if (lassoOf()) {
                    draft += x; draft += y
                    overlay.outline = draft.toFloatArray()
                } else {
                    val (ax, ay) = anchor.x.toFloat() to anchor.y.toFloat()
                    overlay.outline = floatArrayOf(ax, ay, x, ay, x, y, ax, y)
                }
            }
            MotionEvent.ACTION_UP -> {
                val outline = overlay.outline
                val tap = !lassoOf() && hypot(x - anchor.x.toFloat(), y - anchor.y.toFloat()) * view[2] < slop
                if (outline == null || outline.size < 6 || tap) {
                    overlay.outline = null
                    overlay.selected = false
                    session.post { deselect(it) }
                } else {
                    overlay.selected = true
                    if (lassoOf()) {
                        session.post { selectPolygon(it, outline) }
                    } else {
                        session.post { selectRect(it, outline[0], outline[1], outline[4], outline[5]) }
                    }
                }
                draft.clear()
                session.requestRender()
            }
        }
    }

    /** One finger drags what is being moved, two scale and turn it about where they are. */
    private fun move(e: MotionEvent, m: Matrix): Boolean {
        val delta = Matrix()
        if (e.pointerCount >= 2) {
            drag = null
            val now = floatArrayOf(cx(e.getX(0)), cy(e.getY(0)), cx(e.getX(1)), cy(e.getY(1)))
            val last = pinch
            if (last != null && e.actionMasked == MotionEvent.ACTION_MOVE) {
                val (lmx, lmy) = (last[0] + last[2]) / 2 to (last[1] + last[3]) / 2
                val (mx, my) = (now[0] + now[2]) / 2 to (now[1] + now[3]) / 2
                val scale = hypot(now[2] - now[0], now[3] - now[1]) / hypot(last[2] - last[0], last[3] - last[1]).coerceAtLeast(1e-3f)
                val turn = atan2(now[3] - now[1], now[2] - now[0]) - atan2(last[3] - last[1], last[2] - last[0])
                delta.postTranslate(-lmx, -lmy)
                delta.postScale(scale, scale)
                delta.postRotate(Math.toDegrees(turn.toDouble()).toFloat())
                delta.postTranslate(mx, my)
            }
            pinch = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) null else now
        } else {
            pinch = null
            val now = floatArrayOf(cx(e.x), cy(e.y))
            val last = drag
            if (last != null && e.actionMasked == MotionEvent.ACTION_MOVE) delta.postTranslate(now[0] - last[0], now[1] - last[1])
            drag = if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) null else now
        }
        if (!delta.isIdentity) {
            m.postConcat(delta)
            val values = FloatArray(9).also { m.getValues(it) }
            session.post { transformSet(it, values) }
            session.requestRender()
            overlay.movedTick++
        }
        return true
    }

    private fun gesture(e: MotionEvent) {
        val mx = (e.getX(0) + e.getX(1)) / 2
        val my = (e.getY(0) + e.getY(1)) / 2
        val d = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
        val last = pinch
        if (last != null && e.actionMasked == MotionEvent.ACTION_MOVE) {
            val lmx = (last[0] + last[2]) / 2
            val lmy = (last[1] + last[3]) / 2
            val ld = hypot(last[0] - last[2], last[1] - last[3])
            val scale = (d / ld.coerceAtLeast(1f)).coerceIn(0.5f, 2f)
            val zoom = (view[2] * scale).coerceIn(0.05f, 32f)
            val k = zoom / view[2]
            view[0] = mx - (lmx - view[0]) * k
            view[1] = my - (lmy - view[1]) * k
            view[2] = zoom
            val (px, py, z) = Triple(view[0], view[1], view[2])
            session.post { setView(it, px, py, z) }
            session.requestRender()
            overlay.viewTick++
        }
        pinch = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) null else floatArrayOf(e.getX(0), e.getY(0), e.getX(1), e.getY(1))
    }

    private companion object {
        /** As long as a note's held stroke waits before it snaps to a shape. */
        const val SNAP_DWELL_MS = 500L
    }
}
