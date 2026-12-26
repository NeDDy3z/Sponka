package com.xnotes.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draw.alpha
import com.xnotes.core.shapes.reorderedKeys
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.withLink
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.R
import com.xnotes.core.model.Rgba
import com.xnotes.settings.ExplorerLayout
import com.xnotes.core.shapes.ConnectorPresets
import com.xnotes.core.shapes.ShapePresets
import com.xnotes.core.tools.InkPalette
import com.xnotes.core.tools.Tool
import com.xnotes.platform.HandwritingOcr
import com.xnotes.platform.MathLlm
import com.xnotes.platform.MathModel
import com.xnotes.platform.MathOcr
import com.xnotes.platform.MathTraining
import com.xnotes.settings.HOME_SWIPES
import com.xnotes.settings.Preferences
import com.xnotes.settings.CornerStyle
import com.xnotes.settings.ToolbarPosition
import com.xnotes.settings.ToolbarSize
import com.xnotes.settings.MaterialColourMode
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.WarningColor
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Pick the handwritten-maths model and download, update or delete it; [onTrain] opens training. */
@Composable
internal fun MathAddonControls(prefs: Preferences, update: (Preferences) -> Unit, onTrain: (() -> Unit)? = null) {
    val selected = prefs.mathModel
    val onSelect: (String) -> Unit = { update(prefs.copy(mathModel = it)) }
    val custom = selected == MathOcr.CUSTOM_LLM
    val context = LocalContext.current
    val resources = LocalResources.current
    val palette = LocalPalette.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) {
        MathOcr.refresh(context)
        MathOcr.refreshCatalog(context)
    }
    val catalog by MathOcr.catalog.collectAsState()
    val states by MathOcr.states.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    var learning by remember { mutableStateOf<String?>(null) }
    var offerFor by remember { mutableStateOf<MathModel?>(null) }
    // Bumped after training so the counts below are read again.
    var trainedVersion by remember { mutableStateOf(0) }
    if (!MathOcr.supported) {
        Text(stringResource(R.string.math_model_unsupported), color = palette.text.toComposeColor(), fontSize = 12.sp)
        return
    }
    val model = catalog.firstOrNull { it.id == selected } ?: catalog.firstOrNull() ?: return
    val state = if (custom) MathOcr.State.Missing else states[model.id] ?: MathOcr.State.Missing
    // What training and corrections are kept under, and whether the pick can convert yet.
    val usedId = if (custom) MathOcr.CUSTOM_LLM else model.id
    val usable = if (custom) prefs.mathLlmUrl.isNotBlank() && prefs.mathLlmModel.isNotBlank() else state == MathOcr.State.Installed
    val installedIds = catalog.filter { states[it.id] == MathOcr.State.Installed }.map { it.id }.toSet()
    val sizeMb = model.downloadBytes / 1_000_000
    // One download at a time: the others' buttons wait for it.
    val busy = states.any { (id, st) -> st is MathOcr.State.Downloading && id != model.id }

    // A download that just finished (seen going from Downloading to Installed) offers training.
    var wasDownloading by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(model.id, state) {
        if (state is MathOcr.State.Downloading) wasDownloading = model.id
        else if (state == MathOcr.State.Installed && wasDownloading == model.id) {
            wasDownloading = null
            offerFor = model
        }
    }

    fun learnFromSaved(id: String) {
        learning = ""
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    MathTraining.trainFromSamples(context, id) { done, total ->
                        scope.launch { learning = resources.getString(R.string.math_model_learning, done, total) }
                    }
                }
            }
            learning = null
            trainedVersion++
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val recommended = stringResource(R.string.math_model_recommended)
        OptionDropdown(
            catalog.map { it.id to "${it.name} ${it.version}" + if (it.id == MathOcr.RECOMMENDED_MODEL) " ($recommended)" else "" } +
                (MathOcr.CUSTOM_LLM to stringResource(R.string.math_llm_option)),
            usedId, installedIds, MathOcr.CUSTOM_LLM, Modifier.weight(1f), onSelect,
        )
        when (state) {
            MathOcr.State.Installed -> {
                Text(stringResource(R.string.math_model_downloaded), color = palette.textDim.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                OutlinedSheetButton(stringResource(R.string.delete)) { confirmDelete = true }
            }
            MathOcr.State.Missing -> if (!custom)
                OutlinedSheetButton(stringResource(R.string.math_model_download, sizeMb), enabled = !busy) { MathOcr.startDownload(context, model) }
            else -> Unit
        }
    }
    when (state) {
        is MathOcr.State.Downloading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearProgressIndicator(progress = { state.done.toFloat() / state.total }, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.math_model_progress, state.done / 1_000_000, state.total / 1_000_000),
                color = palette.text.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp),
            )
            OutlinedSheetButton(stringResource(R.string.cancel)) { MathOcr.cancelDownload(context) }
        }
        is MathOcr.State.Failed -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.math_model_download_failed, state.message), color = palette.danger.toComposeColor(), fontSize = 12.sp, modifier = Modifier.weight(1f))
            OutlinedSheetButton(stringResource(R.string.retry), enabled = !busy) { MathOcr.startDownload(context, model) }
        }
        else -> Unit
    }
    if (custom) MathLlmControls(prefs, update, catalog.filter { it.id in installedIds }) else MathModelInfo(model)
    if (usable) {
        val here = if (custom) null else remember(model.id, states) { MathOcr.installed(context, model.id) }
        if (here != null && MathModel.newer(model.version, here.version)) {
            OutlinedSheetButton(stringResource(R.string.math_model_update, model.version, sizeMb), Modifier.fillMaxWidth(), enabled = !busy) { MathOcr.startDownload(context, model) }
        }
        val counts by produceState(0 to 0, usedId, trainedVersion) {
            value = withContext(Dispatchers.IO) { MathTraining.trainedCount(context, usedId) to MathTraining.unlearnedCount(context, usedId) }
        }
        val (trained, unlearned) = counts
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (trained > 0) pluralStringResource(R.plurals.math_model_trained, trained, trained) else stringResource(R.string.math_model_untrained),
                color = palette.textDim.toComposeColor(), fontSize = 12.sp, modifier = Modifier.weight(1f),
            )
            onTrain?.let { OutlinedSheetButton(stringResource(R.string.math_practice_open), onClick = it) }
        }
        val progress = learning
        if (progress != null) {
            PrefHelp(progress)
        } else if (unlearned > 0) {
            OutlinedSheetButton(stringResource(R.string.math_model_learn_saved, unlearned), Modifier.fillMaxWidth()) { learnFromSaved(usedId) }
        }
    }
    if (confirmDelete) {
        SheetDialog(
            title = stringResource(R.string.math_model_delete_title),
            onDismiss = { confirmDelete = false },
            text = stringResource(R.string.math_model_delete_message, sizeMb),
            foot = {
                ConfirmButtons(stringResource(R.string.delete), { confirmDelete = false }, ButtonKind.DISCARD) {
                    MathOcr.delete(context, model.id)
                    confirmDelete = false
                }
            },
        )
    }
    offerFor?.let { m ->
        val saved = remember(m.id) { MathTraining.unlearnedCount(context, m.id) }
        SheetDialog(
            title = stringResource(R.string.math_training_offer_title, m.name),
            onDismiss = { offerFor = null },
            text = if (saved > 0) stringResource(R.string.math_training_offer_text_saved, saved) else stringResource(R.string.math_training_offer_text),
            foot = {
                DialogButtons {
                    if (saved > 0) DialogButton(stringResource(R.string.math_training_offer_saved), ButtonKind.CHOICE) { offerFor = null; learnFromSaved(m.id) }
                    onTrain?.let { train -> DialogButton(stringResource(R.string.math_training_offer_write), ButtonKind.CHOICE) { offerFor = null; train() } }
                }
                SheetButton(stringResource(R.string.math_training_later), Modifier.fillMaxWidth()) { offerFor = null }
            },
        )
    }
}

