package com.neddy.nnotes.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.neddy.nnotes.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.settings.CloudFolder
import com.neddy.nnotes.settings.Preferences
import com.neddy.nnotes.sync.CloudService
import com.neddy.nnotes.sync.CloudServices
import com.neddy.nnotes.sync.CloudStorage
import com.neddy.nnotes.sync.SyncLog
import com.neddy.nnotes.sync.SyncManager
import com.neddy.nnotes.sync.dropbox.DropboxApi
import com.neddy.nnotes.sync.dropbox.DropboxService
import com.neddy.nnotes.sync.filen.FilenService
import com.neddy.nnotes.sync.gdrive.FlavorSignIn
import com.neddy.nnotes.sync.nextcloud.NextcloudService
import com.neddy.nnotes.sync.webdav.WebDavService
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.WarningColor
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SYNC_INTERVALS = listOf(
    0 to R.string.sync_never,
    15 to R.string.sync_every_15_minutes,
    30 to R.string.sync_every_30_minutes,
    60 to R.string.sync_every_hour,
    180 to R.string.sync_every_3_hours,
    360 to R.string.sync_every_6_hours,
    720 to R.string.sync_every_12_hours,
    1440 to R.string.sync_once_a_day,
)

@Composable
private fun syncDirections(service: String) = listOf(
    "both" to stringResource(R.string.sync_both_ways),
    "up" to stringResource(R.string.sync_direction_up, service),
    "down" to stringResource(R.string.sync_direction_down, service),
    "off" to stringResource(R.string.sync_none_off),
)

@Composable
fun CloudSyncSection(
    editor: Editor,
    onOpenLog: (() -> Unit)?,
    onBackup: ((withNotes: Boolean) -> Unit)? = null,
    /** Preferences draws the start and setup in one fixed card in the middle of the page, elsewhere they stand in an ordinary card. */
    framed: Boolean = false,
    /** The page's height for [framed] to center in; 0 sets the card in place. */
    pageHeight: Dp = 0.dp,
    /** Told whether the centered card is up, so the page can leave out what would compete with it. */
    onCentered: (Boolean) -> Unit = {},
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    var prefs by remember { mutableStateOf(editor.preferences) }
    fun update(p: Preferences) {
        prefs = p
        editor.applyPreferences(p)
        SyncManager.reschedule(context)
    }
    LaunchedEffect(editor.prefsVersion) { prefs = editor.preferences }
    LaunchedEffect(prefs.cloudService) { SyncManager.primeStatus(context) }

    val status by SyncManager.status.collectAsState()
    val service = CloudServices.byId(prefs.cloudService)
    var accountVersion by remember { mutableStateOf(0) }
    val account = remember(service, accountVersion) { service?.account(context) }
    val setUp = service != null && account != null && !prefs.cloudFolders[service.id]?.id.isNullOrEmpty()
    // Kept across recreation, since Dropbox sign-in sends the user to the browser mid-setup.
    var setupOpen by rememberSaveable { mutableStateOf(false) }
    var confirmLogOut by remember { mutableStateOf(false) }
    // Asked at sign-in so the sync progress and error notifications can show; a refusal only hides them.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun logOut() {
        service?.let { update(SyncManager.removeSetup(context, it, prefs)) }
        accountVersion++
    }

    var ownCards by remember { mutableStateOf(false) }
    val flow = @Composable {
        CloudSetupFlow(
            prefs = prefs,
            account = account,
            onUpdate = ::update,
            onSignedIn = {
                accountVersion++
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDone = { setupOpen = false },
            onBackup = onBackup,
            onOwnCards = { ownCards = it },
            dots = framed,
        )
    }
    // Movable, so the step survives going in and out of the card around it.
    val latestFlow by rememberUpdatedState(flow)
    val movableFlow = remember { movableContentOf { latestFlow() } }
    val startButtons = @Composable {
        if (service == null) {
            SheetButton(stringResource(R.string.sync_start_setup), Modifier.fillMaxWidth(), ButtonKind.CONFIRM) { setupOpen = true }
        } else {
            DialogButtons {
                DialogButton(stringResource(R.string.sync_start_over), ButtonKind.DISCARD) { logOut() }
                DialogButton(stringResource(R.string.sync_continue_setup), ButtonKind.CONFIRM) { setupOpen = true }
            }
        }
    }
    val centered = framed && (setupOpen || !setUp)
    LaunchedEffect(centered) { onCentered(centered) }

    if (centered) {
        SetupCard(pageHeight, bare = ownCards) {
            if (setupOpen) flow()
            else {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(NnotesIcons.cloud, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(44.dp))
                    Text(stringResource(R.string.pref_cloud_sync), color = palette.text.toComposeColor(), fontWeight = FontWeight.Medium, fontSize = 18.sp)
                    ServiceLogos(Modifier.padding(top = 14.dp))
                }
                InSlot(Slot.FOOT) { startButtons() }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (setUp && !setupOpen) SignedIn(
                service = service!!,
                account = account!!,
                prefs = prefs,
                status = status,
                onUpdate = ::update,
                onOpenLog = onOpenLog,
                onLogOut = { confirmLogOut = true },
            ) else if (setupOpen && ownCards) movableFlow()
            else PrefCard(stringResource(R.string.pref_cloud_sync)) {
                if (setupOpen) movableFlow()
                else {
                    ServiceLogos()
                    startButtons()
                }
            }
        }
    }

    if (confirmLogOut && service != null) SheetDialog(
        title = stringResource(R.string.sync_log_out_title, service.displayName),
        onDismiss = { confirmLogOut = false },
        text = stringResource(R.string.sync_log_out_text),
        foot = {
            ConfirmButtons(stringResource(R.string.sync_log_out), onCancel = { confirmLogOut = false }, kind = ButtonKind.DESTROY) {
                confirmLogOut = false
                logOut()
            }
        },
    )
}

