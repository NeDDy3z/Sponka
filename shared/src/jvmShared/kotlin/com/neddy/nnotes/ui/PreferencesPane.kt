package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.sdkInt
import org.jetbrains.compose.resources.StringResource
import com.neddy.nnotes.platform.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.core.model.Orientation
import com.neddy.nnotes.core.model.PageSize
import com.neddy.nnotes.core.model.Rgba
import com.neddy.nnotes.core.tools.InkPalette
import com.neddy.nnotes.core.tools.Tool
import com.neddy.nnotes.core.util.NameTemplate
import com.neddy.nnotes.res.*
import com.neddy.nnotes.settings.CornerStyle
import com.neddy.nnotes.settings.ExplorerLayout
import com.neddy.nnotes.settings.MaterialColourMode
import com.neddy.nnotes.settings.MaterialStyle
import com.neddy.nnotes.settings.Preferences
import com.neddy.nnotes.settings.SwatchRole
import com.neddy.nnotes.settings.ToolbarPosition
import com.neddy.nnotes.settings.ToolbarSize
import com.neddy.nnotes.sync.CloudServices
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.nested
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** One-tap filename templates offered beside the free-text field. */
private val NAME_TEMPLATE_PRESETS = listOf(
    NameTemplate.DEFAULT,
    "note_YYYY-MM-DD",
    "note_YYYY-MM-DD_HH-mm",
)
internal val penButtonOptions = listOf("eraser" to Res.string.tool_eraser, "pan" to Res.string.tool_pan, "select" to Res.string.tool_select, "none" to Res.string.none)
internal val tapGestureOptions = listOf(
    "none" to Res.string.none,
    "undo" to Res.string.undo,
    "redo" to Res.string.redo,
    "toggle_pan" to Res.string.toggle_pan,
    "toggle_eraser" to Res.string.toggle_eraser,
    "toggle_lasso" to Res.string.toggle_lasso,
    "toggle_previous" to Res.string.toggle_previous,
    "debug" to Res.string.show_debug_menu,
)

/** The Preferences pages, in the order the category list shows them. */
private enum class PrefCategory(val title: StringResource, val summary: StringResource, val icon: ImageVector) {
    GENERAL(Res.string.pref_general, Res.string.pref_general_summary, NnotesIcons.settings),
    APPEARANCE(Res.string.pref_appearance, Res.string.pref_appearance_summary, NnotesIcons.palette),
    INPUT(Res.string.pref_input, Res.string.pref_input_summary, NnotesIcons.edit),
    TOOLBAR(Res.string.pref_toolbar, Res.string.pref_toolbar_summary, NnotesIcons.sliders),
    OCR(Res.string.pref_ocr, Res.string.pref_ocr_summary, NnotesIcons.scanText),
    NEW_NOTES(Res.string.pref_new_notes, Res.string.pref_new_notes_summary, NnotesIcons.addPage),
    HOME(Res.string.pref_home_explorer, Res.string.pref_home_summary, NnotesIcons.home),
    EXPORT_IMPORT(Res.string.pref_export_import, Res.string.pref_export_import_summary, NnotesIcons.share),
    PERFORMANCE(Res.string.pref_performance, Res.string.pref_performance_summary, NnotesIcons.gauge),
    CLOUD_SYNC(Res.string.pref_cloud_sync, Res.string.pref_cloud_sync_summary, NnotesIcons.cloud),
}

/** The Toolbar category's own pages, one for each bar or picker that is arranged by dragging. */
internal enum class ToolbarSub(val title: StringResource) {
    NOTE(Res.string.pref_note_toolbar),
    CANVAS(Res.string.pref_canvas_toolbar),
    SHAPES(Res.string.pref_shapes_heading),
    SELECTION(Res.string.pref_selection_bar),
    TABS(Res.string.pref_tab_bar_tools),
}

/** Settings people often look for in the wrong category, listed under each one with where they live. */
private val RELATED = mapOf(
    PrefCategory.GENERAL to listOf(Res.string.pref_ui_theme to PrefCategory.APPEARANCE, Res.string.pref_import_pdfs to PrefCategory.EXPORT_IMPORT, Res.string.pref_cloud_sync to PrefCategory.CLOUD_SYNC, Res.string.pref_app_opens_to to PrefCategory.HOME),
    PrefCategory.APPEARANCE to listOf(Res.string.pref_toolbar to PrefCategory.TOOLBAR, Res.string.pref_page_colour to PrefCategory.NEW_NOTES, Res.string.pref_language to PrefCategory.GENERAL, Res.string.pref_colour_names to PrefCategory.HOME),
    PrefCategory.INPUT to listOf(Res.string.pref_toolbar to PrefCategory.TOOLBAR, Res.string.pref_ocr_math to PrefCategory.OCR, Res.string.pref_disable_front_buffering to PrefCategory.PERFORMANCE, Res.string.pref_home_swipe_right to PrefCategory.HOME),
    PrefCategory.OCR to listOf(Res.string.pref_card_stylus to PrefCategory.INPUT, Res.string.pref_language to PrefCategory.GENERAL, Res.string.pref_selection_bar to PrefCategory.TOOLBAR),
    PrefCategory.NEW_NOTES to listOf(Res.string.pref_default_layout to PrefCategory.HOME, Res.string.pref_pdf_export to PrefCategory.EXPORT_IMPORT, Res.string.pref_toolbar to PrefCategory.TOOLBAR, Res.string.pref_ui_theme to PrefCategory.APPEARANCE),
    PrefCategory.HOME to listOf(Res.string.pref_filename_template to PrefCategory.NEW_NOTES, Res.string.pref_import_pdfs to PrefCategory.EXPORT_IMPORT, Res.string.pref_sidebar_style to PrefCategory.APPEARANCE, Res.string.pref_start_fullscreen to PrefCategory.GENERAL),
    PrefCategory.EXPORT_IMPORT to listOf(Res.string.pref_backup to PrefCategory.GENERAL, Res.string.pref_cloud_sync to PrefCategory.CLOUD_SYNC, Res.string.pref_filename_template to PrefCategory.NEW_NOTES, Res.string.pref_fonts to PrefCategory.APPEARANCE),
    PrefCategory.PERFORMANCE to listOf(Res.string.pref_page_curl to PrefCategory.NEW_NOTES, Res.string.pref_liquid_glass to PrefCategory.APPEARANCE, Res.string.pref_keep_screen_on to PrefCategory.GENERAL, Res.string.tabs_settings to PrefCategory.TOOLBAR),
    PrefCategory.TOOLBAR to listOf(Res.string.pref_card_stylus to PrefCategory.INPUT, Res.string.pref_card_gestures to PrefCategory.INPUT, Res.string.pref_sidebar_style to PrefCategory.APPEARANCE, Res.string.pref_new_note_tool to PrefCategory.NEW_NOTES),
    PrefCategory.CLOUD_SYNC to listOf(Res.string.pref_backup to PrefCategory.GENERAL, Res.string.pref_permissions to PrefCategory.GENERAL, Res.string.pref_keep_deleted to PrefCategory.HOME),
)