/** The custom LLM option: API address, key (kept on this device), model and prompt, plus a test
 * that sends a sample formula and shows the reply. */
@Composable
private fun MathLlmControls(prefs: Preferences, update: (Preferences) -> Unit, installed: List<MathModel>) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var key by remember { mutableStateOf(MathLlm.key(context)) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    @Composable
    fun field(label: String, value: String, placeholder: String, keyboard: KeyboardType = KeyboardType.Uri, mask: Boolean = false, lines: Int = 1, onChange: (String) -> Unit) {
        DialogField(value, onChange, label = label, placeholder = placeholder, lines = lines, keyboard = keyboard, mask = mask)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.math_wip), color = palette.danger.toComposeColor(), fontSize = 12.sp)
        Text(stringResource(R.string.math_llm_description), color = palette.text.toComposeColor(), fontSize = 12.sp)
        field(stringResource(R.string.math_llm_url), prefs.mathLlmUrl, "https://api.openai.com/v1") { update(prefs.copy(mathLlmUrl = it.trim())) }
        PrefHelp(stringResource(R.string.math_llm_url_hint))
        if (MathLlm.insecure(prefs.mathLlmUrl)) Text(stringResource(R.string.math_llm_insecure), color = palette.danger.toComposeColor(), fontSize = 12.sp)
        field(stringResource(R.string.math_llm_key), key, stringResource(R.string.math_llm_key_hint), KeyboardType.Password, mask = true) {
            key = it.trim()
            MathLlm.setKey(context, key)
        }
        field(stringResource(R.string.math_llm_model), prefs.mathLlmModel, "gpt-4o-mini") { update(prefs.copy(mathLlmModel = it.trim())) }
        field(stringResource(R.string.math_llm_prompt), prefs.mathLlmPrompt, MathLlm.DEFAULT_PROMPT, KeyboardType.Text, lines = 3) { update(prefs.copy(mathLlmPrompt = it)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedSheetButton(
                stringResource(R.string.math_llm_test),
                Modifier.weight(1f),
                enabled = !testing && prefs.mathLlmUrl.isNotBlank() && prefs.mathLlmModel.isNotBlank(),
                onClick = {
                    testing = true
                    result = null
                    scope.launch {
                        result = withContext(Dispatchers.IO) {
                            runCatching { MathLlm.recognizePng(context, context.assets.open("math/llm-test.png").use { it.readBytes() }) }
                                .fold({ true to it }, { false to (it.message ?: it.javaClass.simpleName) })
                        }
                        testing = false
                    }
                },
            )
            if (prefs.mathLlmPrompt.isNotEmpty()) OutlinedSheetButton(stringResource(R.string.math_llm_prompt_reset), Modifier.weight(1f)) { update(prefs.copy(mathLlmPrompt = "")) }
        }
        if (testing) PrefHelp(stringResource(R.string.math_llm_testing))
        result?.let { (ok, text) ->
            Text(
                if (ok) stringResource(R.string.math_llm_test_ok, text) else stringResource(R.string.math_llm_test_failed, text),
                color = if (ok) palette.text.toComposeColor() else palette.danger.toComposeColor(), fontSize = 12.sp,
            )
        }
        PrefHelp(stringResource(R.string.math_llm_privacy))
        PrefRow(stringResource(R.string.math_llm_offline)) {
            OptionDropdown(
                listOf("" to stringResource(R.string.math_llm_offline_none)) + installed.map { it.id to it.name },
                prefs.mathLlmOffline,
            ) { update(prefs.copy(mathLlmOffline = it)) }
        }
        PrefHelp(stringResource(R.string.math_llm_offline_hint))
    }
}

/** What a math model is and needs, as bullet points: description, training data, license, size, website, RAM and speed. */
@Composable
private fun MathModelInfo(model: MathModel) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val dim = palette.textDim.toComposeColor()
    fun gb(mb: Int) = String.format(java.util.Locale.US, "%.1f", mb / 1024.0)
    fun secs(s: Double) = String.format(java.util.Locale.US, "%.1f", s)
    val deviceMb = remember {
        val info = android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(info)
        (info.totalMem / (1024 * 1024)).toInt()
    }
    val measured = remember(model.id) { MathOcr.measuredSeconds(context, model.id) }
    @Composable
    fun bullet(text: androidx.compose.ui.text.AnnotatedString, color: androidx.compose.ui.graphics.Color = dim) = Row {
        Text("-", color = dim, fontSize = 12.sp, modifier = Modifier.padding(end = 6.dp))
        Text(text, color = color, fontSize = 12.sp)
    }
    @Composable
    fun bullet(text: String, color: androidx.compose.ui.graphics.Color = dim) = bullet(androidx.compose.ui.text.AnnotatedString(text), color)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (model.description.isNotEmpty()) Text(model.description, color = palette.text.toComposeColor(), fontSize = 12.sp, modifier = Modifier.padding(bottom = 2.dp))
        if (model.trainedOn.isNotEmpty()) bullet(stringResource(R.string.math_model_trained_on, model.trainedOn))
        if (model.license.isNotEmpty()) bullet(stringResource(R.string.math_model_license, model.license))
        bullet(stringResource(R.string.math_model_size, model.downloadBytes / 1_000_000, model.installedBytes / 1_000_000))
        model.website?.let { site ->
            val label = stringResource(R.string.math_model_website)
            bullet(
                androidx.compose.ui.text.buildAnnotatedString {
                    append("$label: ")
                    withLink(
                        androidx.compose.ui.text.LinkAnnotation.Url(
                            site,
                            androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = palette.accent.toComposeColor())),
                        ),
                    ) { append(site.removePrefix("https://")) }
                },
            )
        }
        if (model.recommendedRamMb > 0) bullet(stringResource(R.string.math_model_specs, gb(model.recommendedRamMb), gb(model.minRamMb), secs(model.avgSeconds)))
        measured?.let { bullet(stringResource(R.string.math_model_speed_here, secs(it))) }
        if (deviceMb in 1 until model.recommendedRamMb) bullet(stringResource(R.string.math_model_low_ram, gb(deviceMb)), palette.danger.toComposeColor())
    }
}