/** The fixed parts of a framed setup card: the title on top, and the step dots over the buttons at the foot. */
private class SetupSlots {
    var head by mutableStateOf<(@Composable () -> Unit)?>(null)
    var mark by mutableStateOf<(@Composable () -> Unit)?>(null)
    var foot by mutableStateOf<(@Composable () -> Unit)?>(null)
}

private val LocalSetupSlots = staticCompositionLocalOf<SetupSlots?> { null }

private enum class Slot { HEAD, MARK, FOOT }

/** [content] in the framed card's fixed [slot], so it stays in view while the step scrolls; outside a card, right here. */
@Composable
private fun InSlot(slot: Slot, content: @Composable () -> Unit) {
    val slots = LocalSetupSlots.current
    if (slots == null) {
        content()
        return
    }
    val latest = rememberUpdatedState(content)
    DisposableEffect(slots, slot) {
        val shown: @Composable () -> Unit = { latest.value() }
        fun set(v: (@Composable () -> Unit)?) = when (slot) {
            Slot.HEAD -> slots.head = v
            Slot.MARK -> slots.mark = v
            Slot.FOOT -> slots.foot = v
        }
        set(shown)
        onDispose {
            val now = when (slot) { Slot.HEAD -> slots.head; Slot.MARK -> slots.mark; Slot.FOOT -> slots.foot }
            if (now === shown) set(null)
        }
    }
}

/** The start and setup card: the page's full height on a phone, a centered card on a wide screen.
 * [bare] drops the card for a step that brings its own. Its title and buttons hold still (see [InSlot]) while the content between them scrolls, centered when it fits. */
@Composable
private fun SetupCard(pageHeight: Dp, bare: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    BoxWithConstraints(Modifier.fillMaxWidth().then(if (pageHeight > 0.dp) Modifier.height(pageHeight) else Modifier), contentAlignment = Alignment.Center) {
        val wide = maxWidth >= 600.dp && !bare
        val height = when {
            pageHeight <= 0.dp -> 440.dp
            wide -> minOf(560.dp, pageHeight)
            else -> pageHeight
        }
        val slots = remember { SetupSlots() }
        val scroll = rememberScrollState()
        CompositionLocalProvider(LocalOnCard provides !bare, LocalSetupSlots provides slots, LocalTextStyle provides LocalTextStyle.current.copy(lineHeight = 1.3.em)) {
            Column(
                Modifier.then(if (wide) Modifier.width(480.dp) else Modifier.fillMaxWidth()).height(height)
                    .then(if (bare) Modifier else Modifier.clip(MaterialTheme.shapes.medium).background(prefCardFill()).padding(16.dp)),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                slots.head?.invoke()
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().scrollbar(scroll, palette.textDim.toComposeColor())) {
                    Column(
                        Modifier.fillMaxWidth().fadeEdges(scroll).verticalScroll(scroll).heightIn(min = maxHeight),
                        verticalArrangement = Arrangement.spacedBy(10.dp, if (bare) Alignment.Top else Alignment.CenterVertically),
                        content = content,
                    )
                }
                slots.mark?.invoke()
                slots.foot?.invoke()
            }
        }
    }
}

private val SETUP_FADE = 20.dp

/** Fades the content where more of it scrolls past the top or bottom, so it is not cut off sharply. */
private fun Modifier.fadeEdges(scroll: ScrollState): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val fade = SETUP_FADE.toPx()
        if (scroll.value > 0) {
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = fade), size = Size(size.width, fade), blendMode = BlendMode.DstIn)
        }
        if (scroll.value < scroll.maxValue) {
            val start = size.height - fade
            drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = start), Offset(0f, start), Size(size.width, fade), blendMode = BlendMode.DstIn)
        }
    }

