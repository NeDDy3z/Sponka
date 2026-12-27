package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.platform.Uri
import com.neddy.nnotes.platform.cacheDir
import com.neddy.nnotes.platform.contentResolver
import com.neddy.nnotes.platform.contentUriFor
import com.neddy.nnotes.platform.parseUri
import com.neddy.nnotes.res.*
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import java.io.File
import org.jetbrains.compose.resources.stringResource

// A file opened from another app is a copy in cache/preview, served by the FileProvider; it lives until
// its tab closes or the app starts afresh, and is saved into the notes only on request.

fun isPreviewUri(uri: String): Boolean = uri.contains(".fileprovider/preview/")

private fun previewDir(context: PlatformContext) = File(context.cacheDir, "preview")

/** Copies [source] into the preview folder as [name]; returns its FileProvider uri, or null. IO. */
fun copyToPreview(context: PlatformContext, source: Uri, name: String): Uri? = runCatching {
    // shortcut: a second file with the same name replaces the first, use a folder per file if that matters.
    val file = File(previewDir(context).apply { mkdirs() }, File(name).name)
    context.contentResolver.openInputStream(source)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
    contentUriFor(context, file)
}.getOrNull()

fun deletePreview(context: PlatformContext, uri: String) {
    if (isPreviewUri(uri)) parseUri(uri).getLastPathSegment()?.let { File(previewDir(context), it).delete() }
}

/** A fresh start forgets the previews of the last run: their tabs, and their files. */
fun Editor.dropPreviews(context: PlatformContext) {
    setTabs(openTabs.filterNot { isPreviewUri(it.uri) })
    previewDir(context).deleteRecursively()
}

/** The strip over a preview that says it is not in the notes, with the way to save it there. */
@Composable
fun PreviewBar(onSave: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().background(palette.selectionBackground.toComposeColor()).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.preview), color = palette.selectionForeground.toComposeColor(), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(
            stringResource(Res.string.preview_not_saved),
            color = palette.selectionForeground.toComposeColor(),
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
        TextButton(onClick = onSave) { Text(stringResource(Res.string.save_preview), color = palette.selectionForeground.toComposeColor(), fontWeight = FontWeight.Bold) }
    }
}