/** F-Droid build only: says why OCR is missing and where to get a build that has it. */
@Composable
internal fun OcrUnavailableNote() {
    val palette = LocalPalette.current
    val link = androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = palette.accent.toComposeColor()))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.ocr_unavailable_fdroid), color = palette.text.toComposeColor(), fontSize = 12.sp)
        for ((label, url) in listOf(R.string.ocr_get_github to OCR_GITHUB_URL, R.string.ocr_get_play to OCR_PLAY_URL)) {
            val text = stringResource(label)
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    withLink(androidx.compose.ui.text.LinkAnnotation.Url(url, link)) { append(text) }
                },
                fontSize = 13.sp,
            )
        }
    }
}

/** Pick the handwriting language and download or delete its model; downloaded ones get a check. */
@Composable
internal fun HandwritingLanguageControls(selected: String, onSelect: (String) -> Unit) {
    val palette = LocalPalette.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var downloaded by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun act(action: () -> Unit) {
        busy = true
        error = null
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching(action).onFailure { error = it.message ?: it.toString() }
                runCatching { HandwritingOcr.downloadedLanguages() }.onSuccess { downloaded = it }
            }
            busy = false
        }
    }
    LaunchedEffect(Unit) { act {} }
    val options = HandwritingOcr.LANGUAGES.map {
        it to java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH).replaceFirstChar(Char::titlecase)
    }
    val isDownloaded = selected in downloaded
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OptionDropdown(options, selected, downloaded, modifier = Modifier.weight(1f), onSelect = onSelect)
        OutlinedSheetButton(stringResource(if (busy) R.string.working else R.string.download), enabled = !busy && !isDownloaded) { act { HandwritingOcr.ensureModelDownloaded(selected) } }
        OutlinedSheetButton(stringResource(R.string.delete), kind = ButtonKind.DISCARD, enabled = !busy && isDownloaded) { act { HandwritingOcr.deleteModel(selected) } }
    }
    error?.let { Text(stringResource(R.string.failed_reason, it), color = palette.danger.toComposeColor(), fontSize = 12.sp) }
}

/** Locales the app ships strings for; keep in sync with the res/values-* folders. */
private val APP_LANGUAGES = listOf("en", "ar", "cs", "de", "es", "fr", "he", "it", "ko", "ml", "pt-BR", "pt-PT", "ru", "si", "sv", "th", "tr", "uk", "zh-Hans")
private const val OCR_GITHUB_URL = "https://github.com/NeDDy3z/Sponka/releases"
private const val OCR_PLAY_URL = "https://play.google.com/store/apps/details?id=com.neddy.nnotes"
private const val LANGUAGE_REQUEST_URL = "https://github.com/NeDDy3z/Sponka/issues/new?title=Language+request%3A+"

private fun nativeName(tag: String): String {
    val locale = java.util.Locale.forLanguageTag(tag)
    return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
}

/** Supported languages. Android 13+ sets the app language directly and rebuilds the activity.
 * Older versions follow the system language, so this list is for reference only. */
@Composable
internal fun LanguageSection() {
    val palette = LocalPalette.current
    val context = LocalContext.current
    PrefHelp(stringResource(R.string.pref_language_disclaimer))
    if (Build.VERSION.SDK_INT >= 33) {
        val manager = context.getSystemService(android.app.LocaleManager::class.java)
        // The full tag, so the two Portuguese entries stay apart; "" is the system default.
        val current = remember { manager.applicationLocales.get(0)?.toLanguageTag() ?: "" }
        val options = listOf("" to stringResource(R.string.pref_language_system_default)) +
            APP_LANGUAGES.map { java.util.Locale.forLanguageTag(it).toLanguageTag() to nativeName(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OptionDropdown(options, current, dividerBefore = options[1].first, modifier = Modifier.weight(1f)) { tag ->
                manager.applicationLocales =
                    if (tag.isEmpty()) android.os.LocaleList.getEmptyLocaleList() else android.os.LocaleList.forLanguageTags(tag)
            }
            RequestLanguageButton(Modifier.weight(1f))
        }
    } else {
        PrefHelp(stringResource(R.string.pref_language_system))
        Text(
            stringResource(R.string.pref_language_supported, APP_LANGUAGES.joinToString(", ") { nativeName(it) }),
            color = palette.text.toComposeColor(), fontSize = 12.sp,
        )
        RequestLanguageButton()
    }
}

@Composable
private fun RequestLanguageButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    OutlinedSheetButton(stringResource(R.string.pref_language_request), modifier = modifier) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LANGUAGE_REQUEST_URL))) }
    }
}

