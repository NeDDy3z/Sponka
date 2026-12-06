package com.xnotes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xnotes.res.*
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import org.jetbrains.compose.resources.stringResource

/** One row of the Insert menu's Image group; [more] marks a row that opens a further menu. */
class InsertRow(val icon: ImageVector, val label: String, val more: Boolean = false, val onPick: () -> Unit)

/**
 * The Insert button, the same on both bars: one menu, pictures in one group and sound in the other.
 * [imageRows] are the bar's own picture rows, since a note offers more of them than a canvas does;
 * [popups] are menus those rows open, anchored to the button like the menu itself. While this pane
 * records, or a recording's player is open in it, that chip sits beside the button, which stays.
 */
@Composable
internal fun InsertButton(
    owner: AudioHost,
    imageRows: List<InsertRow>,
    onAudioFromFile: () -> Unit,
    onRecord: () -> Unit,
    linkRows: List<InsertRow> = emptyList(),
    popups: @Composable () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    val recording = AudioRecording.session
    Box {
        ToolbarIcon(XnotesIcons.paperclip, stringResource(Res.string.insert), active = expanded, onSecondaryClick = { expanded = true }) { expanded = true }
        if (expanded) ToolMenu(stringResource(Res.string.insert), onDismiss = { expanded = false }) {
            InsertCard(stringResource(Res.string.insert_group_image)) {
                imageRows.forEachIndexed { i, row ->
                    if (i > 0) CardDivider(ROW_INSET)
                    InsertCardRow(row.icon, row.label, row.more) { expanded = false; row.onPick() }
                }
            }
            InsertCard(stringResource(Res.string.insert_group_audio)) {
                // One recording at a time, so while one runs, here or in the other pane, this says where.
                InsertCardRow(
                    XnotesIcons.mic,
                    stringResource(Res.string.record_audio),
                    enabled = recording == null,
                    supporting = when {
                        recording == null -> null
                        recording.owner === owner -> stringResource(Res.string.recording_in_progress)
                        else -> stringResource(Res.string.recording_other_pane)
                    },
                ) { expanded = false; onRecord() }
                CardDivider(ROW_INSET)
                InsertCardRow(XnotesIcons.music, stringResource(Res.string.audio_from_file)) { expanded = false; onAudioFromFile() }
            }
            if (linkRows.isNotEmpty()) InsertCard(stringResource(Res.string.insert_group_link)) {
                linkRows.forEachIndexed { i, row ->
                    if (i > 0) CardDivider(ROW_INSET)
                    InsertCardRow(row.icon, row.label, row.more) { expanded = false; row.onPick() }
                }
            }
        }
        popups()
    }
    val playback = AudioPlayback.session
    when {
        recording != null && recording.owner === owner -> RecordingChip(recording)
        playback != null && playback.owner === owner -> PlaybackChip(playback)
    }
}

private val ROW_INSET = 14.dp

/** One group of the Insert menu: its [caption], then a card of rows, as the other tool menus lay out. */
@Composable
private fun InsertCard(caption: String, rows: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PanelCaption(caption, Modifier.padding(start = 10.dp))
        PanelCard(padding = PaddingValues(0.dp), content = rows)
    }
}

/** A row across an Insert card: the icon, the [label] (over its [supporting] line), and a chevron when it opens more. */
@Composable
private fun InsertCardRow(
    icon: ImageVector,
    label: String,
    more: Boolean = false,
    enabled: Boolean = true,
    supporting: String? = null,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    val ink = (if (enabled) palette.text else palette.disabled).toComposeColor()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick).padding(start = ROW_INSET, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = if (enabled) palette.textDim.toComposeColor() else ink, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            supporting?.let { Text(it, color = palette.textDim.toComposeColor(), fontSize = 12.sp) }
        }
        if (more) Icon(XnotesIcons.next, null, tint = palette.textDim.toComposeColor(), modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun InsertMenuRow(
    icon: ImageVector,
    label: String,
    more: Boolean = false,
    enabled: Boolean = true,
    color: androidx.compose.ui.graphics.Color? = null,
    supporting: String? = null,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            if (supporting == null) {
                Text(label, color = color ?: androidx.compose.ui.graphics.Color.Unspecified)
            } else {
                androidx.compose.foundation.layout.Column {
                    Text(label)
                    Text(supporting, fontSize = 12.sp, color = LocalPalette.current.textDim.toComposeColor())
                }
            }
        },
        leadingIcon = { Icon(icon, contentDescription = null, tint = color ?: androidx.compose.material3.LocalContentColor.current, modifier = Modifier.size(20.dp)) },
        trailingIcon = if (more) ({ Icon(XnotesIcons.next, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
        enabled = enabled,
        onClick = onClick,
    )
}
