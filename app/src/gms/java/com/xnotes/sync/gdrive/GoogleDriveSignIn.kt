package com.xnotes.sync.gdrive

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.xnotes.R
import com.xnotes.sync.CloudService
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import kotlinx.coroutines.launch

/** Sign-in for the services only this flavor has. */
@Composable
fun FlavorSignIn(service: CloudService, onSignedIn: () -> Unit) {
    if (service == GoogleDriveService) GoogleDriveSignIn(onSignedIn)
}

@Composable
private fun GoogleDriveSignIn(onSignedIn: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf(false) }

    fun finish(result: Result<AuthorizationResult>) {
        scope.launch {
            val done = result.fold({ GoogleDriveService.finishSignIn(context, it) }, { Result.failure(it) })
            busy = false
            done.fold({ onSignedIn() }, { error = it.message ?: resources.getString(R.string.sync_sign_in_failed) })
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        finish(runCatching { Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(it.data) })
    }

    fun start() {
        error = null
        busy = true
        Identity.getAuthorizationClient(context).authorize(GoogleDriveService.request())
            .addOnSuccessListener { r ->
                val pending = r.pendingIntent
                if (r.hasResolution() && pending != null) consent.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                else finish(Result.success(r))
            }
            .addOnFailureListener { finish(Result.failure(it)) }
    }

    if (notice) AlertDialog(
        onDismissRequest = { notice = false },
        confirmButton = { TextButton(onClick = { notice = false; start() }) { Text(stringResource(R.string.onboarding_continue)) } },
        dismissButton = { TextButton(onClick = { notice = false }) { Text(stringResource(R.string.cancel)) } },
        containerColor = palette.menuBg.toComposeColor(),
        title = { Text(stringResource(R.string.sync_gdrive_notice_title), color = palette.text.toComposeColor(), fontSize = 16.sp) },
        text = { Text(stringResource(R.string.sync_gdrive_notice), color = palette.textDim.toComposeColor(), fontSize = 14.sp) },
    )

    Text(stringResource(R.string.sync_gdrive_hint), color = palette.textDim.toComposeColor(), fontSize = 12.sp)
    error?.let { Text(it, color = palette.accent.toComposeColor(), fontSize = 12.sp) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = { notice = true },
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent.toComposeColor(), contentColor = palette.bg.toComposeColor()),
        ) { Text(stringResource(R.string.sync_sign_in)) }
        if (busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = palette.accent.toComposeColor(), strokeWidth = 2.dp)
    }
}
