package com.neddy.nnotes.sync

import com.neddy.nnotes.core.util.DocumentKind
import com.neddy.nnotes.platform.FormatConverter
import com.neddy.nnotes.sync.SyncConflict.Reason
import com.neddy.nnotes.sync.merge.SpknBundle
import java.io.File

/** Two-way sync of the local tree and a [CloudService] folder, against each side's baseline. Conflicts keep both copies; deletes propagate unless the other side changed. */
class SyncEngine(
    private val files: LocalFiles,
    private val storage: CloudStorage,
    private val remoteRootId: String,
    // Direction gates: [up] allows remote changes, [down] allows local ones.
    // A conflict goes to the allowed side; with both on, the lossless copy is kept.
    private val up: Boolean = true,
    private val down: Boolean = true,
    /** Called after each file is reconciled with how many are done out of the total. */
    private val onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    /** One line per change made or problem met, for the sync log. */
    private val log: (String) -> Unit = {},
    /** The next just-closed note to sync ahead of everything else, as a path under the notes folder; null when none waits. */
    private val takePriority: () -> String? = { null },
    /** Called after a priority note is synced, to save the baseline at once. */
    private val checkpoint: () -> Unit = {},
    /** Called with the files renamed here because another device converted them. */
    private val onConverted: (List<FormatConverter.Moved>) -> Unit = {},
) {
    /** A note whose two sides diverged: the edit was kept and the user should know. */
    data class ConflictNote(val path: String, val message: String)

    data class Summary(
        var uploaded: Int = 0,
        var downloaded: Int = 0,
        var conflicts: Int = 0,
        var deleted: Int = 0,
        var skipped: Int = 0,
        val errors: MutableList<String> = mutableListOf(),
        val conflictNotes: MutableList<ConflictNote> = mutableListOf(),
    )

    /** Everything one walk of the remote tree found; [foreign] names folders holding things sync leaves alone. */
    private class RemoteTree {
        val files = HashMap<String, CloudStorage.RemoteFile>()
        val folders = HashMap<String, String>()
        val foreign = HashSet<String>()
    }

    /** Cloud folder ids by path, from the walk and from folders made since; saves a lookup per upload. */
    private val knownFolders = HashMap<String, String>()

    /** Remote paths this run moved to the cloud trash, so a folder emptied by them counts as empty. */
    private val trashedRemote = HashSet<String>()

    private val tmpDir = files.tmpDir

    /** Paths a priority sync already settled; the full pass leaves them, since its listing may predate that. */
    private val handled = HashSet<String>()

    /** Every local file's document uri by relative path, kept current through the run (for settings sync's recents). */
    val localUris = HashMap<String, String>()

    /** The conflict copies this run kept, by copy path, written to [SyncConflict.RECORDS_PATH] once the files are done. */
    private val records = LinkedHashMap<String, SyncConflict.Record>()

    fun sync(state: SyncState): Summary {
        val summary = Summary()
        tmpDir.listFiles()?.forEach { it.delete() } // left behind if a run was killed mid-transfer
        syncPriority(state, summary)
        var phase = System.currentTimeMillis()
        val localTree = files.listTree()
        val local = localTree.files.associateByTo(HashMap()) { it.relativePath }
        localTree.files.associateTo(localUris) { it.relativePath to it.documentUri }
        log("Listed ${local.size} files here in ${secondsSince(phase)}")
        phase = System.currentTimeMillis()
        val remoteTree = RemoteTree()
        walkRemote(remoteRootId, "", remoteTree, HashSet())
        knownFolders.putAll(remoteTree.folders)
        val remote = HashMap(matchCase(remoteTree.files, local.keys))
        log("Listed ${remote.size} files in ${remoteTree.folders.size + 1} cloud folders in ${secondsSince(phase)}")
        phase = System.currentTimeMillis()

        // One empty side while the baseline is not means a transient failure (lost permission, unmounted, offline).
        // Deleting then would wipe everything, so deletes are skipped for this run.
        val hadBaseline = state.filePaths().any { LocalNoteStore.syncsFile(it) }
        val suppressDeletes = hadBaseline && (local.isEmpty() || remote.isEmpty())

        pairFormats(local, remote, state)
        val allPaths = LinkedHashSet<String>().apply { addAll(local.keys); addAll(remote.keys); addAll(state.filePaths()) }
        // Counted like the sidebar's file count: hidden paths (settings, sidecars, Trash) are synced but not shown.
        val total = allPaths.count { !LocalNoteStore.isHiddenPath(it) }
        var done = 0
        for (path in allPaths) {
            syncPriority(state, summary) // a note closed while this runs goes next, not after the whole pass
            if (path !in handled) try {
                reconcile(path, local[path], remote[path], state, summary, suppressDeletes)
                if (path in oldNamed) renameRemote(path, local.getValue(path), remote.getValue(path), state, summary)
            } catch (e: Exception) {
                summary.errors.add("$path: ${e.message}")
                log("Error $path: ${e.message}")
            }
            if (!LocalNoteStore.isHiddenPath(path)) onProgress(++done, total)
        }
        for ((old, rem) in returned) try {
            settleReturned(old, rem, local.getValue(DocumentKind.converted(old)!!), summary)
        } catch (e: Exception) {
            summary.errors.add("$old: ${e.message}")
            log("Error $old: ${e.message}")
        }
        log("Compared and transferred files in ${secondsSince(phase)}")
        saveRecords()
        phase = System.currentTimeMillis()
        reconcileFolders(localTree.folders, remoteTree, state, summary, suppressDeletes)
        log("Matched folders in ${secondsSince(phase)}")
        return summary
    }

    /** Syncs each just-closed note waiting, from a fresh look at it here and at its one cloud folder. */
    private fun syncPriority(state: SyncState, summary: Summary) {
        while (true) {
            val path = takePriority()?.let(LocalNoteStore::nfc) ?: return
            val started = System.currentTimeMillis()
            try {
                val loc = files.entryAt(path) ?: continue
                val name = path.substringAfterLast('/')
                val beside = storage.list(remoteParent(path)).files
                val rem = beside.firstOrNull { LocalNoteStore.nfc(it.name) == name }
                // Converted on one side only: the full pass pairs the two names, which one file's view cannot.
                val twin = DocumentKind.converted(path) ?: DocumentKind.beforeConversion(path)
                if (twin != null && (state.get(twin) != null || beside.any { LocalNoteStore.nfc(it.name) == twin.substringAfterLast('/') })) continue
                // Deletes are never applied from a single folder's view; the full pass judges those.
                reconcile(path, loc, rem, state, summary, suppressDeletes = true)
                handled.add(path)
                localUris[path] = loc.documentUri
                log("Synced $path first in ${secondsSince(started)}")
                checkpoint()
            } catch (e: Exception) {
                summary.errors.add("$path: ${e.message}")
                log("Error $path: ${e.message}")
            }
        }
    }

    /** Converted notes whose cloud file still has the old name, by the new path. */
    private val oldNamed = HashSet<String>()

    /** Cloud files that came back under a converted note's old name, by that old path. */
    private val returned = LinkedHashMap<String, CloudStorage.RemoteFile>()

    /**
     * Makes a note converted from .xnote or .xcanvas on one side only show up under one path, its new
     * one, so it is compared as the same note rather than deleted under the old name. The baseline
     * moves along only when both sides hold the note: with the cloud side missing it would read as a
     * deletion there.
     */
    private fun pairFormats(local: MutableMap<String, LocalNoteStore.LocalEntry>, remote: MutableMap<String, CloudStorage.RemoteFile>, state: SyncState) {
        val moved = ArrayList<FormatConverter.Moved>()
        for (old in (local.keys + remote.keys + state.filePaths()).filter { DocumentKind.isLegacy(it) && !LocalNoteStore.isTrashPath(it) }) {
            val new = DocumentKind.converted(old) ?: continue
            val was = state.get(old)
            // Both synced before, or both here: two notes that only share a name.
            if (was != null && state.get(new) != null || local[old] != null && local[new] != null) continue
            val here = local[old]
            val oldRemote = remote[old]
            when {
                here == null && local[new] != null && remote[new] == null && oldRemote != null -> {
                    remote.remove(old)
                    remote[new] = oldRemote
                    oldNamed.add(new)
                    state.move(old, new)
                }
                here == null && local[new] != null && remote[new] != null -> {
                    val known = was ?: state.get(new) ?: continue
                    if (oldRemote != null) {
                        remote.remove(old)
                        // The version already known here: only its removal was cut short, or another device converted it first.
                        if (!remoteChanged(oldRemote, known)) {
                            if (up) runCatching { storage.trashFile(oldRemote.id) }.onSuccess { trashedRemote.add(old) }
                        } else returned[old] = oldRemote
                    }
                    state.move(old, new)
                }
                here != null && down && remote[new] != null && oldRemote == null -> {
                    val name = new.substringAfterLast('/')
                    val uri = if (files.isOpen(here.documentUri)) null else files.rename(here.documentUri, name)
                    if (uri == null) {
                        log("Skipped $old: converted on another device, but open or not renamable here")
                        handled.add(old)
                        handled.add(new)
                        continue
                    }
                    moved.add(FormatConverter.Moved(here.documentUri, uri, old.substringAfterLast('/'), name))
                    val modified = files.modifiedOf(uri)
                    local.remove(old)
                    local[new] = LocalNoteStore.LocalEntry(new, uri, here.size, modified)
                    localUris.remove(old)
                    localUris[new] = uri
                    state.move(old, new)
                    // The rename may have touched the file's time, which is no edit.
                    if (was != null && was.localModified == here.modified) state.put(new, was.copy(localModified = modified))
                    log("Renamed $old to $name, as on another device")
                }
            }
        }
        if (moved.isNotEmpty()) onConverted(moved)
    }

    /** Puts the note at [path] up under its new name, then trashes the cloud's old one, once both sides hold the same version. */
    private fun renameRemote(path: String, loc: LocalNoteStore.LocalEntry, old: CloudStorage.RemoteFile, state: SyncState, summary: Summary) {
        val st = state.get(path)
        // Sent already with the note's own changes, or a newer version just came down: the next run does it then.
        if (!up || st == null || st.remoteUuid != old.id || st.localModified != loc.modified) return
        doUpload(path, loc, old, state, summary)
    }

    /** An app too old for the new formats sent [old] again: dropped when it says nothing new, else kept as a conflict copy. */
    private fun settleReturned(old: String, rem: CloudStorage.RemoteFile, loc: LocalNoteStore.LocalEntry, summary: Summary) = Temps(tmpDir).use { t ->
        if (!up || !down) return@use
        val path = loc.relativePath
        val theirs = t.file().also { storage.download(rem, it) }
        val ours = t.file()
        if (!files.copyTo(loc.documentUri, ours)) return@use
        fun fingerprint(f: File) = if (isNote(path)) runCatching { SpknBundle.fingerprintsOf(f) }.getOrNull()?.let { it.pages to it.doc } else null
        if (!sameContent(ours, theirs) && fingerprint(theirs).let { it == null || it != fingerprint(ours) }) {
            val copyPath = SyncConflict.copyPath(path) { it in records || files.entryAt(it) != null }
            files.writeNote(copyPath, theirs)
            records[copyPath] = SyncConflict.Record(path, System.currentTimeMillis(), files.deviceName, Reason.OLD_APP)
            note(summary, path, "was also changed on a device with an older version of the app; that version is saved as \"${copyPath.substringAfterLast('/')}\"")
        }
        storage.trashFile(rem.id)
        trashedRemote.add(old)
    }

    private fun secondsSince(ms: Long) = "%.1f s".format(java.util.Locale.US, (System.currentTimeMillis() - ms) / 1000.0)

    /** Mirrors folders both ways, deepest first. A deleted folder goes on the other side only when it is empty there. */
    private fun reconcileFolders(localFolders: Set<String>, remote: RemoteTree, state: SyncState, summary: Summary, suppressDeletes: Boolean) {
        val local = localFolders.associateBy { it.lowercase() }
        val remoteByKey = remote.folders.keys.associateBy { it.lowercase() }
        val baseline = state.folderPaths()
        val trashedFolders = HashSet<String>()
        fun under(path: String, key: String) = path.lowercase().let { it == key || it.startsWith("$key/") }
        val keys = (local.keys + remoteByKey.keys + baseline).sortedByDescending { it.count { c -> c == '/' } }
        for (key in keys) {
            val loc = local[key]
            val rem = remoteByKey[key]
            try {
                when {
                    loc != null && rem != null -> state.putFolder(key, remote.folders.getValue(rem))
                    loc != null -> when {
                        key !in baseline -> if (up) state.putFolder(key, storage.ensureFolderPath(remoteRootId, loc.split("/"))) else summary.skipped++
                        suppressDeletes -> summary.skipped++
                        // Gone remotely: drop it here if emptied, else it still holds something and goes back up.
                        down && files.deleteDirIfEmpty(loc) -> { state.removeFolder(key); summary.deleted++ }
                        up -> state.putFolder(key, storage.ensureFolderPath(remoteRootId, loc.split("/")))
                        else -> summary.skipped++
                    }
                    rem != null -> {
                        val emptied = remote.files.keys.none { under(it, key) && it !in trashedRemote } &&
                            remote.foreign.none { under(it, key) } &&
                            remote.folders.keys.none { under(it, key) && it.lowercase() != key && it.lowercase() !in trashedFolders }
                        when {
                            key !in baseline -> if (down && files.ensureDir(rem)) state.putFolder(key, remote.folders.getValue(rem)) else summary.skipped++
                            suppressDeletes -> summary.skipped++
                            // Deleted here: trash it remotely only when nothing of it is left there.
                            up && emptied -> { storage.trashFolder(remote.folders.getValue(rem)); trashedFolders.add(key); state.removeFolder(key); summary.deleted++ }
                            down && files.ensureDir(rem) -> state.putFolder(key, remote.folders.getValue(rem))
                            else -> summary.skipped++
                        }
                    }
                    else -> state.removeFolder(key)
                }
            } catch (e: Exception) {
                summary.errors.add("${loc ?: rem ?: key}/: ${e.message}")
                log("Error ${loc ?: rem ?: key}/: ${e.message}")
            }
        }
    }

    private fun reconcile(
        path: String, loc: LocalNoteStore.LocalEntry?, rem: CloudStorage.RemoteFile?,
        state: SyncState, summary: Summary, suppressDeletes: Boolean,
    ) {
        // Only baselines can bring other paths here, such as the .xnote-config settings one, which SettingsSync owns.
        if (!LocalNoteStore.syncsFile(path)) return
        if (loc == null || DocumentKind.ofName(path) != DocumentKind.PDF) return reconcileFile(path, loc, rem, state, summary, suppressDeletes)
        // A PDF's pages are drawn again after its note closes: synced once that lands, and never while the export copies over it.
        if (files.withPdf(loc.documentUri) { reconcileFile(path, loc, rem, state, summary, suppressDeletes) }) return
        log("Skipped $path: its pages are still being drawn")
        summary.skipped++
    }

    private fun reconcileFile(
        path: String, loc: LocalNoteStore.LocalEntry?, rem: CloudStorage.RemoteFile?,
        state: SyncState, summary: Summary, suppressDeletes: Boolean,
    ) {
        val st = state.get(path)
        // An open note is never rewritten or deleted under its editor; it is picked up once it closes.
        val writesHere = loc != null && if (rem == null) st != null && loc.modified == st.localModified
            else st == null || remoteChanged(rem, st)
        if (writesHere && files.isOpen(loc!!.documentUri)) {
            log("Skipped $path: open in the editor")
            summary.skipped++
            return
        }
        when (decide(loc, rem, st, isNote(path), suppressDeletes, up, down)) {
            Action.COMPARE -> {
                val identical = matchesRemote(path, loc!!, rem!!, state) ?: return
                if (identical) summary.skipped++ else resolveConflict(path, loc, rem, state, summary)
            }
            Action.UPLOAD -> doUpload(path, loc!!, rem, state, summary)
            Action.UPLOAD_KEPT_EDIT -> {
                doUpload(path, loc!!, null, state, summary)
                if (!LocalNoteStore.isTrashPath(path)) note(summary, path, "was deleted on another device, but you had edited it, so your copy was kept")
            }
            Action.DOWNLOAD -> doDownload(path, loc, rem!!, state, summary)
            Action.DOWNLOAD_KEPT_EDIT -> {
                doDownload(path, null, rem!!, state, summary)
                if (!LocalNoteStore.isTrashPath(path)) note(summary, path, "you deleted it, but it was changed on another device, so it came back")
            }
            Action.BACKFILL -> backfillFingerprints(path, loc!!, st!!, state)
            Action.DELETE_LOCAL ->
                if (files.delete(path)) { state.remove(path); localUris.remove(path); summary.deleted++; log("Deleted here $path") } else summary.skipped++
            Action.TRASH_REMOTE -> {
                // Not caught: a failed trash (connection lost) keeps the baseline, so the next run trashes it again instead of downloading it back.
                storage.trashFile(rem!!.id)
                trashedRemote.add(path)
                state.remove(path)
                summary.deleted++
                log("Deleted in cloud $path")
            }
            Action.FORGET -> state.remove(path)
            Action.SKIP -> summary.skipped++
            Action.NONE -> Unit
        }
    }

    /** Whether the local file already has the remote bytes, setting the baseline if so. Null if unreadable. Compares bytes when there is no remote hash. */
    private fun matchesRemote(path: String, loc: LocalNoteStore.LocalEntry, rem: CloudStorage.RemoteFile, state: SyncState): Boolean? = Temps(tmpDir).use { t ->
        val file = t.file()
        if (!files.copyTo(loc.documentUri, file)) return null
        val same = if (rem.hash != null) rem.hash == storage.hash(file)
            else t.file().also { storage.download(rem, it) }.let { sameContent(file, it) }
        if (same) state.put(path, withFingerprints(path, file, SyncState.Entry(rem.id, rem.lastModified, loc.modified, loc.size)))
        same
    }

    /** Resolve a two-sided change toward the allowed direction; keep the lossless copy only when both are on. */
    private fun resolveConflict(path: String, loc: LocalNoteStore.LocalEntry, rem: CloudStorage.RemoteFile, state: SyncState, summary: Summary) {
        when {
            // Sidecar colours and pins are small JSON files: both versions are merged, no conflict copy.
            up && down && !LocalNoteStore.isSynced(path.substringAfterLast('/')) -> doSidecarMerge(path, loc, rem, state, summary)
            up && down -> doConflict(path, loc, rem, state, summary)
            up -> doUpload(path, loc, rem, state, summary)
            down -> doDownload(path, loc, rem, state, summary)
            else -> summary.skipped++
        }
    }

    private fun note(summary: Summary, path: String, message: String) {
        summary.conflicts++
        summary.conflictNotes.add(ConflictNote(path, message))
        log("Conflict $path: $message")
    }

    private fun doUpload(path: String, loc: LocalNoteStore.LocalEntry, old: CloudStorage.RemoteFile?, state: SyncState, summary: Summary) = Temps(tmpDir).use { t ->
        val file = localCopy(loc, t)
        val name = path.substringAfterLast('/')
        // A converted note goes up under a name of its own, which another device may have taken since the listing.
        val fresh = old == null || DocumentKind.converted(LocalNoteStore.nfc(old.name)) == name
        val sent = storage.upload(remoteParent(path), name, file, loc.modified, replacing = old, onlyIfNew = fresh)
        old?.let { runCatching { storage.trashFile(it.id) } }
        state.put(path, withFingerprints(path, file, SyncState.Entry(sent.id, sent.lastModified, loc.modified, loc.size)))
        summary.uploaded++
        log("Uploaded $path")
    }

    private fun doDownload(path: String, loc: LocalNoteStore.LocalEntry?, rem: CloudStorage.RemoteFile, state: SyncState, summary: Summary) = Temps(tmpDir).use { t ->
        val file = t.file()
        storage.download(rem, file)
        if (loc != null && !stillAsListed(path, loc, summary)) return@use
        val uri = files.writeNote(path, file)
        localUris[path] = uri
        val localMod = files.modifiedOf(uri)
        state.put(path, withFingerprints(path, file, SyncState.Entry(rem.id, rem.lastModified, localMod, file.length())))
        summary.downloaded++
        log("Downloaded $path")
    }

    private fun doConflict(path: String, loc: LocalNoteStore.LocalEntry, rem: CloudStorage.RemoteFile, state: SyncState, summary: Summary) = Temps(tmpDir).use { t ->
        val remoteFile = t.file()
        storage.download(rem, remoteFile)
        val copyPath = SyncConflict.copyPath(path) { it in records || files.entryAt(it) != null }
        val copyName = copyPath.substringAfterLast('/')
        val name = path.substringAfterLast('/')
        val localFile = localCopy(loc, t)
        val mergedFile = t.file()
        val base = state.get(path)
        val outcome = when {
            base == null -> SpknBundle.Refused(Reason.BOTH_NEW)
            !isNote(path) -> SpknBundle.Refused(Reason.NOT_A_NOTE)
            base.pages == null || base.doc == null -> SpknBundle.Refused(Reason.NO_BASELINE)
            files.isOpen(loc.documentUri) -> SpknBundle.Refused(Reason.OPEN)
            else -> runCatching { SpknBundle.merge(base.pages, base.doc, localFile, remoteFile, mergedFile) }
                .getOrElse { SpknBundle.Refused(Reason.UNREADABLE) }
        }
        // Checked again right before writing: an edit saved since the listing, or a note opened meanwhile, must not be overwritten.
        val refused = when {
            outcome is SpknBundle.Refused -> outcome.reason
            files.isOpen(loc.documentUri) -> Reason.OPEN
            files.modifiedOf(loc.documentUri) != loc.modified -> Reason.SAVED_DURING
            else -> null
        }
        if (refused != null) {
            files.writeNote(copyPath, remoteFile)
            val sent = storage.upload(remoteParent(path), name, localFile, loc.modified, replacing = rem)
            runCatching { storage.trashFile(rem.id) }
            state.put(path, withFingerprints(path, localFile, SyncState.Entry(sent.id, sent.lastModified, loc.modified, loc.size)))
            records[copyPath] = SyncConflict.Record(path, System.currentTimeMillis(), files.deviceName, refused)
            val what = when (refused) {
                Reason.BOTH_NEW -> "was also created on another device, with different content"
                Reason.NOT_A_NOTE -> "was also changed on another device"
                else -> "was also changed on another device and could not be merged because ${refused.why.format("this device")}"
            }
            note(summary, path, "$what; that version is saved as \"$copyName\"")
            return@use
        }
        val merged = outcome as SpknBundle.Merged
        val clashed = merged.clashedPages
        // The other version is kept here before the remote one is trashed; a failed upload after it only leaves a spare copy.
        if (clashed.isNotEmpty()) files.writeNote(copyPath, remoteFile)
        // Uploaded before the note is written here, so a failed upload leaves it as it was and the next run starts over.
        val sent = storage.upload(remoteParent(path), name, mergedFile, System.currentTimeMillis(), replacing = rem)
        runCatching { storage.trashFile(rem.id) }
        // The baseline stays as it was, so the next run merges the merged version with the newer edit here.
        if (!stillAsListed(path, loc, summary)) return@use
        val uri = files.writeNote(path, mergedFile)
        localUris[path] = uri
        val localMod = files.modifiedOf(uri)
        val f = merged.fingerprints
        state.put(path, SyncState.Entry(sent.id, sent.lastModified, localMod, mergedFile.length(), f.pages, f.doc))
        if (clashed.isEmpty()) {
            summary.uploaded++
            summary.downloaded++
            log("Merged $path: changed here and on another device, on different pages")
            return@use
        }
        records[copyPath] = SyncConflict.Record(path, System.currentTimeMillis(), files.deviceName, Reason.SAME_PAGES, clashed)
        val pages = if (clashed.size == 1) "page ${clashed[0]}" else "pages ${clashed.joinToString(", ")}"
        note(summary, path, "was also changed on another device, on $pages too; the rest was merged and the other version of $pages is in \"$copyName\"")
    }

    /** Adds this run's conflict records to the sidecar file, read as it is now, so the next run sends them up. */
    private fun saveRecords() {
        if (records.isEmpty()) return
        try {
            Temps(tmpDir).use { t ->
                val existing = localUris[SyncConflict.RECORDS_PATH]?.let { uri ->
                    t.file().takeIf { files.copyTo(uri, it) }?.readText()
                }
                val out = t.file().apply { writeText(SyncConflict.withRecords(existing, records)) }
                val uri = files.writeNote(SyncConflict.RECORDS_PATH, out)
                localUris[SyncConflict.RECORDS_PATH] = uri
            }
        } catch (e: Exception) {
            log("Error ${SyncConflict.RECORDS_PATH}: ${e.message}")
        }
        records.clear()
    }

    private fun doSidecarMerge(path: String, loc: LocalNoteStore.LocalEntry, rem: CloudStorage.RemoteFile, state: SyncState, summary: Summary) = Temps(tmpDir).use { t ->
        val remoteFile = t.file().also { storage.download(rem, it) }
        val localFile = localCopy(loc, t)
        val merged = t.file().apply { writeText(SidecarMerge.merge(localFile.readText(), remoteFile.readText())) }
        // Uploaded first, as with a merged note, so a failed upload leaves this device as it was.
        val sent = storage.upload(remoteParent(path), path.substringAfterLast('/'), merged, System.currentTimeMillis(), replacing = rem)
        runCatching { storage.trashFile(rem.id) }
        if (!stillAsListed(path, loc, summary)) return@use
        val uri = files.writeNote(path, merged)
        state.put(path, SyncState.Entry(sent.id, sent.lastModified, files.modifiedOf(uri), merged.length()))
        summary.uploaded++
        summary.downloaded++
        log("Merged $path")
    }

    /** Sync works on a private copy of the local file, so a save landing meanwhile cannot change what is sent. */
    private fun localCopy(loc: LocalNoteStore.LocalEntry, t: Temps): File =
        t.file().also { if (!files.copyTo(loc.documentUri, it)) throw IllegalStateException("cannot read local file") }

    private fun sameContent(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false
        a.inputStream().buffered().use { x -> b.inputStream().buffered().use { y ->
            while (true) { val c = x.read(); if (c != y.read()) return false; if (c < 0) return true }
        } }
    }

    /** Temp files under [dir] that are all deleted on close. */
    private class Temps(private val dir: File) : java.io.Closeable {
        private val files = ArrayList<File>()
        fun file(): File = File.createTempFile("sync", ".tmp", dir).also { files.add(it) }
        override fun close() = files.forEach { it.delete() }
    }

    private fun isNote(path: String) = DocumentKind.NOTE.suffixOf(path) != null

    /** Remembers a note's page fingerprints with its baseline, so the next conflict on it can be merged. */
    private fun withFingerprints(path: String, file: File, entry: SyncState.Entry): SyncState.Entry {
        if (!isNote(path)) return entry
        val f = runCatching { SpknBundle.fingerprintsOf(file) }.getOrNull() ?: return entry
        return entry.copy(pages = f.pages, doc = f.doc)
    }

    private fun backfillFingerprints(path: String, loc: LocalNoteStore.LocalEntry, st: SyncState.Entry, state: SyncState) {
        val f = files.fingerprintsOf(loc.documentUri) ?: return
        state.put(path, st.copy(pages = f.pages, doc = f.doc))
    }

    private fun remoteParent(path: String): String {
        val folders = path.split("/").dropLast(1)
        if (folders.isEmpty()) return remoteRootId
        val parent = folders.joinToString("/")
        return knownFolders[parent] ?: storage.ensureFolderPath(remoteRootId, folders).also { knownFolders[parent] = it }
    }

    /** Right before a local file is replaced: false (and skipped) when it was opened or saved since the listing. */
    private fun stillAsListed(path: String, loc: LocalNoteStore.LocalEntry, summary: Summary): Boolean {
        if (!files.isOpen(loc.documentUri) && files.modifiedOf(loc.documentUri) == loc.modified) return true
        log("Skipped $path: opened or saved here during the sync")
        summary.skipped++
        return false
    }

    private fun walkRemote(uuid: String, prefix: String, out: RemoteTree, visited: HashSet<String>) {
        if (!visited.add(uuid)) return
        val content = storage.list(uuid)
        for (file in content.files) {
            val path = join(prefix, LocalNoteStore.nfc(file.name))
            if (!LocalNoteStore.syncsFile(path)) { out.foreign.add(prefix); continue }
            // shortcut: of two cloud copies spelled differently, the NFC one is synced and the other left untouched there.
            if (path !in out.files || file.name == LocalNoteStore.nfc(file.name)) out.files[path] = file
        }
        for (folder in content.folders) {
            val path = join(prefix, LocalNoteStore.nfc(folder.name))
            // Sidecars and their Trash are descended into; other hidden folders (config, templates, .obsidian) are left alone.
            if (!LocalNoteStore.syncsDir(path)) { out.foreign.add(prefix); continue }
            out.folders[path] = folder.id
            walkRemote(folder.id, path, out, visited)
        }
    }

    private fun join(prefix: String, name: String) = if (prefix.isEmpty()) name else "$prefix/$name"

    internal enum class Action { COMPARE, UPLOAD, UPLOAD_KEPT_EDIT, DOWNLOAD, DOWNLOAD_KEPT_EDIT, BACKFILL, DELETE_LOCAL, TRASH_REMOTE, FORGET, SKIP, NONE }

    internal companion object {
        fun remoteChanged(rem: CloudStorage.RemoteFile, st: SyncState.Entry) = rem.lastModified != st.remoteLastModified || rem.id != st.remoteUuid

        /** What to do with one file, from both sides and its baseline. An edit always beats a delete. */
        fun decide(
            loc: LocalNoteStore.LocalEntry?, rem: CloudStorage.RemoteFile?, st: SyncState.Entry?,
            isNote: Boolean, suppressDeletes: Boolean, up: Boolean, down: Boolean,
        ): Action = when {
            loc != null && rem != null -> when {
                st == null -> Action.COMPARE
                else -> {
                    val localChanged = loc.modified != st.localModified
                    val remoteChanged = remoteChanged(rem, st)
                    when {
                        localChanged && !remoteChanged -> if (up) Action.UPLOAD else Action.SKIP
                        remoteChanged && !localChanged -> if (down) Action.DOWNLOAD else Action.SKIP
                        // Both sides holding the same bytes is no conflict, e.g. a run killed after its upload but before its baseline was saved.
                        localChanged && remoteChanged -> Action.COMPARE
                        // A baseline from before fingerprints: the file still is what was synced, so fill them in now.
                        isNote && st.pages == null -> Action.BACKFILL
                        else -> Action.NONE
                    }
                }
            }
            loc != null -> when {
                st == null -> if (up) Action.UPLOAD else Action.SKIP
                loc.modified != st.localModified -> if (up) Action.UPLOAD_KEPT_EDIT else Action.SKIP
                suppressDeletes -> Action.SKIP
                down -> Action.DELETE_LOCAL
                else -> Action.SKIP
            }
            rem != null -> when {
                st == null -> if (down) Action.DOWNLOAD else Action.SKIP
                remoteChanged(rem, st) -> if (down) Action.DOWNLOAD_KEPT_EDIT else Action.SKIP
                suppressDeletes -> Action.SKIP
                up -> Action.TRASH_REMOTE
                else -> Action.SKIP
            }
            else -> Action.FORGET
        }

        /** Remote paths that differ from a local one only in letter case take the local spelling, so a case rename is no delete. */
        fun <T> matchCase(remote: Map<String, T>, local: Set<String>): Map<String, T> {
            val byLower = local.associateBy { it.lowercase() }
            val out = LinkedHashMap<String, T>()
            for ((path, file) in remote) {
                val spelled = if (path in local) path else byLower[path.lowercase()]?.takeIf { it !in remote } ?: path
                out[spelled] = file
            }
            return out
        }
    }
}
