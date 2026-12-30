package com.neddy.nnotes.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.neddy.nnotes.R
import com.neddy.nnotes.core.util.DocumentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What another app shared to be put on a page: pictures, or a text with the [link] in it. */
class SharedContent(val images: List<Uri>, val text: String? = null, val link: String? = null) {
    companion object {
        private val WEB = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

        /** A shared [text]; a bare web address reads as its page's [title] when the app sent one. */
        fun ofText(text: String, title: String?): SharedContent? {
            val said = text.trim().ifEmpty { return null }
            val link = WEB.find(said)?.value
            return SharedContent(emptyList(), if (link == said) title?.trim()?.ifEmpty { null } ?: said else said, link)
        }
    }
}

private enum class ShareStep { TARGET, PICK, PAGE }

/** Asks which note or canvas, then which page, [shared] goes on. [open] shows a file and calls back once it is on screen. */
@Composable
internal fun SharedContentDialogs(editor: Editor, shared: SharedContent, open: (uri: String, then: () -> Unit) -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    val resources = LocalResources.current
    var step by remember(shared) { mutableStateOf(ShareStep.TARGET) }
    var busy by remember(shared) { mutableStateOf(false) }
    val note = editor.active.let { it.mirrorOf ?: it }

    fun place(newPage: Boolean = false) {
        val target = editor.active.let { it.mirrorOf ?: it }
        busy = true // the work lives as long as this composable, so onDone comes after it
        scope.launch {
            val images = withContext(Dispatchers.IO) {
                shared.images.map { uri -> runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            }
            if (images.any { it == null }) target.say(resources.getString(R.string.err_read_image))
            // A canvas opened just now has no size, and so no middle, before its first frame.
            if (target.canvasOpen) repeat(120) { if (target.infinite.viewport.visibleContentRect().w <= 1.0) delay(16L) }
            target.placeShared(images.filterNotNull(), shared.text, shared.link, newPage)
            onDone()
        }
    }
    fun opened() {
        busy = false
        val target = editor.active
        when {
            !target.noteOpen -> onDone()
            target.canvasOpen -> place()
            else -> step = ShareStep.PAGE
        }
    }
    fun create(kind: DocumentKind) {
        val root = editor.browseRoot ?: return onDone()
        busy = true
        scope.launch {
            val name = resources.getString(R.string.untitled)
            val uri = withContext(Dispatchers.IO) {
                val top = editor.browseRootDocId(root)
                if (kind == DocumentKind.CANVAS) editor.createBlankCanvasFile(root, top, name) else editor.createBlankNoteFile(root, top, name)
            }
            if (uri == null) {
                editor.message = resources.getString(if (kind == DocumentKind.CANVAS) R.string.err_create_canvas else R.string.err_create_note)
                onDone()
            } else open(uri) { if (kind == DocumentKind.CANVAS) opened() else place() }
        }
    }

    if (busy) return
    when (step) {
        ShareStep.TARGET -> SheetDialog(
            title = stringResource(R.string.share_add_to),
            onDismiss = onDone,
            gap = 8.dp,
            foot = { DialogButtons { DialogButton(stringResource(R.string.cancel), onClick = onDone) } },
        ) {
            if (note.noteOpen) {
                DialogChoice(if (note.canvasOpen) note.infinite.document.displayName?.let(DocumentKind::stripSuffix) ?: stringResource(R.string.untitled) else note.title) { opened() }
            }
            DialogChoice(stringResource(R.string.share_other_note)) { step = ShareStep.PICK }
            DialogChoice(stringResource(R.string.new_note_menu)) { create(DocumentKind.NOTE) }
            DialogChoice(stringResource(R.string.new_canvas_menu)) { create(DocumentKind.CANVAS) }
        }
        ShareStep.PICK -> OpenNoteDialog(editor, onDismiss = onDone, listed = DocumentKind::isDocument) { uri ->
            busy = true
            open(uri, ::opened)
        }
        ShareStep.PAGE -> SheetDialog(
            title = stringResource(R.string.share_add_to),
            onDismiss = onDone,
            text = note.title,
            foot = { ConfirmButtons(stringResource(R.string.insert), onDone) { place() } },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PageCard(note.pageIndex, note.pageCount, note::prevPage, note::nextPage, note::goToPage)
                DialogChoice(stringResource(R.string.share_new_page)) { place(newPage = true) }
            }
        }
    }
}

/** Put [images], then [text] with its [link], in the middle of the page in view or of a [newPage]; on a canvas, of the view. */
internal fun Editor.placeShared(images: List<ByteArray>, text: String?, link: String?, newPage: Boolean) {
    if (canvasOpen) {
        images.forEachIndexed { i, bytes -> infinite.insertImage(bytes, nudge = i) }
        // A canvas opens no links, so the address is written out.
        if (text != null) infinite.insertText(if (link == null || link in text) text else "$text\n$link")
        return
    }
    if (readOnly) toggleReadOnly()
    if (newPage) {
        addPageAtEnd()
        goToPage(pageCount - 1)
    }
    val page = pageIndex
    val at = state.pageRects.getOrNull(page)?.center
    images.forEachIndexed { i, bytes -> insertImageAt(bytes, at, i) }
    if (text != null) insertTextOnPage(page, text, link)
}
