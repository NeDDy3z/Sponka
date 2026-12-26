package com.neddy.nnotes.sync.verify

import com.neddy.nnotes.sync.CloudStorage
import com.neddy.nnotes.sync.LocalNoteStore
import com.neddy.nnotes.sync.SyncConflict
import com.neddy.nnotes.sync.SyncEngine
import com.neddy.nnotes.sync.SyncEngine.Action
import com.neddy.nnotes.sync.SyncState
import com.neddy.nnotes.sync.filen.FilenCrypto
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

/** Checks written for the sync audit. Some pin down current behaviour that the audit reports as a problem. */
class SyncVerifyTest {
    private data class Rem(override val id: String, override val lastModified: Long, override val size: Long = 1, override val hash: String? = null) : CloudStorage.RemoteFile {
        override val name = "a.xnote"
    }

    private fun loc(path: String, modified: Long, size: Long = 1) = LocalNoteStore.LocalEntry(path, "uri:$path", size, modified)

    private fun decide(l: LocalNoteStore.LocalEntry?, r: CloudStorage.RemoteFile?, st: SyncState.Entry?, suppress: Boolean = false) =
        SyncEngine.decide(l, r, st, isNote = false, suppressDeletes = suppress, up = true, down = true)

    // B1: a change is detected by mtime only; same mtime with another size is not seen.
    @Test fun sizeChangeWithSameMtimeIsMissed() {
        val st = SyncState.Entry("r1", 100, 10, 1)
        assertEquals(Action.NONE, decide(loc("a.xnote", 10, size = 999), Rem("r1", 100), st))
    }

    // Filen upload always makes a new uuid; if trashing the old one fails, both stay listed.
    // When the walk keeps the old one, an unchanged local file gets the old remote content downloaded over it.
    @Test fun leftoverOldRemoteCopyIsDownloadedOverNewerLocal() {
        val afterUpload = SyncState.Entry("new", 200, 20, 1)
        assertEquals(Action.DOWNLOAD, decide(loc("a.xnote", 20), Rem("old", 100), afterUpload))
    }

    // C3/C11: both sides present without base, or both changed, always go through a content compare.
    @Test fun bothSidesGoToCompare() {
        assertEquals(Action.COMPARE, decide(loc("a.xnote", 10), Rem("r", 1), null))
        assertEquals(Action.COMPARE, decide(loc("a.xnote", 11), Rem("r2", 2), SyncState.Entry("r", 1, 10, 1)))
    }

    // C17: plan, apply to fake stores, plan again -> nothing left to do.
    @Test fun secondPlanAfterApplyingIsEmpty() {
        val local = mutableMapOf("up.xnote" to 10L, "both.xnote" to 10L, "edited.xnote" to 11L, "delLocal.xnote" to 10L)
        val remote = mutableMapOf("down.xnote" to Rem("d", 5), "both.xnote" to Rem("b", 5), "edited.xnote" to Rem("e", 5), "delRemote.xnote" to Rem("x", 5))
        val base = mutableMapOf(
            "edited.xnote" to SyncState.Entry("e", 5, 10, 1),
            "delLocal.xnote" to SyncState.Entry("gone", 5, 10, 1),
            "delRemote.xnote" to SyncState.Entry("x", 5, 10, 1),
            "forgotten.xnote" to SyncState.Entry("f", 5, 10, 1),
        )
        var uuid = 0
        fun plan(): Map<String, Action> = (local.keys + remote.keys + base.keys).associateWith { p ->
            decide(local[p]?.let { loc(p, it) }, remote[p], base[p])
        }.filterValues { it != Action.NONE }

        for ((p, a) in plan()) when (a) {
            Action.UPLOAD, Action.UPLOAD_KEPT_EDIT -> {
                val r = Rem("u${uuid++}", local.getValue(p)); remote[p] = r; base[p] = SyncState.Entry(r.id, r.lastModified, local.getValue(p), 1)
            }
            Action.DOWNLOAD, Action.DOWNLOAD_KEPT_EDIT -> { local[p] = 50; base[p] = SyncState.Entry(remote.getValue(p).id, remote.getValue(p).lastModified, 50, 1) }
            Action.COMPARE -> base[p] = SyncState.Entry(remote.getValue(p).id, remote.getValue(p).lastModified, local.getValue(p), 1) // same bytes
            Action.DELETE_LOCAL -> { local.remove(p); base.remove(p) }
            Action.TRASH_REMOTE -> { remote.remove(p); base.remove(p) }
            Action.FORGET -> base.remove(p)
            else -> error("unexpected $a for $p")
        }
        assertEquals(emptyMap<String, Action>(), plan())
        assertEquals(setOf("up.xnote", "both.xnote", "edited.xnote", "down.xnote"), local.keys)
        assertEquals(local.keys, remote.keys)
    }