/** A thin thumb in the card's right padding while the content is taller than its room. */
private fun Modifier.scrollbar(scroll: ScrollState, color: Color): Modifier = drawWithContent {
    drawContent()
    if (scroll.maxValue <= 0 || scroll.maxValue == Int.MAX_VALUE) return@drawWithContent
    val thumb = (size.height * size.height / (size.height + scroll.maxValue)).coerceAtLeast(24.dp.toPx())
    val y = (size.height - thumb) * scroll.value / scroll.maxValue
    val w = 3.dp.toPx()
    drawRoundRect(color.copy(alpha = 0.5f), Offset(size.width + 8.dp.toPx() - w / 2, y), Size(w, thumb), CornerRadius(w / 2))
}


/** Columns for [count] items when at most [fit] fit a row: as few rows as possible, filled evenly, so no row is left with a stray item. */
internal fun evenColumns(count: Int, fit: Int): Int {
    if (count <= 0) return 1
    val rows = (count + fit.coerceAtLeast(1) - 1) / fit.coerceAtLeast(1)
    return (count + rows - 1) / rows
}

private val LOGO_CELL = 60.dp
private val LOGO_GAP = 6.dp

/** [service]'s monochrome logo in the text colour, or a globe for one without a logo, such as WebDAV. */
@Composable
private fun ServiceLogo(service: CloudService, size: Dp) {
    val logo = when (service.id) {
        "dropbox" -> R.drawable.logo_dropbox
        "filen" -> R.drawable.logo_filen
        "gdrive" -> R.drawable.logo_gdrive
        "nextcloud" -> R.drawable.logo_nextcloud
        else -> null
    }
    val tint = LocalPalette.current.text.toComposeColor()
    if (logo != null) Icon(painterResource(logo), null, tint = tint, modifier = Modifier.size(size))
    else Icon(NnotesIcons.globe, null, tint = tint, modifier = Modifier.size(size))
}

