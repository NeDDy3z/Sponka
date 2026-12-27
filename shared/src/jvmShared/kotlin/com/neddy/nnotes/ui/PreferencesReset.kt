package com.neddy.nnotes.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.neddy.nnotes.res.*
import com.neddy.nnotes.canvas.ReaderSettings
import com.neddy.nnotes.core.tools.SelectionBarLayout
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.tools.ToolDefaults
import com.neddy.nnotes.core.tools.ToolbarLayout
import com.neddy.nnotes.core.tray.TrayItem
import com.neddy.nnotes.platform.AppLanguage
import com.neddy.nnotes.platform.LocalPlatformContext
import com.neddy.nnotes.platform.MathLlm
import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.settings.ExplorerView
import com.neddy.nnotes.settings.Preferences
import com.neddy.nnotes.settings.Settings
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** One section of a Preferences page and how it goes back to its defaults: [prefs] for its preferences, [act] for what is kept elsewhere. */
internal class ResetSection(
    val label: StringResource,
    val act: (Editor, PlatformContext) -> Unit = { _, _ -> },
    val prefs: (Preferences) -> Preferences = { it },
)

private val D = Preferences()

internal val GENERAL_RESETS = listOfNotNull(
    ResetSection(Res.string.pref_general) {
        it.copy(startFullscreen = D.startFullscreen, keepScreenOn = D.keepScreenOn, keepScreenOnMinutes = D.keepScreenOnMinutes, disableBackButton = D.disableBackButton)
    },
    ResetSection(Res.string.pref_language, act = { _, context ->
        AppLanguage.set(context, null)
    }).takeIf { AppLanguage.supported },
    ResetSection(Res.string.pref_updates) { it.copy(checkUpdatesOnStartup = D.checkUpdatesOnStartup) }.takeIf { com.neddy.nnotes.Flavor.updateSection != null },
)

private val CODE_RESET = ResetSection(Res.string.pref_code_highlighting, act = { editor, _ -> editor.resetCodeTheme() }) { it.copy(defaultCodeLanguage = D.defaultCodeLanguage) }

internal fun appearanceResets(code: Boolean) = listOfNotNull(
    ResetSection(Res.string.pref_ui_theme) {
        it.copy(
            uiAppearance = D.uiAppearance, materialMode = D.materialMode, materialAccent = D.materialAccent, materialSurface = D.materialSurface,
            materialStyle = D.materialStyle, materialContrast = D.materialContrast, cornerStyle = D.cornerStyle,
            liquidGlass = D.liquidGlass, glassIntensity = D.glassIntensity,
        )
    },
    ResetSection(Res.string.pref_sidebar_style) { it.copy(sidebarFloating = D.sidebarFloating) },
    CODE_RESET.takeIf { code },
)

internal val INPUT_RESETS = listOf(
    ResetSection(Res.string.pref_card_touch) {
        it.copy(
            fingerDraws = D.fingerDraws, oneFingerDrag = D.oneFingerDrag, twoFingerDrag = D.twoFingerDrag, zoomLockPan = D.zoomLockPan,
            snapRotation = D.snapRotation, snapRotationStep = D.snapRotationStep, moveHandleAlways = D.moveHandleAlways,
        )
    },
    ResetSection(Res.string.pref_card_stylus, act = { editor, _ ->
        editor.updateToolConfig(Tool.ERASER, editor.toolConfig(Tool.ERASER).copy(scribbleErase = ToolDefaults.configFor(Tool.ERASER).scribbleErase))
        editor.updateToolConfig(Tool.LASSO, editor.toolConfig(Tool.LASSO).copy(circleLasso = ToolDefaults.configFor(Tool.LASSO).circleLasso))
    }) {
        it.copy(
            penButtonTool = D.penButtonTool, stylusButtonTap = D.stylusButtonTap, penButton2Tool = D.penButton2Tool,
            stylusButton2Tap = D.stylusButton2Tap, penButtonHover = D.penButtonHover, detectShapes = D.detectShapes,
        )
    },
    ResetSection(Res.string.pref_card_gestures) {
        it.copy(twoFingerTap = D.twoFingerTap, threeFingerTap = D.threeFingerTap, fourFingerTap = D.fourFingerTap, volumeKeysTurnPages = D.volumeKeysTurnPages)
    },
)