/** The [RELATED] settings for [category] as plain links, each opening the category it lives in. */
@Composable
private fun RelatedLinks(category: PrefCategory, onGo: (PrefCategory) -> Unit) {
    val links = RELATED[category] ?: return
    val palette = LocalPalette.current
    Column(Modifier.padding(start = 4.dp, top = 8.dp)) {
        Text(stringResource(Res.string.pref_related_title), color = palette.textDim.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(bottom = 2.dp))
        for ((label, target) in links) {
            Row(
                Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { onGo(target) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(label), color = palette.accent.toComposeColor(), fontSize = 14.sp)
                Text(stringResource(target.title), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
            }
        }
    }
}

/**
 * Preferences as a backstage pane (spec 10 §8). Edits apply live — each change is
 * pushed straight to the [Editor] (and persisted), so theme/page tweaks are seen
 * immediately, including in the surrounding backstage.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreferencesPane(
    editor: Editor,
    compact: Boolean,
    sidebarOpen: Boolean,
    onShowSidebar: () -> Unit,
    onBackToHome: () -> Unit,
    onImportCodeTheme: () -> Unit = {},
    onImportFont: () -> Unit = {},
    focusSync: Boolean = false,
    onSyncFocused: () -> Unit = {},
    onBackup: (export: Boolean, withNotes: Boolean) -> Unit = { _, _ -> },
    syncLogOpen: Boolean = false,
    onSyncLog: (Boolean) -> Unit = {},
    onOpenAbout: () -> Unit = {},
    /** Told whether the wide-screen settings sidebar is showing, so Home can fold its own away. */
    onOwnSidebar: (Boolean) -> Unit = {},
    /** Whether Home's sidebar can show the categories in place of its own items, instead of the pane drawing its own. */
    canHostNav: Boolean = false,
    /** Handed the categories while Home's sidebar shows them, null otherwise. */
    onSidebarNav: (State<PrefsNav>?) -> Unit = {},
    /** Over an open note there is no Home to go back to, so the title row ends in an X instead. */
    onClose: (() -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val focusManager = LocalFocusManager.current
    val context = com.neddy.nnotes.platform.LocalPlatformContext.current
    var prefs by remember { mutableStateOf(editor.preferences) }
    fun update(p: Preferences) {
        prefs = p
        editor.applyPreferences(p)
    }
    // Home, explorer and export settings leave the open note alone, so they skip its canvas refresh.
    fun updateHome(p: Preferences) {
        prefs = p
        editor.applyHomePreferences(p)
    }
    // Follow out-of-pane preference changes too (the .scm import round-trips a picker).
    LaunchedEffect(editor.prefsVersion) { prefs = editor.preferences }

    val scrollState = rememberScrollState()
    val search = remember { PrefSearch() }
    val searchScope = androidx.compose.runtime.rememberCoroutineScope()
    fun showHit(i: Int) {
        val hits = search.hits()
        if (hits.isEmpty()) return
        search.current = ((i % hits.size) + hits.size) % hits.size
        val y = hits[search.current].second
        searchScope.launch { scrollState.animateScrollTo((y - 24f * search.density).roundToInt().coerceAtLeast(0)) }
    }
    // Null shows the list of categories; a search shows every category so its matches can be stepped through.
    var category by rememberSaveable { mutableStateOf<PrefCategory?>(null) }
    var toolbarSub by rememberSaveable { mutableStateOf<ToolbarSub?>(null) }
    val searching = search.query.isNotBlank()
    val all = searching
    fun shown(c: PrefCategory) = all || category == c
    LaunchedEffect(focusSync) {
        if (!focusSync) return@LaunchedEffect
        category = PrefCategory.CLOUD_SYNC
        onSyncFocused()
    }
    LaunchedEffect(category) {
        if (category != PrefCategory.TOOLBAR) toolbarSub = null
        scrollState.scrollTo(0)
    }
    BackHandler(enabled = category != null) { category = null }
    BackHandler(enabled = toolbarSub != null) { toolbarSub = null }
    // Wide screens open on the category list beside Home's sidebar; a picked category swaps in the settings sidebar.
    val ownSidebar = !compact && category != null
    var mathPracticeOpen by remember { mutableStateOf(false) }
    // Full-pane pages draw no settings sidebar, so Home keeps its own while they are up.
    val showsOwnSidebar = ownSidebar && !syncLogOpen && !mathPracticeOpen
    val hosted = canHostNav
    val nav = rememberUpdatedState(
        PrefsNav(
            PrefCategory.entries.map { stringResource(it.title) }, PrefCategory.entries.map { it.icon }, category?.ordinal,
            onBack = { category = null }, onPick = { category = PrefCategory.entries[it] },
        ),
    )
    LaunchedEffect(showsOwnSidebar, hosted) {
        onOwnSidebar(showsOwnSidebar && !hosted)
        onSidebarNav(if (showsOwnSidebar && hosted) nav else null)
    }
    DisposableEffect(Unit) { onDispose { onSidebarNav(null) } }
    BackHandler(enabled = syncLogOpen) { onSyncLog(false) }
    if (syncLogOpen) {
        SyncLogPage(onBack = { onSyncLog(false) })
        return
    }
    var confirmOnboarding by remember { mutableStateOf(false) }
    var backupOpen by remember { mutableStateOf(false) }
    // Up while Cloud sync shows its centered setup card, which the related links would only crowd.
    var syncCentered by remember { mutableStateOf(true) }
    val density = LocalDensity.current
    if (mathPracticeOpen) {
        MathPractice(prefs.mathModel, onBack = { mathPracticeOpen = false })
        return
    }
    // Hoisted here so the toolbar drag ghost can be drawn at the pane root, above the scroll.
    val toolbarDrag = remember { ToolbarDrag(editor) }
    LaunchedEffect(toolbarSub) { scrollState.scrollTo(0) }
    var paneTopLeft by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Rect.Zero) }

    // A tap on empty space dismisses the template field's focus; children consume their own taps.
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
            .onGloballyPositioned { paneTopLeft = it.boundsInRoot().topLeft },
    ) {
    val sectionsPanel = @Composable { CompositionLocalProvider(LocalFloatingSidebar provides prefs.sidebarFloating) {
        val titles = PrefCategory.entries.map { stringResource(it.title) }
        PrefSectionsPanel(titles, category?.let { titles[it.ordinal] }, PrefCategory.entries.map { it.icon }) { title ->
            category = PrefCategory.entries[titles.indexOf(title)]
        }
    } }
    val searchBar = @Composable { modifier: Modifier ->
        val hits = search.hits()
        FindBar(
            search.query,
            { search.query = it; search.current = 0; showHit(0) },
            if (search.query.isBlank()) "" else if (hits.isEmpty()) "0 / 0" else "${search.current + 1} / ${hits.size}",
            { showHit(search.current - 1) },
            { showHit(search.current + 1) },
            { search.open = false; search.query = "" },
            modifier,
            inset = true,
        )
    }
    Row(Modifier.fillMaxSize()) {
    if (ownSidebar && !hosted) {
        Column(Modifier.width(SIDEBAR_WIDTH).fillMaxHeight().sidebarSheet(prefs.sidebarFloating)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { category = null }.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NnotesIcons.prev, stringResource(Res.string.preferences), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
            }
            Box(Modifier.weight(1f)) { sectionsPanel() }
        }
    }
    Column(Modifier.weight(1f).fillMaxHeight().then(if (ownSidebar && !hosted) Modifier.padding(start = 16.dp, top = 4.dp, bottom = 12.dp) else Modifier)) {
        // Leading button inline with the title, at a constant row height so toggling the sidebar never
        // shifts the settings below: a back arrow to Home on compact, else a hamburger when hidden.
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            val open = category
            if (toolbarSub != null) {
                IconButton(onClick = { toolbarSub = null }) {
                    Icon(NnotesIcons.prev, stringResource(Res.string.pref_toolbar), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                }
            } else if (open != null && compact) {
                IconButton(onClick = { category = null }) {
                    Icon(NnotesIcons.prev, stringResource(Res.string.preferences), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                }
            } else if (compact && onClose == null) {
                Tooltip(stringResource(Res.string.back_to_home)) {
                    IconButton(onClick = onBackToHome) {
                        Icon(NnotesIcons.prev, stringResource(Res.string.back_to_home), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                    }
                }
            }
            if (!compact && !sidebarOpen) {
                Tooltip(stringResource(Res.string.show_sidebar)) {
                    IconButton(onClick = onShowSidebar) {
                        Icon(NnotesIcons.menu, stringResource(Res.string.show_sidebar), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            Text(toolbarSub?.let { stringResource(it.title) } ?: open?.let { stringResource(it.title) } ?: stringResource(Res.string.preferences), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 20.sp)
            // Wide screens fit the search in the title row, beside its icon; phones drop it below.
            if (search.open && !compact) {
                Spacer(Modifier.width(16.dp))
                searchBar(Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            IconButton(onClick = { search.open = !search.open; if (!search.open) search.query = "" }) {
                Icon(NnotesIcons.search, stringResource(Res.string.search_settings), tint = palette.text.toComposeColor(), modifier = Modifier.size(22.dp))
            }
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(NnotesIcons.close, stringResource(Res.string.close), tint = palette.text.toComposeColor(), modifier = Modifier.size(22.dp))
                }
            }
        }
        if (search.open && compact) {
            Spacer(Modifier.height(4.dp))
            searchBar(Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(12.dp))
        search.toContentY = { rootY -> rootY - viewport.top + scrollState.value }
        search.density = androidx.compose.ui.platform.LocalDensity.current.density
        Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
        CompositionLocalProvider(LocalPrefSearch provides search) {
        Column(
            // Ending at the keyboard's edge scrolls a focused field up out from under it.
            Modifier.fillMaxSize().imePadding().dragVerticalScroll(scrollState)
                .onGloballyPositioned { viewport = it.boundsInRoot() },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (category == null && !searching) {
                PrefCard(spacing = 0.dp, vertical = 4.dp) {
                    PrefCategory.entries.forEach { c ->
                        Row(
                            Modifier.prefRow { category = c }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(c.icon, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(22.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(c.title), color = palette.text.toComposeColor(), fontSize = 16.sp)
                                Text(stringResource(c.summary), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                            }
                            Icon(NnotesIcons.chevronRight, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            @Composable
            fun header(c: PrefCategory) {
                if (all) CategoryHeader(stringResource(c.title))
            }
            if (shown(PrefCategory.GENERAL)) {
                header(PrefCategory.GENERAL)
                PrefCard(stringResource(Res.string.pref_card_screen)) {
                    CheckRow(stringResource(Res.string.pref_start_fullscreen), editor.fullscreen) { editor.setFullscreenPref(it) }
                    if (!com.neddy.nnotes.Flavor.desktop) {
                        // Off, then minutes after the last touch; the last stop, 0, keeps it on forever.
                        val screenStops = listOf(-1) + Preferences.KEEP_SCREEN_ON_STOPS + 0
                        val screenStop = if (prefs.keepScreenOn) screenStops.lastIndexOf(prefs.keepScreenOnMinutes).coerceAtLeast(1) else 0
                        PrefSlider(
                            stringResource(Res.string.pref_keep_screen_on),
                            when (screenStops[screenStop]) {
                                -1 -> stringResource(Res.string.off)
                                0 -> stringResource(Res.string.pref_keep_screen_on_forever)
                                else -> stringResource(Res.string.tray_minutes, screenStops[screenStop])
                            },
                            screenStop.toFloat(),
                            0f..screenStops.lastIndex.toFloat(),
                            steps = screenStops.size - 2,
                            onType = { typed ->
                                val m = Preferences.KEEP_SCREEN_ON_STOPS.minBy { kotlin.math.abs(it - typed) }
                                updateHome(prefs.copy(keepScreenOn = true, keepScreenOnMinutes = m))
                            },
                        ) {
                            val m = screenStops[Math.round(it).coerceIn(0, screenStops.lastIndex)]
                            updateHome(if (m < 0) prefs.copy(keepScreenOn = false) else prefs.copy(keepScreenOn = true, keepScreenOnMinutes = m))
                        }
                        CheckRow(stringResource(Res.string.pref_disable_back_button), prefs.disableBackButton) { updateHome(prefs.copy(disableBackButton = it)) }
                    }
                }
                PrefCard(stringResource(Res.string.pref_language)) { LanguageSection() }
                if (!com.neddy.nnotes.Flavor.desktop) {
                    Box(Modifier.searchAnchor(stringResource(Res.string.search_keywords_permissions))) {
                        PrefCard(stringResource(Res.string.pref_permissions)) { PermissionsSection(syncOn = CloudServices.byId(prefs.cloudService) != null) }
                    }
                }
                PrefCard(stringResource(Res.string.pref_backup)) {
                    PrefHelp(stringResource(Res.string.pref_backup_help))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedSheetButton(stringResource(Res.string.backup_export), modifier = Modifier.weight(1f)) { backupOpen = true }
                        OutlinedSheetButton(stringResource(Res.string.import_settings), modifier = Modifier.weight(1f)) { onBackup(false, false) }
                    }
                }
                if (backupOpen) BackupDialog(onDismiss = { backupOpen = false }) { onBackup(true, it) }
                com.neddy.nnotes.Flavor.systemSection?.let { section ->
                    Box(Modifier.searchAnchor(stringResource(Res.string.search_keywords_system))) {
                        PrefCard(stringResource(Res.string.pref_system)) { section() }
                    }
                }
                com.neddy.nnotes.Flavor.updateSection?.let { section ->
                    Box(Modifier.searchAnchor(stringResource(Res.string.search_keywords_update))) {
                        PrefCard(stringResource(Res.string.pref_updates)) {
                            section(prefs.checkUpdatesOnStartup) { updateHome(prefs.copy(checkUpdatesOnStartup = it)) }
                        }
                    }
                }
                PrefCard(spacing = 0.dp, vertical = 4.dp) {
                    SubPageRow(stringResource(Res.string.onboarding_restart)) { confirmOnboarding = true }
                    SubPageRow(stringResource(Res.string.about), onOpenAbout)
                }
                PageReset(editor, GENERAL_RESETS)
                if (confirmOnboarding) {
                    SheetDialog(
                        title = stringResource(Res.string.onboarding_restart),
                        onDismiss = { confirmOnboarding = false },
                        text = stringResource(Res.string.onboarding_restart_message),
                        foot = {
                            ConfirmButtons(stringResource(Res.string.onboarding_restart_confirm), { confirmOnboarding = false }) {
                                confirmOnboarding = false
                                editor.restartOnboarding()
                            }
                        },
                    )
                }
            }
            if (shown(PrefCategory.APPEARANCE)) {
                header(PrefCategory.APPEARANCE)
                PrefCard(stringResource(Res.string.pref_card_interface)) {
                    ThemeControls(prefs, ::update, ::updateHome)
                    PrefRow(stringResource(Res.string.pref_sidebar_style)) {
                        ChoiceDropdown(listOf(false to stringResource(Res.string.toolbar_docked), true to stringResource(Res.string.toolbar_floating)), prefs.sidebarFloating) {
                            updateHome(prefs.copy(sidebarFloating = it))
                        }
                    }
                }
                if (editor.treeSitterAvailable) {
                    PrefCard(stringResource(Res.string.pref_code_highlighting)) {
                        val langOptions = editor.scmLanguages().map { it to it }
                        PrefRow(stringResource(Res.string.pref_default_code_language)) {
                            OptionDropdown(listOf("plain" to stringResource(Res.string.code_plain)) + langOptions, prefs.defaultCodeLanguage) {
                                update(prefs.copy(defaultCodeLanguage = it))
                            }
                        }
                        PrefHelp(stringResource(Res.string.pref_code_language_help))
                        PrefRow(stringResource(Res.string.pref_code_theme)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (editor.hasCustomCodeTheme) {
                                    Text(prefs.codeThemeName ?: stringResource(Res.string.custom_theme), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
                                }
                                OutlinedSheetButton(stringResource(Res.string.import_theme)) { onImportCodeTheme() }
                            }
                        }
                        PrefHelp(stringResource(Res.string.pref_code_theme_help))
                    }
                }
                PrefCard(stringResource(Res.string.pref_fonts)) {
                    PrefHelp(stringResource(Res.string.pref_fonts_help))
                    for (font in editor.customFonts) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                font.label,
                                color = palette.text.toComposeColor(),
                                fontSize = 13.sp,
                                style = TextStyle(fontFamily = font.face.toComposeFamily()),
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (font.mono) {
                                Text(stringResource(Res.string.mono_suffix), color = palette.accent.toComposeColor(), fontSize = 11.sp)
                            }
                            SheetButton(stringResource(Res.string.remove), kind = ButtonKind.DISCARD) { editor.removeCustomFont(font.face) }
                        }
                    }
                    OutlinedSheetButton(stringResource(Res.string.import_font)) { onImportFont() }
                }
                PageReset(editor, appearanceResets(code = editor.treeSitterAvailable))
            }
            if (shown(PrefCategory.INPUT)) {
                header(PrefCategory.INPUT)
                InputControls(editor, prefs, ::update)
                if (com.neddy.nnotes.Flavor.desktop) PrefCard(stringResource(Res.string.pref_card_shortcuts)) { ShortcutControls(prefs, ::update) }
                PageReset(editor, INPUT_RESETS)
            }
            if (shown(PrefCategory.OCR)) {
                header(PrefCategory.OCR)
                if (com.neddy.nnotes.Flavor.desktop && com.neddy.nnotes.Flavor.handwriting == null) PrefCard {
                    Text(stringResource(Res.string.ocr_text_desktop), color = palette.text.toComposeColor(), fontSize = 12.sp)
                }
                if (com.neddy.nnotes.Flavor.ocr) {
                    if (com.neddy.nnotes.Flavor.handwriting != null) PrefCard(stringResource(Res.string.pref_ocr_handwriting_language)) {
                        HandwritingLanguageControls(prefs.ocrLanguage) { update(prefs.copy(ocrLanguage = it)) }
                    }
                    PrefCard(stringResource(Res.string.pref_ocr_math)) {
                        MathAddonControls(prefs, ::update, onTrain = { mathPracticeOpen = true })
                    }
                    PageReset(editor, OCR_RESETS)
                } else if (!com.neddy.nnotes.Flavor.desktop) {
                    PrefCard { OcrUnavailableNote() }
                }
            }
            if (shown(PrefCategory.NEW_NOTES)) {
                header(PrefCategory.NEW_NOTES)
                PrefCard(stringResource(Res.string.kind_note)) {
                    val nameTitle = stringResource(Res.string.pref_filename_template)
                    Text(nameTitle, color = palette.text.toComposeColor(), fontSize = 14.sp, modifier = Modifier.searchAnchor(nameTitle))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            DialogField(
                                prefs.newNoteNameTemplate,
                                { update(prefs.copy(newNoteNameTemplate = it)) },
                                placeholder = NameTemplate.DEFAULT,
                                onDone = { focusManager.clearFocus() },
                            )
                        }
                        // Custom is only listed, and shown, once the typed template matches no preset.
                        val template = prefs.newNoteNameTemplate.ifBlank { NameTemplate.DEFAULT }
                        val custom = template !in NAME_TEMPLATE_PRESETS
                        OptionDropdown(
                            NAME_TEMPLATE_PRESETS.map { it to it } + (if (custom) listOf("" to stringResource(Res.string.page_size_custom)) else emptyList()),
                            if (custom) "" else template,
                        ) { if (it.isNotEmpty()) update(prefs.copy(newNoteNameTemplate = it)) }
                    }
                    PrefHelp(stringResource(Res.string.pref_next_note_named, "${editor.newNoteStem(emptySet())}.xnote"))
                    val toolOptions = listOf("" to stringResource(Res.string.pref_new_note_tool_last)) +
                        listOf(Tool.PAN, Tool.PEN, Tool.HIGHLIGHTER, Tool.ERASER, Tool.LASSO, Tool.SELECT, Tool.SHAPE, Tool.TEXT)
                            .map { it.id to stringResource(it.labelRes) }
                    PrefRow(stringResource(Res.string.pref_new_note_tool)) {
                        OptionDropdown(toolOptions, prefs.newNoteTool) { update(prefs.copy(newNoteTool = it)) }
                    }
                    PrefRow(stringResource(Res.string.pref_open_tool)) {
                        OptionDropdown(toolOptions, prefs.openTool) { update(prefs.copy(openTool = it)) }
                    }
                    CheckRow(stringResource(Res.string.pref_open_read_only), prefs.openReadOnly) { update(prefs.copy(openReadOnly = it)) }
                }
                PrefCard(stringResource(Res.string.pref_page)) {
                    PrefRow(stringResource(Res.string.pref_default_page_size)) {
                        OptionDropdown(PageSize.entries.map { it.name to pageSizeLabel(it) }, prefs.defaultPageSize.name) {
                            update(prefs.copy(defaultPageSize = PageSize.valueOf(it)))
                        }
                    }
                    if (prefs.defaultPageSize == PageSize.CUSTOM) {
                        // A custom page is taken as typed, so the orientation chips have nothing to say
                        // about it and are left out rather than shown doing nothing.
                        Row(Modifier.widthIn(max = 320.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MillimetreField(stringResource(Res.string.width_mm), prefs.customPageWidthMm) {
                                update(prefs.copy(customPageWidthMm = it))
                            }
                            MillimetreField(stringResource(Res.string.height_mm), prefs.customPageHeightMm) {
                                update(prefs.copy(customPageHeightMm = it))
                            }
                        }
                    } else {
                        PrefRow(stringResource(Res.string.pref_orientation)) {
                            ChoiceDropdown(
                                listOf(Orientation.PORTRAIT to stringResource(Res.string.orientation_portrait), Orientation.LANDSCAPE to stringResource(Res.string.orientation_landscape)),
                                prefs.defaultPageOrientation,
                            ) { update(prefs.copy(defaultPageOrientation = it)) }
                        }
                    }
                    CheckRow(stringResource(Res.string.pref_hide_page_borders), prefs.hidePageBorders) {
                        update(prefs.copy(hidePageBorders = it))
                    }
                    // One default for notes, read-only notes and PDFs, and files: on only while all three curl.
                    CheckRow(stringResource(Res.string.pref_page_curl), prefs.pageCurl && editor.viewDefaults.pageCurl && editor.readerSettings.view.pageCurl) {
                        update(prefs.copy(pageCurl = it))
                        editor.updateViewDefaults(editor.viewDefaults.copy(pageCurl = it))
                        editor.updateReaderSettings(editor.readerSettings.copy(view = editor.readerSettings.view.copy(pageCurl = it)))
                    }
                    CheckRow(stringResource(Res.string.caption_free_movement), editor.viewDefaults.freeMovement) {
                        editor.updateViewDefaults(editor.viewDefaults.copy(freeMovement = it))
                    }
                    // Auto follows the theme; the paper swatches wait in the picker as recents.
                    val papers = editor.swatches(SwatchRole.PAPER)
                    PrefRow(stringResource(Res.string.pref_page_colour)) {
                        ColorOrNone(stringResource(Res.string.auto), prefs.pageColor, papers.first(), { update(prefs.copy(pageColor = it)) }) { dismiss, pick ->
                            ColorPickerPopup(prefs.pageColor ?: papers.first(), papers, dismiss, pick)
                        }
                    }
                }
                PageReset(editor, NEW_NOTE_RESETS)
            }
            if (shown(PrefCategory.HOME)) {
                header(PrefCategory.HOME)
                HomeExplorerControls(editor, prefs, ::updateHome, toolbarDrag.sidebar)
            }
            if (shown(PrefCategory.EXPORT_IMPORT)) {
                header(PrefCategory.EXPORT_IMPORT)
                PrefCard(stringResource(Res.string.import_title)) {
                    PrefRow(stringResource(Res.string.pref_import_pdfs)) {
                        OptionDropdown(
                            listOf(
                                "ask" to stringResource(Res.string.import_as_ask),
                                "pdf" to stringResource(Res.string.import_as_pdf),
                                "note" to stringResource(Res.string.import_as_note),
                            ),
                            prefs.importPdfAs,
                        ) { updateHome(prefs.copy(importPdfAs = it)) }
                    }
                }
                PrefCard(stringResource(Res.string.pref_pdf_export)) {
                    CheckRow(stringResource(Res.string.pref_pdf_heading_bookmarks), prefs.pdfHeadingBookmarks) {
                        updateHome(prefs.copy(pdfHeadingBookmarks = it))
                    }
                }
                PageReset(editor, EXPORT_IMPORT_RESETS)
            }
            if (shown(PrefCategory.PERFORMANCE)) {
                header(PrefCategory.PERFORMANCE)
                PrefCard(stringResource(Res.string.pref_card_memory)) {
                    MemorySlider(
                        stringResource(Res.string.pref_cache_memory), prefs.cacheMemoryMb, (editor.automaticCacheBudget() shr 20).toInt(),
                        com.neddy.nnotes.canvas.CacheBudget.MIN_MB, editor.maxCacheMemoryMb(), com.neddy.nnotes.canvas.CacheBudget.STEP_MB,
                    ) { update(prefs.copy(cacheMemoryMb = it)) }
                    PrefHelp(stringResource(Res.string.pref_cache_help))
                    MemorySlider(
                        stringResource(Res.string.pref_tab_memory), prefs.tabMemoryMb, (editor.automaticTabBudget() shr 20).toInt(),
                        com.neddy.nnotes.core.tabs.TabBudget.MIN_MB, editor.maxTabMemoryMb(), com.neddy.nnotes.core.tabs.TabBudget.STEP_MB,
                    ) { update(prefs.copy(tabMemoryMb = it)) }
                    PrefHelp(stringResource(Res.string.pref_tab_memory_help))
                }
                PrefCard(stringResource(Res.string.pref_card_drawing)) {
                    CheckRow(stringResource(Res.string.pref_disable_front_buffering), prefs.disableFrontBuffering) {
                        update(prefs.copy(disableFrontBuffering = it))
                    }
                    PrefHelp(stringResource(Res.string.pref_front_buffering_help))
                }
                PageReset(editor, PERFORMANCE_RESETS)
            }
            if (shown(PrefCategory.TOOLBAR)) {
                header(PrefCategory.TOOLBAR)
                ToolbarPage(editor, prefs, ::updateHome, toolbarDrag, toolbarSub.takeIf { !searching }) { toolbarSub = it }
            }
            if (shown(PrefCategory.CLOUD_SYNC)) {
                header(PrefCategory.CLOUD_SYNC)
                Box(Modifier.searchAnchor(stringResource(Res.string.search_keywords_sync))) {
                    // The page, less the gap and spacer under the card.
                    val pageHeight = if (searching) 0.dp else with(density) { viewport.height.toDp() } - 22.dp
                    CloudSyncSection(
                        editor, onOpenLog = { onSyncLog(true) }, onBackup = { onBackup(true, it) },
                        framed = true, pageHeight = pageHeight, onCentered = { syncCentered = it },
                    )
                }
                if (!syncCentered) PageReset(editor, SYNC_RESETS) { com.neddy.nnotes.sync.SyncManager.reschedule(context) }
            }
            category?.takeIf { !searching && toolbarSub == null && !(it == PrefCategory.CLOUD_SYNC && syncCentered) }?.let { open -> RelatedLinks(open) { category = it } }
            Spacer(Modifier.size(8.dp))
        }
        }
        }
        }
    }
    }
        // The dragged chip/section's floating copy: a pane-root sibling so the scroll never clips it.
        toolbarDrag.Ghost(paneTopLeft)
    }

    // While dragging near a vertical edge of the scroll viewport, ease the list along so items
    // off-screen can be reached without lifting the finger.
    LaunchedEffect(toolbarDrag.active) {
        while (toolbarDrag.active) {
            val delta = edgeScrollDelta(toolbarDrag.pointer.y, viewport)
            if (delta != 0f) {
                scrollState.scrollBy(delta)
                toolbarDrag.retarget()
            }
            delay(16L)
        }
    }
}

/** Preferences in a window over the open note, which shows each change behind it as it is made. */
@Composable
internal fun PreferencesWindow(
    editor: Editor,
    onImportCodeTheme: () -> Unit,
    onImportFont: () -> Unit,
    onBackup: (export: Boolean, withNotes: Boolean) -> Unit,
    onOpenAbout: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalPalette.current
    val shape = MaterialTheme.shapes.large
    val focus = remember { FocusRequester() }
    var syncLogOpen by rememberSaveable { mutableStateOf(false) }
    // Taken from the note, or a hardware keyboard would go on editing it.
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = onClose)
    // In the activity's own window, so the eyedropper and messages reach it.
    Box(
        Modifier.fillMaxSize()
            .background(palette.materialColors.scrim.withAlpha(82).toComposeColor())
            .pointerInput(onClose) { detectTapGestures { onClose() } }
            .imePadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.widthIn(max = 640.dp).heightIn(max = 760.dp).fillMaxSize()
                .clip(shape)
                .background(if (palette.isDark) panelColors().sheet else palette.bg.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .focusRequester(focus)
                .focusable()
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = PANE_GUTTER, vertical = 8.dp),
        ) {
            PreferencesPane(
                editor, compact = true, sidebarOpen = false, onShowSidebar = {}, onBackToHome = onClose,
                onImportCodeTheme = onImportCodeTheme, onImportFont = onImportFont, onBackup = onBackup,
                syncLogOpen = syncLogOpen, onSyncLog = { syncLogOpen = it }, onOpenAbout = onOpenAbout, onClose = onClose,
            )
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, color = LocalPalette.current.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.searchAnchor(text))
}

/** A category's title over its cards while a search shows every category. */
@Composable
internal fun CategoryHeader(text: String) {
    Text(text, color = LocalPalette.current.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp).searchAnchor(text))
}

/** A group of related settings: an optional [title] over a filled card, white on the darker light-theme page.
 * A list of tappable rows passes a small [vertical], since the rows bring their own padding. */
@Composable
internal fun PrefCard(title: String? = null, spacing: Dp = 10.dp, vertical: Dp = 10.dp, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    val fill = prefCardFill()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        title?.let { Text(it, color = palette.text.toComposeColor(), fontWeight = FontWeight.Medium, fontSize = 15.sp, modifier = Modifier.padding(start = 4.dp).searchAnchor(it)) }
        // Sized text keeps material's 24sp line otherwise, which spreads the help texts out.
        CompositionLocalProvider(LocalOnCard provides true, LocalButtonHeight provides 34.dp, LocalTextStyle provides LocalTextStyle.current.copy(lineHeight = 1.3.em)) {
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(fill).padding(horizontal = 14.dp, vertical = vertical),
                verticalArrangement = Arrangement.spacedBy(spacing),
                content = content,
            )
        }
    }
}

/** A settings card's fill: the panel's card in dark and on glass, white on the darker light-theme page. */
@Composable
internal fun prefCardFill(): Color =
    if (LocalPalette.current.isDark || com.neddy.nnotes.ui.glass.LocalOnGlass.current) panelColors().card else LocalPalette.current.panel.toComposeColor()

/** The Toolbar page: the look and the list of subpages, or the open [sub]; shared by Preferences and onboarding. */
@Composable
internal fun ToolbarPage(editor: Editor, prefs: Preferences, updateHome: (Preferences) -> Unit, drag: ToolbarDrag, sub: ToolbarSub?, onSub: (ToolbarSub) -> Unit) {
    LaunchedEffect(sub) { sub?.let { drag.showTab(it == ToolbarSub.CANVAS) } }
        when (sub) {
            ToolbarSub.NOTE, ToolbarSub.CANVAS -> {
                PrefCard(stringResource(Res.string.opt_layout)) { ToolbarLayoutControls(drag, tabs = false) }
            }
            ToolbarSub.SHAPES -> {
                PrefCard(stringResource(Res.string.pref_hidden_shapes)) { ShapeToolControls(prefs, updateHome, drag) }
            }
            ToolbarSub.SELECTION -> {
                PrefCard(stringResource(Res.string.opt_layout)) { SelectionBarControls(editor, drag) }
            }
            ToolbarSub.TABS -> {
                PrefCard(stringResource(Res.string.opt_layout)) { TabBarToolControls(drag) }
                PrefCard(stringResource(Res.string.tabs_settings)) { TabWidthPrefs(prefs, updateHome) }
            }
            null -> {
                PrefCard(stringResource(Res.string.pref_appearance)) { ToolbarLookControls(editor, prefs, updateHome) }
                PrefCard(spacing = 0.dp, vertical = 4.dp) {
                    ToolbarSub.entries.forEach { s -> SubPageRow(stringResource(s.title)) { onSub(s) } }
                }
            }
        }
        PageReset(editor, toolbarResets(sub))
}

/** A row that opens a page of its own, looking like a row of the category list. */
@Composable
private fun SubPageRow(title: String, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = palette.text.toComposeColor(), fontSize = 16.sp, modifier = Modifier.weight(1f).searchAnchor(title))
        Icon(NnotesIcons.chevronRight, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
    }
}