/** The supported services as an even grid of their monochrome logos, each named under it. */
@Composable
private fun ServiceLogos(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val services = CloudServices.all
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val fit = ((maxWidth + LOGO_GAP) / (LOGO_CELL + LOGO_GAP)).toInt()
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            services.chunked(evenColumns(services.size, fit)).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LOGO_GAP, Alignment.CenterHorizontally)) {
                    row.forEach { s ->
                        Column(Modifier.width(LOGO_CELL), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ServiceLogo(s, 28.dp)
                            Text(s.displayName, color = palette.textDim.toComposeColor(), fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

private enum class SetupStep { BACKUP, SERVICE, NOTICE, SIGN_IN, FOLDER, OPTIONS }

/** Where setup picks up: the service, its sign-in and its folder are all kept, so leaving midway loses nothing. */
private fun resumeStep(service: CloudService?, account: String?, prefs: Preferences) = when {
    service == null -> SetupStep.SERVICE
    account == null -> if (service.setupNotice != null) SetupStep.NOTICE else SetupStep.SIGN_IN
    prefs.cloudFolders[service.id]?.id.isNullOrEmpty() -> SetupStep.FOLDER
    else -> SetupStep.OPTIONS
}

/** Setup as steps on the page: pick the service, read its notice if it has one, sign in, pick the folder, then when to sync. */
@Composable
private fun CloudSetupFlow(prefs: Preferences, account: String?, onUpdate: (Preferences) -> Unit, onSignedIn: () -> Unit, onDone: () -> Unit, onBackup: ((withNotes: Boolean) -> Unit)?, onOwnCards: (Boolean) -> Unit, onExit: () -> Unit = onDone, dots: Boolean = false) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val driveRoot = stringResource(R.string.sync_drive_root)
    val service = CloudServices.byId(prefs.cloudService)
    // A fresh setup offers a backup first, so a sync problem can't cost any notes.
    var step by rememberSaveable { mutableStateOf(if (service == null && onBackup != null) SetupStep.BACKUP else resumeStep(service, account, prefs)) }
    var backupOpen by remember { mutableStateOf(false) }
    var folderStack by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    val shown = if (service == null && step != SetupStep.BACKUP) SetupStep.SERVICE else step
    val stack = if (service != null && shown == SetupStep.FOLDER) folderStack.ifEmpty { listOf(service.rootFolderId(context) to driveRoot) } else folderStack

    InSlot(Slot.HEAD) {
        Row(Modifier.padding(start = if (shown == SetupStep.OPTIONS) 4.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (shown) {
                    SetupStep.BACKUP -> stringResource(R.string.sync_backup_first)
                    SetupStep.SERVICE, SetupStep.OPTIONS -> stringResource(R.string.sync_setup_title)
                    SetupStep.FOLDER -> stringResource(R.string.sync_choose_folder, service!!.displayName)
                    else -> service!!.displayName
                },
                color = palette.text.toComposeColor(), fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
            )
            // Leaving keeps the service, sign-in and folder, so setup picks up where it stopped.
            IconButton(onClick = onExit, modifier = Modifier.size(36.dp)) {
                Icon(NnotesIcons.close, stringResource(R.string.sync_exit), tint = palette.textDim.toComposeColor(), modifier = Modifier.size(20.dp))
            }
        }
    }
    when (shown) {
        SetupStep.BACKUP -> {
            PrefHelp(stringResource(R.string.sync_backup_first_help))
            InSlot(Slot.FOOT) {
                DialogButtons {
                    DialogButton(stringResource(R.string.onboarding_skip_page)) { step = SetupStep.SERVICE }
                    DialogButton(stringResource(R.string.backup_export), ButtonKind.CONFIRM) { backupOpen = true }
                }
            }
            if (backupOpen) BackupDialog(onDismiss = { backupOpen = false }) {
                onBackup?.invoke(it)
                step = SetupStep.SERVICE
            }
        }
        SetupStep.SERVICE -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CloudServices.all.forEach { s ->
                    DialogChoice(s.displayName, leading = { ServiceLogo(s, 22.dp) }) {
                        onUpdate(prefs.copy(cloudService = s.id))
                        step = resumeStep(s, s.account(context), prefs)
                    }
                }
            }
            if (onBackup != null) InSlot(Slot.FOOT) { DialogButtons { DialogButton(stringResource(R.string.back)) { step = SetupStep.BACKUP } } }
        }
        SetupStep.NOTICE -> {
            Text(stringResource(service!!.setupNotice!!), color = WarningColor, fontSize = 13.sp)
            InSlot(Slot.FOOT) {
                DialogButtons {
                    DialogButton(stringResource(R.string.back)) { step = SetupStep.SERVICE }
                    DialogButton(stringResource(R.string.onboarding_continue), ButtonKind.CONFIRM) { step = SetupStep.SIGN_IN }
                }
            }
        }
        SetupStep.SIGN_IN -> ServiceSignIn(
            service!!,
            onBack = { step = if (service.setupNotice != null) SetupStep.NOTICE else SetupStep.SERVICE },
            onSignedIn = {
                onSignedIn()
                step = resumeStep(service, service.account(context), prefs)
            },
        )
        SetupStep.FOLDER -> {
            FolderBrowser(service!!, stack) { folderStack = it }
            InSlot(Slot.FOOT) {
                DialogButtons {
                    DialogButton(stringResource(R.string.sync_use_this_folder), ButtonKind.CONFIRM) {
                        pickFolder(context, service, prefs, onUpdate, stack.last().first, folderPath(stack, driveRoot))
                        step = SetupStep.OPTIONS
                    }
                }
            }
        }
        SetupStep.OPTIONS -> {
            // These are cards of their own, so the setup's card makes way for them.
            DisposableEffect(Unit) {
                onOwnCards(true)
                onDispose { onOwnCards(false) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { SyncOptionCards(service!!, prefs, onUpdate) }
            InSlot(Slot.FOOT) {
                DialogButtons {
                    DialogButton(stringResource(R.string.back)) { step = SetupStep.FOLDER }
                    DialogButton(stringResource(R.string.done), ButtonKind.CONFIRM, onClick = onDone)
                }
            }
        }
    }
    if (dots) {
        // The notice belongs to signing in, so it shares that step's dot.
        val steps = listOfNotNull(SetupStep.BACKUP.takeIf { onBackup != null }, SetupStep.SERVICE, SetupStep.SIGN_IN, SetupStep.FOLDER, SetupStep.OPTIONS)
        val at = steps.indexOf(if (shown == SetupStep.NOTICE) SetupStep.SIGN_IN else shown)
        InSlot(Slot.MARK) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                steps.indices.forEach { i ->
                    Box(
                        Modifier.size(if (i == at) 18.dp else 6.dp, 6.dp).clip(CircleShape)
                            .background((if (i <= at) palette.accent else palette.border).toComposeColor()),
                    )
                }
            }
        }
    }
}

/** Each service signs in its own way, so this is the one place that knows the concrete services. */
@Composable
private fun ServiceSignIn(service: CloudService, onBack: () -> Unit, onSignedIn: () -> Unit) {
    when (service) {
        FilenService -> FilenSignIn(onBack, onSignedIn)
        NextcloudService -> DavSignIn(R.string.sync_app_password, R.string.sync_nextcloud_app_password_hint, NextcloudService::signIn, onBack, onSignedIn)
        WebDavService -> DavSignIn(R.string.sync_password, R.string.sync_webdav_hint, WebDavService::signIn, onBack, onSignedIn)
        DropboxService -> DropboxSignIn(onBack, onSignedIn)
        else -> FlavorSignIn(service, onBack, onSignedIn)
    }
}

/** The end of a sign-in form: its error, a bar while it works, then Back beside Sign in. */
@Composable
internal fun SignInFoot(error: String?, busy: Boolean, enabled: Boolean, onBack: () -> Unit, afterField: Boolean = false, onSignIn: () -> Unit) {
    val palette = LocalPalette.current
    // Stands in for the label a next field would have, so the gap to the buttons matches the gap between fields.
    if (afterField) Text(" ", fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp).alpha(0f))
    // One block, so a framed card keeps the error and progress with the buttons in its fixed foot.
    InSlot(Slot.FOOT) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            error?.let { Text(it, color = palette.danger.toComposeColor(), fontSize = 12.sp) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent.toComposeColor(), trackColor = palette.border.toComposeColor())
            DialogButtons {
                DialogButton(stringResource(R.string.back), onClick = onBack)
                DialogButton(stringResource(R.string.sync_sign_in), ButtonKind.CONFIRM, enabled && !busy, onSignIn)
            }
        }
    }
}