@Composable
internal fun PermissionsSection(syncOn: Boolean) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    val microphone = rememberOnResume { granted(Manifest.permission.RECORD_AUDIO) }
    // Before Android 13 notifications need no permission, so there is nothing to show.
    val notifications = rememberOnResume { if (Build.VERSION.SDK_INT >= 33) granted(Manifest.permission.POST_NOTIFICATIONS) else null }
    val battery = rememberBatteryUnrestricted()
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    @Composable
    fun PermissionRow(label: String, ok: Boolean, status: String, action: (@Composable () -> Unit)? = null) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, color = palette.text.toComposeColor(), fontSize = 14.sp, modifier = Modifier.searchAnchor(label))
                Text(status, color = if (ok) palette.textDim.toComposeColor() else WarningColor, fontSize = 12.sp)
            }
            action?.invoke()
        }
    }

    // Battery limits only matter to background sync, so the row waits until a cloud service is picked.
    if (syncOn) {
        PermissionRow(
            stringResource(R.string.permission_battery), battery,
            stringResource(if (battery) R.string.permission_battery_unrestricted else R.string.permission_battery_restricted),
        ) {
            if (!battery) OutlinedSheetButton(stringResource(R.string.battery_allow)) { BatteryRestriction.requestLift(context) }
        }
    }
    PermissionRow(stringResource(R.string.permission_microphone), microphone, stringResource(if (microphone) R.string.permission_granted else R.string.permission_not_granted)) {
        if (!microphone) OutlinedSheetButton(stringResource(R.string.battery_allow)) { request.launch(Manifest.permission.RECORD_AUDIO) }
    }
    notifications?.let {
        PermissionRow(stringResource(R.string.permission_notifications), it, stringResource(if (it) R.string.permission_granted else R.string.permission_not_granted)) {
            if (!it) OutlinedSheetButton(stringResource(R.string.battery_allow)) { request.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
    // Back by the link's own padding, in line with the rows above.
    Box(Modifier.offset(x = (-4).dp)) {
        TextLink(stringResource(R.string.permission_open_app_settings)) {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            runCatching { context.startActivity(intent) }
        }
    }
}

/** The home sidebar's sections: a switch shows or hides one, its handle drags it. */
@Composable
private fun SidebarSectionRows(prefs: Preferences, updateHome: (Preferences) -> Unit, reorder: KeyReorder) {
    val palette = LocalPalette.current
    val order = prefs.sidebarOrder
    val keys = if (prefs.trashDays != 0) order else order - "trash"
    reorder.onMove = { shown, from, slot ->
        val target = shown.getOrNull(slot)?.let(order::indexOf) ?: order.size
        updateHome(prefs.copy(sidebarOrder = reorderedKeys(order, order, from, target)))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.forEachIndexed { i, section -> key(section) {
            if (reorder.slotIn(keys) == i) PageDropLine()
            val title = stringResource(
                when (section) {
                    "recent" -> R.string.recent
                    "hidden" -> R.string.hidden
                    "templates" -> R.string.note_templates
                    "trash" -> R.string.trash
                    "pinned" -> R.string.pinned
                    "files" -> R.string.sidebar_files
                    "colours" -> R.string.toolbar_colours
                    "sync" -> R.string.sync_now
                    else -> R.string.home
                },
            )
            Row(Modifier.reorderItem(reorder, section).reorderOutline(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    XnotesIcons.grip, stringResource(R.string.drag_to_reorder), tint = palette.textDim.toComposeColor(),
                    modifier = Modifier.size(18.dp).reorderDrag(reorder, section, keys, stacked = true, longPress = false) { PageDragGhost(title) },
                )
                when (section) {
                    "recent" -> CheckRow(title, prefs.sidebarRecent) { updateHome(prefs.copy(sidebarRecent = it)) }
                    "hidden" -> CheckRow(title, prefs.sidebarHidden) { updateHome(prefs.copy(sidebarHidden = it)) }
                    "templates" -> CheckRow(title, prefs.sidebarTemplates) { updateHome(prefs.copy(sidebarTemplates = it)) }
                    "trash" -> CheckRow(title, prefs.sidebarTrash) { updateHome(prefs.copy(sidebarTrash = it)) }
                    "pinned" -> CheckRow(title, prefs.sidebarPinned) { updateHome(prefs.copy(sidebarPinned = it)) }
                    "files" -> CheckRow(title, prefs.sidebarFiles) { updateHome(prefs.copy(sidebarFiles = it)) }
                    "colours" -> CheckRow(title, prefs.sidebarColours) { updateHome(prefs.copy(sidebarColours = it)) }
                    "sync" -> CheckRow(title, prefs.sidebarSync) { updateHome(prefs.copy(sidebarSync = it)) }
                    else -> CheckRow(title, prefs.sidebarHome) { updateHome(prefs.copy(sidebarHome = it)) }
                }
            }
        } }
        if (reorder.slotIn(keys) == keys.size) PageDropLine()
    }
}

/** Home screen and file explorer settings; shared by Preferences and onboarding. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeExplorerControls(editor: Editor, prefs: Preferences, updateHome: (Preferences) -> Unit, reorder: KeyReorder) {
    val palette = LocalPalette.current
    var namingColor by remember { mutableStateOf<Rgba?>(null) }
    namingColor?.let { c -> ColorNameDialog(editor, c) { namingColor = null } }
    PrefCard(stringResource(R.string.opt_layout)) {
        PrefHelp(stringResource(R.string.pref_home_explorer_help))
        PrefRow(stringResource(R.string.pref_default_layout)) {
            ChoiceDropdown(ExplorerLayout.entries.map { it to stringResource(it.labelRes) }, editor.explorerView.layout) { editor.setDefaultLayout(it) }
        }
        FieldLabel(stringResource(R.string.pref_switcher_layouts))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExplorerLayout.entries.forEach { l ->
                val on = l in prefs.switcherLayouts
                CheckChip(stringResource(l.labelRes), on) {
                    val next = if (on) prefs.switcherLayouts - l else prefs.switcherLayouts + l
                    if (next.isNotEmpty()) updateHome(prefs.copy(switcherLayouts = ExplorerLayout.entries.filter { it in next }))
                }
            }
        }
        CheckRow(stringResource(R.string.pref_per_folder_views), prefs.perFolderViews) { updateHome(prefs.copy(perFolderViews = it)) }
        PrefRow(stringResource(R.string.pref_app_opens_to)) {
            OptionDropdown(listOf("home" to stringResource(R.string.home), "note" to stringResource(R.string.last_note)), prefs.startsOn) { updateHome(prefs.copy(startsOn = it)) }
        }
        PrefRow(stringResource(R.string.pref_home_opens_to)) {
            OptionDropdown(
                listOf("top" to stringResource(R.string.top_folder), "last" to stringResource(R.string.last_folder), "shelves" to stringResource(R.string.recent_and_pinned)),
                prefs.homeOpensTo,
            ) { updateHome(prefs.copy(homeOpensTo = it)) }
        }
    }
    PrefCard(stringResource(R.string.pref_sidebar_sections)) { SidebarSectionRows(prefs, updateHome, reorder) }
    PrefCard(stringResource(R.string.sidebar_files)) {
        val words = rememberExplorerWords()
        PrefRow(stringResource(R.string.pref_dates)) {
            OptionDropdown(
                listOf(
                    "relative" to words.daysAgo(2),
                    "day" to "${words.shortWeekday(java.time.DayOfWeek.WEDNESDAY)} ${clockText(words, java.time.LocalTime.of(17, 30), is24Hour(LocalContext.current, prefs.clock))}",
                    "date" to words.dayMonthYear(16, java.time.Month.SEPTEMBER, 2026),
                ),
                prefs.dateStyle,
            ) { updateHome(prefs.copy(dateStyle = it)) }
        }
        PrefRow(stringResource(R.string.pref_time)) {
            OptionDropdown(
                listOf(
                    "system" to stringResource(R.string.theme_system),
                    "24" to clockText(words, java.time.LocalTime.of(17, 30), true),
                    "12" to clockText(words, java.time.LocalTime.of(17, 30), false),
                ),
                prefs.clock,
            ) { updateHome(prefs.copy(clock = it)) }
        }
        PrefRow(stringResource(R.string.pref_tapping_file)) {
            ChoiceDropdown(listOf(false to stringResource(R.string.tap_opens), true to stringResource(R.string.tap_previews)), prefs.tapPreviews) { updateHome(prefs.copy(tapPreviews = it)) }
        }
        PrefRow(stringResource(R.string.pref_keep_deleted)) {
            ChoiceDropdown(
                listOf(
                    0 to stringResource(R.string.off),
                    7 to pluralStringResource(R.plurals.days_count, 7, 7),
                    30 to pluralStringResource(R.plurals.days_count, 30, 30),
                    Preferences.TRASH_FOREVER to stringResource(R.string.until_emptied),
                ),
                prefs.trashDays,
            ) { updateHome(prefs.copy(trashDays = it)) }
        }
    }
    PrefCard(stringResource(R.string.pref_card_visibility)) { ExplorerVisibilityControls(editor, prefs, updateHome) }
    PrefCard(stringResource(R.string.pref_card_gestures)) {
        val swipeLabels = mapOf(
            "sidebar_open" to stringResource(R.string.swipe_sidebar_open),
            "sidebar_close" to stringResource(R.string.swipe_sidebar_close),
            "folder_up" to stringResource(R.string.swipe_folder_up),
            "folder_deeper" to stringResource(R.string.swipe_folder_deeper),
            "none" to stringResource(R.string.none),
        )
        val swipeOptions = HOME_SWIPES.map { it to swipeLabels.getValue(it) }
        PrefRow(stringResource(R.string.pref_home_swipe_right)) {
            OptionDropdown(swipeOptions, prefs.homeSwipeRight) { updateHome(prefs.copy(homeSwipeRight = it)) }
        }
        PrefRow(stringResource(R.string.pref_home_swipe_left)) {
            OptionDropdown(swipeOptions, prefs.homeSwipeLeft) { updateHome(prefs.copy(homeSwipeLeft = it)) }
        }
    }
    if (editor.browseRoot != null) {
        PrefCard(stringResource(R.string.pref_colour_names)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                editor.colorNames.entries.sortedBy { it.value.lowercase() }.forEach { (c, name) ->
                    Row(
                        Modifier.clip(MaterialTheme.shapes.small).background(palette.surface.toComposeColor())
                            .border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small)
                            .clickable { namingColor = c }.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(codeTint(c, palette)))
                        Text(name, color = palette.text.toComposeColor(), fontSize = 14.sp, maxLines = 1)
                    }
                }
                var picking by remember { mutableStateOf(false) }
                Box {
                    CheckChip(stringResource(R.string.name_a_colour), false) { picking = true }
                    DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                        ColorCodeMenuContent { c -> picking = false; if (c != null) namingColor = c }
                    }
                }
            }
        }
    }
    PageReset(editor, HOME_RESETS)
}

/** Which files, folders and details the explorer shows. */
@Composable
internal fun ExplorerVisibilityControls(editor: Editor, prefs: Preferences, updateHome: (Preferences) -> Unit) {
    CheckRow(stringResource(R.string.pref_show_folder_counts), prefs.showFolderCounts) { updateHome(prefs.copy(showFolderCounts = it)) }
    CheckRow(stringResource(R.string.pref_show_extensions), prefs.showExtensions) { updateHome(prefs.copy(showExtensions = it)) }
    CheckRow(stringResource(R.string.pref_hide_dot_items), prefs.hideDotItems) { editor.setHideDotItems(it) }
    CheckRow(stringResource(R.string.pref_show_hidden), prefs.showHidden) { editor.setShowHidden(it) }
    CheckRow(stringResource(R.string.pref_show_unsupported), prefs.showUnsupported) { editor.setShowUnsupported(it) }
}

/** Pen, finger and gesture settings; shared by Preferences and onboarding. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InputControls(editor: Editor, prefs: Preferences, update: (Preferences) -> Unit) {
    PrefCard(stringResource(R.string.pref_card_touch)) { TouchControls(prefs, update) }
    PrefCard(stringResource(R.string.pref_card_stylus)) {
        StylusControls(prefs, update)
    }
    PrefCard(stringResource(R.string.pref_card_drawing)) { PenGestureControls(editor, prefs, update) }
    PrefCard(stringResource(R.string.pref_card_gestures)) { GestureControls(prefs, update) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TouchControls(prefs: Preferences, update: (Preferences) -> Unit) {
    val tools = listOf("select" to stringResource(R.string.tool_select), "lasso" to stringResource(R.string.tool_lasso), "eraser" to stringResource(R.string.tool_eraser))
    PrefRow(stringResource(R.string.pref_one_finger_drag)) {
        OptionDropdown(
            listOf("draw" to stringResource(R.string.finger_current_tool), "pan" to stringResource(R.string.tool_pan)) + tools,
            if (prefs.fingerDraws) "draw" else prefs.oneFingerDrag,
        ) { update(if (it == "draw") prefs.copy(fingerDraws = true) else prefs.copy(fingerDraws = false, oneFingerDrag = it)) }
    }
    PrefRow(stringResource(R.string.pref_two_finger_drag)) {
        OptionDropdown(listOf("zoom" to stringResource(R.string.finger_pan_zoom)) + tools, prefs.twoFingerDrag) { update(prefs.copy(twoFingerDrag = it)) }
    }
    PrefRow(stringResource(R.string.pref_zoom_lock_pan)) {
        OptionDropdown(
            listOf("single" to stringResource(R.string.pan_single), "double" to stringResource(R.string.pan_two), "none" to stringResource(R.string.pan_none)),
            prefs.zoomLockPan,
        ) { update(prefs.copy(zoomLockPan = it)) }
    }
    PrefRow(stringResource(R.string.caption_snap_rotation)) {
        ChoiceDropdown(
            listOf(0 to stringResource(R.string.off)) + Preferences.SNAP_ROTATION_STEPS.map { it to "$it°" },
            if (prefs.snapRotation) prefs.snapRotationStep else 0,
        ) { update(if (it == 0) prefs.copy(snapRotation = false) else prefs.copy(snapRotation = true, snapRotationStep = it)) }
    }
    CheckRow(stringResource(R.string.move_handle_always), prefs.moveHandleAlways) { update(prefs.copy(moveHandleAlways = it)) }
}

@Composable
internal fun StylusControls(prefs: Preferences, update: (Preferences) -> Unit) {
    val tapOptions = tapGestureOptions.map { (id, res) -> id to stringResource(res) }
    PenButtonRows(
        stringResource(R.string.pref_pen_button_1),
        prefs.penButtonTool, { update(prefs.copy(penButtonTool = it)) },
        tapOptions, prefs.stylusButtonTap, { update(prefs.copy(stylusButtonTap = it)) },
    )
    PenButtonRows(
        stringResource(R.string.pref_pen_button_2),
        prefs.penButton2Tool, { update(prefs.copy(penButton2Tool = it)) },
        tapOptions, prefs.stylusButton2Tap, { update(prefs.copy(stylusButton2Tap = it)) },
    )
    if (listOf(prefs.penButtonTool, prefs.penButton2Tool).any { it == "eraser" || it == "pan" }) {
        CheckRow(stringResource(R.string.pref_pen_button_hover), prefs.penButtonHover) {
            update(prefs.copy(penButtonHover = it))
        }
    }
}

/** The pen gestures that stand in for a tool, kept on the eraser's and the lasso's own settings, as the pen menu sets them. */
@Composable
internal fun PenGestureControls(editor: Editor, prefs: Preferences, update: (Preferences) -> Unit) {
    CheckRow(stringResource(R.string.pref_detect_shapes), prefs.detectShapes) { update(prefs.copy(detectShapes = it)) }
    var scribble by remember(editor.prefsVersion) { mutableStateOf(editor.toolConfig(Tool.ERASER).scribbleErase) }
    var circle by remember(editor.prefsVersion) { mutableStateOf(editor.toolConfig(Tool.LASSO).circleLasso) }
    CheckRow(stringResource(R.string.caption_scribble_erase), scribble) {
        scribble = it
        editor.updateToolConfig(Tool.ERASER, editor.toolConfig(Tool.ERASER).copy(scribbleErase = it))
    }
    CheckRow(stringResource(R.string.caption_circle_lasso), circle) {
        circle = it
        editor.updateToolConfig(Tool.LASSO, editor.toolConfig(Tool.LASSO).copy(circleLasso = it))
    }
}

@Composable
internal fun GestureControls(prefs: Preferences, update: (Preferences) -> Unit) {
    val tapOptions = tapGestureOptions.map { (id, res) -> id to stringResource(res) }
    PrefRow(stringResource(R.string.pref_two_finger_tap)) {
        OptionDropdown(tapOptions, prefs.twoFingerTap) { update(prefs.copy(twoFingerTap = it)) }
    }
    PrefRow(stringResource(R.string.pref_three_finger_tap)) {
        OptionDropdown(tapOptions, prefs.threeFingerTap) { update(prefs.copy(threeFingerTap = it)) }
    }
    PrefRow(stringResource(R.string.pref_four_finger_tap)) {
        OptionDropdown(tapOptions, prefs.fourFingerTap) { update(prefs.copy(fourFingerTap = it)) }
    }
    CheckRow(stringResource(R.string.pref_volume_keys_turn_pages), prefs.volumeKeysTurnPages) { update(prefs.copy(volumeKeysTurnPages = it)) }
}

/** UI theme, Material colours and corners; shared by Preferences and onboarding. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeControls(prefs: Preferences, update: (Preferences) -> Unit, updateHome: (Preferences) -> Unit) {
    PrefRow(stringResource(R.string.pref_ui_theme)) {
        OptionDropdown(
            listOf(
                "system" to stringResource(R.string.theme_system),
                "dark" to stringResource(R.string.theme_dark),
                "light" to stringResource(R.string.theme_light),
                "oled" to stringResource(R.string.theme_oled),
            ),
            prefs.uiAppearance,
        ) { update(prefs.copy(uiAppearance = it)) }
    }
    val systemColours = prefs.materialMode == MaterialColourMode.SYSTEM
    PrefRow(stringResource(R.string.material_tone)) {
        ChoiceDropdown(
            listOf(MaterialColourMode.SYSTEM to stringResource(R.string.material_system_colours), MaterialColourMode.CUSTOM to stringResource(R.string.material_custom)),
            prefs.materialMode,
        ) { update(prefs.copy(materialMode = it)) }
    }
    if (!systemColours) {
        MaterialColourPicker(prefs, update)
        CustomMaterialControls(prefs, update)
    } else if (Build.VERSION.SDK_INT < 31) {
        PrefHelp(stringResource(R.string.material_system_fallback))
    }
    PrefRow(stringResource(R.string.pref_corners)) {
        ChoiceDropdown(
            listOf(CornerStyle.SHARP to R.string.corners_sharp, CornerStyle.ROUNDED to R.string.corners_rounded, CornerStyle.SOFT to R.string.corners_soft).map { it.first to stringResource(it.second) },
            prefs.cornerStyle,
        ) { updateHome(prefs.copy(cornerStyle = it)) }
    }
    // Below Android 12 nothing can blur behind the chrome, so glass is not offered there.
    if (Build.VERSION.SDK_INT >= 31) {
        CheckRow(stringResource(R.string.pref_liquid_glass), prefs.liquidGlass) { updateHome(prefs.copy(liquidGlass = it)) }
        if (prefs.liquidGlass) GlassIntensity(prefs.glassIntensity) { updateHome(prefs.copy(glassIntensity = it)) }
    }
}

@Composable
internal fun ToolbarLookControls(editor: Editor, prefs: Preferences, updateHome: (Preferences) -> Unit) {
    // The look, like the swatch count below, is one setting for both bars.
    val look = prefs.toolbarLook
    PrefRow(stringResource(R.string.pref_toolbar_style)) {
        ChoiceDropdown(listOf(false to stringResource(R.string.toolbar_docked), true to stringResource(R.string.toolbar_floating)), look.floating) {
            updateHome(prefs.copy(toolbarLook = look.copy(floating = it)))
        }
    }
    PrefRow(stringResource(R.string.pref_toolbar_position)) {
        ChoiceDropdown(
            listOf(
                ToolbarPosition.TOP to R.string.edge_top,
                ToolbarPosition.BOTTOM to R.string.edge_bottom,
                ToolbarPosition.LEFT to R.string.edge_left,
                ToolbarPosition.RIGHT to R.string.edge_right,
            ).map { it.first to stringResource(it.second) },
            look.position,
        ) { updateHome(prefs.copy(toolbarLook = look.copy(position = it))) }
    }
    PrefRow(stringResource(R.string.pref_toolbar_size)) {
        ChoiceDropdown(
            listOf(
                ToolbarSize.COMPACT to R.string.toolbar_size_compact,
                ToolbarSize.REGULAR to R.string.toolbar_size_regular,
                ToolbarSize.COMFORTABLE to R.string.toolbar_size_comfortable,
            ).map { it.first to stringResource(it.second) },
            look.size,
        ) { updateHome(prefs.copy(toolbarLook = look.copy(size = it))) }
    }
    // Follows the switch below straight from these prefs, so flipping it shows at once.
    CompositionLocalProvider(LocalSliderButtons provides prefs.sliderButtons) {
        PrefSlider(
            stringResource(R.string.toolbar_colours),
            "${editor.toolbarColorCount}",
            editor.toolbarColorCount.toFloat(),
            1f..InkPalette.MAX_SWATCHES.toFloat(),
            steps = InkPalette.MAX_SWATCHES - 2,
            onType = { editor.applyToolbarColorCount(Math.round(it).coerceIn(1, InkPalette.MAX_SWATCHES)) },
        ) { editor.applyToolbarColorCount(Math.round(it)) }
    }
    CheckRow(stringResource(R.string.pref_slider_buttons), prefs.sliderButtons) { updateHome(prefs.copy(sliderButtons = it)) }
    CheckRow(stringResource(R.string.pref_share_split_toolbar), prefs.shareSplitToolbar) { updateHome(prefs.copy(shareSplitToolbar = it)) }
}

/** The drag-and-drop toolbar customizer, under xnote/xcanvas tabs unless a page shows one bar. */
@Composable
internal fun ToolbarLayoutControls(drag: ToolbarDrag, tabs: Boolean = true) {
    if (tabs) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("xnote", selected = !drag.canvasTab) { drag.showTab(false) }
            Chip("xcanvas", selected = drag.canvasTab) { drag.showTab(true) }
        }
    }
    PrefHelp(stringResource(R.string.pref_toolbar_help))
    drag.Body()
}

