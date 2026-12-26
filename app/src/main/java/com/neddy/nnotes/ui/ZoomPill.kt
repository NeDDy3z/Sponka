package com.neddy.nnotes.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** What the zoom bar reads and does during a pinch; both editors implement it, so a note and a canvas behave the same. */
interface ZoomPillHost {
    /** Bumped when two fingers start a pinch. */
    val zoomPillShown: Int

    val zoomPercent: Int

    val zoomLocked: Boolean

    fun toggleZoomLock()
}

/** How long a hidden zoom bar stays after the zoom last changed or the bar was last used. */
private const val LINGER_MS = 1500L

/**
 * The zoom bar, always when [alwaysShown], else only for a pinch: it comes up when two fingers start
 * one and goes [LINGER_MS] after the zoom last changed, the bar was tapped, or its menu or drag ended.
 */
@Composable
fun BoxScope.PinchZoomBar(
    host: ZoomPillHost,
    alwaysShown: Boolean,
    favorites: List<Float>,
    onPick: (Float) -> Unit,
    onToggleFavorite: (Float) -> Unit,
) {
    var flash by remember { mutableStateOf(false) }
    var armed by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    // A pinch from before this bar was composed (another note, a canvas round trip) does not show it.
    val pinchesBefore = remember { host.zoomPillShown }
    LaunchedEffect(host.zoomPillShown) {
        if (host.zoomPillShown > pinchesBefore) {
            flash = true
            armed++
        }
    }
    LaunchedEffect(host.zoomPercent) { if (flash) armed++ }
    LaunchedEffect(armed, busy) {
        if (armed > 0 && !busy) {
            delay(LINGER_MS)
            flash = false
        }
    }
    if (!alwaysShown && !flash) return
    ZoomBar(
        host.zoomPercent, host.zoomLocked,
        onToggleLock = { host.toggleZoomLock(); armed++ },
        favorites = favorites,
        onPick = { onPick(it); armed++ },
        onToggleFavorite = { onToggleFavorite(it); armed++ },
        onBusy = { busy = it },
    )
}
