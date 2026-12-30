package com.neddy.nnotes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.neddy.nnotes.ui.theme.LocalPalette
import com.neddy.nnotes.ui.theme.toComposeColor
import kotlin.math.roundToInt

/**
 * A small bar floating over the page. Long-press drags it, kept on screen, and its place is remembered under
 * [store]; until it is moved it lies at [start], as fractions of the room from the top right corner.
 */
@Composable
internal fun BoxScope.FloatingBar(
    store: String,
    start: Offset = Offset.Zero,
    onDragging: (Boolean) -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    var offset by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember { mutableStateOf(false) }
    // Kept on this device as fractions of the room it moves in, so it holds its place when the pane resizes.
    val placeStore = LocalContext.current.getSharedPreferences(store, android.content.Context.MODE_PRIVATE)
    var rel by remember { mutableStateOf(Offset(placeStore.getFloat("x", start.x), placeStore.getFloat("y", start.y))) }
    fun room() = Offset((area.width - size.width).coerceAtLeast(0).toFloat(), (area.height - size.height).coerceAtLeast(0).toFloat())
    fun shown() = if (dragging) offset else Offset(-rel.x * room().x, rel.y * room().y)
    val reach = with(LocalDensity.current) { SNAP_REACH.toPx() }
    fun landing() = snapToEdges(offset, -room().x..0f, 0f..room().y, reach)
    fun drag(on: Boolean) {
        dragging = on
        onDragging(on)
    }
    fun settle() {
        val at = landing()
        val r = room()
        rel = Offset(if (r.x > 0f) -at.x / r.x else 0f, if (r.y > 0f) at.y / r.y else 0f)
        placeStore.edit().putFloat("x", rel.x).putFloat("y", rel.y).apply()
        drag(false)
    }

    Box(Modifier.matchParentSize().imePadding().padding(LocalToolbarCover.current).padding(12.dp).onSizeChanged { area = it }) {
        if (dragging) landing().takeIf { it != offset }?.let { SnapMark(it, size, Alignment.TopEnd) }
        Surface(
            Modifier
                .align(Alignment.TopEnd)
                .offset { shown().let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
                .onSizeChanged { size = it }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset = shown(); drag(true) },
                        onDragEnd = { settle() },
                        onDragCancel = { settle() },
                    ) { change, drag ->
                        change.consume()
                        offset = Offset(
                            (offset.x + drag.x).coerceIn(-room().x, 0f),
                            (offset.y + drag.y).coerceIn(0f, room().y),
                        )
                    }
                },
            shape = MaterialTheme.shapes.large,
            color = MenuDefaults.containerColor,
            tonalElevation = MenuDefaults.TonalElevation,
            shadowElevation = MenuDefaults.ShadowElevation,
            border = BorderStroke(1.dp, LocalPalette.current.border.toComposeColor()),
        ) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}