    // D2: an empty listing with a base suppresses deletes.
    @Test fun suppressedDeletesNeverDelete() {
        val st = SyncState.Entry("r", 1, 10, 1)
        assertEquals(Action.SKIP, decide(loc("a.xnote", 10), null, st, suppress = true))
        assertEquals(Action.SKIP, decide(null, Rem("r", 1), st, suppress = true))
    }

    // D8: when both the minute and the second name are taken, the second name is returned anyway.
    @Test fun conflictNameCanCollideWithinOneSecond() {
        val now = Date(1_764_680_000_000)
        val first = SyncConflict.copyPath("n/a.xnote", now)
        val second = SyncConflict.copyPath("n/a.xnote", now) { true }
        assertTrue(first.endsWith(").xnote") && SyncConflict.isCopy(first))
        assertTrue(SyncConflict.isCopy(second))
        assertEquals(second, SyncConflict.copyPath("n/a.xnote", now) { it == first || it == second })
    }

    // J1: the copy name maps back to the original by stripping the tag.
    @Test fun conflictNameParsesBack() {
        val copy = SyncConflict.copyPath("n/my.note.xnote", Date(0))
        assertEquals("n/my.note.xnote", copy.replace(Regex(""" \(Sync Conflict [^)]*\)"""), ""))
        val noExt = SyncConflict.copyPath("n/README", Date(0))
        assertEquals("n/README", noExt.replace(Regex(""" \(Sync Conflict [^)]*\)"""), ""))
    }

    // E7: NFD and NFC spellings become one key.
    @Test fun nfdAndNfcAreOneKey() = assertEquals(LocalNoteStore.nfc("Café.xnote"), LocalNoteStore.nfc("Café.xnote"))

    // F10/F8: empty and binary chunks round trip; a flipped byte is refused by GCM.
    @Test fun filenChunksEmptyBinaryAndTampered() {
        val key = FilenCrypto.generateFileKey()
        assertArrayEquals(ByteArray(0), FilenCrypto.decryptChunk(FilenCrypto.encryptChunk(ByteArray(0), key), key))
        val bin = ByteArray(1024 * 1024) { (it * 31 + 7).toByte() }
        val enc = FilenCrypto.encryptChunk(bin, key)
        assertArrayEquals(bin, FilenCrypto.decryptChunk(enc, key))
        enc[enc.size / 2] = (enc[enc.size / 2].toInt() xor 1).toByte()
        assertTrue(runCatching { FilenCrypto.decryptChunk(enc, key) }.isFailure)
    }

    // F8: the whole-file hash Filen stores equals the hash of the content, however it is chunked.
    @Test fun filenFileHashMatchesContent() {
        val f = java.io.File.createTempFile("hash", ".bin").apply { deleteOnExit() }
        val bytes = ByteArray(2 * 1024 * 1024 + 5) { it.toByte() }
        f.writeBytes(bytes)
        assertEquals(FilenCrypto.sha512Hex(bytes), FilenCrypto.sha512Hex(f))
    }

    // B9: base size, same JSON shape as SyncState.save, with note fingerprints of 10 pages.
    @Test fun baseSizeAt10kAnd100k() {
        for (n in listOf(10_000, 100_000)) {
            val root = JSONObject()
            repeat(n) { i ->
                root.put("folder${i % 100}/note number $i.xnote", JSONObject()
                    .put("remoteUuid", java.util.UUID.randomUUID().toString()).put("remoteLastModified", 1_764_680_000_000L + i)
                    .put("localModified", 1_764_680_000_000L + i).put("size", 123_456L)
                    .put("pages", JSONArray(List(10) { "%016x".format(it.toLong() * 7919 + i) })).put("doc", "%016x".format(i.toLong())))
            }
            val t = System.nanoTime()
            val s = root.toString()
            println("BASE n=$n bytes=${s.length} serializeMs=${(System.nanoTime() - t) / 1_000_000}")
        }
    }
}
