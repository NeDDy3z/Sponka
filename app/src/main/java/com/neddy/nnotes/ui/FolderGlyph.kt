package com.neddy.nnotes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.neddy.nnotes.R
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor

/** A folder [size] big. One given an icon ([id]) is filled and a little bigger, so the icon on it can be made out. */
@Composable
internal fun FolderGlyph(id: String?, tint: Color, size: Dp) {
    val icon = folderIcon(id)
    if (icon == null) {
        Icon(NnotesIcons.folder, null, tint = tint, modifier = Modifier.size(size))
        return
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Folder, null, tint = tint, modifier = Modifier.requiredSize(size * 1.3f))
        Icon(icon, null, tint = if (tint.luminance() > 0.5f) Color.Black else Color.White, modifier = Modifier.offset(y = size * 0.06f).requiredSize(size * 0.68f))
    }
}

/** Every icon a folder can wear, with a search over them; [onPick] gets null for none. */
@Composable
internal fun FolderIconDialog(current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val palette = LocalPalette.current
    var query by remember { mutableStateOf(TextFieldValue("")) }
    val shown = remember(query.text) { FOLDER_ICONS.filter { it.matches(query.text) } }
    SheetDialog(
        title = stringResource(R.string.folder_change_icon),
        onDismiss = onDismiss,
        foot = {
            DialogButtons {
                DialogButton(stringResource(R.string.folder_no_icon), enabled = current != null) { onPick(null) }
                DialogButton(stringResource(R.string.cancel), onClick = onDismiss)
            }
        },
    ) {
        DialogField(query, { query = it }, placeholder = stringResource(R.string.search))
        Box(Modifier.fillMaxWidth().height(340.dp)) {
            if (shown.isEmpty()) EmptyNote(stringResource(R.string.no_matches))
            LazyVerticalGrid(GridCells.Adaptive(48.dp)) {
                items(shown, key = { it.id }) { icon ->
                    val on = icon.id == current
                    Box(
                        Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.small).clickable(role = Role.Button) { onPick(icon.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon.image(), icon.id, tint = (if (on) palette.accent else palette.text).toComposeColor(), modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}
