package com.neddy.nnotes.desktop

import java.io.File
import java.nio.file.Files
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred

class SingleInstanceTest {
    @Test
    fun secondStartForwardsItsFilesToTheFirst() = runBlocking {
        val dir = Files.createTempDirectory("instance").toFile()
        val note = File(dir, "a.xnote").apply { writeText("x") }
        val first = SingleInstance(dir)
        assertTrue(first.claim(emptyList()))
        val got = CompletableDeferred<List<File>>()
        val listening = async { first.listen { if (!got.isCompleted) got.complete(it) } }
        // A lock held in this JVM refuses a second tryLock with an exception, which claim reads as taken.
        assertFalse(SingleInstance(dir).claim(listOf(note)))
        assertEquals(listOf(note.absoluteFile), got.await())
        first.release()
        listening.cancel()
    }
}