@Composable
private fun DropboxSignIn(onBack: () -> Unit, onSignedIn: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    // Saved so the code still matches after the app is recreated while the user is in the browser.
    val verifier = rememberSaveable { DropboxApi.newVerifier() }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    PrefHelp(stringResource(R.string.sync_dropbox_hint))
    OutlinedSheetButton(stringResource(R.string.sync_dropbox_open)) {
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, DropboxApi.authorizeUrl(verifier).toUri())) }
    }
    DialogField(code, { code = it }, label = stringResource(R.string.sync_dropbox_code))
    SignInFoot(error, busy, enabled = code.isNotBlank(), onBack = onBack, afterField = true) {
        error = null
        busy = true
        scope.launch {
            val result = DropboxService.signIn(context, code, verifier)
            busy = false
            result.fold({ onSignedIn() }, { error = it.message ?: resources.getString(R.string.sync_sign_in_failed) })
        }
    }
}

@Composable
private fun DavSignIn(
    passwordLabel: Int,
    hint: Int,
    signIn: suspend (android.content.Context, String, String, String, Boolean) -> Result<Unit>,
    onBack: () -> Unit,
    onSignedIn: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var httpsOnly by remember { mutableStateOf(true) }
    var confirmHttp by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DialogField(server, { server = it }, label = stringResource(R.string.sync_server_address), keyboard = KeyboardType.Uri)
    DialogField(user, { user = it }, label = stringResource(R.string.sync_user_name))
    DialogField(password, { password = it }, label = stringResource(passwordLabel), keyboard = KeyboardType.Password, mask = true)
    PrefHelp(stringResource(hint))
    CheckRow(stringResource(R.string.sync_https_only), httpsOnly) { if (it) httpsOnly = true else confirmHttp = true }
    SignInFoot(error, busy, enabled = server.isNotBlank() && user.isNotBlank() && password.isNotBlank(), onBack = onBack) {
        error = null
        busy = true
        scope.launch {
            val result = signIn(context, server, user, password, httpsOnly)
            busy = false
            result.fold({ onSignedIn() }, { error = it.message ?: resources.getString(R.string.sync_sign_in_failed) })
        }
    }

    if (confirmHttp) SheetDialog(
        title = stringResource(R.string.sync_https_off_title),
        onDismiss = { confirmHttp = false },
        text = stringResource(R.string.sync_https_off_text),
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.sync_turn_off)) { httpsOnly = false; confirmHttp = false }
                DialogButton(stringResource(R.string.sync_turn_back_on), ButtonKind.CONFIRM) { confirmHttp = false }
            }
        },
    )
}

@Composable
private fun FilenSignIn(onBack: () -> Unit, onSignedIn: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var twoFactor by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DialogField(email, { email = it }, label = stringResource(R.string.sync_email), keyboard = KeyboardType.Email)
    DialogField(password, { password = it }, label = stringResource(R.string.sync_password), keyboard = KeyboardType.Password, mask = true)
    DialogField(twoFactor, { twoFactor = it }, label = stringResource(R.string.sync_two_factor_code), keyboard = KeyboardType.Number)
    SignInFoot(error, busy, enabled = email.isNotBlank() && password.isNotBlank(), onBack = onBack, afterField = true) {
        error = null
        busy = true
        scope.launch {
            val result = FilenService.signIn(context, email, password, twoFactor)
            busy = false
            result.fold({ onSignedIn() }, { error = it.message ?: resources.getString(R.string.sync_sign_in_failed) })
        }
    }
}