@Composable
fun PrefHelp(text: String) {
    Text(text, color = LocalPalette.current.textDim.toComposeColor(), fontSize = 12.sp)
}

/** One stylus side button: the tool it arms while held, and the action a click of it runs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PenButtonRows(
    title: String,
    hold: String,
    onHold: (String) -> Unit,
    tapOptions: List<Pair<String, String>>,
    tap: String,
    onTap: (String) -> Unit,
) {
    FieldLabel(title)
    PrefRow(stringResource(Res.string.pen_button_hold)) {
        OptionDropdown(penButtonOptions.map { (id, label) -> id to stringResource(label) }, hold, onSelect = onHold)
    }
    PrefRow(stringResource(Res.string.pen_button_tap)) {
        OptionDropdown(tapOptions, tap, onSelect = onTap)
    }
}

/** The glass slider, as iOS has it: one sweep from more clear to more tinted, held at Default near the middle. */
@Composable
internal fun GlassIntensity(value: Int, onChange: (Int) -> Unit) {
    val name = when {
        value == Preferences.GLASS_DEFAULT -> stringResource(Res.string.glass_default)
        value < Preferences.GLASS_DEFAULT -> stringResource(Res.string.glass_more_clear)
        else -> stringResource(Res.string.glass_more_tinted)
    }
    // Buttons step past the detent, or it would pull each press back to Default.
    PrefSlider(stringResource(Res.string.caption_intensity), name, value.toFloat(), 0f..100f, buttonStep = 5f) { v ->
        val at = Math.round(v)
        onChange(if (kotlin.math.abs(at - Preferences.GLASS_DEFAULT) <= GLASS_DETENT) Preferences.GLASS_DEFAULT else at)
    }
    if (sdkInt < 33) PrefHelp(stringResource(Res.string.glass_blur_only))
}

