package com.neddy.nnotes.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.R
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import java.io.File

// A file opened from another app is a copy in cache/preview, served by the FileProvider; it lives until
// its tab closes or the app starts afresh, and is saved into the notes only on request.

fun isPreviewUri(uri: String): Boolean = uri.contains(".fileprovider/preview/")

private fun previewDir(context: Context) = File(context.cacheDir, "preview")

/** Copies [source] into the preview folder as [name]; returns its FileProvider uri, or null. IO. */
fun copyToPreview(context: Context, source: Uri, name: String): Uri? = runCatching {
    // shortcut: a second file with the same name replaces the first, use a folder per file if that matters.
    val file = File(previewDir(context).apply { mkdirs() }, File(name).name)
    context.contentResolver.openInputStream(source)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
    androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}.getOrNull()

fun deletePreview(context: Context, uri: String) {
    if (isPreviewUri(uri)) Uri.parse(uri).lastPathSegment?.let { File(previewDir(context), it).delete() }
}

/** A fresh start forgets the previews of the last run: their tabs, and their files. */
fun Editor.dropPreviews(context: Context) {
    setTabs(openTabs.filterNot { isPreviewUri(it.uri) })
    previewDir(context).deleteRecursively()
}

/** What a gear says of the file at [uri] while it is a preview, else null. */
@Composable
internal fun previewNotice(uri: String?): String? = if (uri != null && isPreviewUri(uri)) stringResource(R.string.preview_not_saved) else null

/** The first item of a preview's gear panel: says the file at [uri] is not in the notes, and saves it there. Nothing for any other file. */
@Composable
internal fun PreviewCard(editor: Editor, uri: String?, close: () -> Unit) {
    if (uri == null || !isPreviewUri(uri)) return
    PanelCard(padding = PaddingValues(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.preview_not_saved),
                color = LocalPalette.current.text.toComposeColor(),
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { close(); editor.savePreview?.invoke(uri) }) { Text(stringResource(R.string.save_preview), fontWeight = FontWeight.Bold) }
        }
    }
    PanelGap()
}
