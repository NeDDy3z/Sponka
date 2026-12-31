package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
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
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor

/** Asks once whether to convert the .xnote and .xcanvas files found in the notes folder, then shows it being done. */
@Composable
fun ConvertPrompt(editor: Editor) {
    editor.convertProgress?.let { (done, total) ->
        ProgressDialog(stringResource(R.string.converting_files), if (total > 0) "$done / $total" else stringResource(R.string.may_take_moment), onCancel = null)
    }
    if (!editor.askConvert || editor.updatePromptOpen || editor.onboardingOpen) return
    val palette = LocalPalette.current
    SheetDialog(
        title = stringResource(R.string.convert_title),
        onDismiss = { editor.answerConvert(null) },
        text = stringResource(R.string.convert_text),
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.keep_old_formats)) { editor.answerConvert(false) }
                DialogButton(stringResource(R.string.convert), ButtonKind.CONFIRM) { editor.answerConvert(true) }
            }
        },
    ) {
        Text(stringResource(R.string.convert_devices), color = palette.text.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 10.dp))
        Text(stringResource(R.string.convert_warning), color = palette.danger.toComposeColor(), fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 10.dp))
    }
}

/** The strip over a note or canvas still in an old format: what it goes without, and the way to convert it. */
@Composable
fun OldFormatBar(editor: Editor) {
    val palette = LocalPalette.current
    val ink = palette.selectionForeground.toComposeColor()
    Row(
        Modifier.fillMaxWidth().background(palette.selectionBackground.toComposeColor()).heightIn(min = 48.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NnotesIcons.warning, null, tint = ink, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.old_format_note), color = ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f).padding(start = 12.dp, top = 6.dp, bottom = 6.dp))
        if (editor.canConvertOpenFile) {
            TextButton(onClick = editor::convertOpenFile) { Text(stringResource(R.string.convert), color = ink, fontWeight = FontWeight.Bold) }
        }
    }
}