/** How near the middle the glass slider holds at Default. */
private const val GLASS_DETENT = 3

/** A sub-heading over a group of settings inside a card. */
@Composable
internal fun FieldLabel(text: String) =
    Text(text, color = LocalPalette.current.accent.toComposeColor(), fontSize = 13.sp, modifier = Modifier.searchAnchor(text))

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomMaterialControls(prefs: Preferences, update: (Preferences) -> Unit) {
    val styles = listOf(
        MaterialStyle.TONAL_SPOT to Res.string.material_style_soft,
        MaterialStyle.VIBRANT to Res.string.material_style_vivid,
        MaterialStyle.FIDELITY to Res.string.material_style_original,
        MaterialStyle.EXPRESSIVE to Res.string.material_style_playful,
        MaterialStyle.FRUIT_SALAD to Res.string.material_style_fresh,
        MaterialStyle.RAINBOW to Res.string.material_style_clean,
        MaterialStyle.NEUTRAL to Res.string.material_style_muted,
        MaterialStyle.MONOCHROME to Res.string.material_style_grayscale,
    )
    // The light theme takes the accent as picked, so only a theme that can turn dark offers a style.
    if (prefs.uiAppearance != "light") {
        PrefRow(stringResource(Res.string.material_style)) {
            ChoiceDropdown(styles.map { it.first to stringResource(it.second) }, prefs.materialStyle) { update(prefs.copy(materialStyle = it)) }
        }
    }
    val percent = Math.round(prefs.materialContrast * 100).toInt()
    PrefSlider(
        stringResource(Res.string.filter_contrast),
        if (percent > 0) "+$percent%" else "$percent%",
        prefs.materialContrast.toFloat(),
        -1f..1f,
        steps = 19,
        onType = { update(prefs.copy(materialContrast = Math.round(it.coerceIn(-100f, 100f) / 10) / 10.0)) },
    ) { update(prefs.copy(materialContrast = Math.round(it * 10) / 10.0)) }
}