private val NOTE_TOOLBAR_RESET = ResetSection(Res.string.pref_note_toolbar, act = { editor, _ -> editor.applyToolbarLayout(ToolbarLayout.DEFAULT) })
private val CANVAS_TOOLBAR_RESET = ResetSection(Res.string.pref_canvas_toolbar, act = { editor, _ -> editor.applyCanvasToolbarLayout(ToolbarLayout.CANVAS_DEFAULT) })
private val SHAPES_RESET = ResetSection(Res.string.pref_shapes_heading) { it.copy(shapeOrder = D.shapeOrder, hiddenShapes = D.hiddenShapes) }
private val SELECTION_RESET = ResetSection(Res.string.pref_selection_bar, act = { editor, _ -> editor.applySelectionBarLayout(SelectionBarLayout.DEFAULT) })
private val TAB_TOOLS_RESET = ResetSection(Res.string.pref_tab_bar_tools, act = { editor, _ ->
    editor.tray.items.forEach(editor.tray::toggle)
    editor.tray.reorder(TrayItem.entries)
})
private val TABS_RESET = ResetSection(Res.string.tabs_settings) { it.copy(tabWidth = D.tabWidth, tabListWidth = D.tabListWidth, tabsFillBar = D.tabsFillBar) }

/** The Toolbar page's own look with every subpage, or just what the open [sub] shows. */
internal fun toolbarResets(sub: ToolbarSub?) = when (sub) {
    ToolbarSub.NOTE -> listOf(NOTE_TOOLBAR_RESET)
    ToolbarSub.CANVAS -> listOf(CANVAS_TOOLBAR_RESET)
    ToolbarSub.SHAPES -> listOf(SHAPES_RESET)
    ToolbarSub.SELECTION -> listOf(SELECTION_RESET)
    ToolbarSub.TABS -> listOf(TAB_TOOLS_RESET, TABS_RESET)
    null -> listOf(
        ResetSection(Res.string.pref_appearance, act = { editor, _ -> editor.applyToolbarColorCount(Settings().toolbarColorCount) }) {
            it.copy(toolbarLook = D.toolbarLook, sliderButtons = D.sliderButtons, shareSplitToolbar = D.shareSplitToolbar)
        },
        NOTE_TOOLBAR_RESET, CANVAS_TOOLBAR_RESET, SHAPES_RESET, SELECTION_RESET, TAB_TOOLS_RESET, TABS_RESET,
    )
}

internal val OCR_RESETS = listOf(
    ResetSection(Res.string.pref_ocr_handwriting_language) { it.copy(ocrLanguage = D.ocrLanguage) },
    ResetSection(Res.string.pref_ocr_math, act = { _, context -> MathLlm.setKey(context, "") }) {
        it.copy(mathModel = D.mathModel, mathLlmUrl = D.mathLlmUrl, mathLlmModel = D.mathLlmModel, mathLlmPrompt = D.mathLlmPrompt, mathLlmOffline = D.mathLlmOffline)
    },
)

internal val NEW_NOTE_RESETS = listOf(
    ResetSection(Res.string.pref_filename_template) { it.copy(newNoteNameTemplate = D.newNoteNameTemplate) },
    ResetSection(Res.string.pref_new_note_tool) { it.copy(newNoteTool = D.newNoteTool) },
    ResetSection(Res.string.pref_page, act = { editor, _ ->
        val factory = editor.factoryViewDefaults
        editor.updateViewDefaults(editor.viewDefaults.copy(pageCurl = factory.pageCurl, freeMovement = factory.freeMovement))
        editor.updateReaderSettings(editor.readerSettings.copy(view = editor.readerSettings.view.copy(pageCurl = ReaderSettings().view.pageCurl)))
    }) {
        it.copy(
            defaultPageSize = D.defaultPageSize, defaultPageOrientation = D.defaultPageOrientation, customPageWidthMm = D.customPageWidthMm,
            customPageHeightMm = D.customPageHeightMm, hidePageBorders = D.hidePageBorders, pageCurl = D.pageCurl, pageColor = D.pageColor,
        )
    },
)

