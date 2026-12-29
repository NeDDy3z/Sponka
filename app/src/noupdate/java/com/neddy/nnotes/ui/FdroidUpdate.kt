package com.neddy.nnotes.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.BuildConfig
import com.neddy.nnotes.R
import com.neddy.nnotes.core.util.newerFdroidRelease
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private const val PACKAGE_API = "https://f-droid.org/api/v1/packages/com.neddy.nnotes"
private const val PACKAGE_PAGE = "https://f-droid.org/packages/com.neddy.nnotes"

/** The newer version F-Droid offers, or null when this is the latest. */
private suspend fun checkFdroid(): Result<String?> = withContext(Dispatchers.IO) {
    runCatching {
        val conn = (URL(PACKAGE_API).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 15_000 }
        try {
            if (conn.responseCode !in 200..299) error("F-Droid returned HTTP ${conn.responseCode}")
            newerFdroidRelease(conn.inputStream.bufferedReader().use { it.readText() }, BuildConfig.VERSION_CODE)
        } finally {
            conn.disconnect()
        }
    }
}

/** The app's page, in the F-Droid app when it is installed; the update itself is left to it. */
private fun openFdroid(context: Context) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PACKAGE_PAGE))) }
}

/** Asks F-Droid for a newer version once the editor is ready, if turned on. */
@Composable
fun UpdatePrompt(ed: Editor, ready: Boolean, rebuilt: Boolean) {
    val context = LocalContext.current
    var update by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ready) {
        if (ready && !rebuilt && ed.preferences.checkFdroidUpdates) update = checkFdroid().getOrNull()
    }
    update?.let { version ->
        SheetDialog(
            title = stringResource(R.string.update_available),
            onDismiss = { update = null },
            text = stringResource(R.string.update_is_out, version),
            foot = {
                DialogButtons {
                    DialogButton(stringResource(R.string.update_turn_off)) {
                        update = null
                        ed.applyHomePreferences(ed.preferences.copy(checkFdroidUpdates = false))
                    }
                    DialogButton(stringResource(R.string.update_later)) { update = null }
                    DialogButton(stringResource(R.string.open), ButtonKind.CONFIRM) {
                        update = null
                        openFdroid(context)
                    }
                }
            },
        )
    }
}

@Composable
fun UpdateSection(checkOnStartup: Boolean, onCheckOnStartup: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Result<String?>?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PrefHelp(stringResource(R.string.update_intro_fdroid))
        CheckRow(stringResource(R.string.update_check_on_startup), checkOnStartup, onCheckOnStartup)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetButton(
                stringResource(R.string.update_check),
                kind = ButtonKind.CONFIRM,
                enabled = !busy,
                onClick = {
                    result = null
                    busy = true
                    scope.launch {
                        result = checkFdroid()
                        busy = false
                    }
                },
            )
            if (busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = palette.accent.toComposeColor(), strokeWidth = 2.dp)
        }
        result?.fold(
            { version ->
                if (version == null) PrefHelp(stringResource(R.string.update_up_to_date, BuildConfig.VERSION_NAME))
                else {
                    Text(
                        stringResource(R.string.update_available_version, version, BuildConfig.VERSION_NAME),
                        color = palette.accent.toComposeColor(), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    )
                    OutlinedSheetButton(stringResource(R.string.update_view_release)) { openFdroid(context) }
                }
            },
            { Text(stringResource(R.string.update_check_failed), color = palette.danger.toComposeColor(), fontSize = 12.sp) },
        )
    }
}