@Composable
internal fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) palette.selectionBackground.toComposeColor() else palette.surface.toComposeColor())
            .border(1.dp, if (selected) palette.accent.toComposeColor() else palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .semantics { this.selected = selected }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = if (selected) palette.selectionForeground.toComposeColor() else palette.text.toComposeColor(),
            fontSize = 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun ColorDot(color: Color, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val label = Rgba.toHex(Rgba.fromArgb(color.toArgb()))
    Box(
        Modifier
            .size(30.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics {
                this.selected = selected
                contentDescription = label
            }
            .then(if (selected) Modifier.border(2.dp, palette.accent.toComposeColor(), CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, palette.border.toComposeColor(), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
    )
}

/** A spectrum wheel signals that this dot opens the full picker. */
private val spectrumBrush = Brush.sweepGradient(
    listOf(
        Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
        Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
    ),
)

/**
 * A spectrum dot that opens [grid], a popup of colour swatches — shared by the accent and
 * page-colour rows. Until a colour outside the row's presets is chosen the dot shows the
 * spectrum wheel; once one is, it fills with that colour and reads as selected.
 */
@Composable
internal fun ColorPickerDot(
    current: Rgba?,
    custom: Boolean,
    onPick: (Rgba) -> Unit,
    dismissOnPick: Boolean = true,
    enabled: Boolean = true,
    grid: @Composable (onDismiss: () -> Unit, onPick: (Rgba) -> Unit) -> Unit,
) {
    val palette = LocalPalette.current
    val label = stringResource(Res.string.material_custom_colour)
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(30.dp)
                .alpha(if (enabled) 1f else 0.4f)
                .semantics { contentDescription = label }
                .then(if (custom) Modifier.border(2.dp, palette.accent.toComposeColor(), CircleShape) else Modifier)
                .padding(4.dp)
                .clip(CircleShape)
                .then(if (custom && current != null) Modifier.background(current.toComposeColor()) else Modifier.background(spectrumBrush))
                .border(1.dp, palette.border.toComposeColor(), CircleShape)
                .clickable(enabled = enabled) { open = true },
        )
        // A live picker (e.g. the page/ink popup) edits across several taps, so it stays open until a
        // tap outside; a one-shot grid (the accent swatches) closes the moment a colour is chosen.
        if (open) grid({ open = false }, { onPick(it); if (dismissOnPick) open = false })
    }
}

/**
 * "None, or a colour" as one control: [noneLabel] (Off, Default, Auto) beside the colour, each a
 * tap away. A tap on the colour while it is chosen opens [picker]. While none is chosen the colour
 * side shows the one last used here, else [suggested], and a tap brings that back.
 */
@Composable
internal fun ColorOrNone(
    noneLabel: String,
    value: Rgba?,
    suggested: Rgba,
    onChange: (Rgba?) -> Unit,
    picker: @Composable (onDismiss: () -> Unit, onPick: (Rgba) -> Unit) -> Unit,
) {
    val palette = LocalPalette.current
    val label = stringResource(Res.string.material_custom_colour)
    var kept by remember { mutableStateOf<Rgba?>(null) }
    var open by remember { mutableStateOf(false) }
    val on = value != null
    val shown = value ?: kept ?: suggested
    val outer = MaterialTheme.shapes.small
    val inner = outer.nested(3.dp, LocalDensity.current)
    val chosen = palette.selectionBackground.toComposeColor()
    val onChosen = palette.selectionForeground.toComposeColor()
    Row(
        Modifier
            .height(LocalButtonHeight.current)
            .clip(outer)
            .background(if (LocalOnCard.current) panelColors().raised else palette.bg.toComposeColor())
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .clip(inner)
                .background(if (on) Color.Transparent else chosen)
                .semantics { selected = !on }
                .clickable(role = Role.RadioButton) {
                    kept = value ?: kept
                    onChange(null)
                }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                noneLabel,
                color = if (on) palette.textDim.toComposeColor() else onChosen,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.Normal else FontWeight.Medium,
                maxLines = 1,
            )
        }
        Box {
            Row(
                Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .clip(inner)
                    .background(if (on) chosen else Color.Transparent)
                    .semantics {
                        selected = on
                        contentDescription = label
                    }
                    .clickable(role = Role.RadioButton) { if (on) open = true else onChange(shown) },
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(18.dp).clip(CircleShape).background(shown.toComposeColor()).border(1.dp, palette.border.toComposeColor(), CircleShape))
                if (on) Icon(NnotesIcons.chevronDown, null, tint = onChosen, modifier = Modifier.size(12.dp))
            }
            // The picker edits live across several taps, so it stays until a tap outside.
            if (open) picker({ open = false }, { onChange(it) })
        }
    }
}

