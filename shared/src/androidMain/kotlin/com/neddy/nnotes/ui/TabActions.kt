package com.neddy.nnotes.ui

import com.neddy.nnotes.platform.PlatformContext
import com.neddy.nnotes.res.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class TabActions(
    private val editor: Editor,
    private val scope: CoroutineScope,
    private val context: PlatformContext,
    private val readerStack: MutableList<ReaderFile>,
    private val readerSplit: MutableList<ReaderFile>,
    private val guarded: (Editor, () -> Unit) -> Unit,
    private val guardedAll: (() -> Unit) -> Unit,
    private val openInto: suspend (Editor, String) -> Unit,
    private val openTreeFile: (String) -> Unit,
    private val showPair: (Triple<String, String, Float>, String, () -> Unit) -> Unit,
    private val openPair: (String, String) -> Unit,
) {
    fun followWikiLink(target: String) {
        scope.launch {
            val root = editor.browseRoot
            val hit = root?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { editor.findLinkedFile(it, target) } }
            when {
                hit == null -> editor.say(str(Res.string.reader_link_missing, target))
                com.neddy.nnotes.core.util.ReaderKind.isReadable(hit.name) -> readerStack.add(com.neddy.nnotes.ui.ReaderFile(hit.documentUri, hit.name))
                else -> { readerStack.clear(); readerSplit.clear(); guarded(editor) { openTreeFile(hit.documentUri) } }
            }
        }
    }
    fun shownIn(uri: String) = editor.openPanes.firstOrNull { p -> p.shownUri?.let { p.isSameDocument(it, uri) } == true }
    // A split tab opens as a split; any other tab opens on its own, the split waiting under its tab.
    fun switchTab(uri: String, after: () -> Unit = {}) {
        editor.tabPair(uri)?.let { readerStack.clear(); showPair(it, uri, after); return }
        // A read-only file's tab shows it over the panes; any other tab puts the shown file away.
        readerTab(uri)?.let { tab ->
            if (readerStack.lastOrNull()?.uri != tab.uri) { readerStack.clear(); readerStack.add(ReaderFile(tab.uri, tab.name)) }
            after()
            return
        }
        readerStack.clear()
        shownIn(uri)?.let { editor.focusPane(it.pane); after(); return }
        editor.secondary?.takeIf { it.noteOpen }?.let { second ->
            guardedAll { readerSplit.clear(); second.goHome(); scope.launch { openInto(editor, uri); after() } }
            return
        }
        val pane = editor.active
        guarded(pane) { readerSplit.clear(); scope.launch { openInto(pane, uri); after() } }
    }
    private fun readerTab(uri: String) =
        editor.openTabs.firstOrNull { editor.isSameDocument(it.uri, uri) }?.takeIf { com.neddy.nnotes.core.util.ReaderKind.isReadable(it.name) }

    fun closeTab(uri: String) {
        closeTabOnly(uri)
        // Still open while a prompt is up or the next tab loads; its copy then goes on the next start.
        if (editor.tabIndex(uri) < 0) deletePreview(context, uri)
    }

    private fun closeTabOnly(uri: String) {
        readerSplit.removeAll { editor.isSameDocument(it.uri, uri) }
        val pane = editor.active
        val reader = readerStack.lastOrNull()
        if (reader != null) {
            if (reader.uri != uri) {
                // The panes are out of sight under the file, so the note goes without switching to another.
                if (readerTab(uri) == null && pane.shownUri?.let { editor.isSameDocument(it, uri) } == true) guarded(pane) { editor.unpairTab(uri); pane.goHome(); editor.closeTab(uri) }
                else { editor.unpairTab(uri); editor.closeTab(uri) }
                return
            }
            val tabs = editor.openTabs
            val at = tabs.indexOfFirst { editor.isSameDocument(it.uri, uri) }
            val next = tabs.getOrNull(at + 1) ?: tabs.getOrNull(at - 1)
            if (next == null) { readerStack.clear(); editor.closeTab(uri) } else switchTab(next.uri) { editor.closeTab(uri) }
            return
        }
        // In a split, closing a tab on screen closes its pane; the other pane stays.
        if (editor.openPanes.size > 1) shownIn(uri)?.let { p -> guarded(p) { editor.unpairTab(uri); p.goHome(); editor.closeTab(uri) }; return }
        if (pane.shownUri?.let { editor.isSameDocument(it, uri) } != true) { editor.unpairTab(uri); editor.closeTab(uri); return }
        // The other half of its split tab would bring the closing tab back on screen.
        val partner = editor.tabPair(uri)?.let { (a, b) -> if (editor.isSameDocument(a, uri)) b else a }
        val tabs = editor.openTabs.filterNot { t -> partner != null && editor.isSameDocument(t.uri, partner) }
        val at = tabs.indexOfFirst { editor.isSameDocument(it.uri, uri) }
        val next = tabs.getOrNull(at + 1) ?: tabs.getOrNull(at - 1)
        if (next == null) guarded(pane) { editor.unpairTab(uri); pane.goHome(); editor.closeTab(uri) }
        else switchTab(next.uri) { editor.unpairTab(uri); editor.closeTab(uri) }
    }
    /** Open [uri] in the second pane beside the note, or in place of what the second pane shows.
     * [before] puts it on the left or top (true) or the right or bottom (false); null keeps the sides as they are. */
    fun splitTab(uri: String, before: Boolean? = null) {
        // A read-only file only splits as a reader slot, which the pair opener builds.
        val current = readerStack.lastOrNull()?.uri ?: editor.shownUri
        if (current != null && (readerTab(uri) != null || readerStack.isNotEmpty())) {
            readerStack.clear()
            if (before == true) openPair(uri, current) else openPair(current, uri)
            return
        }
        val second = editor.secondaryPane()
        readerSplit.clear()
        // Dropped on the side the first pane holds in an open split, it takes that pane's place.
        if (second.noteOpen && before != null && before != editor.splitSwapped) {
            guarded(editor) {
                scope.launch {
                    openInto(editor, uri)
                    // A failed open already says so, and must not pair the note left on screen.
                    if (editor.shownUri?.let { editor.isSameDocument(it, uri) } != true) return@launch
                    editor.focusPane(Pane.PRIMARY)
                    editor.shownUri?.let { first ->
                        second.shownUri?.let { editor.pairTabs(first, it, editor.splitRatio) }
                        if (editor.splitSwapped) editor.swapTabPair(first)
                    }
                }
            }
            return
        }
        if (!second.noteOpen) { editor.splitRatio = 0.5f; editor.splitSwapped = false }
        guarded(second) {
            scope.launch {
                openInto(second, uri)
                if (second.noteOpen) {
                    editor.focusPane(com.neddy.nnotes.ui.Pane.SECONDARY)
                    editor.shownUri?.let { first -> second.shownUri?.let { editor.pairTabs(first, it, editor.splitRatio) } }
                    if (before != null && editor.splitSwapped != before) swapSides()
                } else { editor.abandonSecondary(); editor.message = str(Res.string.err_open_second) }
            }
        }
    }
    /** Trade the panes' places, and with them the halves of their split tab. */
    fun swapSides() {
        editor.splitSwapped = !editor.splitSwapped
        editor.shownUri?.let { if (editor.tabPair(it) != null) editor.swapTabPair(it) }
    }
}