@Composable
private fun SignedIn(
    service: CloudService,
    account: String,
    prefs: Preferences,
    status: SyncManager.Status,
    onUpdate: (Preferences) -> Unit,
    onOpenLog: (() -> Unit)?,
    onLogOut: () -> Unit,
) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showPicker by remember { mutableStateOf(false) }
    val folder = prefs.cloudFolders[service.id]

    PrefCard(service.displayName) {
        PrefRow(stringResource(R.string.sync_signed_in_as, account)) {
            SheetButton(stringResource(R.string.sync_log_out), kind = ButtonKind.DISCARD, onClick = onLogOut)
        }
        val statusLine = buildString {
            if (status.lastSyncMs > 0) append(stringResource(R.string.sync_last, SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(status.lastSyncMs))))
            if (status.message.isNotEmpty()) {
                if (isNotEmpty()) append("  -  ")
                append(status.message)
            }
        }
        PrefHelp(statusLine.ifEmpty { stringResource(R.string.sync_nothing_yet) })
        if (status.running) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (status.total > 0) {
                    LinearProgressIndicator(
                        progress = { status.done.toFloat() / status.total },
                        modifier = Modifier.weight(1f),
                        color = palette.accent.toComposeColor(), trackColor = palette.border.toComposeColor(),
                    )
                    Text("${status.done}/${status.total}", color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                } else {
                    // Both sides are still being listed, so the total is not known yet.
                    LinearProgressIndicator(modifier = Modifier.weight(1f), color = palette.accent.toComposeColor(), trackColor = palette.border.toComposeColor())
                    PrefHelp(stringResource(R.string.sync_listing_files))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedSheetButton(
                stringResource(R.string.sync_now),
                Modifier.weight(1f),
                kind = ButtonKind.CONFIRM,
                enabled = !status.running && prefs.syncDirection != "off",
            ) { scope.launch { SyncManager.syncNow(context) } }
            onOpenLog?.let { OutlinedSheetButton(stringResource(R.string.sync_log), Modifier.weight(1f), onClick = it) }
        }
        if (prefs.syncIntervalMinutes > 0 && !rememberBatteryUnrestricted()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.sync_battery_restricted),
                    color = WarningColor, fontSize = 12.sp, modifier = Modifier.weight(1f),
                )
                OutlinedSheetButton(stringResource(R.string.battery_allow)) { BatteryRestriction.requestLift(context) }
            }
        }
    }

    PrefCard(stringResource(R.string.sync_backup_folder)) {
        PrefRow(folder?.name.orEmpty()) { OutlinedSheetButton(stringResource(R.string.sync_choose)) { showPicker = true } }
    }
    SyncOptionCards(service, prefs, onUpdate)

    if (showPicker) {
        FolderPicker(
            service = service,
            onDismiss = { showPicker = false },
            onSelected = { id, path ->
                showPicker = false
                pickFolder(context, service, prefs, onUpdate, id, path)
            },
        )
    }
}

/** What and when to sync, the same cards on the page and in the last setup step. */
@Composable
private fun SyncOptionCards(service: CloudService, prefs: Preferences, onUpdate: (Preferences) -> Unit) {
    PrefCard(stringResource(R.string.sync_what)) { SyncWhat(service, prefs, onUpdate) }
    PrefCard(stringResource(R.string.sync_when)) { SyncWhen(prefs, onUpdate) }
}