internal val HOME_RESETS = listOf(
    ResetSection(Res.string.opt_layout, act = { editor, _ -> editor.setDefaultLayout(ExplorerView().layout) }) {
        it.copy(switcherLayouts = D.switcherLayouts, perFolderViews = D.perFolderViews, startsOn = D.startsOn, homeOpensTo = D.homeOpensTo)
    },
    ResetSection(Res.string.pref_sidebar_sections) {
        it.copy(
            sidebarOrder = D.sidebarOrder, sidebarRecent = D.sidebarRecent, sidebarHome = D.sidebarHome, sidebarHidden = D.sidebarHidden,
            sidebarTemplates = D.sidebarTemplates, sidebarPinned = D.sidebarPinned, sidebarColours = D.sidebarColours,
            sidebarTrash = D.sidebarTrash, sidebarFiles = D.sidebarFiles, sidebarSync = D.sidebarSync,
        )
    },
    ResetSection(Res.string.sidebar_files) { it.copy(dateStyle = D.dateStyle, clock = D.clock, tapPreviews = D.tapPreviews, trashDays = D.trashDays, pageTrashDays = D.pageTrashDays) },
    // These three list the folders again, so they go through the editor.
    ResetSection(Res.string.pref_card_visibility, act = { editor, _ ->
        editor.setHideDotItems(D.hideDotItems)
        editor.setShowHidden(D.showHidden)
        editor.setShowUnsupported(D.showUnsupported)
    }) { it.copy(showFolderCounts = D.showFolderCounts, showExtensions = D.showExtensions) },
    ResetSection(Res.string.pref_card_gestures) { it.copy(homeSwipeRight = D.homeSwipeRight, homeSwipeLeft = D.homeSwipeLeft) },
)

internal val EXPORT_IMPORT_RESETS = listOf(
    ResetSection(Res.string.import_title) { it.copy(importPdfAs = D.importPdfAs) },
    ResetSection(Res.string.pref_pdf_export) { it.copy(pdfHeadingBookmarks = D.pdfHeadingBookmarks) },
)

internal val PERFORMANCE_RESETS = listOf(
    ResetSection(Res.string.pref_cache_memory) { it.copy(cacheMemoryMb = D.cacheMemoryMb) },
    ResetSection(Res.string.pref_tab_memory) { it.copy(tabMemoryMb = D.tabMemoryMb) },
    ResetSection(Res.string.pref_disable_front_buffering) { it.copy(disableFrontBuffering = D.disableFrontBuffering) },
)

/** The sync options only; the account and its folder stay. */
internal val SYNC_RESETS = listOf(
    ResetSection(Res.string.sync_wifi_only) { it.copy(syncWifiOnly = D.syncWifiOnly) },
    ResetSection(Res.string.sync_keep_screen_on) { it.copy(syncKeepScreenOn = D.syncKeepScreenOn) },
    ResetSection(Res.string.sync_what) { it.copy(syncNotes = D.syncNotes, syncPreferences = D.syncPreferences, syncToolbars = D.syncToolbars) },
    ResetSection(Res.string.sync_when) { it.copy(syncOnNoteExit = D.syncOnNoteExit, syncOnAppOpen = D.syncOnAppOpen, syncOnAppClose = D.syncOnAppClose) },
    ResetSection(Res.string.sync_direction) { it.copy(syncDirection = D.syncDirection) },
    ResetSection(Res.string.sync_frequency) { it.copy(syncIntervalMinutes = D.syncIntervalMinutes) },
)

/** The Reset link under a Preferences page's last card: asks which of its [sections] go back to their defaults, all of them unless unticked. */
@Composable
internal fun PageReset(editor: Editor, sections: List<ResetSection>, onReset: () -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    TextLink(stringResource(Res.string.reset)) { open = true }
    if (!open) return
    val context = LocalPlatformContext.current
    var picked by remember { mutableStateOf(sections.toSet()) }
    val all = picked.size == sections.size
    SheetDialog(
        title = stringResource(Res.string.reset_defaults_title),
        onDismiss = { open = false },
        action = { TextLink(stringResource(if (all) Res.string.deselect_all else Res.string.select_all)) { picked = if (all) emptySet() else sections.toSet() } },
        foot = {
            ConfirmButtons(stringResource(Res.string.reset), onCancel = { open = false }, kind = ButtonKind.DESTROY, enabled = picked.isNotEmpty()) {
                open = false
                val chosen = sections.filter { it in picked }
                // First, since these write preferences of their own.
                chosen.forEach { it.act(editor, context) }
                editor.applyPreferences(chosen.fold(editor.preferences) { p, s -> s.prefs(p) })
                onReset()
            }
        },
    ) {
        PanelCard(padding = PaddingValues(vertical = 2.dp)) {
            sections.forEachIndexed { i, s ->
                if (i > 0) CardDivider()
                PanelSwitch(stringResource(s.label), s in picked) { picked = if (it) picked + s else picked - s }
            }
        }
    }
}
