package com.neddy.nnotes.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

@Composable
actual fun PagedCanvasHost(editor: Editor, modifier: Modifier) {
    val activity = LocalActivity.current as ComponentActivity
    AndroidView(
        factory = {
            detached(editor.surfaces.root).acceptImageDrops(activity) { bytes, x, y ->
                editor.insertImageAt(bytes, editor.state.viewportToContent(com.neddy.nnotes.core.geometry.Pt(x, y)))
            }
        },
        modifier = modifier,
        update = { editor.view.requestRender() }, // repaint on (re)attach so a push never flashes blank
    )
}

@Composable
actual fun InfiniteCanvasHost(canvas: InfiniteEditor, modifier: Modifier) {
    val activity = LocalActivity.current as ComponentActivity
    AndroidView(
        factory = {
            detached(canvas.surfaces.root).acceptImageDrops(activity) { bytes, x, y ->
                canvas.insertImage(bytes, canvas.viewport.viewportToContent(com.neddy.nnotes.core.geometry.Pt(x, y)))
            }
        },
        modifier = modifier,
        update = { canvas.view.publish() },
    )
}

/**
 * Hands a reused View back to [AndroidView]. A pane's canvas can move to a fresh composition node
 * when the split opens or closes, and the new node parents the view itself, so it has to leave the
 * old parent first rather than throw.
 */
private fun <T : android.view.View> detached(view: T): T =
    view.also { (it.parent as? android.view.ViewGroup)?.removeView(it) }

/** Takes images dragged in from other apps (Samsung Smart Select's pin, a gallery) and inserts each at the drop point. */
private fun <T : android.view.View> T.acceptImageDrops(activity: ComponentActivity, insert: (ByteArray, Double, Double) -> Unit): T = apply {
    setOnDragListener { _, event ->
        when (event.action) {
            android.view.DragEvent.ACTION_DRAG_STARTED -> event.clipDescription?.hasMimeType("image/*") == true
            android.view.DragEvent.ACTION_DROP -> {
                val clip = event.clipData
                val uris = clip?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }.orEmpty()
                if (uris.isEmpty()) return@setOnDragListener false
                val permissions = activity.requestDragAndDropPermissions(event)
                val x = event.x.toDouble()
                val y = event.y.toDouble()
                activity.lifecycleScope.launch {
                    for (uri in uris) {
                        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { activity.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                        }
                        if (bytes != null) insert(bytes, x, y)
                    }
                    permissions?.release()
                }
                true
            }
            else -> true
        }
    }
}