/** Where each [SwatchRole]'s circles are kept: the settings file, shared by every row of that role. */
interface SwatchStore {
    fun swatches(role: SwatchRole): List<Rgba>
    fun setSwatch(role: SwatchRole, index: Int, color: Rgba)
}

/**
 * A role's five colour circles. A tap applies one; a tap on the one already [selected] opens the
 * picker and recolours that circle, as the toolbar's pen swatches do. Emits the circles straight
 * into the caller's row, so a Default chip can sit before them.
 */
@Composable
internal fun SwatchCircles(store: SwatchStore, role: SwatchRole, selected: Rgba?, onPick: (Rgba) -> Unit) {
    var swatches by remember(role) { mutableStateOf(store.swatches(role)) }
    var editing by remember { mutableStateOf<Int?>(null) }
    swatches.forEachIndexed { i, c ->
        Box {
            ColorDot(c.toComposeColor(), selected == c) { if (selected == c) editing = i else onPick(c) }
            if (editing == i) PageColorGridPopup(c, onDismiss = { editing = null }) { picked ->
                swatches = swatches.toMutableList().also { it[i] = picked }
                store.setSwatch(role, i, picked)
                onPick(picked)
            }
        }
    }
}

/** One tappable colour cell in a picker grid. */
/**
 * The colour-code picker shown inside a note/folder's overflow menu: a None row to clear the colour,
 * then the picker's full matrix (pale tints through near-black plus the greyscale row). [onPick] is
 * called with null for None. Rendered directly inside the menu's own dropdown column, under a row
 * leading back to the menu's own rows when it has them ([onBack]).
 */