/** What to sync and which way. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncWhat(service: CloudService, prefs: Preferences, onUpdate: (Preferences) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The last one on stays on, since syncing nothing looks broken.
        val on = listOf(prefs.syncNotes, prefs.syncPreferences, prefs.syncToolbars).count { it }
        CheckChip(stringResource(R.string.kind_notes), prefs.syncNotes) { if (!prefs.syncNotes || on > 1) onUpdate(prefs.copy(syncNotes = !prefs.syncNotes)) }
        CheckChip(stringResource(R.string.preferences), prefs.syncPreferences) { if (!prefs.syncPreferences || on > 1) onUpdate(prefs.copy(syncPreferences = !prefs.syncPreferences)) }
        CheckChip(stringResource(R.string.sync_toolbars), prefs.syncToolbars) { if (!prefs.syncToolbars || on > 1) onUpdate(prefs.copy(syncToolbars = !prefs.syncToolbars)) }
    }
    PrefRow(stringResource(R.string.sync_direction)) {
        OptionDropdown(syncDirections(service.displayName), prefs.syncDirection) { onUpdate(prefs.copy(syncDirection = it)) }
    }
}

/** When to sync. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncWhen(prefs: Preferences, onUpdate: (Preferences) -> Unit) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CheckChip(stringResource(R.string.sync_on_note_close), prefs.syncOnNoteExit) { onUpdate(prefs.copy(syncOnNoteExit = !prefs.syncOnNoteExit)) }
        CheckChip(stringResource(R.string.sync_on_app_open), prefs.syncOnAppOpen) { onUpdate(prefs.copy(syncOnAppOpen = !prefs.syncOnAppOpen)) }
        CheckChip(stringResource(R.string.sync_on_app_close), prefs.syncOnAppClose) { onUpdate(prefs.copy(syncOnAppClose = !prefs.syncOnAppClose)) }
    }
    PrefRow(stringResource(R.string.sync_frequency)) {
        OptionDropdown(SYNC_INTERVALS.map { it.first.toString() to stringResource(it.second) }, prefs.syncIntervalMinutes.toString()) {
            val minutes = it.toInt()
            onUpdate(prefs.copy(syncIntervalMinutes = minutes))
            if (prefs.syncIntervalMinutes == 0 && minutes > 0 && !BatteryRestriction.lifted(context)) BatteryRestriction.requestLift(context)
        }
    }
    CheckRow(stringResource(R.string.sync_wifi_only), prefs.syncWifiOnly) { onUpdate(prefs.copy(syncWifiOnly = it)) }
    CheckRow(stringResource(R.string.sync_keep_screen_on), prefs.syncKeepScreenOn) { onUpdate(prefs.copy(syncKeepScreenOn = it)) }
}

private fun pickFolder(context: Context, service: CloudService, prefs: Preferences, onUpdate: (Preferences) -> Unit, id: String, path: String) {
    onUpdate(prefs.copy(cloudFolders = prefs.cloudFolders + (service.id to CloudFolder(id, path))))
    // Picking the folder finishes the setup, so this is when automatic sync first needs the battery exemption.
    if (prefs.syncIntervalMinutes > 0 && !BatteryRestriction.lifted(context)) BatteryRestriction.requestLift(context)
}


private class SyncRun(val header: String, val details: List<String>, val result: String?)

/** Groups the log into runs, newest first: a run starts at an unindented line, its indented lines follow and end in OK or FAILED. */
private fun syncRuns(lines: List<String>): List<SyncRun> {
    val runs = mutableListOf<Pair<String, MutableList<String>>>()
    lines.forEach { line ->
        if (!line.startsWith(" ") || runs.isEmpty()) runs.add(line to mutableListOf()) else runs.last().second.add(line.trim())
    }
    return runs.map { (header, body) ->
        val result = body.lastOrNull()?.takeIf { it.startsWith("OK") || it.startsWith("FAILED") }
        SyncRun(header, if (result != null) body.dropLast(1) else body, result)
    }.asReversed()
}

@Composable
private fun syncLineColor(line: String) = when {
    line.startsWith("FAILED") || line.startsWith("Error") -> LocalPalette.current.danger.toComposeColor()
    line.startsWith("Conflict") || line.startsWith("Skipped") -> WarningColor
    line.startsWith("OK") -> LocalPalette.current.accent.toComposeColor()
    else -> LocalPalette.current.textDim.toComposeColor()
}

