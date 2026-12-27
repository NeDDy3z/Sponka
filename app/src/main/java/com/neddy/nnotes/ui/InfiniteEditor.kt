package com.neddy.nnotes.ui

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.neddy.nnotes.R
import com.neddy.nnotes.canvas.InteractionController
import com.neddy.nnotes.canvas.ItemClipboard
import com.neddy.nnotes.canvas.isBehindHighlighter
import com.neddy.nnotes.core.history.layerFor
import com.neddy.nnotes.core.model.byLook
import com.neddy.nnotes.core.model.composite
import com.neddy.nnotes.core.model.layerless
import com.neddy.nnotes.core.history.withLayer
import com.neddy.nnotes.core.fill.ColorDrop
import com.neddy.nnotes.core.fill.DropAction
import com.neddy.nnotes.core.fill.FillGrid
import com.neddy.nnotes.core.geometry.Affine
import com.neddy.nnotes.core.geometry.Pt
import com.neddy.nnotes.core.geometry.Rect
import com.neddy.nnotes.core.history.BoxBase
import com.neddy.nnotes.core.history.BoxEdit
import com.neddy.nnotes.core.history.Command
import com.neddy.nnotes.core.history.CompositeCommand
import com.neddy.nnotes.core.history.EditLabel
import com.neddy.nnotes.core.history.FlowSplice
import com.neddy.nnotes.core.history.History
import com.neddy.nnotes.core.history.LockItems
import com.neddy.nnotes.core.history.RebaseBox
import com.neddy.nnotes.core.history.RefillShapes
import com.neddy.nnotes.core.history.RestyleItems
import com.neddy.nnotes.core.infinite.AddCanvasItem
import com.neddy.nnotes.core.infinite.AddCanvasItems
import com.neddy.nnotes.core.infinite.CanvasBackground
import com.neddy.nnotes.core.infinite.CanvasSelection
import com.neddy.nnotes.core.infinite.CanvasViewport
import com.neddy.nnotes.core.infinite.EraseCanvasItems
import com.neddy.nnotes.core.infinite.InsertCanvasItem
import com.neddy.nnotes.core.infinite.MeshPart
import com.neddy.nnotes.core.infinite.MeshedItem
import com.neddy.nnotes.core.infinite.Minimap
import com.neddy.nnotes.core.infinite.OnCanvas
import com.neddy.nnotes.core.infinite.OverlayTessellator
import com.neddy.nnotes.core.infinite.ReplaceCanvasItems
import com.neddy.nnotes.core.infinite.StrokeTessellator
import com.neddy.nnotes.core.infinite.EraseSession
import com.neddy.nnotes.core.infinite.InfiniteDocument
import com.neddy.nnotes.core.infinite.GlowSpec
import com.neddy.nnotes.core.infinite.InkPass
import com.neddy.nnotes.core.infinite.ItemMesher
import com.neddy.nnotes.core.infinite.Waypoint
import com.neddy.nnotes.core.model.shownOn
import com.neddy.nnotes.core.model.CanvasItem
import com.neddy.nnotes.core.model.DrawStyle
import com.neddy.nnotes.core.model.FunctionSpec
import com.neddy.nnotes.core.model.ImageData
import com.neddy.nnotes.core.model.ImageItem
import com.neddy.nnotes.core.model.PageLayers
import com.neddy.nnotes.core.model.forExport
import com.neddy.nnotes.core.model.deepCopyAll
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.model.Labelled
import com.neddy.nnotes.core.model.ShapeItem
import com.neddy.nnotes.core.model.ShapeLabel
import com.neddy.nnotes.core.model.Stroke
import com.neddy.nnotes.core.model.TapeItem
import com.neddy.nnotes.core.model.TextItem
import com.neddy.nnotes.core.model.TextStyle
import com.neddy.nnotes.core.pal.FontFace
import com.neddy.nnotes.core.pal.Renderer
import com.neddy.nnotes.core.pal.TextMeasurer
import com.neddy.nnotes.core.text.Paragraph
import com.neddy.nnotes.core.tools.InkPalette
import com.neddy.nnotes.core.tools.ShapeConfig
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolConfig
import com.neddy.nnotes.core.tools.ToolDefaults
import com.neddy.nnotes.core.vector.VectorMesher
import com.neddy.nnotes.gl.CanvasScene
import com.neddy.nnotes.gl.InfiniteCanvasView
import com.neddy.nnotes.ui.theme.Palette

/**
 * The infinite canvas's orchestrator, mirroring [Editor]'s role for the paged notebook: it owns the
 * document, the view, the history stack and the gesture layer, and exposes the Compose-observable
 * state the chrome reads.
 *
 * It is a sibling of [Editor], not a mode inside it. [Editor] is already the largest file in the
 * project and every file operation would have grown a document-type branch. It also deliberately
 * creates no temp directories of its own at construction: [Editor]'s constructor purges the shared
 * ones, so a second object doing the same would delete the open note's live files.
 */
@Stable
/** How near ink a finger tap during playback may land to play from it, in dp. */
private const val INK_TAP_DP = 8.0

class InfiniteEditor(context: Context, private val textMeasurer: com.neddy.nnotes.platform.AndroidTextMeasurer = com.neddy.nnotes.platform.AndroidTextMeasurer()) : ToolPopupHost, SelectionMenuHost, LongPressMenuHost, TextEditHost, ToastHost, ColorDropHost, AudioHost, CropHost, ZoomPillHost {

    private val appContext = context.applicationContext

    // Where the minimap was left is kept on this device only, for every canvas, as the pencilcase's place is.
    private val minimapStore = appContext.getSharedPreferences("minimap", Context.MODE_PRIVATE)

    var document: InfiniteDocument = InfiniteDocument()
        private set

    val history = History()

    val view = InfiniteCanvasView(appContext)

    /** The front buffer wet ink goes into, above [view] and transparent whenever no pen is down. */
    val pad = com.neddy.nnotes.gl.GlWetPad(appContext)

    /**
     * The two surfaces, in order. They are siblings rather than one view because the canvas needs a
     * multisampled config and the front buffer cannot have one.
     */
    val surfaces = android.widget.FrameLayout(appContext).apply {
        addView(view, android.widget.FrameLayout.LayoutParams(-1, -1))
        addView(pad, android.widget.FrameLayout.LayoutParams(-1, -1))
    }

    val viewport: CanvasViewport get() = view.viewport

    val interaction = InfiniteInteraction(
        viewport = view.viewport,
        requestRender = { view.publish() },
        onViewChanged = { onViewChanged() },
        onPinchEngaged = { zoomPillShown++ },
        setInteractive = { active, linger -> view.setInteractive(active, linger) },
        configFor = { configFor(it) },
        onWetStroke = { publishWetStroke(it) },
        onCommitStroke = { commitStroke(it) },
        onScribbleErase = { stroke, taken -> commitScribbleErase(stroke, taken) },
        onEraseBegin = { EraseSession(document) },
        onEraseEnd = { commitErase(it) },
        onEraseLifted = { maybeSwitchBackAfterErase() },
        onEraserCursor = { at, radius -> view.setEraserCursor(at, radius) },
        onPendingShape = { publishPendingShape(it) },
        onCommitShape = { item, key -> commitItem(item, key) },
        shapeConfig = { shapeConfig },
        inkColor = { inkColor },
        detectShapes = { detectShapes },
        selection = { selection },
        itemsIn = { rect -> document.itemsIn(rect).filter(document.layers::editable) },
        shownIn = { rect -> document.itemsIn(rect).shownOn(document.layers) },
        onOpenLayer = { document.layers.open(it) },
        onActiveLayer = { it.layerless || it.layer == document.layers.active },
        layerBlocked = { layerBlocked(it) },
        onSelectionChanged = { publishOverlay() },
        onCommitSelection = { commitSelection(it) },
        onLiftSelection = { items, at -> scene.setLift(items, at) },
        devicePxPerDp = { devicePxPerDp },
        onMinimapPress = { vx, vy -> minimapVisible && minimapTouchable && minimapPanel().contains(Pt(vx, vy)) },
        onMinimapTap = { vx, vy -> minimapTap(vx, vy) },
        onMinimapDrag = { dx, dy, done -> dragMinimap(dx, dy, done) },
        onContextMenu = { vp, content, locked -> contextMenu = ContextMenuTarget(vp.x, vp.y, content, locked) },
        hasPasteContent = { hasClipboardItems || clipboardHasImage },
        onToolChanged = { adoptTool(it) },
        onDoubleTap = { vp, toolType, selectedBefore -> onDoubleTap(vp, toolType, selectedBefore) },
        isEditingText = { editingText },
        onTextBoxTap = { tapTextBox(it) },
        onTextBoxDrag = { from, to -> dragTextBox(from, to) },
        onInsertSpace = { from, to -> insertSpace(from, to) },
        onTextBoxEdit = { editSelectedTextBox() },
        onCommitText = { commitText() },
        onAudioTap = { tapAudio(it) },
        onPeelTape = { peelTape(it) },
        onUserMovedView = { AudioPlayback.userMoved(this) },
        onAngleReadout = { angleReadout = it },
    )

    private val devicePxPerDp = appContext.resources.displayMetrics.density.toDouble()
    private val imageCodec = com.neddy.nnotes.platform.AndroidImageCodec()

    /** Per-tool style, with the toolbar's active ink colour folded in at draw time. */
    private val toolConfigs = HashMap<Tool, ToolConfig>()

    /** The armed tool, mirrored into Compose so the toolbar can show which one it is. */
    var tool by mutableStateOf(Tool.PEN)
        private set

    /** The pen and selection kinds last armed, shown on their merged toolbar buttons. */
    var lastPen by mutableStateOf(Tool.PEN)
    var lastSelection by mutableStateOf(Tool.SELECT)

    /** The active ink colour, used by any tool without a colour override of its own. */
    var inkColor by mutableStateOf(InkPalette.DEFAULT)
        private set

    /** The shape tool's style. */
    var shapeConfig by mutableStateOf(ShapeConfig())
        private set

    /** Whether a held freehand stroke may snap to the shape it looks like. */
    private var detectShapes = false

    /** The angle of a line end or rotation being dragged, or null when none is. */
    var angleReadout by mutableStateOf<AngleReadout?>(null)
        private set

    /** Live zoom, mirrored into Compose so a readout can follow a pinch frame by frame. */
    override var zoomPercent by mutableStateOf(100)
        private set

    /** Zoom lock: pinch and the zoom buttons stop changing the zoom, as in the paged editor. */
    override var zoomLocked by mutableStateOf(false)
        private set

    override var zoomPillShown by mutableStateOf(0)
        private set

    var title by mutableStateOf("Untitled")
        private set

    /** Follows a rename of this canvas's file. */
    fun renamed(path: String, name: String) {
        document.path = path
        document.displayName = name
        title = document.title
    }

    var canUndo by mutableStateOf(false)
        private set

    var canRedo by mutableStateOf(false)
        private set

    /** Set when the GL surface refuses to come up, so the host can say so instead of showing black. */
    var renderFailure by mutableStateOf<String?>(null)
        private set

    /** Set while some items are left undrawn because the device could not spare the memory. */
    var outOfMemory by mutableStateOf(false)
        private set

    /** Fired after any edit that makes the document dirty, so the host can schedule an autosave. */
    var onContentChanged: (() -> Unit)? = null

    /** Whether the minimap is shown. */
    var minimapVisible by mutableStateOf(true)
        private set

    /** Fired when the user turned the minimap on or off, so the host can remember it for every canvas. */
    var onMinimapToggled: ((Boolean) -> Unit)? = null

    fun toggleMinimap() {
        showMinimap(!minimapVisible)
        onMinimapToggled?.invoke(minimapVisible)
    }

    /** Show or hide the minimap without reporting it back; the host's saved choice arrives this way. */
    fun showMinimap(visible: Boolean) {
        minimapVisible = visible
        view.minimapVisible = visible
    }

    /** The minimap's size factor and whether a touch on it navigates or moves it, rather than reaching the canvas. */
    var minimapScale by mutableStateOf(1.0)
        private set
    var minimapTouchable by mutableStateOf(true)
        private set

    /** Fired when the user changed the minimap's size or touch, so the host can remember it for every canvas. */
    var onMinimapStyled: ((Double, Boolean) -> Unit)? = null

    fun styleMinimap(scale: Double, touchable: Boolean) {
        showMinimapStyle(scale, touchable)
        onMinimapStyled?.invoke(scale, touchable)
    }

    fun showMinimapStyle(scale: Double, touchable: Boolean) {
        minimapScale = scale
        minimapTouchable = touchable
        view.minimapScale = scale
    }

    /** Where a carried minimap would land, in view pixels, while it is being dragged. */
    var minimapLanding by mutableStateOf<Rect?>(null)
        private set

    /**
     * Disappearing ink: strokes are held on screen and melt away instead of joining the document.
     * The same hold and fade the paged canvas uses, so the wand behaves alike on either surface.
     */
    var wandEnabled by mutableStateOf(false)
        private set

    fun toggleWand() {
        wandEnabled = !wandEnabled
        interaction.wandEnabled = wandEnabled
        if (!wandEnabled) clearFading()
    }

    /** Saved views, mirrored into Compose so the chrome can list them. */
    var waypoints by mutableStateOf<List<Waypoint>>(emptyList())
        private set

    /** Whether the debug HUD is up; the Show debug menu gesture toggles it, as on the paged canvas. */
    var debugVisible by mutableStateOf(false)
        private set

    fun toggleDebug() {
        debugVisible = !debugVisible
        view.publish()
    }

    /** What is selected, and the arithmetic of moving, scaling and rotating it. */
    var selection = CanvasSelection(document)
        private set

    /** True while anything is selected, so the chrome can offer the actions that need one. */
    var hasSelection by mutableStateOf(false)
        private set

    override var toastText by mutableStateOf<String?>(null)
        private set
    override var toastToken by mutableStateOf(0)
        private set

    /** Flash a brief themed pill at the bottom of the canvas (delete/copy/cut/paste feedback). */
    fun showToast(text: String) {
        toastText = text
        toastToken++
    }

    /** Set while cut composes copy+delete internally, so only the "Cut" pill shows. */
    private var suppressToast = false

    /** The GL-side mirror of the document. Fed by [modelListener]; never reads the model itself. */
    private val scene = CanvasScene()