/** Which shapes and connectors the shape tool offers, and in what order. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShapeToolControls(prefs: Preferences, updateHome: (Preferences) -> Unit, drag: ToolbarDrag) {
    val palette = LocalPalette.current
    val reorder = drag.shapes
    PrefHelp(stringResource(R.string.pref_hidden_shapes_help))
    fun toggleHidden(key: String) {
        val hidden = prefs.hiddenShapes
        updateHome(prefs.copy(hiddenShapes = if (key in hidden) hidden - key else hidden + key))
    }
    reorder.onMove = { keys, from, slot ->
        val page = reorder.page
        val order = if (page != null && from !in keys) ShapePresets.movedToPage(prefs.shapeOrder, keys, from, page, slot)
        else reorderedKeys(prefs.shapeOrder, keys, from, slot)
        updateHome(prefs.copy(shapeOrder = order))
    }
    /** [acrossPages]: a chip may be carried onto another shown page of the same list. */
    @Composable
    fun ShapePageRows(pageKeys: List<String>, acrossPages: Boolean, label: @Composable (Int) -> String, chips: (Int) -> List<Pair<String, @Composable () -> Unit>>) {
        val shownPages = if (acrossPages) pageKeys.indices.filter { pageKeys[it] !in prefs.hiddenShapes }.associate { pageKeys[it] to chips(it).map { c -> c.first } } else null
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pageKeys.forEachIndexed { i, pageKey -> key(pageKey) {
                if (reorder.slotIn(pageKeys) == i) PageDropLine()
                val pageShown = pageKey !in prefs.hiddenShapes
                val title = label(i)
                Column(Modifier.reorderItem(reorder, pageKey).reorderOutline()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            XnotesIcons.grip, stringResource(R.string.drag_to_reorder), tint = palette.textDim.toComposeColor(),
                            modifier = Modifier.size(18.dp).reorderDrag(reorder, pageKey, pageKeys, stacked = true, longPress = false) { PageDragGhost(title) },
                        )
                        CheckRow(title, pageShown) { toggleHidden(pageKey) }
                    }
                    if (pageShown) {
                        val row = chips(i)
                        val chipKeys = row.map { it.first }
                        FlowRow(Modifier.padding(start = 18.dp, top = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            row.forEachIndexed { j, (chipKey, chip) -> key(chipKey) {
                                if (reorder.slotIn(chipKeys) == j) ChipDropCaret()
                                Box(Modifier.reorderItem(reorder, chipKey).reorderDrag(reorder, chipKey, chipKeys, stacked = false, longPress = true, pages = shownPages) { ChipDragGhost(chip) }) { chip() }
                            } }
                            if (reorder.slotIn(chipKeys) == row.size) ChipDropCaret()
                        }
                    }
                }
            } }
            if (reorder.slotIn(pageKeys) == pageKeys.size) PageDropLine()
        }
    }
    FieldLabel(stringResource(R.string.pref_shapes_heading))
    val shapePages = ShapePresets.ordered(prefs.shapeOrder)
    ShapePageRows(shapePages.map { it.key }, acrossPages = true, { stringResource(pageLabel(shapePages[it])) }) { i ->
        shapePages[i].presets.map { p ->
            p.key to @Composable { KindChip(ShapeIcons.of(p), chipLabel(p), selected = p.key !in prefs.hiddenShapes, latex = chipLatex(p)) { toggleHidden(p.key) } }
        }
    }
    HorizontalDivider(color = palette.border.toComposeColor())
    FieldLabel(stringResource(R.string.pref_connectors_heading))
    val connectorPages = ConnectorPresets.ordered(prefs.shapeOrder)
    ShapePageRows(connectorPages.map { it.key }, acrossPages = false, { stringResource(connectorPageLabel(connectorPages[it])) }) { i ->
        connectorPages[i].presets.map { p ->
            p.key to @Composable { KindChip(ShapeIcons.connector(p), stringResource(connectorLabel(p.key)), selected = p.key !in prefs.hiddenShapes) { toggleHidden(p.key) } }
        }
    }
}