/** The last sync runs as a page, one row per run that opens to show what it changed. */
@Composable
fun SyncLogPage(onBack: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    var lines by remember { mutableStateOf<List<String>?>(null) }
    // Read off the main thread, and again whenever a running sync adds to it.
    LaunchedEffect(Unit) {
        var seen = -1L
        while (true) {
            val modified = SyncLog.lastModified(context)
            if (modified != seen) {
                seen = modified
                lines = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SyncLog.read(context) }
            }
            kotlinx.coroutines.delay(1_000)
        }
    }
    val runs = remember(lines) { syncRuns(lines.orEmpty()) }
    var open by remember { mutableStateOf(emptySet<String>()) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(NnotesIcons.prev, stringResource(R.string.link_back), tint = palette.text.toComposeColor(), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.sync_log), color = palette.text.toComposeColor(), fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
            if (runs.isNotEmpty()) SheetButton(stringResource(R.string.clear), kind = ButtonKind.DISCARD) { SyncLog.clear(context); lines = emptyList() }
        }
        if (lines != null && runs.isEmpty()) {
            Text(stringResource(R.string.sync_nothing_yet), color = palette.textDim.toComposeColor(), fontSize = 13.sp, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(runs) { run ->
                val expanded = run.header in open
                Column(
                    Modifier.fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium).background(prefCardFill())
                        .clickable(enabled = run.details.isNotEmpty()) { open = if (expanded) open - run.header else open + run.header }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(run.header, color = palette.text.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(run.result ?: stringResource(R.string.sync_running), color = syncLineColor(run.result ?: ""), fontSize = 12.sp)
                        }
                        if (run.details.isNotEmpty()) {
                            Text("${run.details.size}", color = palette.textDim.toComposeColor(), fontSize = 12.sp)
                            Icon(
                                if (expanded) NnotesIcons.chevronUp else NnotesIcons.chevronDown, stringResource(if (expanded) R.string.sync_hide_details else R.string.sync_show_details),
                                tint = palette.textDim.toComposeColor(), modifier = Modifier.padding(start = 4.dp).size(18.dp),
                            )
                        }
                    }
                    if (expanded) {
                        Column(Modifier.padding(top = 6.dp)) {
                            run.details.forEach { line ->
                                Text(line, color = syncLineColor(line), fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                            }
                            SheetButton(stringResource(R.string.copy), modifier = Modifier.padding(top = 8.dp)) { copySyncRun(context, run) }
                        }
                    }
                }
            }
        }
    }
}

private fun copySyncRun(context: android.content.Context, run: SyncRun) {
    val text = (listOfNotNull(run.header, run.result) + run.details).joinToString("\n")
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("sync log", text))
    android.widget.Toast.makeText(context, context.getString(R.string.copied), android.widget.Toast.LENGTH_SHORT).show()
}

private fun folderPath(stack: List<Pair<String, String>>, rootLabel: String) =
    if (stack.size == 1) rootLabel else stack.drop(1).joinToString("/") { it.second }

@Composable
private fun FolderPicker(service: CloudService, onDismiss: () -> Unit, onSelected: (String, String) -> Unit) {
    val context = LocalContext.current
    val driveRoot = stringResource(R.string.sync_drive_root)
    var stack by remember { mutableStateOf(listOf(service.rootFolderId(context) to driveRoot)) }
    SheetDialog(
        title = stringResource(R.string.sync_choose_folder, service.displayName),
        onDismiss = onDismiss,
        foot = { ConfirmButtons(stringResource(R.string.sync_use_this_folder), onCancel = onDismiss) { onSelected(stack.last().first, folderPath(stack, driveRoot)) } },
    ) { FolderBrowser(service, stack) { stack = it } }
}

/** The remote folders under the last of [stack], (folder id, name) pairs from the root down. */
@Composable
private fun FolderBrowser(service: CloudService, stack: List<Pair<String, String>>, onStack: (List<Pair<String, String>>) -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val driveRoot = stringResource(R.string.sync_drive_root)
    var folders by remember { mutableStateOf<List<CloudStorage.RemoteFolder>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var newFolder by remember { mutableStateOf("") }
    var reloadKey by remember { mutableStateOf(0) }
    val current = stack.last()

    LaunchedEffect(current.first, reloadKey) {
        loading = true
        error = null
        SyncManager.listFolders(context, service, current.first).fold(
            { folders = it.sortedWith(compareBy(com.neddy.nnotes.core.util.NaturalOrder) { f -> f.name }); loading = false },
            { error = it.message; loading = false },
        )
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (stack.size > 1) SheetButton(stringResource(R.string.sync_folder_up)) { onStack(stack.dropLast(1)) }
        Text(folderPath(stack, driveRoot), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
    }
    Box(Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.medium).background(if (LocalOnCard.current) panelColors().raised else panelColors().card)) {
        when {
            loading -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), color = palette.accent.toComposeColor(), strokeWidth = 2.dp)
            error != null -> Text(error!!, color = palette.danger.toComposeColor(), fontSize = 12.sp, modifier = Modifier.align(Alignment.Center).padding(16.dp))
            folders.isEmpty() -> Text(stringResource(R.string.sync_no_subfolders), color = palette.textDim.toComposeColor(), fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
            else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                folders.forEach { folder ->
                    Text(
                        folder.name, color = palette.text.toComposeColor(), fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clickable { onStack(stack + (folder.id to folder.name)) }
                            .padding(vertical = 12.dp, horizontal = 16.dp),
                    )
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            DialogField(newFolder, { newFolder = it }, placeholder = stringResource(R.string.sync_new_folder_name))
        }
        SheetButton(stringResource(R.string.create), enabled = newFolder.isNotBlank()) {
            val name = newFolder.trim()
            newFolder = ""
            scope.launch {
                SyncManager.createFolder(context, service, current.first, name).onSuccess { reloadKey++ }
            }
        }
    }
}