    /** One low-priority thread decoding images, so a big photo never stalls a frame. */
    private val decodeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "nnotes-canvas-decode").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    /** Where inserted images are written; supplied by the host so both editors share one dir. */
    var imageDir: java.io.File? = null

    /**
     * Keeps the renderer in step with the model. Every mutation goes through [InfiniteDocument],
     * including the ones history performs, so undo and redo repaint through exactly this path with
     * nothing extra to remember.
     */
    private val modelListener = object : InfiniteDocument.Listener {
        override fun onItemAdded(item: CanvasItem) {
            itemsRevision++
            pushItem(item)
        }

        override fun onItemRemoved(item: CanvasItem) {
            itemsRevision++
            // Drop any mesh job still running for it, so its result cannot file the record again.
            if (item is ImageItem) vectorMeshGen.remove(item)
            scene.remove(item)
            if (item === AudioPlayback.session?.item) AudioPlayback.closeIfGone(this@InfiniteEditor)
        }

        override fun onOrderChanged() {
            // Once per structural edit rather than once per item, so an eraser drag that cuts a
            // dozen strokes publishes one ordering instead of a dozen.
            scene.setOrder(document.items)
            view.publish()
        }

        override fun onItemChanged(item: CanvasItem) {
            pushItem(item)
            view.publish()
        }

        override fun onReset() {
            itemsRevision++
            rebuildScene()
            view.publish()
            AudioPlayback.closeIfGone(this@InfiniteEditor)
        }
    }

    init {
        view.input = { interaction.onTouch(it) }
        view.genericMotion = { interaction.onGenericMotion(it) }
        view.hover = { interaction.onHover(it) }
        view.afterLayout = { applyInitialView() }
        view.onContextReady = { renderFailure = view.failure }
        pad.onSurfaceLost = { endFrontInk(); settleHeld() }
        view.minimapVisible = minimapVisible
        view.minimapAt = minimapStore.let { Pt(it.getFloat("rx", 1f).toDouble(), it.getFloat("ry", 1f).toDouble()) }
        view.scene = scene
        // Decoding reads a file and can take tens of milliseconds, so it never runs on the render
        // thread; the finished bitmap is uploaded at the start of the next frame, which the decode
        // asks for itself, since nothing else may be drawing.
        scene.decodeOn = { work -> decodeExecutor.execute { work.run(); view.requestRender() } }
        scene.onOutOfMemory = { short -> view.post { outOfMemory = short } }
        document.listener = modelListener
        // Whatever is added while this canvas records takes the recording's moment.
        history.onPush = { command -> AudioRecording.stamp(this, command.added()) }
    }

    /**
     * Set only while the stroke under the pen is being committed, so the message that adds it also
     * releases the wet buffer. Two messages would let a frame fall between them and blink.
     */
    private var committingWetStroke = false

    /** Tessellate [item] and hand the triangles to the renderer, or drop it if it draws nothing. */
    private fun pushItem(item: CanvasItem) {
        // An item on a hidden layer has no triangles; showing the layer again rebuilds the scene.
        if (!document.layers.shows(item)) {
            scene.remove(item)
            return
        }
        // Held back while the front buffer is still the only thing showing this stroke. The
        // document and the history already have it; only its triangles wait.
        for (h in heldItems) if (h === item) return
        if (item is TextItem) {
            // The overlay shows a box while it is typed in.
            if (item === editingBox) scene.remove(item) else scene.upsertText(item)
            return
        }
        if (item is ImageItem) {
            if (!pushVectorImage(item)) scene.upsertImage(item, item.paintBounds())
            return
        }
        val meshed = ItemMesher.mesh(item)
        if (meshed == null || meshed.isEmpty) {
            scene.remove(item)
            return
        }
        scene.upsert(item, meshed.parts, meshed.bounds, committingWetStroke)
    }

    /**
     * A placed SVG becomes triangles like everything else, so it stays sharp at any zoom instead of
     * magnifying a texture. Nothing about it is cached as pixels, which is why a pinch costs it
     * nothing.
     *
     * The meshing runs on the decode thread. A thousand-path drawing takes long enough that doing
     * it inline would stall the edit that triggered it, and a placeholder box holds the space
     * meanwhile since there is no texture to stand in. The box also stays put when a document uses
     * only constructs this pipeline does not draw: the gap should be visible, not silent.
     *
     * Returns false for a raster image, which takes the texture path as before.
     */
    private fun pushVectorImage(item: ImageItem): Boolean {
        if (!com.neddy.nnotes.platform.ImageDecoder.isVector(item.image.file.path)) return false
        val bounds = item.paintBounds()
        scene.upsert(item, vectorPlaceholder(bounds), bounds)
        val token = vectorMeshSeq.incrementAndGet()
        vectorMeshGen[item] = token
        val rect = item.rect
        val orientation = item.orientation
        val angle = item.angle
        val flip = item.flip
        decodeExecutor.execute {
            val parsed = com.neddy.nnotes.platform.VectorScenes.sceneFor(item.image.file)
            val parts = if (parsed == null) {
                emptyList()
            } else {
                VectorMesher.mesh(parsed, rect, orientation, angle, StrokeTessellator.DEFAULT_TOLERANCE, flip)
            }
            // The mesher stops at a vertex ceiling; say so rather than silently drawing part of it.
            if (parts.sumOf { it.mesh.vertexCount } >= VectorMesher.MAX_VERTICES) {
                android.util.Log.w(
                    "InfiniteEditor",
                    "svg drawn only as far as the ${VectorMesher.MAX_VERTICES} vertex ceiling: " +
                        item.image.file.path,
                )
            }
            // Claimed and filed on the main thread, so this cannot land after a removal that was
            // decided while it ran and put the item back on the canvas.
            view.post {
                if (!vectorMeshGen.remove(item, token) || parts.isEmpty()) return@post
                scene.upsert(item, parts, bounds)
                view.publish()
            }
        }
        return true
    }

    /** The faint box that holds a vector image's place until its triangles land. */
    private fun vectorPlaceholder(bounds: Rect): List<MeshPart> {
        val b = com.neddy.nnotes.core.infinite.MeshBuilder(4, 6)
        b.rect(bounds.left, bounds.top, bounds.w, bounds.h)
        return listOf(MeshPart(b.build(), VECTOR_PLACEHOLDER, InkPass.OPAQUE))
    }

    /** Which mesh job owns each vector image's record, so a stale one cannot overwrite a newer. */
    private val vectorMeshGen = java.util.concurrent.ConcurrentHashMap<ImageItem, Long>()
    private val vectorMeshSeq = java.util.concurrent.atomic.AtomicLong()

    /** Re-tessellate the whole document, after a load or a wholesale list replacement. */
    private fun rebuildScene() {
        scene.reset()
        scene.looks = document.layers.looks()
        vectorMeshGen.clear()
        scene.batch { for (item in document.items) pushItem(item) }
        scene.setOrder(document.items)
    }

    /** Repaint the canvas with whatever the model currently says. */
    fun requestRender() = view.publish()

    // --- tools ---

    /** The single tool armed before this one, for the tap-gesture toggles; null until a switch. */
    private var previousTool: Tool? = null

    /** The tools the eraser and the select tool replaced, for their "switch back" options. */
    private var toolBeforeEraser: Tool? = null
    private var toolBeforeSelect: Tool? = null

    fun armTool(next: Tool) {
        commitText()
        // Leaving the selection tools drops the selection, so its chrome cannot linger over ink.
        if (tool != next && (tool == Tool.SELECT || tool == Tool.LASSO)) interaction.clearSelection()
        // After the clear, so a long-press grab's borrowed selection tool is never remembered.
        if (tool != next) {
            previousTool = tool
            if (next == Tool.ERASER) toolBeforeEraser = tool
            if (next in Tool.SELECTIONS && tool !in Tool.SELECTIONS) toolBeforeSelect = tool
        }
        if (next in Tool.PENS) lastPen = next
        if (next in Tool.SELECTIONS) lastSelection = next
        adoptTool(next)
    }

    /**
     * "Switch back after erasing", as on a note: a lifted drag of the armed eraser re-arms the tool
     * it replaced. A stylus-tip or side-button erase never armed the eraser, so it is left alone.
     */
    private fun maybeSwitchBackAfterErase() {
        if (tool != Tool.ERASER || !toolConfig(Tool.ERASER).switchBackAfterErase) return
        toolBeforeEraser?.let { armTool(it) }
    }

    /**
     * "Switch back after a selection action", as on a note: a move, resize, turn or menu action of
     * the select tool re-arms the pen it replaced. A long-press grab gives its tool back by itself.
     */
    private fun maybeSwitchBackAfterSelect() {
        if (interaction.grabbing) return
        if (tool !in Tool.SELECTIONS || !toolConfig(tool).switchBackAfterSelect) return
        toolBeforeSelect?.takeIf { it.isStroke }?.let { armTool(it) }
    }

    /** Run the action a finger or stylus tap is mapped to, as the paged editor does. */
    fun dispatchTapGesture(action: String) {
        when (action) {
            "undo" -> undo()
            "redo" -> redo()
            "toggle_pan" -> toggleTool(Tool.PAN)
            "toggle_eraser" -> toggleTool(Tool.ERASER)
            "toggle_lasso" -> toggleTool(Tool.LASSO)
            "toggle_previous" -> previousTool?.let { armTool(it) }
        }
    }

    /** Arm [target], or if it is already armed, return to the previous tool. */
    private fun toggleTool(target: Tool) {
        if (tool == target) previousTool?.let { armTool(it) } else armTool(target)
    }

    /** Show a tool the gesture layer armed by itself: a long-press grab, and its release. */
    private fun adoptTool(next: Tool) {
        val marked = interaction.connecting
        tool = next
        interaction.tool = next
        if (marked != interaction.connecting) publishOverlay()
    }

    // --- selection actions ---

    /**
     * The selection's own clipboard, and the actions the floating menu offers.
     *
     * These are the canvas's siblings of the paged controller's, not a reuse of them: the paged ones
     * are written against pages, and every one of them would need a page index that does not exist
     * here. The behaviour they present is the same, which is what the shared [SelectionMenu] holds
     * them to.
     */
    /** Only text needs a measurer to clone, and the canvas has none; this satisfies the signature. */
    // Boxes following the theme take the dark or light text that reads on this paper, as on a note.
    init {
        textMeasurer.autoTextColor = { if (view.paperColor.luminance() < 0.5) com.neddy.nnotes.core.text.TextFlow.DEFAULT_COLOR else Rgba(28, 28, 28, 255) }
    }

    /** Where the floating menu sits, or null while a gesture is running or nothing is selected. */
    override var selectionMenuRect: Rect? by mutableStateOf(null)
        private set

    /** Re-anchor the floating menu over the settled selection, or take it away. */
    private fun refreshSelectionMenu() {
        val box = selection.box
        if (box == null || interaction.mode != CanvasPointerMode.IDLE) {
            selectionMenuRect = null
            return
        }
        val bounds = Rect.bounding(box.corners().map { viewport.contentToViewport(it) })
        // Lift the anchor's top clear of the rotate grip, which is drawn its arm plus its own
        // radius above the box. Without this the bar lands on the grip and buries it. The bottom
        // stays put, so the fallback placement below the selection is unchanged.
        val clearance = OverlayTessellator.GRIP_ARM_PX + OverlayTessellator.GRIP_PX / 2.0
        // The move grip under a small selection sits the same distance below, so the fallback clears it too.
        val below = if (selection.moveGrip(viewport.zoom, OverlayTessellator.GRIP_ARM_PX / viewport.zoom) != null) clearance else 0.0
        selectionMenuRect = Rect(bounds.x, bounds.y - clearance, bounds.w, bounds.h + clearance + below)
    }

    override fun dismissSelectionMenu() {
        selectionMenuRect = null
    }

    /** Delete whatever is selected, as one undoable edit. */
    /** The canvas's layers; each change is one undo step, and showing or hiding one rebuilds the scene. */
    override val layerActions = object : LayerActions() {
        override val stack get() = document.layers

        override fun selected() = selection.items.toList()

        override fun itemsOn(layer: Int) = document.items.filter { it.layer == layer && !it.layerless }

        override val home get() = document
        override val holdsLayers get() = !com.neddy.nnotes.core.util.DocumentKind.isLegacy(document.displayName.orEmpty())
        override val dpi get() = document.dpi
        override val paged get() = false
        override val measurer get() = textMeasurer

        override fun pagesOf(layer: Int) = listOf(itemsOn(layer))

        override fun put(pages: List<List<CanvasItem>>, to: Int, moves: Boolean): List<Command> {
            val added = pages.flatten()
            if (added.isEmpty()) return emptyList()
            com.neddy.nnotes.core.model.Groups.refresh(added, document.items)
            com.neddy.nnotes.core.audio.RecordingIds.adopt(added, document.items, moves)
            for (item in added) {
                item.layer = to
                document.add(document.layers.insertIndex(document.items, to), item)
            }
            return listOf(AddCanvasItems(document, added))
        }

        override fun regroup(onTop: Set<CanvasItem>): List<Command> {
            val old = document.items.toList()
            val new = ordered(old, onTop)
            if (new == old) return emptyList()
            document.replaceAll(new)
            return listOf(com.neddy.nnotes.core.infinite.ReplaceCanvasItems(document, old, new))
        }

        override fun removeItemsOn(layer: Int): Command? =
            itemsOn(layer).takeIf { it.isNotEmpty() }?.let { gone ->
                EraseCanvasItems.capture(document, gone).also { document.removeAll(gone) }
            }

        override fun relayer(items: List<CanvasItem>, layer: Int): Command =
            OnCanvas(document, com.neddy.nnotes.core.history.SetItemLayer(items, layer), items).also(Command::redo)

        override fun commit(build: () -> Command?) {
            interaction.clearSelection()
            val command = build() ?: return
            history.push(command)
            markDirty()
            refresh()
        }

        override fun repaint(toggled: Set<Int>) {
            scene.batch { for (item in document.items) if (item.layer in toggled && !item.layerless) pushItem(item) }
            scene.setOrder(document.items)
            view.publish()
        }

        override fun restyled(preview: Boolean) {
            scene.looks = stack.looks()
            view.publish()
        }

        override fun touched() = markDirty()
    }

    override fun deleteSelection() {
        val items = selection.items
        if (items.isEmpty()) return
        if (!suppressToast) showToast(appContext.getString(R.string.toast_deleted))
        val command = EraseCanvasItems.capture(document, items)
        document.removeAll(items)
        history.push(command)
        interaction.clearSelection()
        markDirty()
        refresh()
        maybeSwitchBackAfterSelect()
    }

    override fun copySelection() {
        if (selection.isEmpty) return
        copyToClipboard(cut = false)
        showToast(appContext.getString(R.string.copied))
        maybeSwitchBackAfterSelect()
    }

    /** Put copies of the selection on the item clipboard both panes share; a [cut]'s are spent by the paste that lands them. */
    private fun copyToClipboard(cut: Boolean) {
        ItemClipboard.clip = ItemClipboard.Clip(selection.items.deepCopyAll(textMeasurer), document.dpi, document, cut)
    }

    override fun cutSelection() {
        if (selection.isEmpty) return
        copyToClipboard(cut = true)
        suppressToast = true
        deleteSelection() // also runs the select tool's switch-back, once
        suppressToast = false
        showToast(appContext.getString(R.string.toast_cut))
    }

    /** Clone the selection a nudge down and right, and leave the copies selected. */
    override fun duplicateSelection() {
        if (selection.isEmpty) return
        val clones = selection.items.deepCopyAll(textMeasurer)
        com.neddy.nnotes.core.model.Groups.refresh(clones, document.items)
        for (clone in clones) clone.translate(DUPLICATE_NUDGE, DUPLICATE_NUDGE)
        com.neddy.nnotes.core.audio.RecordingIds.adopt(clones, document.items, moves = false)
        document.addAllOnLayer(clones, keep = true)
        history.push(AddCanvasItems(document, clones))
        selection.select(clones)
        markDirty()
        refresh()
        publishOverlay()
        maybeSwitchBackAfterSelect()
    }

    /**
     * Pin the selection where it is, then put the selection away, since a locked item cannot stay
     * selected. A held finger over it is the only way back, and it offers exactly that.
     */
    override fun lockSelection() {
        if (selection.isEmpty) return
        val items = selection.items.toList()
        for (item in items) item.locked = true
        history.push(LockItems(items, true))
        interaction.clearSelection()
        markDirty()
        refresh()
        publishOverlay()
        maybeSwitchBackAfterSelect()
    }

    // Tables are a paged-note feature; the infinite canvas has none.

    override val selectionFunction: FunctionSpec? get() = selection.function()?.function

    override fun setSelectionFunction(spec: FunctionSpec): Boolean {
        val command = selection.editFunction(spec) ?: return false
        history.push(command)
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    override fun unlockItem(item: CanvasItem) {
        if (!item.locked) return
        item.locked = false
        history.push(LockItems(listOf(item), false))
        markDirty()
        refresh()
    }

    /**
     * Paste the clipboard with its top-left at [atContent]; without one, a nudge from where it was
     * copied on this canvas, or centred in the view when it came from elsewhere.
     */
    fun pasteClipboard(atContent: Pt? = null) {
        val clip = ItemClipboard.clip ?: return
        val home = clip.isFrom(document)
        val clones = ItemClipboard.copiesFor(clip, document.dpi, home, textMeasurer)
        var box: Rect? = null
        for (clone in clones) box = box?.union(clone.bounds()) ?: clone.bounds()
        val bounds = box ?: return
        val (dx, dy) = when {
            atContent != null -> atContent.x - bounds.left to atContent.y - bounds.top
            home -> DUPLICATE_NUDGE to DUPLICATE_NUDGE
            else -> viewport.centerContent.let { c -> c.x - bounds.center.x to c.y - bounds.center.y }
        }
        for (clone in clones) clone.translate(dx, dy)
        com.neddy.nnotes.core.model.Groups.refresh(clones, document.items)
        com.neddy.nnotes.core.audio.RecordingIds.adopt(clones, document.items, moves = clip.cut)
        document.addAllOnLayer(clones, keep = home)
        history.push(AddCanvasItems(document, clones))
        showToast(appContext.getString(R.string.toast_inserted))
        if (clip.cut && ItemClipboard.clip === clip) ItemClipboard.clip = null
        selection.select(clones)
        armTool(Tool.SELECT)
        markDirty()
        refresh()
        publishOverlay()
    }

    override val hasClipboardItems: Boolean get() = ItemClipboard.clip != null

    // --- long-press paste menu ---

    /** Where a held finger opened the paste menu, or null when no menu is open. */
    override var contextMenu: ContextMenuTarget? by mutableStateOf(null)

    override val clipboardHasImage: Boolean
        get() = com.neddy.nnotes.platform.SystemClipboard.hasImage(appContext)

    override fun dismissContextMenu() {
        contextMenu = null
    }

    override fun pasteItemsAt(content: Pt) {
        pasteClipboard(content)
    }

    override fun pasteClipboardImageAt(content: Pt) {
        kotlin.concurrent.thread(name = "nnotes-clip-read", isDaemon = true) {
            val bytes = com.neddy.nnotes.platform.SystemClipboard.imageBytes(appContext) ?: return@thread
            mainHandler.post {
                insertImage(bytes, content)
                showToast(appContext.getString(R.string.toast_inserted))
            }
        }
    }

    // --- crop: a lone picture cut down to part of itself, for good ---

    override fun canCropSelection(): Boolean = selection.items.singleOrNull() is ImageItem

    override var cropFrame by mutableStateOf<CropFrame?>(null)
        private set

    /** The picture in crop mode, or null outside it. */
    private var cropping: ImageItem? = null

    override fun startCrop() {
        val item = selection.items.singleOrNull() as? ImageItem ?: return
        interaction.clearSelection()
        publishOverlay()
        cropping = item
        val c = viewport.contentToViewport(item.rect.center)
        cropFrame = CropFrame(
            c.x.toFloat(), c.y.toFloat(), (item.rect.w * viewport.zoom).toFloat(), (item.rect.h * viewport.zoom).toFloat(),
            Math.toDegrees(item.angle).toFloat(),
            shapes = com.neddy.nnotes.canvas.AnimatedGifs.movieOf(item.image) == null,
        )
    }

    override fun finishCrop(part: Rect?, outline: List<Pt>?) {
        val item = cropping ?: return
        cropping = null
        cropFrame = null
        if (part == null || (outline == null && com.neddy.nnotes.core.model.ImageCrop.isWhole(part))) return
        val dir = imageDir ?: return
        val image = item.image
        val source = com.neddy.nnotes.core.model.ImageCrop.sourceRect(item, image.width, image.height, part)
        val cutLine = outline?.let { com.neddy.nnotes.core.model.ImageCrop.sourceOutline(item, image.width, image.height, it) }
        val doc = document
        decodeExecutor.execute {
            val cut = if (com.neddy.nnotes.canvas.AnimatedGifs.movieOf(image) != null) image
            else com.neddy.nnotes.platform.ImageCropper.crop(image.file, image.width, image.height, source, dir, cutLine)
            mainHandler.post {
                val left = document !== doc // another canvas was opened meanwhile
                if (cut == null || left || item.image !== image) {
                    if (cut == null || left) onMessage?.invoke(appContext.getString(R.string.err_crop), null)
                    return@post
                }
                swapPicture(item, com.neddy.nnotes.core.history.ReplaceImage(item, image to item.rect, cut to com.neddy.nnotes.core.model.ImageCrop.croppedRect(item, part), if (cut === image) com.neddy.nnotes.core.model.ImageCrop.partOf(item, part) else null))
            }
        }
    }

    private fun swapPicture(item: ImageItem, swap: com.neddy.nnotes.core.history.ReplaceImage) {
        val cmd = com.neddy.nnotes.core.infinite.OnCanvas(document, swap, listOf(item))
        cmd.redo()
        history.push(cmd)
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun modifiablePicture(): ImageItem? =
        (selection.items.singleOrNull() as? ImageItem)?.takeIf { com.neddy.nnotes.canvas.AnimatedGifs.movieOf(it.image) == null }

    override fun modifyPicture(item: ImageItem, look: com.neddy.nnotes.platform.ImageLook, mask: android.graphics.Bitmap?) {
        val dir = imageDir ?: return
        val image = item.image
        val doc = document
        decodeExecutor.execute {
            val done = com.neddy.nnotes.platform.ImageRetouch.write(image, look, mask, dir)
            mainHandler.post {
                if (done == null || document !== doc) onMessage?.invoke(appContext.getString(R.string.err_modify_image), null)
                else if (item.image === image) swapPicture(item, com.neddy.nnotes.core.history.ReplaceImage(item, image to item.rect, done to item.rect, item.part))
            }
        }
    }

    override fun copySelectionAsImage() {
        val bmp = renderSelectionBitmap()
        val ok = bmp != null && com.neddy.nnotes.platform.SystemClipboard.putImage(appContext, bmp, "nnotes selection")
        onMessage?.invoke(appContext.getString(if (ok) R.string.image_copied else R.string.err_copy_image), null)
    }

    override val selectionHasImage: Boolean get() = selection.items.any { it is ImageItem }

    /** Hands a picture to the paged editor to read its text. */
    var onExtractText: ((android.graphics.Bitmap?) -> Unit)? = null

    override fun extractSelectionText() {
        onExtractText?.invoke(renderSelectionBitmap())
    }

    /** Hands a saved selection to the sticker library the paged editor owns. */
    var onSaveSticker: ((List<CanvasItem>, Int, android.graphics.Bitmap?) -> Unit)? = null

    override fun saveSelectionAsSticker() {
        if (selection.isEmpty) return
        onSaveSticker?.invoke(selection.items.deepCopyAll(textMeasurer), document.dpi, renderSelectionBitmap())
    }

    override fun selectionImageForShare(): java.io.File? {
        val file = renderSelectionBitmap()?.let { com.neddy.nnotes.platform.ShareFiles.png(appContext, it, document.title) }
        if (file == null) onMessage?.invoke(appContext.getString(R.string.err_share_image), null)
        return file
    }

    /**
     * The selected items alone over the canvas's paper and ruling, cut to their bounds, at twice
     * content size with the longest side capped, like the paged Screenshot tool's capture.
     */
    private fun renderSelectionBitmap(): android.graphics.Bitmap? {
        if (selection.isEmpty) return null
        val picked = HashSet(selection.items)
        val items = document.items.filter { it in picked }.forExport()
        val bounds = items.map { it.paintBounds() }.reduceOrNull { a, b -> a.union(b) } ?: return null
        if (bounds.w <= 0.0 || bounds.h <= 0.0) return null
        val maxDim = 4096.0
        val res = minOf(2.0, maxDim / bounds.w, maxDim / bounds.h).coerceAtLeast(0.05)
        val surface = com.neddy.nnotes.platform.AndroidRasterSurface.create(
            kotlin.math.ceil(bounds.w * res).toInt().coerceIn(1, maxDim.toInt()),
            kotlin.math.ceil(bounds.h * res).toInt().coerceIn(1, maxDim.toInt()),
        )
        surface.fill(view.paperColor)
        val r = surface.renderer()
        r.scale(res, res)
        r.translate(-bounds.left, -bounds.top)
        val bg = document.background
        if (bg.pattern != com.neddy.nnotes.core.model.PagePattern.NONE) {
            val spacing = bg.clampedSpacing
            val period = spacing * com.neddy.nnotes.core.infinite.BackgroundPattern.levelMultiplier(spacing, res, bg.limitedGrid)
            com.neddy.nnotes.core.model.paintPagePattern(r, bg.pattern, bg.patternColor, period, bounds, bounds)
        }
        items.byLook(document.layers.looks()) { run, look -> look.composite(r, bounds) { for (item in run) item.paint(r) } }
        return surface.bitmap
    }

    // --- groups ---

    override fun canGroupSelection(): Boolean = com.neddy.nnotes.core.model.Groups.canGroup(selection.items)

    override fun canUngroupSelection(): Boolean = com.neddy.nnotes.core.model.Groups.hasGroup(selection.items)

    override fun groupSelection() {
        if (!canGroupSelection()) return
        history.push(com.neddy.nnotes.core.history.Regroup(selection.items, com.neddy.nnotes.core.model.Groups.nextId(document.items)).also { it.redo() })
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun ungroupSelection() {
        val grouped = selection.items.filter { it.group != null }
        if (grouped.isEmpty()) return
        history.push(com.neddy.nnotes.core.history.Regroup(grouped, null).also { it.redo() })
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Restack the selection. On a flat canvas that is purely a reorder of the item list. */
    override fun arrange(how: com.neddy.nnotes.core.model.Arrange) {
        if (selection.isEmpty) return
        val before = document.items.toList()
        val picked = HashSet(selection.items)
        val after = document.layers.sorted(com.neddy.nnotes.core.model.arrangeOrder(before, { it in picked }, how) { it.paintBounds() })
        val back = how == com.neddy.nnotes.core.model.Arrange.BACK || how == com.neddy.nnotes.core.model.Arrange.BACKWARD
        // A highlighter otherwise paints over all ink whatever its depth, so going back keeps it behind.
        val behind = if (back) {
            com.neddy.nnotes.core.history.LiveRestyle.highlighters()
                .apply(selection.items, preview = false) { it.copy(highlighterBehind = true) }
                ?.let { OnCanvas(document, it, selection.items) }
        } else null
        val reorder = !com.neddy.nnotes.core.infinite.sameOrder(before, after)
        if (reorder || behind != null) {
            if (reorder) document.replaceAll(after)
            if (behind != null) document.itemsChanged(selection.items)
            val cmds = listOfNotNull(ReplaceCanvasItems(document, before, after).takeIf { reorder }, behind)
            history.push(cmds.singleOrNull() ?: com.neddy.nnotes.core.history.CompositeCommand(cmds))
            markDirty()
            refresh()
            publishOverlay()
        }
        maybeSwitchBackAfterSelect()
    }

    override fun selectionStyles(): List<DrawStyle> = selection.items.mapNotNull { DrawStyle.of(it) }

    override fun selectionFills(): List<Rgba> = selection.items.mapNotNull { (it as? ShapeItem)?.fillRgba }

    override fun refillSelection(color: Rgba?, preview: Boolean) {
        val shapes = selection.items.mapNotNull { (it as? ShapeItem)?.takeIf { s -> s.fillRgba != null } }
        if (shapes.isEmpty()) return
        val baseline = refillBaseline ?: shapes.associateWith { it.fillRgba }
        refillBaseline = if (preview) baseline else null
        com.neddy.nnotes.core.history.RefillShapes(com.neddy.nnotes.core.history.RefillShapes.of(shapes, color)).redo()
        document.itemsChanged(shapes)
        if (!preview) {
            val entries = baseline.mapNotNull { (s, before) ->
                s.fillRgba.takeIf { it != before }?.let { com.neddy.nnotes.core.history.RefillShapes.Entry(s, before, it) }
            }
            if (entries.isNotEmpty()) history.push(OnCanvas(document, com.neddy.nnotes.core.history.RefillShapes(entries), entries.map { it.shape }))
            color?.let { onColorRemembered?.invoke(it) }
        }
        markDirty()
        refresh()
        publishOverlay()
    }

    /** The fills as a refill preview found them, so its settling call records them as one step. */
    private var refillBaseline: Map<ShapeItem, Rgba?>? = null

    override fun selectionEffects() = com.neddy.nnotes.core.history.RestyleEffects.effects(selection.items)

    override fun setSelectionEffects(dashed: Boolean?, neon: Boolean?, filled: Boolean?) {
        val entries = com.neddy.nnotes.core.history.RestyleEffects.of(selection.items, dashed, neon, filled)
        if (entries.isEmpty()) return
        val command = com.neddy.nnotes.core.history.RestyleEffects(entries)
        command.redo()
        document.itemsChanged(entries.map { it.item })
        history.push(OnCanvas(document, command, entries.map { it.item }))
        markDirty()
        refresh()
        publishOverlay()
    }

    private val shapeLook = com.neddy.nnotes.core.history.LiveRestyle.shapes()
    private val penLook = com.neddy.nnotes.core.history.LiveRestyle.pens()

    override fun selectionShapeLook() = shapeLook.first(selection.items)
    override fun selectionPenLook() = penLook.first(selection.items)

    private val highlighterLook = com.neddy.nnotes.core.history.LiveRestyle.highlighters()

    override fun selectionHighlighterLook() = highlighterLook.first(selection.items)

    override fun restyleSelectionHighlighters(preview: Boolean, change: (com.neddy.nnotes.core.tools.ToolConfig) -> com.neddy.nnotes.core.tools.ToolConfig) =
        settleLook(highlighterLook.apply(selection.items, preview, change))

    override fun restyleSelectionShapes(preview: Boolean, change: (com.neddy.nnotes.core.history.ShapeLook) -> com.neddy.nnotes.core.history.ShapeLook) =
        settleLook(shapeLook.apply(selection.items, preview, change))

    override fun restyleSelectionPens(preview: Boolean, change: (com.neddy.nnotes.core.history.PenLook) -> com.neddy.nnotes.core.history.PenLook) =
        settleLook(penLook.apply(selection.items, preview, change))

    private fun settleLook(step: com.neddy.nnotes.core.history.Command?) {
        document.itemsChanged(selection.items)
        step?.let { history.push(OnCanvas(document, it, selection.items)) }
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun selectionTapePattern(): com.neddy.nnotes.core.model.TapePattern? =
        selection.items.firstNotNullOfOrNull { (it as? TapeItem)?.pattern }

    override fun setSelectionTapePattern(pattern: com.neddy.nnotes.core.model.TapePattern) {
        val tapes = selection.items.filterIsInstance<TapeItem>()
        val entries = com.neddy.nnotes.core.history.RepatternTape.of(tapes, pattern)
        if (entries.isEmpty()) return
        val command = com.neddy.nnotes.core.history.RepatternTape(entries)
        command.redo()
        document.itemsChanged(entries.map { it.tape })
        history.push(OnCanvas(document, command, entries.map { it.tape }))
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun selectionCount(): ShapeCount? = ShapeCount.of(selection.items.singleOrNull() as? ShapeItem)

    override fun canLabelSelection(): Boolean = (selection.items.singleOrNull() as? Labelled)?.let { it.takesLabel && !it.locked } == true

    override fun selectionHasLabel(): Boolean = (selection.items.singleOrNull() as? Labelled)?.label?.text?.isNotBlank() == true

    override fun canRerouteSelection(): Boolean =
        selection.loneConnector?.let { !it.locked && (it.routing.orthogonal || it.waypoints.isNotEmpty()) } == true

    override fun rerouteSelection() {
        val c = selection.loneConnector ?: return
        val follow = selection.followOf(listOf(c), rigid = false, pin = false)
        val before = c.snapshotGeometry()
        val margin = InfiniteInteraction.ROUTE_MARGIN_DP * devicePxPerDp / viewport.zoom
        com.neddy.nnotes.core.model.Glue.reroute(c, document.itemsIn(com.neddy.nnotes.core.model.Glue.routeArea(c.start.at, c.end.at, margin)), margin)
        follow.follow(com.neddy.nnotes.core.geometry.Affine.IDENTITY)
        val changed = listOf<CanvasItem>(c) + follow.items
        document.itemsChanged(changed)
        history.push(selection.commandFor(changed, listOf(before) + follow.startSnapshots))
        selection.refreshBox()
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun canMirrorSelection(): Boolean = !selection.isEmpty && selection.items.all { it.mirrorable }

    override fun mirrorSelection(upsideDown: Boolean) {
        if (!canMirrorSelection()) return
        selection.mirror(upsideDown)?.let { history.push(it) }
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun documentDpi(): Int = document.dpi

    override fun selectionSize(): Pair<Double, Double>? {
        if (selection.loneConnector != null || selection.items.singleOrNull() is com.neddy.nnotes.core.model.TableItem) return null
        val box = selection.box ?: return null
        return box.halfW * 2.0 to box.halfH * 2.0
    }

    override fun resizeSelection(width: Double, height: Double) {
        val (bw, bh) = selectionSize() ?: return
        val box = selection.box ?: return
        if (width <= 0.0 || height <= 0.0) return
        selection.transform(Affine.scaleAlongAxes(box.center, box.angle, if (bw > 0.0) width / bw else 1.0, if (bh > 0.0) height / bh else 1.0))?.let { history.push(it) }
        markDirty()
        refresh()
        publishOverlay()
    }

    override fun labelSelection() {
        val shape = selection.items.singleOrNull() as? Labelled ?: return
        if (shape.takesLabel && !shape.locked) startLabelEdit(shape)
    }

    // --- shape labels, typed in the overlay a note's text boxes use ---

    /** The shape or connector whose label is open in the overlay, and that label as it was before. */
    private var editingLabel: Labelled? = null
    private var labelBefore: ShapeLabel? = null

    /** Where the overlay sits while a label is open, or null. */
    var editingField by mutableStateOf<com.neddy.nnotes.canvas.EditingField?>(null)
        private set

    override var textBar by mutableStateOf<com.neddy.nnotes.canvas.TextBar?>(null)
        private set
    override val editAccent: com.neddy.nnotes.core.model.Rgba get() = palette?.selectionAccent(view.paperColor) ?: InkPalette.DEFAULT

    /** The type a new label starts in, following the last one styled. */
    private var textFace: FontFace = TextItem.DEFAULT_FACE
    private var textPointSize: Double = TextItem.DEFAULT_POINT_SIZE

    /** A double tap on an unselected shape that takes a label, or on a text box, types in it, with the tools a note allows. */
    private fun onDoubleTap(vp: com.neddy.nnotes.core.geometry.Pt, toolType: Int, selectedBefore: Set<CanvasItem>) {
        if (editingText) return
        when (val target = interaction.labelTargetAt(vp, toolType, selectedBefore)) {
            is Labelled -> startLabelEdit(target)
            // A formula is edited as LaTeX from its selection menu, not typed in.
            is TextItem -> if (!target.math) startBoxEdit(target, isNew = false)
            else -> Unit
        }
    }

    private val editingText: Boolean get() = editingLabel != null || editingBox != null

    /** The text box open in the overlay, and how it was before; null for a new box, placed only once it has words. */
    private var editingBox: TextItem? = null
    private var boxBefore: BoxBefore? = null

    private class BoxBefore(val paras: List<Paragraph>, val text: String, val base: BoxBase)

    /** The Text box tool's tap on empty canvas: a new box hugging its text, its first line there. Boxes themselves are grabbed, as on a note. */
    private fun tapTextBox(at: Pt) {
        val d = boxDefaults()
        val line = textMeasurer.lineHeight(com.neddy.nnotes.core.pal.FontSpec(d.sizePt, d.face))
        val box = TextItem(Pt(at.x, at.y - line / 2.0), text = "", rgba = d.color, pointSize = d.sizePt, face = d.face, measurer = textMeasurer, autoWidth = true)
        box.box = d.box
        startBoxEdit(box, isNew = true)
    }

    /** Open the room an Insert space drag from [from] to [to] marked, as one undo step; connectors glued to what moves follow. */
    private fun insertSpace(from: Pt, to: Pt) {
        val slop = com.neddy.nnotes.canvas.InteractionController.TAP_SLOP / viewport.zoom
        if (maxOf(kotlin.math.abs(to.x - from.x), kotlin.math.abs(to.y - from.y)) < slop) return
        val split = !configFor(Tool.INSERT_SPACE).insertWholeStrokes
        val axes = listOf(true to to.x - from.x, false to to.y - from.y)
        fun fate(item: CanvasItem, sideways: Boolean, d: Double): com.neddy.nnotes.core.infinite.CanvasInsertSpace.Fate {
            val (lo, hi) = com.neddy.nnotes.core.room.RoomCut.reach(item, sideways)
            // A grouped item is never cut, so its group does not come apart in pieces.
            val cuttable = item.group == null && (item is Stroke || item is ImageItem)
            return com.neddy.nnotes.core.infinite.CanvasInsertSpace.fate(lo, hi, if (sideways) from.x else from.y, d, cuttable, split)
        }
        // Glued connectors are left to follow what they are glued to.
        val items = document.items.filterNot { it is com.neddy.nnotes.core.model.ConnectorItem && (it.start.target != null || it.end.target != null) }.toMutableList()
        val touched = items.filter { item -> axes.any { (sideways, d) -> fate(item, sideways, d) != com.neddy.nnotes.core.infinite.CanvasInsertSpace.Fate.STAYS } }
        if (touched.isEmpty()) return
        // Built before anything changes, as it notes where each glued connector started.
        val follow = selection.followOf(touched, rigid = false, pin = true)
        val before = java.util.IdentityHashMap<CanvasItem, com.neddy.nnotes.core.model.GeometrySnapshot>()
        for (item in touched) before[item] = item.snapshotGeometry()
        val pieces = ArrayList<CanvasItem>()
        // One axis after the other: moving across leaves what lies down the page as it was, and the pieces of the first cut meet the second.
        for ((sideways, d) in axes) {
            if (d == 0.0) continue
            val dx = if (sideways) d else 0.0
            val dy = if (sideways) 0.0 else d
            for (item in items.toList()) when (fate(item, sideways, d)) {
                com.neddy.nnotes.core.infinite.CanvasInsertSpace.Fate.STAYS -> Unit
                com.neddy.nnotes.core.infinite.CanvasInsertSpace.Fate.MOVES -> item.translate(dx, dy)
                com.neddy.nnotes.core.infinite.CanvasInsertSpace.Fate.CUT -> {
                    val (near, far) = com.neddy.nnotes.core.room.RoomCut.split(item, sideways, if (sideways) from.x else from.y) ?: continue
                    pieces += far
                    items += far
                    (if (d > 0) far else near).translate(dx, dy)
                }
            }
        }
        for (piece in pieces) document.add(document.layers.slotFor(document.items, piece), piece)
        follow.follow(com.neddy.nnotes.core.geometry.Affine.IDENTITY)
        val changed = touched + follow.items
        document.itemsChanged(changed)
        val transform = selection.commandFor(changed, touched.map { before[it]!! } + follow.startSnapshots)
        history.push(if (pieces.isEmpty()) transform else com.neddy.nnotes.core.history.CompositeCommand(listOf(AddCanvasItems(document, pieces), transform)))
        markDirty()
        refresh()
    }

    /** A drag of the Text box tool across empty canvas draws the box, its text wrapping at that width; a short one is a tap. */
    private fun dragTextBox(from: Pt, to: Pt) {
        val rect = Rect.fromPoints(from, to)
        if (rect.w * viewport.zoom < com.neddy.nnotes.canvas.InteractionController.TEXT_DRAG_SLOP) return tapTextBox(from)
        val d = boxDefaults()
        val w = (rect.w - 2 * TextItem.PAD_X).coerceAtLeast(com.neddy.nnotes.canvas.InteractionController.MIN_BOX_TEXT_WIDTH)
        val box = TextItem(Pt(rect.left + TextItem.PAD_X, rect.top + TextItem.PAD_Y), w, "", d.color, d.sizePt, d.face, textMeasurer)
        box.box = d.box
        startBoxEdit(box, isNew = true)
    }

    /** What a new text box starts as; the Text box tool's popup, owned by the paged editor. */
    var boxDefaults: () -> com.neddy.nnotes.core.model.BoxDefaults = { com.neddy.nnotes.core.model.BoxDefaults() }

    /** True, with a word on why, while the layer a tool is kept to, or without a [key] the active one, is hidden or locked. */
    private fun layerBlocked(key: String? = null): Boolean {
        if (document.layers.takes(key, layerActions.holdsLayers)) return false
        onMessage?.invoke(appContext.getString(R.string.layer_blocked), null)
        return true
    }

    private fun startBoxEdit(box: TextItem, isNew: Boolean) {
        if (isNew && layerBlocked()) return
        commitText()
        interaction.clearSelection()
        editingBox = box
        boxBefore = if (isNew) null else BoxBefore(box.flow.paragraphs.toList(), box.text, BoxBase.of(box))
        textFace = box.face
        textPointSize = box.pointSize
        pushItem(box)
        refreshField()
        view.publish()
    }

    /**
     * End the box edit. A new box goes on the canvas only with words, an emptied one comes off, and
     * any change is one undo step. The overlay types plain text, so a box keeps its rich runs unless its words changed.
     */
    private fun commitBox(box: TextItem) {
        val before = boxBefore
        editingBox = null
        boxBefore = null
        editingField = null
        textBar = null
        when {
            before == null -> if (box.text.isNotBlank()) commitItem(box)
            box.text.isBlank() -> {
                RebaseBox(box, BoxBase.of(box), before.base).redo()
                box.flow.paragraphs.clear()
                box.flow.paragraphs.addAll(before.paras)
                box.reflow()
                history.push(EraseCanvasItems.capture(document, listOf(box)))
                document.remove(box)
                markDirty()
                refresh()
            }
            else -> {
                val words = if (box.text == before.text) before.paras else TextItem.keepUnchanged(before.paras, box.flow.paragraphs.toList())
                val base = BoxBase.of(box)
                box.flow.paragraphs.clear()
                box.flow.paragraphs.addAll(before.paras)
                if (words === before.paras && base == before.base) {
                    box.reflow()
                    document.itemChanged(box)
                } else {
                    val edit = CompositeCommand(
                        listOf(FlowSplice(box.flow, 0, before.paras, words), RebaseBox(box, before.base, base)),
                    )
                    val command = OnCanvas(document, BoxEdit(box, edit), listOf(box))
                    command.redo()
                    history.push(followTyped(box)?.let { CompositeCommand(listOf(command, it)) } ?: command)
                    markDirty()
                    refresh()
                }
            }
        }
        // The box stays selected, as on a note, so it can be moved or opened again at once.
        if (document.holds(box)) selection.select(listOf(box))
        publishOverlay()
        view.publish()
    }

    /** A box that grew or shrank as it was typed in takes the connectors glued to it along. */
    private fun followTyped(box: TextItem): Command? {
        val follow = selection.followOf(listOf(box), rigid = false, pin = false)
        if (follow.isEmpty) return null
        follow.follow(Affine.IDENTITY)
        return selection.commandFor(follow.items, follow.startSnapshots)
    }

    /**
     * Open the overlay on [shape]'s label, giving it one in the text box defaults if it has none.
     * The shape is meshed without its words while the field shows them.
     */
    private fun startLabelEdit(shape: Labelled) {
        commitText()
        interaction.clearSelection()
        editingLabel = shape
        labelBefore = shape.label
        val l = shape.label ?: ShapeLabel("", ShapeLabel.styleFor(shape, textPointSize, textFace), textMeasurer).also { shape.label = it }
        textFace = l.style.face
        textPointSize = l.style.pointSize
        shape.labelHidden = true
        document.itemChanged(shape)
        refreshField()
        view.publish()
    }

    override fun updateEditingText(text: String) {
        editingBox?.let { box ->
            box.text = text
            refreshField()
            return
        }
        val shape = editingLabel ?: return
        shape.label = shape.label?.withText(text)
        document.itemChanged(shape)
        refreshField()
    }

    override fun panWhileEditing(dxFinger: Float, dyFinger: Float) {
        if (!editingText) return
        viewport.panByViewport(dxFinger.toDouble(), dyFinger.toDouble())
        onViewChanged()
        view.publish()
    }

    override fun setTextFace(face: FontFace) {
        textFace = face
        restyleLabel { it.copy(face = face) }
    }

    override fun setTextPointSize(size: Double) {
        val s = size.coerceIn(InteractionController.TEXT_MIN_PT, InteractionController.TEXT_MAX_PT)
        textPointSize = s
        restyleLabel { it.copy(pointSize = s) }
    }

    /** Restyle the open label; the whole edit is one undo step, taken when it ends. */
    private fun restyleLabel(change: (TextStyle) -> TextStyle) {
        editingBox?.let { box ->
            change(TextStyle.of(box)).applyTo(box)
            refreshField()
            return
        }
        val shape = editingLabel ?: return
        val l = shape.label ?: return
        shape.label = l.withStyle(change(l.style))
        document.itemChanged(shape)
        refreshField()
    }

    /** End the label edit with its current (or [text]) words: blank clears the label; any change is one undo step. */
    override fun commitText(text: String?) {
        editingBox?.let { box ->
            text?.let { box.text = it }
            return commitBox(box)
        }
        val shape = editingLabel ?: return
        text?.let { t -> shape.label = shape.label?.withText(t) }
        val before = labelBefore
        val after = shape.label?.takeIf { it.text.isNotBlank() }
        shape.label = after
        shape.labelHidden = false
        editingLabel = null
        labelBefore = null
        editingField = null
        textBar = null
        document.itemChanged(shape)
        val changed = if (after == null) before != null else !after.sameAs(before)
        if (changed) {
            history.push(OnCanvas(document, EditLabel(shape, before, after), listOf(shape)))
            markDirty()
            refresh()
        }
        view.publish()
    }

    /** Put the overlay back over the open label after its text, its style or the view moved. */
    private fun refreshField() {
        editingBox?.let { box ->
            val r = box.textRect()
            val topLeft = viewport.contentToViewport(r.topLeft)
            val f = com.neddy.nnotes.canvas.EditingField(
                x = topLeft.x,
                y = topLeft.y,
                width = r.w,
                height = r.h,
                fontPx = box.pointSize * com.neddy.nnotes.platform.AndroidText.POINTS_TO_PX,
                zoom = viewport.zoom,
                face = box.face,
                rgba = box.rgba,
                text = box.text,
            )
            editingField = f
            textBar = com.neddy.nnotes.canvas.TextBar(f.screenBounds(), box.face, box.pointSize, editing = true)
            return
        }
        val shape = editingLabel
        val l = shape?.label
        val r = shape?.labelFrame()
        if (shape == null || l == null || r == null) {
            editingField = null
            textBar = null
            return
        }
        val topLeft = viewport.contentToViewport(shape.labelToPage(r.topLeft))
        val f = com.neddy.nnotes.canvas.EditingField(
            x = topLeft.x,
            y = topLeft.y,
            width = r.w,
            height = r.h,
            fontPx = l.style.pointSize * com.neddy.nnotes.platform.AndroidText.POINTS_TO_PX,
            zoom = viewport.zoom,
            face = l.style.face,
            rgba = l.style.rgba,
            text = l.text,
            rotation = Math.toDegrees(shape.labelTurn),
            centred = true,
        )
        editingField = f
        textBar = com.neddy.nnotes.canvas.TextBar(f.screenBounds(), l.style.face, l.style.pointSize, editing = true)
    }

    override fun setSelectionCount(n: Int) {
        val shape = (selection.items.singleOrNull() as? ShapeItem) ?: return
        val range = shape.shape.nRange ?: return
        val next = n.coerceIn(range.first, range.last)
        if (next == shape.n) return
        // What is glued to it follows the points that moved.
        val follow = selection.followOf(listOf(shape), rigid = false, pin = false)
        val before = shape.snapshotGeometry()
        shape.n = next
        follow.follow(com.neddy.nnotes.core.geometry.Affine.IDENTITY)
        val changed = listOf<CanvasItem>(shape) + follow.items
        document.itemsChanged(changed)
        history.push(selection.commandFor(changed, listOf(before) + follow.startSnapshots))
        selection.refreshBox()
        markDirty()
        refresh()
        publishOverlay()
    }

    /** Styles held from the first restyle preview, so a slider drag undoes in one step. */
    private var restyleBaseline: MutableMap<CanvasItem, DrawStyle>? = null

    /**
     * Recolour and/or re-thicken the selected strokes and shapes, with the same preview/commit
     * contract the paged editor uses. The command is wrapped in [OnCanvas] so undo and redo re-file
     * the index and re-mesh through exactly the path the edit did.
     */
    override fun restyleSelection(color: Rgba?, width: Double?, preview: Boolean) {
        if (selection.isEmpty) return
        val baseline = restyleBaseline ?: HashMap<CanvasItem, DrawStyle>().also { map ->
            for (item in selection.items) DrawStyle.of(item)?.let { map[item] = it }
        }
        restyleBaseline = if (preview) baseline else null
        if (color != null || width != null) {
            for (item in selection.items) {
                val current = DrawStyle.of(item) ?: continue
                DrawStyle(color ?: current.color, width ?: current.width).applyTo(item)
            }
            document.itemsChanged(selection.items)
        }
        if (!preview) {
            val entries = baseline.mapNotNull { (item, before) ->
                DrawStyle.of(item)?.takeIf { it != before }?.let { RestyleItems.Entry(item, before, it) }
            }
            if (entries.isNotEmpty()) {
                history.push(OnCanvas(document, RestyleItems(entries), entries.map { it.item }))
            }
            color?.let { onColorRemembered?.invoke(it) }
        }
        markDirty()
        refresh()
        publishOverlay()
    }

    fun armInkColor(color: Rgba) {
        inkColor = color
        restyleLabel { it.copy(rgba = color) }
    }

    /** Arm swatch [index], the same way the paged toolbar picks its ink; an open label takes it too. */
    fun pickColor(index: Int) {
        if (index !in toolbarColors.indices) return
        activeColorIndex = index
        inkColor = toolbarColors[index]
        restyleLabel { it.copy(rgba = toolbarColors[index]) }
        onToolStyleChanged?.invoke()
    }

    /** The host turned light or dark: its other swatches, the same slot armed, so the ink becomes that slot's colour. */
    fun adoptSwatches(colors: List<Rgba>) {
        toolbarColors = colors
        colors.getOrNull(activeColorIndex)?.let { inkColor = it }
    }

    fun setToolConfig(forTool: Tool, config: ToolConfig) {
        toolConfigs[forTool] = config
        toolConfigTick++
    }

    private var toolConfigTick by mutableStateOf(0)

    /** [pencilcaseSnapshot], read so the pencilcase redraws its selected item when the armed setup changes. */
    val pencilcaseArmed: com.neddy.nnotes.core.tools.PencilcaseItem?
        get() { toolConfigTick; return pencilcaseSnapshot() }

    /** The armed tool as a pencilcase item, or null when it is not one the pencilcase holds. */
    fun pencilcaseSnapshot(): com.neddy.nnotes.core.tools.PencilcaseItem? = tool.takeIf { it in com.neddy.nnotes.core.tools.PencilcaseItem.TOOLS }
        ?.let { com.neddy.nnotes.core.tools.PencilcaseItem.of(it, toolConfig(it), shapeConfig, inkColor) }

    /** Arm [item]'s tool with its saved setup and ink; the ink goes through its swatch when one matches. */
    fun armPencilcase(item: com.neddy.nnotes.core.tools.PencilcaseItem) {
        if (item.tool == Tool.TABLE || item.tool == Tool.MARKUP) return // a canvas has no tables or PDF text
        armTool(item.tool)
        if (item.tool == Tool.SHAPE) updateShapeConfig(item.shape) else updateToolConfig(item.tool, item.config)
        if (item.tool == Tool.ERASER) return
        val swatch = toolbarColors.take(toolbarColorCount).indexOf(item.color)
        if (swatch >= 0) pickColor(swatch) else armInkColor(item.color)
    }

    fun armShapeConfig(config: ShapeConfig) {
        shapeConfig = config
    }

    fun configFor(forTool: Tool): ToolConfig {
        val base = toolConfigs.getOrPut(forTool) { ToolDefaults.configFor(forTool) }
        // A tool with a colour override always draws in its own colour; the rest follow the
        // toolbar's active ink.
        return base.copy(rgba = base.colorOverride ?: inkColor)
    }

    /**
     * The stored style for [tool], without the ink colour folded in. The popups edit this, and it
     * is what gets persisted, so a pen tuned here is the same pen on a note.
     */
    override fun toolConfig(tool: Tool): ToolConfig =
        toolConfigs.getOrPut(tool) { ToolDefaults.configFor(tool) }

    override fun updateToolConfig(tool: Tool, config: ToolConfig) {
        toolConfigs[tool] = config
        toolConfigTick++
        onToolStyleChanged?.invoke()
    }

    override val hostZoomLocked: Boolean get() = zoomLocked
    override fun toggleHostZoomLock() = toggleZoomLock()

    override var snapHeldToShapes: Boolean
        get() = detectShapes
        set(v) { detectShapes = v; onDetectShapesChanged?.invoke(v) }

    /** Fired when the snap-to-shapes toggle changed here, so the host can persist it. */
    var onDetectShapesChanged: ((Boolean) -> Unit)? = null

    /** The paged editor that keeps the app's preferences. */
    var preferencesHost: ToolPopupHost? = null
    override val hostPreferences: com.neddy.nnotes.settings.Preferences get() = preferencesHost?.hostPreferences ?: com.neddy.nnotes.settings.Preferences()
    override fun updatePreferences(p: com.neddy.nnotes.settings.Preferences) { preferencesHost?.updatePreferences(p) }

    override val hostShapeConfig: ShapeConfig get() = shapeConfig

    /** The app's hidden shape chips and pages, read live from the preferences the paged editor holds. */
    var hiddenShapes: () -> Set<String> = { emptySet() }

    override val hostHiddenShapes: Set<String> get() = hiddenShapes()
    var shapeOrder: () -> List<String> = { emptyList() }
    override val hostShapeOrder: List<String> get() = shapeOrder()
    /** Peel [tape] back, or cover it again: the mesh changes, the history and the file do not. */
    private fun peelTape(tape: TapeItem) {
        tape.peeled = !tape.peeled
        document.itemsChanged(listOf(tape))
        requestRender()
    }

    override fun setAllTapePeeled(peeled: Boolean) {
        val turned = document.items.filter { it is TapeItem && it.peeled != peeled }
        if (turned.isEmpty()) return
        for (t in turned) (t as TapeItem).peeled = peeled
        // Peeling is a look, not an edit: the meshes change, the history and the file do not.
        document.itemsChanged(turned)
        requestRender()
    }

    override fun updateShapeConfig(config: ShapeConfig) {
        val marked = interaction.connecting
        shapeConfig = config
        onToolStyleChanged?.invoke()
        if (marked != interaction.connecting) publishOverlay()
    }

    override val hostToolbarColors: List<Rgba> get() = toolbarColors
    override val hostActiveColorIndex: Int get() = activeColorIndex
    override val hostInk: Rgba get() = inkColor
    override val hostRecentColors: List<Rgba> get() = recentsWith(recentColors, toolbarColors)
    override val hostPaperColor: Rgba get() = view.paperColor
    override val hostZoom: Double get() = viewport.zoom

    /**
     * Recolour a swatch from the picker. The swatches belong to the host, which owns the settings
     * file, so the change is reported rather than only kept here: a colour mixed on the canvas is
     * the same colour on a note, and it is still there next launch.
     */
    override fun setSwatchColor(index: Int, color: Rgba) {
        if (index !in toolbarColors.indices) return
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        pickColor(index)
        onSwatchColorChanged?.invoke(index, color)
    }

    override fun rememberSwatchColor(index: Int) {
        toolbarColors.getOrNull(index)?.let { onColorRemembered?.invoke(it) }
    }

    // --- colour drop ---

    /** Where a colour drag looks for areas, fixed for the drag: the screen and a margin round it, and what lies there. */
    private var dropWindow: Rect? = null
    private var dropItems: List<CanvasItem> = emptyList()

    /** The selection as the drag began: a drop on it recolours the selection whole. */
    private var dropSelection: List<CanvasItem> = emptyList()

    private val colorDropper = ColorDropper(object : DropSurface {
        override fun beginDrop() {
            if (editingText) commitText()
            // A selection stays out through the drag (the canvas is never touched), so dropping the
            // colour back on it recolours all of it. Only a drag without one clears what was there.
            if (selection.isEmpty) interaction.clearSelection()
            dropSelection = selection.items.toList()
            val seen = viewport.visibleContentRect()
            val window = seen.outset(maxOf(seen.w, seen.h) * DROP_MARGIN)
            dropWindow = window
            dropItems = document.itemsIn(window).filter(document.layers::shows) // a hidden layer bounds nothing
        }

        override fun spotAt(view: Pt): DropSpot? {
            val window = dropWindow ?: return null
            if (view.x < 0.0 || view.y < 0.0 || view.x >= this@InfiniteEditor.view.width || view.y >= this@InfiniteEditor.view.height) return null
            val zoom = viewport.zoom
            val grid = FillGrid.fitting(window, zoom, DROP_CELL_BUDGET)
            return DropSpot(
                frame = 0,
                key = window,
                at = viewport.viewportToContent(view),
                items = dropItems,
                grid = grid,
                reach = DROP_REACH_DP * devicePxPerDp / zoom,
                smallHole = (DROP_SMALL_HOLE_MM / 25.4 * appContext.resources.displayMetrics.xdpi / zoom * grid.scale).toInt(),
                selection = boundsOf(dropSelection),
            )
        }

        override fun applyDrop(spot: DropSpot, action: DropAction, color: Rgba) = applyColorDrop(spot, action, color)

        override fun viewInWindow(): Offset {
            val at = IntArray(2).also { view.getLocationInWindow(it) }
            return Offset(at[0].toFloat(), at[1].toFloat())
        }

        override val measurer: TextMeasurer get() = textMeasurer
    })

    override val colorDrag: ColorDrag? get() = colorDropper.drag

    override fun beginColorDrag(color: Rgba, window: Offset) = colorDropper.begin(color, window)

    override fun moveColorDrag(window: Offset) = colorDropper.move(window)

    override fun endColorDrag(window: Offset) = colorDropper.end(window)

    override fun cancelColorDrag() = colorDropper.cancel()

    override fun canvasInWindow(): androidx.compose.ui.geometry.Rect {
        val at = IntArray(2).also { view.getLocationInWindow(it) }
        return androidx.compose.ui.geometry.Rect(at[0].toFloat(), at[1].toFloat(), (at[0] + view.width).toFloat(), (at[1] + view.height).toFloat())
    }

    override fun enterDropFrame(r: Renderer, frame: Int) {
        r.scale(viewport.zoom, viewport.zoom)
        r.translate(-viewport.scrollX, -viewport.scrollY)
    }

    /** Fired with a short message for the user, such as why a drop did nothing. */
    var onSay: ((String) -> Unit)? = null

    /** Carry out a colour drop as one undo step, or say why nothing happened. */
    private fun applyColorDrop(spot: DropSpot, action: DropAction, color: Rgba) {
        // A drop inside the selection's bounds recolours all of it as one undo step, but only while
        // the selection is still the one the drag began with: undo or a sync may have changed it.
        val unchanged = selection.items.size == dropSelection.size && dropSelection.all { d -> selection.items.any { it === d } }
        if (unchanged && spot.selection?.outset(spot.reach)?.contains(spot.at) == true) {
            restyleSelection(color, null)
            return
        }
        val command: Command = when (action) {
            is DropAction.Recolour -> {
                val item = action.item.takeIf { document.containsRef(it) && document.layers.editable(it) } ?: return
                val before = DrawStyle.of(item) ?: return
                OnCanvas(document, RestyleItems(listOf(RestyleItems.Entry(item, before, before.copy(color = color)))), listOf(item))
            }
            is DropAction.FillShape -> refillCommand(action.shape, color) ?: return
            is DropAction.Refill -> refillCommand(action.fill, color) ?: return
            is DropAction.AddFill -> {
                val gone = action.replaced.filter { document.containsRef(it) && document.layers.editable(it) }
                val after = document.items.filter { item -> gone.none { it === item } }
                // A canvas has no typed text, but its fills keep to the bottom just as a page's do.
                val (layer, at) = document.layers.fillSlot(after, action.above) ?: return Unit.also { layerBlocked() }
                action.fill.layer = layer
                val insert = InsertCanvasItem(document, action.fill, at)
                if (gone.isEmpty()) insert else CompositeCommand(listOf(EraseCanvasItems.capture(document, gone), insert))
            }
            DropAction.NotClosed -> {
                onSay?.invoke(appContext.getString(R.string.colour_drop_not_closed))
                return
            }
            // The canvas has no markups; the surface never hands this in, but the when is exhaustive.
            DropAction.RecolourMarkup -> return
            DropAction.None -> return
        }
        command.redo()
        history.push(command)
        markDirty()
        refresh()
        publishOverlay()
    }

    /** The edit that gives [shape] the dropped [color] as its fill, or null when it is no longer on the canvas. */
    private fun refillCommand(shape: ShapeItem, color: Rgba): Command? {
        if (!document.containsRef(shape) || !document.layers.editable(shape)) return null
        val refill = RefillShapes(listOf(ColorDrop.refill(shape, color)))
        return OnCanvas(document, refill, listOf(shape))
    }

    override val hostToolbarColorCount: Int get() = toolbarColorCount

    /** Recolour a swatch from a fill row's picker without arming it, reported like any recolour. */
    override fun recolorSwatch(index: Int, color: Rgba) {
        if (index !in toolbarColors.indices) return
        val armed = index == armedSwatch
        toolbarColors = toolbarColors.toMutableList().also { it[index] = color }
        if (armed) inkColor = color
        onSwatchRecolored?.invoke(index, color)
    }

    /** Fired when a fill row recoloured a swatch without arming it, so the host keeps the same set. */
    var onSwatchRecolored: ((Int, Rgba) -> Unit)? = null

    /** Fired when a swatch was recoloured here, so the host can adopt it and persist it. */
    var onSwatchColorChanged: ((Int, Rgba) -> Unit)? = null

    /** Fired when the picker closed on a colour, so the host can keep it among its recents. */
    var onColorRemembered: ((Rgba) -> Unit)? = null

    /** The toolbar's swatches and recents, handed over by the host so both surfaces share them. */
    var toolbarColors by mutableStateOf(InkPalette.dark)
    var activeColorIndex by mutableStateOf(0)
    var recentColors by mutableStateOf<List<Rgba>>(emptyList())
    var toolbarColorCount by mutableStateOf(5)

    /** How this bar is arranged, handed over by the host, which owns the settings file. */
    var toolbarLayout by mutableStateOf(com.neddy.nnotes.core.tools.ToolbarLayout.CANVAS_DEFAULT)

    /** Fired when a tool's style changed here, so the host can persist it. */
    var onToolStyleChanged: (() -> Unit)? = null

    /** The saved background new canvases start with (null ⇒ app built-ins), fed by the host. */
    var newCanvasBackground by mutableStateOf<CanvasBackground?>(null)

    /** Fired when the styles popup saved (or cleared) that background, so the host can persist it. */
    var onSaveNewCanvasBackground: ((CanvasBackground?) -> Unit)? = null

    /** The colour circles the styles popup offers, kept in the host's settings. */
    lateinit var swatchStore: SwatchStore

    /** Save (or, passing null, forget) the background new canvases start with. */
    fun saveNewCanvasBackground(background: CanvasBackground?) {
        if (newCanvasBackground == background) return
        newCanvasBackground = background
        onSaveNewCanvasBackground?.invoke(background)
    }

    /** Latch a stylus side button that arrived as a key event, so the pen behaves as on a note. */
    fun onStylusButtonKey(keyCode: Int, down: Boolean): Boolean =
        interaction.onStylusButtonKey(keyCode, down)

    // --- drawing ---

    /** The stroke whose settled runs are already in the scene's wet buffer, by identity. */
    private var wetOwner: Stroke? = null

    /** Ribbon points of [wetOwner] already meshed into it, and the arc those points spent. */
    private var wetMeshed = 0
    private var wetArc = 0.0

    /** Whether this stroke is being painted into the front buffer rather than into the scene. */
    private var frontInk = false

    /** Points a run holds, which differs between the two paths. */
    private var runPoints = WET_RUN_POINTS

    /** Whether this stroke's route has been chosen; it needs one meshed tail to look at. */
    private var frontDecided = false

    /**
     * Committed strokes whose triangles are waiting for the front buffer to go opaque.
     *
     * More than one when strokes joined each other on the pad, which is what a hand quicker than
     * the handover produces.
     */
    private var heldItems: List<CanvasItem> = emptyList()

    /** Bumped by anything that outdates a handover in flight, so a stale capture cannot land. */
    @Volatile
    private var handoffGen = 0

    /**
     * Whether ink given back to the scene is still only in its buffers and not yet on the glass.
     *
     * Being handed over is not the same as being shown, and a wipe inside that window is a blink.
     */
    private var awaitingPublish = false

    /** The tail as it was last meshed, which a stroke joining this one has to settle first. */
    private var wetTail: List<MeshPart> = emptyList()

    /** [wetTail] of the stroke just committed, waiting for a joiner or for the handover. */
    private var handoverTail: List<MeshPart> = emptyList()

    private val mainHandler = android.os.Handler(appContext.mainLooper)

    /**
     * Hand the stroke under the pen to the scene, in two pieces where the pen allows it.
     *
     * Re-meshing and re-uploading the whole ribbon on every sample makes a frame cost what the
     * stroke has already laid down, so a long one falls behind the hand. Instead the run that has
     * stopped moving is uploaded once, [WET_RUN_POINTS] at a time and never again, and only the
     * few points still in play are rebuilt each frame. The two runs overlap by a point so the quad
     * bridging them belongs to the later one and no gap can open on the join.
     *
     * Ink the runs cannot simply be laid over each other — neon, whose halos would compound where
     * they meet, and the highlighter, which is composited at its own alpha — is meshed whole, as
     * are the taper pen and the straight-line tools, which have no settled run to speak of.
     */
    /** The stroke only the front buffer is showing, drawn in viewport space: a copy of [view] lacks it. */
    fun paintFrontInk(r: com.neddy.nnotes.core.pal.Renderer) {
        val stroke = wetOwner?.takeIf { frontInk } ?: return
        r.withSave {
            r.scale(viewport.zoom, viewport.zoom)
            r.translate(-viewport.scrollX, -viewport.scrollY)
            stroke.paint(r)
        }
    }

    private fun publishWetStroke(stroke: Stroke?) {
        // Pen back down under the wand: the held batch goes solid again, so a long stroke cannot
        // outlive a fade that had already started.
        if (wandEnabled && stroke != null && stroke !== wandLive) {
            wandLive = stroke
            solidifyFading()
        }
        if (stroke == null) {
            endFrontInk()
            forgetWetStroke()
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            return
        }
        val ribbon = stroke.wetRibbon
        if (ribbon == null || !stroke.wetCacheable) {
            endFrontInk()
            forgetWetStroke()
            val meshed = ItemMesher.mesh(stroke) ?: return
            // Every run, not just the first: a neon stroke is a halo, a lit body and a white core,
            // and keeping only one of them left the wet stroke invisible until the pen lifted.
            scene.setWetParts(meshed.parts, meshed.bounds)
            return
        }
        if (wetOwner !== stroke) {
            endFrontInk()
            forgetWetStroke()
            wetOwner = stroke
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            frontDecided = false
            runPoints = WET_RUN_POINTS
        }
        val bounds = stroke.paintBounds()
        val settled = ribbon.settledCount
        if (settled - wetMeshed >= runPoints) {
            val from = (wetMeshed - 1).coerceAtLeast(0)
            ItemMesher.meshRun(stroke, ribbon, from, settled - from, wetArc)?.let {
                if (frontInk) pad.appendRun(listOf(it)) else scene.appendWetRun(listOf(it), bounds)
            }
            for (k in from + 1 until settled) {
                wetArc += kotlin.math.hypot(ribbon.cx(k) - ribbon.cx(k - 1), ribbon.cy(k) - ribbon.cy(k - 1))
            }
            wetMeshed = settled
        }
        val tailFrom = (wetMeshed - 1).coerceAtLeast(0)
        val tail = ItemMesher.meshRun(stroke, ribbon, tailFrom, ribbon.pointCount - tailFrom, wetArc)
        val parts = if (tail == null) emptyList() else listOf(tail)
        if (!frontDecided) decideFrontInk(stroke, parts)
        wetTail = parts
        if (frontInk) pad.setTail(parts) else scene.setWetTail(parts, bounds)
    }

    /**
     * Whether this stroke can go on the front buffer, decided from what it meshes to rather than
     * from the tool.
     *
     * The pad has no copy of what is under it, so anything that composites against the page cannot
     * live there: a stencilled translucent pass, or a halo. Plain triangles can, and that is what
     * a pen and a pencil are.
     */
    private fun decideFrontInk(stroke: Stroke, parts: List<MeshPart>) {
        frontDecided = true
        // Turned off for this device, so there is no pad to consult and nothing to time against it.
        if (!pad.frontBuffering) return
        if (parts.isEmpty() || parts.any { it.pass != InkPass.OPAQUE }) return
        if (joinFrontInk()) return
        // Nothing joined, so the pad has to be wiped for this stroke, and whatever it was showing
        // has to be on the glass first. Being handed over is not that: the scene has the triangles,
        // but the frame carrying them may still be out, and a handover a moment ago is exactly the
        // case where it is.
        if (heldItems.isNotEmpty() || awaitingPublish) return waitToStartFrontInk(stroke)
        takePad(stroke)
    }

    /**
     * Lay this stroke over the ones the pad is still holding, on the same view.
     *
     * A hand that comes back down inside the handover is quicker than the handover is, and wiping
     * the pad for it would take ink off the glass that the canvas has not drawn yet. The pad keeps
     * every pixel instead; only the tail changes hands, and it is settled into a run first because
     * this stroke's own tail replaces it. One handover at the end covers every stroke in the run.
     */
    private fun joinFrontInk(): Boolean {
        if (heldItems.isEmpty() || !roomToJoin()) return false
        if (!pad.extendStroke(viewport.scrollX, viewport.scrollY, viewport.zoom)) return false
        // The capture the last stroke started is of a box this one is about to grow past.
        handoffGen++
        if (handoverTail.isNotEmpty()) pad.appendRun(handoverTail)
        handoverTail = emptyList()
        pad.setTail(emptyList())
        frontInk = true
        runPoints = FRONT_RUN_POINTS
        view.setUnbufferedStylus(true)
        return true
    }

    /**
     * Whether the pad may grow any further.
     *
     * The handover ends with an opaque copy of the canvas under the whole run, and the canvas is
     * frozen behind it for a few refreshes. A sliver of it is invisible; most of the screen is not.
     */
    private fun roomToJoin(): Boolean {
        val box = pad.strokeBox() ?: return true
        val seen = view.width.toLong() * view.height
        return seen <= 0L || box.width().toLong() * box.height() * 2 <= seen
    }

    /**
     * Take the pad once the canvas has published the ink it was showing.
     *
     * The canvas has to have published the last stroke, and then the pad has to come *down*: a
     * committed frame is only queued, and a wipe of a front buffer is on the glass at the next
     * scanout whatever the canvas has queued, so wiping on the commit still drops the stroke for the
     * refresh in between. Hiding is a transaction, latched like a buffer, so both layers change in
     * one composite. The stroke goes into the scene's wet buffer until then, as every stroke does
     * before it is decided, and is taken back out when the pad takes over.
     */
    private fun waitToStartFrontInk(stroke: Stroke) {
        settleHeld()
        val gen = handoffGen
        view.publishThen {
            mainHandler.post {
                // A moved generation means another stroke has taken the pad and is answerable for it.
                if (gen == handoffGen) takePad(stroke)
            }
        }
    }

    /**
     * Take the pad, once it is down.
     *
     * Never by clearing it where it stands. A wipe of a front buffer is on the glass at the next
     * scanout whatever the canvas has queued, and a frame the canvas has *committed* is only queued:
     * it is latched a vsync later. So a wipe timed against a commit still drops whatever the pad was
     * showing for the refresh in between, which is the blink. Hiding is a transaction, latched like
     * a buffer, so both layers change in one composite; only then are the pixels this stroke's.
     */
    private fun takePad(stroke: Stroke) {
        // Already down, which is every stroke that starts after any sort of pause: take it here so
        // the caller's own publish is the first one, rather than re-entering it.
        if (!pad.showing) {
            startFrontInk()
            return
        }
        val gen = handoffGen
        pad.standDown {
            if (gen != handoffGen) return@standDown
            if (wetOwner !== stroke || !startFrontInk()) return@standDown pad.release()
            // Out of the scene's wet buffer and onto the pad, in that order.
            wetMeshed = 0
            wetArc = 0.0
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            publishWetStroke(stroke)
            view.publish()
        }
    }

    /** Give the held strokes to the scene, leaving the pad alone, and outdate any capture for them. */
    private fun settleHeld(): Boolean {
        handoffGen++
        val items = heldItems
        if (items.isEmpty()) return false
        heldItems = emptyList()
        handoverTail = emptyList()
        // One erased while it was held (a scribble over ink still on the pad) must not come back.
        for (item in items) if (document.holds(item)) pushItem(item)
        // Every handover tracks its own publication, whichever path settled: what the caller does
        // next is not what says when these triangles reached the glass.
        awaitingPublish = true
        view.publishThen { mainHandler.post { awaitingPublish = false } }
        return true
    }

    private fun startFrontInk(): Boolean {
        frontInk = pad.beginStroke(viewport.scrollX, viewport.scrollY, viewport.zoom, view.msaaSamples)
        if (!frontInk) return false
        // A shorter run on the front buffer, because there the tail is what a present has to clear
        // and rebuild, and its extent is the size of everything that present does.
        runPoints = FRONT_RUN_POINTS
        view.setUnbufferedStylus(true)
        return true
    }

    /** Give the ink back with nothing to hand over, for a stroke that was abandoned. */
    private fun endFrontInk() {
        if (!frontInk) return
        frontInk = false
        // Strokes that joined this one are still the pad's, and the pad is about to be wiped.
        settleHeld()
        view.setUnbufferedStylus(false)
        pad.endStroke()
    }

    private fun forgetWetStroke() {
        wetOwner = null
        wetMeshed = 0
        wetArc = 0.0
        wetTail = emptyList()
    }

    /**
     * Rebuild the chrome drawn over the content: the selection box and handles, or whichever
     * marquee a drag is sweeping out. It goes through the same transient buffer the wet stroke
     * uses, since inking and selecting can never happen at once.
     */
    private fun publishOverlay() {
        hasSelection = !selection.isEmpty
        refreshSelectionMenu()
        val accent = palette?.selectionAccent(view.paperColor) ?: InkPalette.DEFAULT
        val zoom = viewport.zoom
        // A lasso drag owns the buffer on its own: it clears the selection when it starts and no
        // marquee can be out at the same time, so nothing else needs a place in the same publish.
        if (publishLasso(zoom, accent)) return
        lassoSettled = 0
        val parts = ArrayList<MeshPart>(3)
        var bounds: Rect? = null
        // A shape or connector being drawn sits under the chrome, in the same buffer.
        pendingItem?.let { item ->
            ItemMesher.mesh(item)?.let { m ->
                parts += m.parts
                bounds = m.bounds
            }
        }
        if (interaction.marking) {
            val marks = interaction.connectionMarks()
            val hot = interaction.connectHot
            parts += OverlayTessellator.connectionMarks(marks, hot, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE)
            val pad = OverlayTessellator.HOT_PX / zoom
            for (p in marks + hot) bounds = (bounds ?: Rect(p.x, p.y, 0.0, 0.0)).union(Rect(p.x - pad, p.y - pad, 2 * pad, 2 * pad))
        }
        interaction.bandRect?.let {
            if (interaction.mode == CanvasPointerMode.INSERT_SPACE) {
                // The lines run across the view and stop short of its sides.
                val view = viewport.visibleContentRect()
                val m = INSERT_LINE_INSET_DP * devicePxPerDp / zoom
                val span = Rect(view.left + m, view.top + m, (view.w - 2 * m).coerceAtLeast(0.0), (view.h - 2 * m).coerceAtLeast(0.0))
                parts += OverlayTessellator.spaceLines(it, span, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE, devicePxPerDp)
                bounds = view
            } else {
                parts += OverlayTessellator.band(it, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE, devicePxPerDp)
                bounds = it.outset(4.0 / zoom)
            }
        }
        val margin = OverlayTessellator.FRAME_MARGIN_PX / zoom
        interaction.connectorChrome()?.let { cc ->
            parts += OverlayTessellator.connectorChrome(cc.ends, cc.segments, cc.waypoints, cc.midpoints, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE)
            val pad = OverlayTessellator.END_PX / zoom
            for (p in cc.ends.map { it.first } + cc.segments + cc.waypoints + cc.midpoints) {
                bounds = (bounds ?: Rect(p.x, p.y, 0.0, 0.0)).union(Rect(p.x - pad, p.y - pad, 2 * pad, 2 * pad))
            }
        }
        selection.chromeBox(margin)?.let { box ->
            // A lone shape also shows the dots that edit its points, except while a drag carries it.
            val shape = (selection.items.singleOrNull() as? ShapeItem)?.takeIf { interaction.showsEditDots }
            parts += OverlayTessellator.selection(
                box, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE, devicePxPerDp,
                handles = selection.handles(margin, zoom),
                vertexDots = shape?.vertexDots()?.map { it.at }.orEmpty(),
                edgeDots = shape?.edgeDots(OverlayTessellator.EDGE_DOT_MIN_PX / zoom)?.map { it.at }.orEmpty(),
                knobs = shape?.knobDots().orEmpty(),
                moveGrip = selection.moveGrip(zoom, OverlayTessellator.GRIP_ARM_PX / zoom, margin),
                onAccent = palette?.onSelectionAccent(view.paperColor) ?: com.neddy.nnotes.core.model.Rgba(255, 255, 255, 255),
                grip = selection.turns,
            )
            val b = OverlayTessellator.selectionBounds(box, zoom)
            bounds = bounds?.union(b) ?: b
        }
        if (parts.isEmpty()) {
            scene.setWet(null, InkPalette.DEFAULT, InkPass.OPAQUE, Rect(0.0, 0.0, 0.0, 0.0))
        } else {
            scene.setWetParts(parts, bounds ?: Rect(0.0, 0.0, 0.0, 0.0))
        }
        view.publish()
    }

    /** Lasso vertices already in the scene's settled runs; 0 when no lasso owns the buffer. */
    private var lassoSettled = 0

    /** The zoom those runs were tessellated at, since the marquee's width is an on-screen one. */
    private var lassoZoom = 0.0

    /** Running bounds of the lasso, and how many of its points are in them. */
    private var lassoBounds = Rect(0.0, 0.0, 0.0, 0.0)
    private var lassoBounded = 0

    /** Arc the settled runs spent, which is where the dash pattern has got to. */
    private var lassoArc = 0.0

    /**
     * Publish the lasso as runs and a moving tail, and say whether it took the buffer.
     *
     * A lasso is a polyline that only grows at its end, and the marquee gives every vertex a disc
     * of its own, so rebuilding the loop on every touch sample costs the whole loop again: a long
     * one reached tens of thousands of triangles re-tessellated and re-uploaded at the pen's full
     * rate, and the drag got heavier the longer it ran. The settled stretch is uploaded once and
     * never rewritten and only the last few points are rebuilt, so a sample costs the same at the
     * end of a lasso as at its start.
     */
    private fun publishLasso(zoom: Double, accent: Rgba): Boolean {
        val points = interaction.lassoPoints
        if (points.size < 2 || zoom <= 0.0) return false
        // The marquee's width is an on-screen one, so a zoom would restate every run already up.
        // Nothing can zoom under a lasso, but starting over is the honest way to say so. A list
        // shorter than what is already published is a lasso that restarted, and starts over too.
        if (lassoSettled == 0 || points.size < lassoSettled || zoom != lassoZoom) {
            scene.setWetParts(emptyList(), EMPTY_RECT)
            lassoZoom = zoom
            lassoSettled = 1
            lassoBounded = 0
            lassoArc = 0.0
            lassoBounds = Rect(points[0].x, points[0].y, 0.0, 0.0)
        }
        while (lassoBounded < points.size) {
            val p = points[lassoBounded++]
            lassoBounds = lassoBounds.union(Rect(p.x, p.y, 0.0, 0.0))
        }
        val bounds = lassoBounds.outset(4.0 / zoom)
        if (points.size - lassoSettled >= LASSO_RUN_POINTS) {
            // From one point back, so the segment bridging this run to the last one is drawn. The
            // arc is measured through that same point, so it is both the phase this run starts at
            // and, once its own length is added, the phase the tail starts at.
            val from = lassoSettled - 1
            val run = OverlayTessellator.lassoRun(
                points, from, points.size - from, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE,
                lassoArc, devicePxPerDp,
            )
            if (run.isNotEmpty()) scene.appendWetRun(run, bounds)
            for (k in from + 1 until points.size) {
                lassoArc += points[k].distanceTo(points[k - 1])
            }
            lassoSettled = points.size
        }
        scene.setWetTail(
            OverlayTessellator.lassoTail(
                points, lassoSettled - 1, zoom, accent, StrokeTessellator.DEFAULT_TOLERANCE,
                lassoArc, devicePxPerDp,
            ),
            bounds,
        )
        view.publish()
        return true
    }

    /** A finished selection drag: record it, if it changed anything. */
    private fun commitSelection(command: com.neddy.nnotes.core.history.Command?) {
        if (command == null) return
        history.push(command)
        markDirty()
        refresh()
        maybeSwitchBackAfterSelect()
    }

    /** The shape or connector being drawn, shown live under the chrome until it is committed. */
    private var pendingItem: CanvasItem? = null

    private fun publishPendingShape(item: CanvasItem?) {
        pendingItem = item
        publishOverlay()
    }

    /** Add a finished item and record the edit, the common tail of every creating tool; [key] is the layer that tool is kept to. */
    private fun commitItem(item: CanvasItem, key: String? = (item as? Stroke)?.config?.layerName) {
        // A highlighter kept behind goes under everything already drawn on its layer.
        val behind = item.isBehindHighlighter()
        val layers = document.layers
        val (layer, made) = layers.layerFor(key, layerActions.holdsLayers, onChange = layerActions::changed)
        item.layer = layer
        val at = if (behind) layers.bottomIndex(document.items, item.layer) else layers.slotFor(document.items, item)
        committingWetStroke = true
        try {
            document.add(at, item)
        } finally {
            committingWetStroke = false
        }
        history.push(withLayer(made, if (behind) com.neddy.nnotes.core.infinite.InsertCanvasItem(document, item, at) else AddCanvasItem(document, item)))
        markDirty()
        refresh()
    }

    /**
     * Insert an encoded image, centred on [atContent] or on the middle of the view. The bytes are
     * written to a file and the item keeps only that path, so a canvas full of photographs never
     * holds their pixels: each is decoded when drawn, at the size the screen can show.
     */
    fun insertImage(bytes: ByteArray, atContent: com.neddy.nnotes.core.geometry.Pt? = null, nudge: Int = 0): Boolean {
        val dir = imageDir ?: return false
        val file = runCatching {
            java.io.File.createTempFile("img", null, dir).apply { writeBytes(bytes) }
        }.getOrNull()
        val size = file?.let { imageCodec.probeFile(it.path) }
        if (file == null || size == null || size.width <= 0 || size.height <= 0) {
            file?.delete()
            return false
        }
        // Land it at a comfortable size for the current view rather than at its pixel size, which
        // on an unbounded canvas would be arbitrary.
        val turn = com.neddy.nnotes.platform.ImageDecoder.exifTurn(file.path)
        val (iw, ih) = if (turn % 180 != 0) size.height to size.width else size.width to size.height
        val visible = viewport.visibleContentRect()
        val maxW = visible.w * 0.6
        val maxH = visible.h * 0.6
        val scale = minOf(1.0, maxW / iw, maxH / ih)
        val w = iw * scale
        val h = ih * scale
        val step = nudge * visible.w * IMAGE_BATCH_STEP
        val centre = (atContent ?: viewport.centerContent) + com.neddy.nnotes.core.geometry.Pt(step, step)
        val rect = Rect(centre.x - w / 2.0, centre.y - h / 2.0, w, h)
        commitItem(ImageItem(ImageData(file, size.width, size.height), rect, orientation = turn))
        return true
    }

    /** Place [text] in a box in the middle of the view. */
    fun insertText(text: String) {
        val item = TextItem(Pt(0.0, 0.0), viewport.visibleContentRect().w * 0.8, text, rgba = null, measurer = textMeasurer, autoWidth = true)
        if (item.bounds().w > item.width) item.autoWidth = false
        val at = viewport.centerContent
        item.translate(at.x - item.bounds().w / 2.0, at.y - item.bounds().h / 2.0)
        commitItem(item)
    }

    /** Place [audio] as a pill in the middle of the view, sized for this zoom, selected so it can be dragged at once. */
    fun placeAudio(audio: com.neddy.nnotes.core.model.AudioData, name: String, rid: Int? = null): com.neddy.nnotes.core.model.AudioItem {
        val box = com.neddy.nnotes.core.model.AudioItem.boxAt(viewport.centerContent, document.dpi, viewport.zoom)
        // A recording keeps its own id, so the ink written during it stays tied, unless a pill took it meanwhile.
        val taken = rid != null && document.items.any { it is com.neddy.nnotes.core.model.AudioItem && it.rid == rid }
        val item = com.neddy.nnotes.core.model.AudioItem(audio, box, name, rid?.takeUnless { taken } ?: freshRecordingId(), textMeasurer)
        document.addOnLayer(item)
        history.push(AddCanvasItem(document, item))
        selection.select(listOf(item))
        markDirty()
        refresh()
        publishOverlay()
        return item
    }

    /** Shows a message to the user, with an optional button; the paged editor that owns this canvas sets it. */
    var onMessage: ((String, Pair<String, () -> Unit>?) -> Unit)? = null

    override fun audioRepaint(item: com.neddy.nnotes.core.model.AudioItem) = audioChanged(item, save = false)

    override fun holdsAudio(item: com.neddy.nnotes.core.model.AudioItem): Boolean = document.containsRef(item)

    override fun audioPositionKey(rid: Int): String? = document.path?.let { "$it#$rid" }

    override fun audioFailed() {
        onMessage?.invoke(appContext.getString(com.neddy.nnotes.R.string.err_audio_unplayable), null)
    }

    override fun audioBusy() {
        onMessage?.invoke(appContext.getString(com.neddy.nnotes.R.string.audio_off_while_recording), null)
    }

    override fun freshRecordingId(): Int = com.neddy.nnotes.core.audio.RecordingIds.next(document.items)

    override fun placeRecording(audio: com.neddy.nnotes.core.model.AudioData, name: String, rid: Int) = placeAudio(audio, name, rid)

    override fun recordingMoved(item: com.neddy.nnotes.core.model.AudioItem, audio: com.neddy.nnotes.core.model.AudioData) {
        if (!document.containsRef(item)) return
        item.audio = audio
        audioChanged(item)
    }

    override val recordingHome: com.neddy.nnotes.core.audio.RecordingHome
        get() = document.path.let { com.neddy.nnotes.core.audio.RecordingHome(if (it != null) "canvas|${com.neddy.nnotes.platform.PdfExports.keyOf(it)}" else "canvas-session", it, title) }

    /** Place recordings a crash left behind for this canvas, once it has a size to place them in the middle of. */
    fun recoverRecordings(fromSession: Boolean) {
        // The bare path is what earlier versions filed a canvas's recording under.
        AudioRecording.opened(this, listOfNotNull(recordingHome.key.takeIf { document.path != null }, document.path?.let { "canvas|$it" }, "canvas-session".takeIf { fromSession }))
        placeLeftRecordings()
    }

    private fun placeLeftRecordings(tries: Int = 0) {
        view.postDelayed({
            if (view.width <= 0 || view.height <= 0) {
                if (tries < 40) placeLeftRecordings(tries + 1)
                return@postDelayed
            }
            AudioRecording.recover(this)
        }, 250L)
    }

    override fun recordingMessage(text: String, action: Pair<String, () -> Unit>?) {
        onMessage?.invoke(text, action)
    }

    override val recordingDir: java.io.File get() = imageDir ?: appContext.filesDir

    /**
     * A finger tap at [at] on a pill plays it (see [AudioPlayback.tap]); during playback a tap on ink
     * written during that recording plays from a little before it. False when neither is there.
     */
    fun tapAudio(at: Pt): Boolean {
        val reach = INK_TAP_DP * devicePxPerDp / viewport.zoom
        val near = document.itemsIn(Rect(at.x - reach, at.y - reach, 2 * reach, 2 * reach)).shownOn(document.layers)
        val item = near.lastOrNull { it is com.neddy.nnotes.core.model.AudioItem && it.contains(at) } as? com.neddy.nnotes.core.model.AudioItem
        if (item != null) {
            AudioPlayback.tap(this, item, at)
            return true
        }
        val s = AudioPlayback.session?.takeIf { it.owner === this } ?: return false
        val ink = near.lastOrNull { it.sync?.rid == s.item.rid && (it.contains(at) || it.intersectsCircle(at.x, at.y, reach)) } ?: return false
        AudioPlayback.playFromMoment(ink.sync!!.ms)
        return true
    }

    /** The playing recording's items in moment order, kept until the canvas changes. */
    private var syncIndex: com.neddy.nnotes.core.audio.SyncIndex<Unit>? = null
    private var syncIndexRevision = -1

    /** Bumped by every item added, removed or reloaded, so the index above knows it is stale. */
    private var itemsRevision = 0

    private fun syncIndexFor(rid: Int): com.neddy.nnotes.core.audio.SyncIndex<Unit> {
        syncIndex?.takeIf { it.rid == rid && syncIndexRevision == itemsRevision }?.let { return it }
        return com.neddy.nnotes.core.audio.SyncIndex(rid, document.items.filter { it.sync?.rid == rid }.map { Unit to it }).also {
            syncIndex = it
            syncIndexRevision = itemsRevision
        }
    }

    override fun audioPlayhead(rid: Int?, from: Int, to: Int) {
        val prev = scene.fade
        val next = rid?.let { com.neddy.nnotes.core.audio.InkFade(it, to) }
        scene.fade = next
        if (prev == null && next == null) return
        // A fade is two uniforms' worth of work on this canvas, so a frame is drawn only when it changes what shows.
        if (prev != null && next != null && prev.rid == next.rid) {
            val crossed = syncIndexFor(next.rid).between(minOf(from, to), maxOf(from, to))
            if (crossed.isEmpty()) return
            if (to > from && AudioPlayback.follow && AudioPlayback.session?.playing == true) followInk(crossed.last().item)
        }
        view.publish()
    }

    /** Bring ink the playback just reached into the middle of the view, the zoom kept; nothing when it is on screen. */
    private fun followInk(item: CanvasItem) {
        val b = item.paintBounds()
        val v = viewport.visibleContentRect()
        if (v.contains(b.topLeft) && v.contains(Pt(b.right, b.bottom))) return
        viewport.centerOn(b.centerX, b.centerY)
        onViewChanged()
    }

    override fun selectedTextBox(): TextItem? = (selection.items.singleOrNull() as? TextItem)?.takeUnless { it.locked }

    override fun editSelectedTextBox() {
        val box = selectedTextBox()?.takeUnless { it.math } ?: return
        if (tool != Tool.TEXT_BOX) armTool(Tool.TEXT_BOX)
        startBoxEdit(box, isNew = false)
    }

    override val selectionIsText: Boolean get() = selectedTextBox()?.math == false
    override fun editSelectionText() = editSelectedTextBox()

    private var boxStyleWas: Pair<TextItem, com.neddy.nnotes.core.model.BoxStyle>? = null

    /** Frame the selected box; a [preview] skips history, and the next call records all since as one step. */
    override fun setSelectedBoxStyle(style: com.neddy.nnotes.core.model.BoxStyle, preview: Boolean) {
        val box = selectedTextBox() ?: return
        val was = boxStyleWas?.takeIf { it.first === box }?.second ?: box.box
        box.box = style
        boxStyleWas = if (preview) box to was else null
        if (!preview && style != was) {
            history.push(OnCanvas(document, com.neddy.nnotes.core.history.RestyleBox(box, was, style), listOf(box)))
            markDirty()
        }
        selection.itemChanged(box)
        refresh()
        publishOverlay()
    }

    override val selectionMath: String? get() = selectedTextBox()?.takeIf { it.math }?.text

    /** Retype the selected formula's LaTeX as one undo step; false when it does not set. */
    override fun setSelectionMath(latex: String): Boolean {
        val box = selectedTextBox()?.takeIf { it.math } ?: return false
        val old = box.text
        box.text = latex
        val set = box.mathBox()
        if (set == null) {
            box.text = old
            return false
        }
        box.width = set.width
        history.push(OnCanvas(document, com.neddy.nnotes.core.history.EditText(box, old, latex, null), listOf(box)))
        selection.itemChanged(box)
        markDirty()
        refresh()
        publishOverlay()
        return true
    }

    override fun selectedAudio(): com.neddy.nnotes.core.model.AudioItem? = selection.items.singleOrNull() as? com.neddy.nnotes.core.model.AudioItem

    override fun playSelectedAudio() {
        val item = selectedAudio() ?: return
        val s = AudioPlayback.session
        if (s != null && s.item === item) AudioPlayback.toggle() else AudioPlayback.open(this, item)
    }

    override fun renameSelectedAudio(name: String) {
        val item = selectedAudio() ?: return
        val next = name.trim()
        if (next.isEmpty() || next == item.name) return
        val command = OnCanvas(document, com.neddy.nnotes.core.history.RenameAudio(item, item.name, next), listOf(item))
        command.redo()
        history.push(command)
        markDirty()
        refresh()
    }

    override fun unlinkSelectedAudio() {
        val item = selectedAudio() ?: return
        val marks = document.items.mapNotNull { it.sync?.takeIf { m -> m.rid == item.rid }?.let { m -> it to m } }
        if (marks.isEmpty()) {
            onMessage?.invoke(appContext.getString(com.neddy.nnotes.R.string.audio_nothing_linked), null)
            return
        }
        val command = com.neddy.nnotes.core.history.UnlinkSync(marks)
        command.redo()
        history.push(command)
        itemsRevision++
        markDirty()
        refresh()
        view.publish()
        onMessage?.invoke(appContext.getString(com.neddy.nnotes.R.string.audio_unlinked), appContext.getString(com.neddy.nnotes.R.string.undo) to { undo() })
    }

    /** [item] changed how it looks (its waveform arrived, or playback moved): mesh it again and keep the change. */
    fun audioChanged(item: com.neddy.nnotes.core.model.AudioItem, save: Boolean = true) {
        if (document.items.none { it === item }) return
        document.itemsChanged(listOf(item))
        if (save) markDirty()
        view.publish()
    }

    /** Pen up on an eraser drag: the whole drag is one undoable edit, however much it cut. */
    private fun commitErase(session: EraseSession) {
        val command = session.buildCommand() ?: return
        history.push(command)
        markDirty()
        refresh()
        view.publish()
    }

    /**
     * A scribble over ink: it joins the document and leaves again with what it took, as two undo
     * steps, so one undo says "that was not an erase" and gives both back.
     */
    private fun commitScribbleErase(stroke: Stroke, taken: List<CanvasItem>) {
        document.addOnLayer(stroke)
        history.push(AddCanvasItem(document, stroke))
        val erase = EraseCanvasItems.capture(document, taken + stroke)
        erase.redo()
        history.push(erase)
        markDirty()
        refresh()
        view.publish()
        runCatching { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
    }

    /** Pen up: the finished stroke joins the document, and the edit joins the undo stack. */
    private fun commitStroke(stroke: Stroke) {
        // The commit message releases the wet buffers on the GL thread, so forget what was in them.
        val tail = wetTail
        forgetWetStroke()
        val front = frontInk
        frontInk = false
        if (!front) {
            if (wandEnabled && stroke.tool.isStroke) holdEphemeral(stroke) else commitItem(stroke)
            return
        }
        pad.freeze()
        // The tail was never settled into a run, so a stroke that joins this one has to do it.
        handoverTail = tail
        view.setUnbufferedStylus(false)
        // The wand's ink never becomes a committed item, so there is nothing to hand it over to.
        if (wandEnabled && stroke.tool.isStroke) {
            holdEphemeral(stroke)
            settleHeld()
            val gen = handoffGen
            view.publishThen { if (gen == handoffGen) pad.release() }
            return
        }
        // A capture in flight was started for a run this stroke has since grown.
        handoffGen++
        // Its triangles are held until the pad is opaque, so the canvas cannot draw the stroke
        // while the pad is also showing it. Everything else about the commit happens now.
        heldItems = heldItems + stroke
        commitItem(stroke)
        captureBehindStroke()
    }

    /**
     * Take the canvas as it stands, put it behind the ink on the pad, and only then hand over.
     *
     * This is the step that makes the handover free rather than timed. Until it runs the pad is
     * transparent and the screen is the two layers together, so hiding the pad has to be raced
     * against the canvas drawing the committed stroke, and one refresh either way is a blink or a
     * doubled antialiased edge. Once the capture is behind the ink the pad holds that composite
     * opaquely, the canvas underneath can change unseen, and the hide lands wherever it likes.
     *
     * Every failure path ends the same way, because a handover that is merely timed is far better
     * than a stroke that never reaches the canvas.
     */
    private fun captureBehindStroke() {
        val box = pad.strokeBox()
        if (box == null || box.width() <= 0 || box.height() <= 0) return handOffStroke()
        val capture = try {
            android.graphics.Bitmap.createBitmap(
                box.width(), box.height(), android.graphics.Bitmap.Config.ARGB_8888,
            )
        } catch (e: OutOfMemoryError) {
            return handOffStroke()
        }
        val gen = handoffGen
        // However the capture goes, the stroke reaches the canvas: late is a blink, never is a
        // lost stroke. One Runnable, held, because a fresh method reference cannot be cancelled.
        val timeout = Runnable { if (gen == handoffGen) handOffStroke() }
        mainHandler.postDelayed(timeout, CAPTURE_TIMEOUT_MS)
        android.view.PixelCopy.request(view, box, capture, { result ->
            mainHandler.removeCallbacks(timeout)
            if (gen != handoffGen) return@request
            if (result != android.view.PixelCopy.SUCCESS) return@request handOffStroke()
            pad.coverWith(capture, box) { if (gen == handoffGen) handOffStroke() }
        }, mainHandler)
    }

    /** Let the held strokes reach the canvas, and take the pad down once that frame is out. */
    private fun handOffStroke() {
        if (!settleHeld()) return
        // The wait is a frame long, which is long enough for a new stroke to have taken the pad.
        // Its ink would then be the only copy on screen, and this would wipe it.
        val gen = handoffGen
        view.publishThen { if (gen == handoffGen) pad.release() }
    }

    // --- disappearing ink (magic wand) ---

    /** A held stroke and the triangles it was meshed into once, recoloured as the batch fades. */
    private class FadingStroke(val stroke: Stroke, val meshed: MeshedItem)

    private val fadingStrokes = mutableListOf<FadingStroke>()
    private var fadeAlpha = 1.0
    private var fading = false
    private var fadeStartMs = 0L
    private var fadeTimer: Runnable? = null

    /** The stroke the wand last saw under the pen, so the next one can re-solidify the batch. */
    private var wandLive: Stroke? = null
    private val fadeHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val choreographer by lazy { android.view.Choreographer.getInstance() }
    private val fadeFrame = android.view.Choreographer.FrameCallback { t -> stepFade(t) }

    /**
     * Pen up under the wand: hold the stroke rather than file it.
     *
     * It is handed to the renderer like any committed item, but never to the document — so it
     * draws, culls and blends exactly as ink does while touching no model, no history, no autosave
     * and nothing on disk. It is meshed once here and only recoloured as it melts, so a fading
     * batch costs an upload a frame instead of a tessellation.
     */
    private fun holdEphemeral(stroke: Stroke) {
        val meshed = ItemMesher.mesh(stroke)
        if (meshed == null || meshed.isEmpty) {
            scene.setWetParts(emptyList(), Rect(0.0, 0.0, 0.0, 0.0))
            view.publish()
            return
        }
        fadingStrokes.add(FadingStroke(stroke, meshed))
        // clearsWet releases the buffer under the pen in the same message this stroke arrives in,
        // so no frame can fall between the two and blink.
        scene.upsert(stroke, meshed.parts, meshed.bounds, clearsWet = true)
        solidifyFading()
        view.publish()
    }

    /** Put the batch back to full strength and restart the hold, so it melts only once drawing
     *  has paused. A no-op when nothing is being held. */
    private fun solidifyFading() {
        if (fadingStrokes.isEmpty()) return
        fading = false
        if (fadeAlpha != 1.0) {
            fadeAlpha = 1.0
            republishFading()
        }
        scheduleFade()
    }

    /** Drop the held batch and stop any pending or running fade. */
    private fun clearFading() {
        cancelFadeTimer()
        fading = false
        fadeAlpha = 1.0
        wandLive = null
        if (fadingStrokes.isEmpty()) return
        for (f in fadingStrokes) scene.remove(f.stroke)
        fadingStrokes.clear()
        view.publish()
    }

    private fun scheduleFade() {
        cancelFadeTimer()
        val r = Runnable { startFade() }
        fadeTimer = r
        fadeHandler.postDelayed(r, InteractionController.WAND_HOLD_MS)
    }

    private fun cancelFadeTimer() {
        fadeTimer?.let { fadeHandler.removeCallbacks(it) }
        fadeTimer = null
    }

    private fun startFade() {
        fadeTimer = null
        if (fadingStrokes.isEmpty()) return
        fading = true
        fadeAlpha = 1.0
        fadeStartMs = System.nanoTime() / 1_000_000L
        choreographer.postFrameCallback(fadeFrame)
    }

    private fun stepFade(frameTimeNanos: Long) {
        if (!fading) return
        val now = frameTimeNanos / 1_000_000L
        val t = ((now - fadeStartMs) / InteractionController.WAND_FADE_MS).coerceIn(0.0, 1.0)
        fadeAlpha = (1.0 - t) * (1.0 - t) // ease-out, so the batch melts rather than blinking off
        if (t >= 1.0) {
            for (f in fadingStrokes) scene.remove(f.stroke)
            fadingStrokes.clear()
            fadeAlpha = 1.0
            fading = false
        } else {
            republishFading()
        }
        view.publish()
        if (fading) choreographer.postFrameCallback(fadeFrame)
    }

    /** Re-file every held stroke at the current alpha, from the triangles it already has. */
    private fun republishFading() {
        for (f in fadingStrokes) {
            scene.upsert(f.stroke, f.meshed.parts.map { fadedPart(it, fadeAlpha) }, f.meshed.bounds)
        }
    }

    /** One meshed run at [alpha] of its own opacity; neon's halos dim with the ink they come from. */
    private fun fadedPart(part: MeshPart, alpha: Double): MeshPart {
        if (alpha >= 1.0) return part
        val g = part.glow
        return MeshPart(
            part.mesh,
            part.color.scaledAlpha(alpha),
            part.pass,
            if (g == null) {
                null
            } else {
                GlowSpec(
                    g.wideRadius, g.wideAlpha * alpha, g.tightRadius, g.tightAlpha * alpha,
                    g.bodyColor.scaledAlpha(alpha), g.coreColor.scaledAlpha(alpha), g.coreScale,
                )
            },
        )
    }

    private fun Rgba.scaledAlpha(f: Double): Rgba = withAlpha((a * f).toInt().coerceIn(0, 255))

    private fun markDirty() {
        document.dirty = true
        onContentChanged?.invoke()
    }

    /** Adopt the app's pen preferences, so the canvas and the paged note behave the same. */
    fun applyInputPrefs(
        fingerDraws: Boolean,
        penButtonTool: Tool?,
        penButton2Tool: Tool?,
        zoomLockPan: String,
        detectShapes: Boolean,
        fingerTool: Tool = Tool.PAN,
        twoFingerTool: Tool? = null,
    ) {
        interaction.fingerDraws = fingerDraws
        interaction.fingerTool = fingerTool
        interaction.twoFingerTool = twoFingerTool
        interaction.penButtonTool = penButtonTool
        interaction.penButton2Tool = penButton2Tool
        interaction.zoomLockPan = zoomLockPan
        this.detectShapes = detectShapes
    }

    override fun toggleZoomLock() {
        zoomLocked = !zoomLocked
        interaction.zoomLocked = zoomLocked
    }

    /** Adopt the configured zoom range, then pull the current zoom back into it. */
    fun applyZoomRange(minPercent: Int, maxPercent: Int) {
        viewport.minZoom = (minPercent / 100.0).coerceAtLeast(0.0001)
        viewport.maxZoom = (maxPercent / 100.0).coerceAtLeast(viewport.minZoom)
        viewport.clampZoom()
        onViewChanged()
        view.publish()
    }

    /** Keyboard shortcuts. Only the ones that mean something without pages. */
    fun handleKeyDown(e: android.view.KeyEvent): Boolean {
        // An open label's field takes the keys; only Escape ends it.
        if (editingText) {
            if (e.keyCode != android.view.KeyEvent.KEYCODE_ESCAPE) return false
            commitText()
            return true
        }
        val ctrl = e.isCtrlPressed
        val shift = e.isShiftPressed
        when {
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z && shift -> redo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Z -> undo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_Y -> redo()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_A -> selectAll()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_C -> copySelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_X -> cutSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_V -> pasteClipboard()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_D -> duplicateSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_G -> if (shift) ungroupSelection() else groupSelection()
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_0 -> zoomToFit()
            ctrl && (e.keyCode == android.view.KeyEvent.KEYCODE_PLUS || e.keyCode == android.view.KeyEvent.KEYCODE_EQUALS) -> zoomBy(ZOOM_STEP)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_MINUS -> zoomBy(1.0 / ZOOM_STEP)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_RIGHT_BRACKET ->
                arrange(if (shift) com.neddy.nnotes.core.model.Arrange.FRONT else com.neddy.nnotes.core.model.Arrange.FORWARD)
            ctrl && e.keyCode == android.view.KeyEvent.KEYCODE_LEFT_BRACKET ->
                arrange(if (shift) com.neddy.nnotes.core.model.Arrange.BACK else com.neddy.nnotes.core.model.Arrange.BACKWARD)
            e.keyCode == android.view.KeyEvent.KEYCODE_DEL || e.keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL -> deleteSelection()
            e.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE -> interaction.clearSelection()
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT -> panStep(-1, 0)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> panStep(1, 0)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP -> panStep(0, -1)
            e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN -> panStep(0, 1)
            else -> return false
        }
        return true
    }

    /** Show more of the canvas toward ([dx], [dy]) by an eighth of the view, as the arrow keys do. */
    private fun panStep(dx: Int, dy: Int) {
        viewport.panByViewport(-dx * viewport.widthPx / PAN_STEPS, -dy * viewport.heightPx / PAN_STEPS)
        onViewChanged()
        view.publish()
    }

    /** Select everything unlocked on the canvas, which on an unbounded one means most of it. */
    fun selectAll() {
        if (document.isEmpty) return
        selection.select(document.items.filter { document.layers.reaches(it, configFor(Tool.SELECT).allLayers) })
        armTool(Tool.SELECT)
        publishOverlay()
    }

    fun zoomBy(factor: Double) {
        if (zoomLocked) return
        viewport.zoomAroundCenter(viewport.zoom * factor)
        onViewChanged()
        view.publish()
    }

    fun setZoom(scale: Float) {
        if (zoomLocked) return
        viewport.zoomAroundCenter(scale.toDouble())
        onViewChanged()
        view.publish()
    }

    private var palette: Palette? = null

    /** Adopt the chrome's palette, so the paper and the selection accent match the rest of the app. */
    fun applyPalette(palette: Palette) {
        this.palette = palette
        setPaper(document.background.paperColor ?: palette.paper)
        view.accent = palette.accent
        // The pills are meshed in the accent, so a new one means new triangles for each.
        val look = com.neddy.nnotes.core.model.AudioLook.current
        if (look != meshedAudioLook) {
            meshedAudioLook = look
            for (item in document.items) if (item is com.neddy.nnotes.core.model.AudioItem) pushItem(item)
            view.publish()
        }
    }

    /** The look the canvas's pills were last meshed in. */
    private var meshedAudioLook: com.neddy.nnotes.core.model.AudioLook? = null

    // --- documents ---

    fun replaceDocument(next: InfiniteDocument) {
        AudioRecording.leave(this)
        AudioPlayback.closeFor(this)
        clearFading() // whatever was melting belongs to the outgoing canvas
        // An open label belongs to the outgoing canvas too; its history goes with it.
        editingLabel?.labelHidden = false
        editingLabel = null
        labelBefore = null
        editingBox = null
        boxBefore = null
        editingField = null
        textBar = null
        document.listener = null
        document = next
        next.listener = modelListener
        selection = CanvasSelection(next)
        hasSelection = false
        history.clear()
        interaction.resetGestureState()
        view.background = next.background
        view.paperColor = next.background.paperColor ?: view.paperColor
        // Its boxes were laid out as read, before this paper was known.
        for (item in next.items) if (item is TextItem) item.reflow()
        rebuildScene()
        appliedInitialView = false
        applyInitialView()
        refresh()
        view.publish()
    }

    /** Puts back the undo a canvas set aside took with it. */
    fun restoreUndo(stacks: History.Stacks) {
        history.restore(stacks)
        refresh()
    }

    // --- view ---

    private var appliedInitialView = false

    /**
     * Put the canvas where it was left, or on its content, or at the origin. Runs once the viewport
     * has a size, since both fitting and centring need one.
     */
    private fun applyInitialView() {
        if (appliedInitialView) return
        if (viewport.widthPx <= 0 || viewport.heightPx <= 0) return
        appliedInitialView = true
        val saved = document.lastView
        when {
            saved != null -> viewport.apply(saved)
            else -> document.contentBounds()?.let { viewport.fit(it) } ?: viewport.centerOn(0.0, 0.0)
        }
        onViewChanged()
        view.publish()
    }

    /** Frame every item on the canvas. */
    fun zoomToFit() {
        if (zoomLocked) return
        val bounds = document.contentBounds()
        if (bounds == null) {
            viewport.zoom = 1.0
            viewport.centerOn(0.0, 0.0)
        } else {
            viewport.fit(bounds)
        }
        onViewChanged()
        view.publish()
    }

    /** What a floating toolbar covers of the canvas, in px per edge; centring and fitting keep clear of it. */
    fun setToolbarCover(left: Double, top: Double, right: Double, bottom: Double) {
        val v = viewport
        if (v.insetLeft == left && v.insetTop == top && v.insetRight == right && v.insetBottom == bottom) return
        // What sat in the middle of the clear area stays in the middle as the area changes.
        val center = v.centerContent
        v.insetLeft = left
        v.insetTop = top
        v.insetRight = right
        v.insetBottom = bottom
        v.centerOn(center.x, center.y)
        onViewChanged()
        view.publish()
    }

    fun jumpTo(waypoint: Waypoint) {
        viewport.apply(waypoint)
        onViewChanged()
        view.publish()
    }

    /** Save the current view under [name], replacing any waypoint that already has it. */
    fun saveWaypoint(name: String) {
        val clean = Waypoint.sanitizeName(name)
        if (clean.isEmpty()) return
        document.waypoints.removeAll { it.name.equals(clean, ignoreCase = true) }
        document.waypoints.add(viewport.toWaypoint(clean))
        waypoints = document.waypoints.toList()
        markDirty()
    }

    fun removeWaypoint(waypoint: Waypoint) {
        document.waypoints.removeAll { it.name == waypoint.name }
        waypoints = document.waypoints.toList()
        markDirty()
    }

    private fun minimapPanel() = Minimap.panel(viewport.widthPx, viewport.heightPx, viewport.insetRight, viewport.insetBottom, view.minimapAt, minimapScale)

    /** A held minimap follows the finger, and on release sticks to a near edge and is remembered. */
    private fun dragMinimap(dx: Double, dy: Double, done: Boolean) {
        val panel = minimapPanel()
        fun place(snap: Boolean) = Minimap.placeAt(panel.left + dx, panel.top + dy, viewport.widthPx, viewport.heightPx, viewport.insetRight, viewport.insetBottom, snap, minimapScale)
        val at = place(done)
        view.minimapAt = at
        minimapLanding = if (done) null else place(true).takeIf { it != at }
            ?.let { Minimap.panel(viewport.widthPx, viewport.heightPx, viewport.insetRight, viewport.insetBottom, it, minimapScale) }
        if (done) minimapStore.edit().putFloat("rx", at.x.toFloat()).putFloat("ry", at.y.toFloat()).apply()
    }

    /** A tap on the minimap: centre the view on whatever was tapped. */
    fun minimapTap(vx: Double, vy: Double): Boolean {
        if (!minimapVisible) return false
        val panel = minimapPanel()
        if (!panel.contains(Pt(vx, vy))) return false
        val extent = Minimap.mappedExtent(document.contentBounds(), viewport.visibleContentRect())
        val target = Minimap.toContent(Pt(vx, vy), extent, panel)
        viewport.centerOn(target.x, target.y)
        onViewChanged()
        view.publish()
        return true
    }

    fun setBackground(background: CanvasBackground) {
        document.background = background
        view.background = background
        setPaper(background.paperColor ?: view.paperColor)
        markDirty()
    }

    /** Boxes following the theme take their text colour from the paper, so a new one reflows them. */
    private fun setPaper(color: Rgba) {
        if (color == view.paperColor) return
        view.paperColor = color
        for (item in document.items) if (item is TextItem) { item.reflow(); pushItem(item) }
        view.publish()
    }

    // --- history ---

    // History moves geometry the selection box cannot follow: an undone rotation puts the ink back
    // upright and leaves the box turned over it. The paged editor drops the selection for the same
    // reason, so both surfaces behave alike.
    fun undo() {
        commitText() // a label being typed is the first thing undo takes back
        history.undo()
        interaction.clearSelection()
        markDirty()
        refresh()
        view.publish()
    }

    fun redo() {
        commitText()
        history.redo()
        interaction.clearSelection()
        markDirty()
        refresh()
        view.publish()
    }

    private fun onViewChanged() {
        if (editingText) refreshField()
        // The connection marks are sized for the screen and only cover what is on it.
        if (interaction.marking) publishOverlay()
        document.lastView = viewport.toWaypoint()
        zoomPercent = Math.round(viewport.zoom * 100).toInt()
        // The menu is anchored in viewport pixels, so a pan or a zoom moves it.
        refreshSelectionMenu()
        // The minimap maps everything drawn, so its extent moves with the content, not the view.
        view.contentBounds = document.contentBounds()
    }

    private fun refresh() {
        title = document.title
        canUndo = history.canUndo
        canRedo = history.canRedo
        waypoints = document.waypoints.toList()
        view.contentBounds = document.contentBounds()
    }

    companion object {
        /** How far short of the view's sides the canvas Insert space lines stop, in dp. */
        const val INSERT_LINE_INSET_DP = 24.0

        /** Zoom step for the keyboard, matching a comfortable notch of a pinch. */
        const val ZOOM_STEP = 1.25

        /** An arrow key moves the view by this fraction of itself, as a divisor. */
        const val PAN_STEPS = 8.0

        /** Content pixels a duplicate lands from its original, so the copy is visibly a copy. */
        const val DUPLICATE_NUDGE = 24.0

        /** Longest a handover waits for a capture before giving the stroke back untimed. */
        const val CAPTURE_TIMEOUT_MS = 120L

        /**
         * Ribbon points that have to settle before the wet stroke gives the scene another run.
         * It sets both halves of the cost: the tail re-meshed each frame is at most this plus the
         * pen's own lookahead, and the runs a stroke leaves behind it are its length over this.
         * Uploading each point the moment it settled would be one buffer slice per sample.
         */
        const val WET_RUN_POINTS = 96

        /**
         * The same, for a stroke on the front buffer. Far shorter, because there the tail is what
         * a present has to clear and rebuild, and it sets the size of everything that present does.
         * At panel rate the nib moves about fourteen pixels between presents, so anything much
         * above this repaints ink that has not moved.
         */
        const val FRONT_RUN_POINTS = 8

        /** Lasso vertices a settled run holds; the tail is rebuilt on every sample. */
        const val LASSO_RUN_POINTS = 16

        private val EMPTY_RECT = Rect(0.0, 0.0, 0.0, 0.0)

        /** The box that stands in for a vector image while it meshes, or where it cannot be drawn. */
        val VECTOR_PLACEHOLDER = Rgba(128, 128, 128, 36)
    }
}
