package com.neddy.nnotes.ui

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import com.neddy.nnotes.core.geometry.Pt
import java.io.File
import java.net.URI

@Composable
actual fun PagedCanvasHost(editor: Editor, modifier: Modifier) =
    editor.view.Host(modifier.acceptImageDrops { bytes, at, n -> editor.insertImageAt(bytes, editor.state.viewportToContent(at), n) })

@Composable
actual fun InfiniteCanvasHost(canvas: InfiniteEditor, modifier: Modifier) {
    Box(modifier.acceptImageDrops { bytes, at, n -> canvas.insertImage(bytes, canvas.viewport.viewportToContent(at), n) }, contentAlignment = Alignment.Center) {
        canvas.view.Host(Modifier.matchParentSize())
        canvas.view.failure?.let { Text(it) }
    }
}

/** Takes image files dragged in from a file manager and inserts each at the drop point, [insert]'s third argument counting them. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.acceptImageDrops(insert: (ByteArray, Pt, Int) -> Unit): Modifier {
    val origin = remember { floatArrayOf(0f, 0f) }
    val density = LocalDensity.current.density
    val target = remember(insert, density) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val files = (event.dragData() as? DragData.FilesList)?.readFiles().orEmpty()
                    .mapNotNull { runCatching { File(URI(it)) }.getOrNull() }
                    .filter { it.extension.lowercase() in IMAGE_EXTENSIONS }
                if (files.isEmpty()) return false
                // AWT reports the drop in the window's unscaled points; Compose lays out in pixels.
                val awt = (event.nativeEvent as? java.awt.dnd.DropTargetDropEvent)?.location ?: return false
                val p = Offset(awt.x * density, awt.y * density) - Offset(origin[0], origin[1])
                // shortcut: read on the UI thread; move to IO if large drops stall the window.
                files.forEachIndexed { i, f -> runCatching { f.readBytes() }.getOrNull()?.let { insert(it, Pt(p.x.toDouble(), p.y.toDouble()), i) } }
                return true
            }
        }
    }
    return onGloballyPositioned { val at = it.positionInRoot(); origin[0] = at.x; origin[1] = at.y }
        .dragAndDropTarget(shouldStartDragAndDrop = { (it.dragData() as? DragData.FilesList) != null }, target = target)
}

private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "svg", "heic", "heif")
