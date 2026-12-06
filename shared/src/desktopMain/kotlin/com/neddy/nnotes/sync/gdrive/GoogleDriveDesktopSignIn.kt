package com.neddy.nnotes.sync.gdrive

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.platform.LocalPlatformContext
import com.neddy.nnotes.res.*
import com.neddy.nnotes.ui.ConfirmButtons
import com.neddy.nnotes.ui.SheetDialog
import com.neddy.nnotes.ui.SignInFoot
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun GoogleDriveDesktopSignIn(service: GoogleDriveDesktop, onBack: () -> Unit, onSignedIn: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf(false) }
    // Leaving the page stops waiting for the browser and frees the port.
    DisposableEffect(Unit) { onDispose { job?.cancel() } }

    fun start() {
        error = null
        job = scope.launch {
            val result = service.signIn(context)
            job = null
            result.fold({ onSignedIn() }, { error = it.message ?: str(Res.string.sync_sign_in_failed) })
        }
    }

    if (notice) SheetDialog(
        title = stringResource(Res.string.sync_gdrive_notice_title),
        onDismiss = { notice = false },
        text = stringResource(Res.string.sync_gdrive_notice),
        foot = { ConfirmButtons(stringResource(Res.string.onboarding_continue), onCancel = { notice = false }) { notice = false; start() } },
    )

    val busy = job != null
    Text(
        stringResource(if (busy) Res.string.sync_gdrive_browser else Res.string.sync_gdrive_hint),
        color = palette.textDim.toComposeColor(), fontSize = 12.sp,
    )
    SignInFoot(error, busy, enabled = true, onBack = { job?.cancel(); onBack() }) { notice = true }
}