@Composable
internal fun ColorCodeMenuContent(onBack: (() -> Unit)? = null, onPick: (Rgba?) -> Unit) {
    val palette = LocalPalette.current
    if (onBack != null) MenuBack(stringResource(Res.string.colour_code), onBack)
    DropdownMenuItem(
        text = { Text(stringResource(Res.string.none)) },
        onClick = { onPick(null) },
        leadingIcon = { Box(Modifier.size(18.dp).border(1.5.dp, palette.textDim.toComposeColor(), CircleShape)) },
    )
    Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)) { FullSwatchGrid { onPick(it) } }
}

/**
 * Page/pattern colour picker: the shared [ColorPickerPopup] (Swatches + Spectrum tabs, full
 * 13×13 range from pale tint to near-black plus a greyscale row, and HEX/RGB fields), so paper-like
 * and muted page backgrounds are reachable, not just the saturated ones. It keeps no recents list.
 */
@Composable
internal fun PageColorGridPopup(initial: Rgba?, onDismiss: () -> Unit, onPick: (Rgba) -> Unit) {
    ColorPickerPopup(initial = initial, recents = emptyList(), onDismiss = onDismiss, onPick = onPick)
}

/** A full-width tappable row: its highlight reaches [PREF_ROW_BLEED] past the card's content edge, rounded, while its content stays aligned. */
@Composable
internal fun Modifier.prefRow(role: Role? = null, onClick: () -> Unit): Modifier {
    val bleed = PREF_ROW_BLEED
    return this
        .layout { measurable, constraints ->
            val extra = (bleed * 2).roundToPx()
            val wide = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth
            val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
            layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed.roundToPx(), 0) }
        }
        .clip(MaterialTheme.shapes.small)
        .clickable(role = role, onClick = onClick)
        .padding(horizontal = bleed)
}