@Composable
internal fun SelectionBarControls(editor: Editor, drag: ToolbarDrag) {
    PrefHelp(stringResource(R.string.pref_selection_bar_help))
    drag.SelectionBody()
}

/** The tools on the tab bar: tap to show or hide one, long-press and drag to reorder. */
@Composable
internal fun TabBarToolControls(drag: ToolbarDrag) {
    PrefHelp(stringResource(R.string.pref_tab_bar_tools_help))
    drag.TrayBody()
}

/** Preferences search. Section titles and setting labels register their place in the scrolled column,
 * so a query can light up matches and step the scroll between them. */
internal class PrefSearch {
    var open by mutableStateOf(false)
    var query by mutableStateOf("")
    var current by mutableStateOf(0)
    var toContentY: (Float) -> Float = { it }
    var density = 1f
    /** Label text and its top in the column's content, by the label that registered it. Read only
     *  when searching, so it is a plain map: a scroll repositions labels without recomposing. */
    val anchors = HashMap<Any, Pair<String, Float>>()

    fun matches(text: String): Boolean = query.isNotBlank() && text.contains(query.trim(), ignoreCase = true)

    /** The matching labels, top to bottom. */
    fun hits(): List<Pair<String, Float>> = anchors.values.filter { matches(it.first) }.sortedBy { it.second }
}

