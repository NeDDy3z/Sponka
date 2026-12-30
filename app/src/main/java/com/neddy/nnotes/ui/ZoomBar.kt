package com.neddy.nnotes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neddy.nnotes.R
import com.neddy.nnotes.ui.icons.NnotesIcons
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor

/** Floating zoom pill: lock, the zoom (tap for saved zooms) and save. Long-press drags it, kept on screen. */
@Composable
fun BoxScope.ZoomBar(
    zoomPercent: Int,
    locked: Boolean,
    onToggleLock: () -> Unit,
    favorites: List<Float>,
    onPick: (Float) -> Unit,
    onToggleFavorite: (Float) -> Unit,
    onBusy: (Boolean) -> Unit = {},
) {
    val palette = LocalPalette.current
    var savedOpen by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val busy = (savedOpen && favorites.isNotEmpty()) || dragging
    LaunchedEffect(busy) { onBusy(busy) }
    val current = zoomPercent / 100f
    val saved = favorites.any { isSameZoom(it, current) }

    FloatingBar("zoombar", onDragging = { dragging = it }) {
        BarButton(
            if (locked) NnotesIcons.lock else NnotesIcons.unlock,
            stringResource(if (locked) R.string.unlock_zoom else R.string.lock_zoom),
            locked,
            onToggleLock,
        )
        Box {
            Text(
                "$zoomPercent%",
                color = palette.text.toComposeColor(),
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.extraSmall)
                    .clickable(enabled = favorites.isNotEmpty()) { savedOpen = true }
                    .widthIn(min = 44.dp)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
            )
            DropdownMenu(expanded = savedOpen && favorites.isNotEmpty(), onDismissRequest = { savedOpen = false }) {
                Box(Modifier.widthIn(max = 260.dp).padding(horizontal = 12.dp, vertical = 6.dp)) {
                    SavedZoomChips(favorites, current, locked, { onPick(it); savedOpen = false }, onToggleFavorite)
                }
            }
        }
        BarButton(NnotesIcons.bookmark, stringResource(R.string.zoom_save, zoomPercent), saved) { onToggleFavorite(current) }
    }
}

@Composable
internal fun BarButton(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Icon(
        icon,
        contentDescription = description,
        tint = (if (active) palette.accent else palette.textDim).toComposeColor(),
        modifier = Modifier.clip(MaterialTheme.shapes.extraSmall).clickable(onClick = onClick).padding(8.dp).size(18.dp),
    )
}
