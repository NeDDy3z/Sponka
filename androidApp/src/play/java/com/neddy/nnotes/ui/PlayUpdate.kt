package com.neddy.nnotes.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.stringResource
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.requestAppUpdateInfo
import com.neddy.nnotes.res.*

/** Asks Google Play for a newer version once the editor is ready; it downloads in the background and asks to restart. */
@Composable
fun UpdatePrompt(ed: Editor, ready: Boolean, rebuilt: Boolean) {
    val context = LocalContext.current
    val manager = remember { AppUpdateManagerFactory.create(context) }
    var update by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var downloaded by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}
    DisposableEffect(manager) {
        val listener = InstallStateUpdatedListener { if (it.installStatus() == InstallStatus.DOWNLOADED) downloaded = true }
        manager.registerListener(listener)
        onDispose { manager.unregisterListener(listener) }
    }
    LaunchedEffect(ready) {
        if (!ready || rebuilt || !ed.preferences.checkUpdatesOnStartup) return@LaunchedEffect
        // Fails when the app was not installed from Play, which is fine: there is nothing to update through.
        val info = runCatching { manager.requestAppUpdateInfo() }.getOrNull() ?: return@LaunchedEffect
        when {
            info.installStatus() == InstallStatus.DOWNLOADED -> downloaded = true
            info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> update = info
        }
    }
    update?.let { info ->
        SheetDialog(
            title = stringResource(Res.string.update_available),
            onDismiss = { update = null },
            text = stringResource(Res.string.update_on_play),
            foot = {
                DialogButtons {
                    DialogButton(stringResource(Res.string.update_turn_off)) {
                        update = null
                        ed.applyHomePreferences(ed.preferences.copy(checkUpdatesOnStartup = false))
                    }
                    DialogButton(stringResource(Res.string.update_later)) { update = null }
                    DialogButton(stringResource(Res.string.download), ButtonKind.CONFIRM) {
                        update = null
                        manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE))
                    }
                }
            },
        )
    }
    if (downloaded) {
        SheetDialog(
            title = stringResource(Res.string.update_available),
            onDismiss = { downloaded = false },
            text = stringResource(Res.string.update_ready),
            foot = {
                DialogButtons {
                    DialogButton(stringResource(Res.string.update_later)) { downloaded = false }
                    DialogButton(stringResource(Res.string.update_restart), ButtonKind.CONFIRM) { manager.completeUpdate() }
                }
            },
        )
    }
}

/** Play installs the update itself, so only the startup check is left to set here. */
@Composable
fun UpdateSection(checkOnStartup: Boolean, onCheckOnStartup: (Boolean) -> Unit) {
    CheckRow(stringResource(Res.string.update_check_on_startup), checkOnStartup, onCheckOnStartup)
}