internal val LocalPrefSearch = androidx.compose.runtime.staticCompositionLocalOf<PrefSearch?> { null }

/** Register this label with the Preferences search under [text], and tint it while it matches. */
@Composable
internal fun Modifier.searchAnchor(text: String): Modifier {
    val search = LocalPrefSearch.current ?: return this
    val key = remember { Any() }
    androidx.compose.runtime.DisposableEffect(key) { onDispose { search.anchors.remove(key) } }
    val hit = search.matches(text)
    val tint = LocalPalette.current.accent.withAlpha(if (hit && search.hits().getOrNull(search.current)?.first == text) 90 else 40).toComposeColor()
    return this
        .onGloballyPositioned { search.anchors[key] = text to search.toContentY(it.positionInRoot().y) }
        .then(if (hit) Modifier.background(tint, MaterialTheme.shapes.extraSmall) else Modifier)
}

/** The settings' sections or categories, styled like the note's side panel; a tap goes to it. */
/** The categories as Home's sidebar shows them: [current] is an index into [titles]. */
class PrefsNav(
    val titles: List<String>,
    val icons: List<ImageVector>,
    val current: Int?,
    val onBack: () -> Unit,
    val onPick: (Int) -> Unit,
    val summaries: List<String> = emptyList(),
)

@Composable
internal fun PrefSectionsPanel(
    titles: List<String>,
    current: String?,
    icons: List<ImageVector> = emptyList(),
    summaries: List<String> = emptyList(),
    onPick: (String) -> Unit,
) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
        for ((i, title) in titles.withIndex()) {
            val selected = title == current
            val color = (if (selected) palette.selectionForeground else palette.text).toComposeColor()
            Tooltip(title, hint = summaries.getOrNull(i), side = TipSide.RIGHT) {
                Row(
                    Modifier
                        .sidebarRow(selected)
                        .clickable { onPick(title) }
                        .padding(sidebarRowPadding()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    icons.getOrNull(i)?.let { Icon(it, null, tint = (if (selected) palette.selectionForeground else palette.accent).toComposeColor(), modifier = Modifier.size(18.dp)) }
                    Text(
                        title,
                        color = color,
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** A chip that toggles membership, marked with a check when on; padded like [Chip] so both are one height. */
@Composable
internal fun CheckChip(label: String, on: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val fg = (if (on) palette.selectionForeground else palette.text).toComposeColor()
    Row(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (on) palette.selectionBackground.toComposeColor() else palette.surface.toComposeColor())
            .border(1.dp, if (on) palette.accent.toComposeColor() else palette.border.toComposeColor(), MaterialTheme.shapes.small)
            .semantics { this.selected = on }
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            if (on) XnotesIcons.check else XnotesIcons.plus, null,
            tint = (if (on) palette.selectionForeground else palette.textDim).toComposeColor(),
            modifier = Modifier.size(16.dp),
        )
        Text(label, color = fg, fontSize = 14.sp, maxLines = 1, softWrap = false)
    }
}

/** Drag to reorder by key within one list at a time, or onto another of [pages]: a ghost follows the finger and a caret marks the landing slot. */
internal class KeyReorder {
    var onMove: (keys: List<String>, from: String, slot: Int) -> Unit = { _, _, _ -> }
    val bounds = HashMap<String, Rect>()
    val origins = HashMap<String, Offset>()
    var keys = emptyList<String>()

    /** While a chip may change page: each page's chips by page key, and the page it would land on. */
    var pages: Map<String, List<String>>? = null
    var page: String? = null
    var stacked = false
    var grab = Offset.Zero
    var ghost: @Composable () -> Unit = {}
    var dragging by mutableStateOf<String?>(null)
    var finger by mutableStateOf(Offset.Zero)
    var slot by mutableStateOf<Int?>(null)

    /** Stacked rows split at their middle; chips flowing in rows go before the first one the finger is left of or above. */
    fun retarget() {
        fun before(r: Rect) = if (stacked) finger.y < r.center.y else finger.y < r.top || (finger.y <= r.bottom && finger.x < r.center.x)
        pages?.let { all ->
            // The page under the finger, or the nearest one above or below it.
            page = all.keys.minByOrNull { k -> bounds[k]?.let { r -> if (finger.y < r.top) r.top - finger.y else if (finger.y > r.bottom) finger.y - r.bottom else 0f } ?: Float.MAX_VALUE }
            keys = page?.let(all::getValue) ?: keys
        }
        slot = keys.indexOfFirst { k -> bounds[k]?.let(::before) == true }.let { if (it < 0) keys.size else it }
    }

    fun slotIn(list: List<String>): Int? = if (dragging != null && keys == list) slot else null

    fun stop() { dragging = null; slot = null; pages = null; page = null }
}

/** Reports where [key] sits and dims it while it is the one lifted. */
private fun Modifier.reorderItem(r: KeyReorder, key: String) = this
    .onGloballyPositioned { r.bounds[key] = it.boundsInRoot() }
    .alpha(if (r.dragging == key) 0.35f else 1f)

@Composable
private fun Modifier.reorderOutline() = this
    .fillMaxWidth()
    .border(1.dp, LocalPalette.current.border.toComposeColor(), MaterialTheme.shapes.small)
    .padding(horizontal = 8.dp, vertical = 6.dp)

/** Drag here (at once, or after a long press) to move [key] among [keys], with [ghost] under the finger. */
private fun Modifier.reorderDrag(
    r: KeyReorder, key: String, keys: List<String>, stacked: Boolean, longPress: Boolean,
    pages: Map<String, List<String>>? = null, ghost: @Composable () -> Unit,
) = this
    .onGloballyPositioned { r.origins[key] = it.boundsInRoot().topLeft }
    .pointerInput(key, keys, pages) {
        val start = { at: Offset ->
            r.keys = keys; r.pages = pages; r.stacked = stacked; r.ghost = ghost
            r.finger = (r.origins[key] ?: Offset.Zero) + at
            r.grab = r.finger - (r.bounds[key]?.topLeft ?: r.finger)
            r.dragging = key
            r.retarget()
        }
        val end = { r.slot?.let { r.onMove(r.keys, key, it) }; r.stop() }
        val move = { change: androidx.compose.ui.input.pointer.PointerInputChange, delta: Offset -> change.consume(); r.finger += delta; r.retarget() }
        if (longPress) detectDragGesturesAfterLongPress(onDragStart = start, onDragEnd = end, onDragCancel = r::stop, onDrag = move)
        else detectDragGestures(onDragStart = start, onDragEnd = end, onDragCancel = r::stop, onDrag = move)
    }

@Composable
private fun PageDropLine() {
    Box(Modifier.padding(vertical = 2.dp).width(120.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(LocalPalette.current.accent.toComposeColor()))
}

@Composable
private fun ChipDropCaret() {
    Box(Modifier.width(2.dp).height(36.dp).background(LocalPalette.current.accent.toComposeColor()))
}

@Composable
private fun PageDragGhost(label: String) {
    val palette = LocalPalette.current
    Row(
        Modifier.alpha(0.9f).clip(MaterialTheme.shapes.small).background(palette.surface.toComposeColor())
            .border(1.dp, palette.accent.toComposeColor(), MaterialTheme.shapes.small).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(XnotesIcons.grip, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = palette.accent.toComposeColor(), fontSize = 14.sp)
    }
}

@Composable
private fun ChipDragGhost(chip: @Composable () -> Unit) {
    Box(Modifier.alpha(0.9f)) { chip() }
}