private val PREF_ROW_BLEED = 8.dp

/** A setting on one line, as [CheckRow] lays out a switch: the [label] at the start, its [control] (usually a dropdown) at the end. */
@Composable
internal fun PrefRow(label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 12.dp).searchAnchor(label))
        control()
    }
}

/** A slider under its [label], with the [value] at the row's end as other settings have theirs; given [onType], a tap on it types another. */
@Composable
internal fun PrefSlider(
    label: String,
    value: String,
    position: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    buttonStep: Float? = null,
    onType: ((Float) -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 12.dp).searchAnchor(label))
            TypedValue(value, onType = onType)
        }
        StepSlider(
            value = position,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            colors = NoTicks,
            modifier = Modifier.fillMaxWidth().height(32.dp),
            buttonStep = buttonStep,
        )
    }
}

/** A memory budget of [mb]: the first stop, 0, is Automatic ([autoMb]); the rest run from [min] to the [max] this device allows. */
@Composable
private fun MemorySlider(label: String, mb: Int, autoMb: Int, min: Int, max: Int, step: Int, onSet: (Int) -> Unit) {
    val stops = (max - min) / step + 1
    val stop = if (mb <= 0) 0 else ((mb - min) / step + 1).coerceIn(1, stops)
    PrefSlider(
        label,
        if (stop == 0) stringResource(Res.string.pref_memory_auto, autoMb) else stringResource(Res.string.pref_memory_mb, min + (stop - 1) * step),
        stop.toFloat(),
        0f..stops.toFloat(),
        steps = (stops - 1).coerceAtLeast(0),
        onType = { onSet(min + Math.round((it - min) / step).coerceIn(0, stops - 1) * step) },
    ) {
        val at = Math.round(it)
        onSet(if (at == 0) 0 else min + (at - 1) * step)
    }
}

/** Export a backup: the settings always, the notes folder when ticked. */
@Composable
internal fun BackupDialog(onDismiss: () -> Unit, onExport: (withNotes: Boolean) -> Unit) {
    var notes by remember { mutableStateOf(true) }
    SheetDialog(
        title = stringResource(Res.string.pref_backup),
        onDismiss = onDismiss,
        foot = {
            ConfirmButtons(stringResource(Res.string.menu_export), onCancel = onDismiss) {
                onDismiss()
                onExport(notes)
            }
        },
    ) {
        // The file is read back by its settings, so they always go in and only the notes are optional.
        Box(Modifier.alpha(0.5f)) { CheckRow(stringResource(Res.string.settings), true) {} }
        CheckRow(stringResource(Res.string.kind_notes), notes) { notes = it }
    }
}

/** [BackupDialog] in reverse: what to take from a backup file, with the notes greyed out when it has none. */
@Composable
internal fun ImportBackupDialog(hasNotes: Boolean, onDismiss: () -> Unit, onImport: (settings: Boolean, notes: Boolean) -> Unit) {
    var settings by remember { mutableStateOf(true) }
    var notes by remember { mutableStateOf(hasNotes) }
    SheetDialog(
        title = stringResource(Res.string.import_settings_title),
        onDismiss = onDismiss,
        foot = {
            ConfirmButtons(stringResource(Res.string.import_title), onCancel = onDismiss, enabled = settings || notes) {
                onDismiss()
                onImport(settings, notes)
            }
        },
    ) {
        CheckRow(stringResource(Res.string.settings), settings) { settings = it }
        if (settings) PrefHelp(stringResource(Res.string.import_settings_confirm))
        Box(Modifier.alpha(if (hasNotes) 1f else 0.5f)) { CheckRow(stringResource(Res.string.kind_notes), notes) { if (hasNotes) notes = it } }
        PrefHelp(stringResource(if (hasNotes) Res.string.import_settings_notes else Res.string.backup_no_notes))
    }
}

@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.prefRow(Role.Switch) { onChange(!checked) }.heightIn(min = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = LocalPalette.current.text.toComposeColor(), fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 12.dp).searchAnchor(label))
        CompactSwitch(checked, onChange = onChange)
    }
}

/**
 * One side of a custom page, in millimetres. The field keeps whatever is typed so a number can be
 * cleared and retyped; only a value that parses inside the settable range reaches the preference.
 */
@Composable
private fun RowScope.MillimetreField(label: String, value: Double, onChange: (Double) -> Unit) {
    var text by remember { mutableStateOf(formatMm(value)) }
    // Adopt an outside change (Reset to defaults) without ever rewriting what is being typed.
    LaunchedEffect(value) { if (text.trim().toDoubleOrNull() != value) text = formatMm(value) }
    Box(Modifier.weight(1f)) {
        DialogField(
            text,
            { raw ->
                text = raw
                parseMm(raw)?.let(onChange)
            },
            label = label,
            keyboard = KeyboardType.Decimal,
        )
    }
}

/** [OptionDropdown] over typed values, for settings that are not stored as string ids. */
@Composable
internal fun <T> ChoiceDropdown(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) =
    OptionDropdown(options.mapIndexed { i, o -> "$i" to o.second }, "${options.indexOfFirst { it.first == selected }}") { onSelect(options[it.toInt()].first) }

/** One width for settings dropdowns, so a column of them lines up; one beside buttons may fill its row instead. */
private val DROPDOWN_WIDTH = 168.dp

/** The shared preferences dropdown: a filled field showing the current choice and a down chevron. */
@Composable
internal fun OptionDropdown(options: List<Pair<String, String>>, selectedId: String, checked: Set<String> = emptySet(), dividerBefore: String? = null, modifier: Modifier = Modifier.width(DROPDOWN_WIDTH), onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val palette = LocalPalette.current
    val label = options.firstOrNull { it.first == selectedId }?.second ?: options.first().second
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(panelColors().raised)
                .clickable { expanded = true }
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = palette.text.toComposeColor(), fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Icon(NnotesIcons.chevronDown, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, lbl) ->
                if (id == dividerBefore) HorizontalDivider(color = palette.border.toComposeColor())
                DropdownMenuItem(
                    text = { Text(lbl) },
                    trailingIcon = if (id in checked) {
                        { Icon(NnotesIcons.check, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(14.dp)) }
                    } else null,
                    onClick = { onSelect(id); expanded = false },
                )
            }
        }
    }
}
