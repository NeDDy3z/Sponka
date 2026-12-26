package com.neddy.nnotes.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.R
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import com.neddy.nnotes.update.UpdateChecker
import com.neddy.nnotes.update.UpdateInstaller
import kotlinx.coroutines.launch

/** Checks GitHub for a newer release once the editor is ready and offers to download it. */
@Composable
fun UpdatePrompt(ed: Editor, ready: Boolean, rebuilt: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<UpdateChecker.Status.Available?>(null) }
    LaunchedEffect(ready) {
        if (!ready || rebuilt || !ed.preferences.checkUpdatesOnStartup) return@LaunchedEffect
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "" }.getOrDefault("")
        update = UpdateChecker.check(version).getOrNull() as? UpdateChecker.Status.Available
    }
    LaunchedEffect(update != null) { ed.updatePromptOpen = update != null }
    update?.let { u ->
        var downloadProgress by remember { mutableStateOf<Float?>(null) }
        var downloadFailed by remember { mutableStateOf(false) }
        var notesOpen by remember { mutableStateOf(false) }
        val progress = downloadProgress
        SheetDialog(
            title = stringResource(R.string.update_available),
            onDismiss = { update = null },
            text = when {
                progress != null -> stringResource(R.string.update_downloading, (progress * 100).toInt())
                downloadFailed -> stringResource(R.string.update_download_failed)
                else -> stringResource(R.string.update_is_out, u.version)
            },
            content = if (u.notes.isEmpty()) null else ({
                val palette = LocalPalette.current
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { notesOpen = !notesOpen }.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(stringResource(R.string.release_notes), color = palette.text.toComposeColor(), fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Icon(if (notesOpen) NnotesIcons.chevronUp else NnotesIcons.chevronDown, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(18.dp))
                }
                if (notesOpen) {
                    val accent = palette.accent.toComposeColor()
                    Text(
                        remember(u.notes, accent) { releaseNotesText(u.notes, accent) },
                        color = palette.textDim.toComposeColor(), fontSize = 13.5.sp, lineHeight = 20.sp,
                        modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                    )
                }
            }),
            foot = {
                DialogButtons {
                    DialogButton(stringResource(R.string.update_turn_off)) {
                        update = null
                        ed.applyHomePreferences(ed.preferences.copy(checkUpdatesOnStartup = false))
                    }
                    DialogButton(stringResource(R.string.update_later)) { update = null }
                    DialogButton(stringResource(R.string.download), ButtonKind.CONFIRM, enabled = downloadProgress == null) download@{
                        val apkUrl = u.apkUrl
                        if (apkUrl == null) {
                            update = null
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.releaseUrl))) }
                            return@download
                        }
                        downloadFailed = false
                        downloadProgress = 0f
                        scope.launch {
                            val result = UpdateInstaller.downloadAndInstall(context, apkUrl) { downloadProgress = it }
                            downloadProgress = null
                            if (result.isSuccess) update = null else downloadFailed = true
                        }
                    }
                }
            },
        )
    }
}
