package com.neddy.nnotes.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingHomeTest {

    private val saved = RecordingHome("note|auth|root/a/one.xnote", "content://one", "one")
    private val unsaved = RecordingHome("note-session|PRIMARY", null, "Untitled")

    @Test fun `an unsaved note keeps its recording only until it is left`() {
        assertFalse(unsaved.follow(unsaved).outlivesScreen)
    }

    @Test fun `a note first saved while recording is found by its file`() {
        val home = unsaved.follow(saved)
        assertEquals(saved, home)
        assertTrue(home.outlivesScreen)
    }

    @Test fun `a note deleted while recording keeps the home it had`() {
        val home = saved.follow(unsaved)
        assertEquals(saved, home)
        assertTrue(home.outlivesScreen)
    }

    @Test fun `only the recording's own note takes it back, and only from nobody`() {
        assertTrue(saved.boundTo(listOf(saved.key), null))
        assertFalse(saved.boundTo(listOf("note|auth|root/a/two.xnote"), null))
        assertFalse(saved.boundTo(emptyList(), null))
        assertFalse(saved.boundTo(listOf(saved.key), "the other pane"))
    }

    @Test fun `a renamed note takes its recording along`() {
        val moved = saved.moved("auth|root/a/one.xnote", "auth|root/a/two.xnote", "two") { "content://$it" }
        assertEquals(RecordingHome("note|auth|root/a/two.xnote", "content://auth|root/a/two.xnote", "two"), moved)
    }

    @Test fun `a renamed folder moves the note but not its title`() {
        val moved = saved.moved("auth|root/a", "auth|root/b", "b") { "content://$it" }
        assertEquals(RecordingHome("note|auth|root/b/one.xnote", "content://auth|root/b/one.xnote", "one"), moved)
    }

    @Test fun `another document moving leaves it alone`() {
        assertNull(saved.moved("auth|root/a/one", "auth|root/x", null) { it })
        assertNull(unsaved.moved("auth|root", "auth|other", null) { it })
    }

    @Test fun `a uri that cannot be rebuilt stays as it was`() {
        assertEquals("content://one", saved.moved("auth|root/a", "auth|root/b", null) { null }?.uri)
    }

    @Test fun `old leftovers go, both files together`() {
        val files = mapOf("rec-1.aac" to 10L, "rec-1.json" to 5L)
        assertEquals(setOf("rec-1.aac", "rec-1.json"), RecordingHome.expired(files, emptySet(), 20L).toSet())
    }

    @Test fun `a recording whose sidecar is old but whose sound is new stays whole`() {
        val files = mapOf("rec-1.aac" to 30L, "rec-1.json" to 5L)
        assertTrue(RecordingHome.expired(files, emptySet(), 20L).isEmpty())
    }

    @Test fun `a live recording is never expired`() {
        val files = mapOf("rec-1.aac" to 1L, "rec-1.json" to 1L)
        assertTrue(RecordingHome.expired(files, setOf("rec-1"), 20L).isEmpty())
    }
}
