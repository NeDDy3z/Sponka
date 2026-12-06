package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.rememberFolderPicker
import com.neddy.nnotes.platform.permissionGranted
import com.neddy.nnotes.platform.appIcon
import com.neddy.nnotes.platform.AppPermission
import com.neddy.nnotes.platform.sdkInt
import com.neddy.nnotes.platform.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.neddy.nnotes.platform.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.neddy.nnotes.platform.LocalPlatformContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.platform.MathOcr
import com.neddy.nnotes.res.*
import com.neddy.nnotes.platform.showToast
import com.neddy.nnotes.settings.Preferences
import com.neddy.nnotes.sync.CloudServices
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private enum class OnboardingStep { WELCOME, STORAGE, THEME, INPUT, HOME, SYSTEM, SYNC, PERMISSIONS, OCR, TOOLBAR, DONE }

/** First-run setup, drawn over everything until finished or skipped. Storage comes first, and the
 * other pages reuse the Preferences controls, so both edit the same settings. */
@Composable
fun Onboarding(editor: Editor) {
    val palette = LocalPalette.current
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    val steps = OnboardingStep.entries
    var stepIndex by rememberSaveable { mutableStateOf(0) }
    // Quick setup stops after the storage page; full setup walks every page.
    var fullSetup by rememberSaveable { mutableStateOf(true) }
    val step = steps[stepIndex]
    val appPermissions = rememberOnResume {
        permissionGranted(context, AppPermission.MICROPHONE) && permissionGranted(context, AppPermission.NOTIFICATIONS)
    }
    val battery = rememberBatteryUnrestricted()
    // Moving between pages hops over Permissions when there is nothing left to grant.
    fun skips(i: Int) = when (steps[i]) {
        OnboardingStep.SYSTEM -> com.neddy.nnotes.Flavor.systemSection == null
        OnboardingStep.PERMISSIONS -> appPermissions && (battery || CloudServices.byId(editor.preferences.cloudService) == null)
        else -> false
    }
    // What each page ended as, by step index: true when set up (Continue), false when skipped.
    val outcomes = remember { mutableStateMapOf<Int, Boolean>() }
    fun forward(setUp: Boolean = true) {
        outcomes[stepIndex] = setUp
        stepIndex++
        if (skips(stepIndex)) stepIndex++
    }
    fun back() {
        stepIndex--
        if (skips(stepIndex)) stepIndex--
    }
    // Leaving the OCR page while a math model downloads: remind once where training lives, then go on.
    var reminded by rememberSaveable { mutableStateOf(false) }
    var afterReminder by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun leave(go: () -> Unit) {
        val downloading = MathOcr.states.value[editor.preferences.mathModel] is MathOcr.State.Downloading
        if (steps[stepIndex] == OnboardingStep.OCR && downloading && !reminded) afterReminder = go else go()
    }
    var prefs by remember { mutableStateOf(editor.preferences) }
    fun update(p: Preferences) {
        prefs = p
        editor.applyPreferences(p)
    }
    fun updateHome(p: Preferences) {
        prefs = p
        editor.applyHomePreferences(p)
    }
    LaunchedEffect(editor.prefsVersion) { prefs = editor.preferences }

    // The root that held the notes before a change, while the "copy them over?" question is open.
    var copyFrom by remember { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }
    var practiceOpen by remember { mutableStateOf(false) }
    var confirmSkip by remember { mutableStateOf(false) }
    fun choose(root: String) {
        val old = editor.browseRoot
        if (root == old) return
        editor.updateBrowseRoot(root)
        if (old != null) copyFrom = old
    }
    val pickFolder = rememberFolderPicker { uri -> if (uri != null) choose(uri.toString()) }
    val appStorage = remember { com.neddy.nnotes.platform.appStorageTreeUri(context).toString() }
    val ready = editor.browseRoot != null && !copying

    val drag = remember { ToolbarDrag(editor) }
    val scroll = rememberScrollState()
    var rootTopLeft by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(drag.active) {
        while (drag.active) {
            val delta = edgeScrollDelta(drag.pointer.y, viewport)
            if (delta != 0f) {
                scroll.scrollBy(delta)
                drag.retarget()
            }
            delay(16L)
        }
    }
    var toolbarSub by rememberSaveable(stepIndex) { mutableStateOf<ToolbarSub?>(null) }
    LaunchedEffect(stepIndex, toolbarSub) { scroll.scrollTo(0) }
    // Back leaves a toolbar subpage first, then walks the pages; on the first one it is swallowed, since storage must be picked.
    fun goBack() { if (toolbarSub != null) toolbarSub = null else leave(::back) }
    BackHandler(enabled = !practiceOpen && (stepIndex > 0 || toolbarSub != null)) { goBack() }

    if (practiceOpen) {
        MathPractice(editor.preferences.mathModel, onBack = { practiceOpen = false })
        return
    }

    Box(
        Modifier.fillMaxSize()
            .background(palette.bg.toComposeColor())
            .pointerInput(Unit) {} // keep touches off the screen underneath
            .onGloballyPositioned { rootTopLeft = it.boundsInRoot().topLeft },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
            // One centered column shared by the pages and the buttons, so wide screens keep a readable width.
            Column(Modifier.fillMaxHeight().widthIn(max = 560.dp).fillMaxWidth()) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { viewport = it.boundsInRoot() }) {
                    // At least as tall as the screen, so a short page sits in the middle and a long one scrolls from the top.
                    Column(
                        Modifier.fillMaxWidth().dragVerticalScroll(scroll).heightIn(min = maxHeight).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // One left edge for every control, matching the sections embedded from Preferences.
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (step) {
                                OnboardingStep.WELCOME -> {
                                    val icon = remember { appIcon(context) }
                                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                            icon?.let { Image(it, null, Modifier.size(64.dp)) }
                                            Text(stringResource(Res.string.app_name), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 32.sp)
                                        }
                                        Spacer(Modifier.height(16.dp))
                                        Text(stringResource(Res.string.onboarding_welcome_text), color = palette.text.toComposeColor(), fontSize = 18.sp, textAlign = TextAlign.Center)
                                        Spacer(Modifier.height(40.dp))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                SheetButton(
                                                    stringResource(Res.string.onboarding_quick_setup),
                                                    Modifier.fillMaxWidth().border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.medium),
                                                ) { fullSetup = false; forward() }
                                                Text(stringResource(Res.string.onboarding_quick_setup_text), color = palette.textDim.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center)
                                            }
                                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                SheetButton(stringResource(Res.string.onboarding_full_setup), Modifier.fillMaxWidth(), ButtonKind.CONFIRM) {
                                                    fullSetup = true; forward()
                                                }
                                                Text(stringResource(Res.string.onboarding_full_setup_text), color = palette.textDim.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center)
                                            }
                                        }
                                        Spacer(Modifier.height(40.dp))
                                        Text(stringResource(Res.string.onboarding_welcome_skip_note), color = palette.textDim.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center)
                                    }
                                }
                                OnboardingStep.STORAGE -> {
                                    // Language comes first so the rest of the setup reads in it.
                                    PrefCard(stringResource(R.string.pref_language)) { LanguageSection() }
                                    Spacer(Modifier.height(8.dp))
                                    SectionTitle(stringResource(Res.string.onboarding_storage_title))
                                    val root = editor.browseRoot
                                    // Equal width from the weights, equal height from the intrinsic row.
                                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        PrimaryButton(
                                            NnotesIcons.folder, stringResource(Res.string.choose_folder), Modifier.weight(1f).fillMaxHeight(),
                                            selected = root != null && root != appStorage,
                                        ) { if (!copying) pickFolder() }
                                        PrimaryButton(
                                            NnotesIcons.database, stringResource(Res.string.use_app_storage), Modifier.weight(1f).fillMaxHeight(),
                                            selected = root == appStorage,
                                        ) { if (!copying) choose(appStorage) }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        for (text in listOf(Res.string.onboarding_storage_folder_text, Res.string.onboarding_storage_app_text)) {
                                            Text(stringResource(text), Modifier.weight(1f), color = palette.textDim.toComposeColor(), fontSize = 12.sp, textAlign = TextAlign.Center)
                                        }
                                    }
                                    // Always laid out, only hidden, so the centered page doesn't shift when a copy starts or ends.
                                    Row(
                                        Modifier.alpha(if (copying) 1f else 0f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (copying) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Spacer(Modifier.size(20.dp))
                                        Text(stringResource(Res.string.onboarding_copying), color = palette.text.toComposeColor(), fontSize = 13.sp)
                                    }
                                }
                                OnboardingStep.THEME -> {
                                    SectionTitle(stringResource(Res.string.pref_appearance))
                                    ThemeControls(prefs, ::update, ::updateHome)
                                    // The same two switches as Preferences > General.
                                    CheckRow(stringResource(Res.string.pref_start_fullscreen), editor.fullscreen) { editor.setFullscreenPref(it) }
                                    if (!com.neddy.nnotes.Flavor.desktop) CheckRow(stringResource(Res.string.pref_keep_screen_on), prefs.keepScreenOn) { updateHome(prefs.copy(keepScreenOn = it)) }
                                }
                                OnboardingStep.INPUT -> {
                                    SectionTitle(stringResource(Res.string.pref_input))
                                    InputControls(prefs, ::update)
                                }
                                OnboardingStep.HOME -> {
                                    SectionTitle(stringResource(Res.string.pref_home_explorer))
                                    HomeExplorerControls(editor, prefs, ::updateHome)
                                }
                                OnboardingStep.SYSTEM -> {
                                    SectionTitle(stringResource(Res.string.pref_system))
                                    com.neddy.nnotes.Flavor.systemSection?.invoke()
                                }
                                OnboardingStep.SYNC -> CloudSyncSection(editor, onOpenLog = null)
                                OnboardingStep.PERMISSIONS -> PrefCard(stringResource(R.string.pref_permissions)) {
                                    PermissionsSection(syncOn = CloudServices.byId(prefs.cloudService) != null)
                                }
                                OnboardingStep.OCR -> {
                                    SectionTitle(stringResource(Res.string.pref_ocr))
                                    if (com.neddy.nnotes.Flavor.desktop && com.neddy.nnotes.Flavor.handwriting == null) {
                                        Text(stringResource(Res.string.ocr_text_desktop), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
                                    }
                                    if (com.neddy.nnotes.Flavor.ocr) {
                                        if (com.neddy.nnotes.Flavor.handwriting != null) {
                                            FieldLabel(stringResource(Res.string.pref_ocr_handwriting_language))
                                            HandwritingLanguageControls(prefs.ocrLanguage) { update(prefs.copy(ocrLanguage = it)) }
                                        }
                                        FieldLabel(stringResource(Res.string.pref_ocr_math))
                                        MathAddonControls(prefs, ::update, onTrain = { practiceOpen = true })
                                    } else if (!com.neddy.nnotes.Flavor.desktop) {
                                        OcrUnavailableNote()
                                    }
                                }
                                OnboardingStep.TOOLBAR -> {
                                    SectionTitle(stringResource(Res.string.pref_toolbar))
                                    ToolbarSettings(editor, prefs, ::updateHome, drag)
                                }
                                OnboardingStep.DONE -> {
                                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        SectionTitle(stringResource(Res.string.onboarding_done_title))
                                        Text(stringResource(Res.string.onboarding_done_text), color = palette.textDim.toComposeColor(), fontSize = 13.sp, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                }
                if (fullSetup && step != OnboardingStep.WELCOME) {
                    // Only the pages this run will show; skipped ones don't count.
                    // The closing page isn't a setting, so it gets no marker; on it every marker reads as passed.
                    val shown = (1 until steps.size).filter { steps[it] != OnboardingStep.DONE && (it == stepIndex || !skips(it)) }
                    val current = if (step == OnboardingStep.DONE) shown.size else shown.indexOf(stepIndex)
                    ProgressDots(current, shown.map { outcomes[it] }, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
                }
                // The welcome page answers with its own two buttons.
                if (step != OnboardingStep.WELCOME) Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Back on the leading edge, the way forward on the trailing one.
                    if (stepIndex > 0) SheetButton(stringResource(Res.string.onboarding_back)) { leave(::back) }
                    Spacer(Modifier.weight(1f))
                    if (step == OnboardingStep.DONE) {
                        SheetButton(stringResource(Res.string.onboarding_finish), kind = ButtonKind.CONFIRM, onClick = editor::finishOnboarding)
                    } else if (!fullSetup) {
                        SheetButton(stringResource(Res.string.onboarding_finish), kind = ButtonKind.CONFIRM, enabled = ready, onClick = editor::finishOnboarding)
                    } else {
                        SheetButton(stringResource(Res.string.onboarding_skip), enabled = ready) { confirmSkip = true }
                        // Storage can't be skipped, so its page only offers Continue.
                        if (step != OnboardingStep.STORAGE) SheetButton(stringResource(Res.string.onboarding_skip_page)) { leave { forward(setUp = false) } }
                        SheetButton(stringResource(Res.string.onboarding_continue), kind = ButtonKind.CONFIRM, enabled = ready) { leave { forward() } }
                    }
                }
            }
        }
        drag.Ghost(rootTopLeft)
    }

    afterReminder?.let { go ->
        val path = listOf(Res.string.preferences, Res.string.pref_ocr, Res.string.pref_ocr_math, Res.string.math_practice_open)
            .map { stringResource(it) }.joinToString(" > ")
        val done = { reminded = true; afterReminder = null; go() }
        SheetDialog(
            title = stringResource(Res.string.math_practice_open),
            onDismiss = done,
            text = stringResource(Res.string.onboarding_train_reminder, path),
            foot = { DialogButtons { DialogButton(com.neddy.nnotes.platform.okLabel(), ButtonKind.CONFIRM, onClick = done) } },
        )
    }

    if (confirmSkip) {
        SheetDialog(
            title = stringResource(Res.string.onboarding_skip_title),
            onDismiss = { confirmSkip = false },
            text = stringResource(Res.string.onboarding_skip_message),
            foot = { ConfirmButtons(stringResource(Res.string.onboarding_skip), { confirmSkip = false }) { confirmSkip = false; editor.finishOnboarding() } },
        )
    }

    copyFrom?.let { from ->
        SheetDialog(
            title = stringResource(Res.string.onboarding_copy_title),
            onDismiss = { copyFrom = null },
            text = stringResource(Res.string.onboarding_copy_message),
            foot = {
                DialogButtons {
                    DialogButton(stringResource(Res.string.onboarding_copy_skip)) { copyFrom = null }
                    DialogButton(stringResource(Res.string.onboarding_copy_confirm), ButtonKind.CONFIRM) copy@{
                        copyFrom = null
                        val to = editor.browseRoot ?: return@copy
                        copying = true
                        scope.launch {
                            val (copied, failed) = withContext(Dispatchers.IO) { editor.copyStorage(from, to) }
                            copying = false
                            editor.relistTree()
                            val message = if (failed == 0) str(Res.string.onboarding_copy_done, copied)
                            else str(Res.string.onboarding_copy_partial, copied, failed)
                            showToast(context, message, long = true)
                        }
                    }
                }
            },
        )
    }
}

/** Row of page markers in fixed slots, so nothing shifts as pages change. The current page is a ring,
 * passed pages show a check (set up) or an X (skipped), and the rest are dim dots. */
@Composable
private fun ProgressDots(current: Int, outcomes: List<Boolean?>, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        outcomes.forEachIndexed { i, outcome ->
            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                when {
                    // Drawn from one centre: nested boxes round each size to whole pixels and the dot drifts.
                    i == current -> Canvas(Modifier.size(16.dp)) {
                        val accent = palette.accent.toComposeColor()
                        drawCircle(accent, radius = 7.dp.toPx(), style = Stroke(2.dp.toPx()))
                        drawCircle(accent, radius = 3.dp.toPx())
                    }
                    i < current && outcome != null -> Box(
                        Modifier.size(16.dp).clip(CircleShape)
                            .background((if (outcome) palette.accent else palette.surfaceHi).toComposeColor()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (outcome) NnotesIcons.check else NnotesIcons.close, null, Modifier.size(11.dp),
                            tint = (if (outcome) palette.bg else palette.textDim).toComposeColor(),
                        )
                    }
                    else -> Box(Modifier.size(8.dp).clip(CircleShape).background(palette.border.toComposeColor()))
                }
            }
        }
    }
}
