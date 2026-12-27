package com.neddy.nnotes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.core.util.DocumentKind
import com.neddy.nnotes.res.*
import com.neddy.nnotes.settings.ExplorerSortKey
import com.neddy.nnotes.settings.ThumbShape
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** Lists the notes saved as templates under [root], searchable by name and sortable; a tap picks one. */
@Composable
internal fun NoteTemplateDialog(editor: Editor, root: String, onDismiss: () -> Unit, onPick: (BrowseEntry) -> Unit) {
    val palette = LocalPalette.current
    val templates by produceState<List<BrowseEntry>?>(null, root) {
        value = withContext(Dispatchers.IO) { editor.noteTemplateEntries(root) }
    }
    var query by remember { mutableStateOf("") }
    var sortKey by remember { mutableStateOf(ExplorerSortKey.NAME) }
    var descending by remember { mutableStateOf(false) }
    var grid by remember { mutableStateOf(templatesAsGrid) }
    val keys = listOf(ExplorerSortKey.NAME, ExplorerSortKey.MODIFIED, ExplorerSortKey.CREATED)
    SheetDialog(
        title = stringResource(Res.string.use_template),
        onDismiss = onDismiss,
        width = (with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } - 32.dp).coerceAtMost(640.dp),
        gap = 8.dp,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        action = {
            Box(Modifier.width(96.dp)) {
                PanelSegmented(2, if (grid) 0 else 1, { grid = it == 0; templatesAsGrid = grid }, height = 30.dp, sunken = false) { i, on ->
                    val ink = (if (on) palette.selectionForeground else palette.textDim).toComposeColor()
                    Icon(if (i == 0) NnotesIcons.layoutGrid else NnotesIcons.list, null, tint = ink, modifier = Modifier.size(18.dp))
                }
            }
        },
        foot = { DialogButtons { DialogButton(stringResource(Res.string.cancel), onClick = onDismiss) } },
    ) {
        DialogField(query, { query = it }, placeholder = stringResource(Res.string.search))
        PanelSegmented(keys.size, keys.indexOf(sortKey), { i ->
            val k = keys[i]
            if (k == sortKey) descending = !descending else { sortKey = k; descending = k != ExplorerSortKey.NAME }
        }, sunken = false) { i, on ->
            val ink = (if (on) palette.selectionForeground else palette.textDim).toComposeColor()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(sortLabel(keys[i]), color = ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (on) Icon(if (descending) NnotesIcons.arrowDown else NnotesIcons.arrowUp, null, tint = ink, modifier = Modifier.size(14.dp))
            }
        }
        val list = templates
            ?.filter { it.name.contains(query.trim(), ignoreCase = true) }
            ?.sortedWith(explorerComparator(sortKey, descending) { it.created })
        when {
            list == null -> EmptyNote(stringResource(Res.string.loading))
            list.isEmpty() -> EmptyNote(stringResource(Res.string.note_templates_empty))
            grid -> list.chunked(GRID_COLUMNS).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { t -> TemplateCard(editor, t, Modifier.weight(1f)) { onPick(t) } }
                    repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            else -> list.forEach { t ->
                // Each template on a card of its own, as the new note screen's choices are.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(panelColors().card)
                        .clickable(role = Role.Button) { onPick(t) }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    EntryThumb(editor, t, ThumbShape.TOP, Modifier.size(40.dp).clip(MaterialTheme.shapes.small).border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small))
                    Text(DocumentKind.stripSuffix(t.name), color = palette.text.toComposeColor(), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private const val GRID_COLUMNS = 3

/** The last view picked, so the dialog opens the same way next time in this session. */
private var templatesAsGrid = true

/** A template as a card: its first page on top, its name under it. */
@Composable
private fun TemplateCard(editor: Editor, t: BrowseEntry, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(panelColors().card)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EntryThumb(editor, t, ThumbShape.PAGE, Modifier.fillMaxWidth().aspectRatio(if (DocumentKind.ofName(t.name) == DocumentKind.CANVAS) CANVAS_RATIO else A4_RATIO).clip(MaterialTheme.shapes.small).border(1.dp, palette.border.toComposeColor(), MaterialTheme.shapes.small))
        Text(DocumentKind.stripSuffix(t.name), color = palette.text.toComposeColor(), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
