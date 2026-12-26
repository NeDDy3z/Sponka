package com.neddy.nnotes.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RecordingScreensTest {

    private class FakeOwner(var home: RecordingHome)

    private fun note(name: String) = RecordingHome("note|$name", "content://$name", name)
    private val file = File("rec-1.aac")
    private val screens = RecordingScreens<FakeOwner> { it.home }

    private fun FakeOwner.open(name: String) {
        screens.left(this)
        home = note(name)
        screens.opened(this, listOf(home.key), shown = true)
    }

    @Test fun `leaving a note, coming back and leaving a clip there places it once`() {
        val pane = FakeOwner(note("a"))
        pane.open("a")
        pane.open("b")
        assertNull(screens.showing("note|a"))
        pane.open("a")
        assertSame(pane, screens.showing("note|a"))
        assertEquals(listOf("note|a"), screens.takeKeys(pane))
        assertNull(screens.takeKeys(pane))
        screens.read(file, pane)
        assertTrue(screens.doneReading(file, pane))
        assertFalse(screens.doneReading(file, pane))
    }

    @Test fun `a note left while its clip is read does not get it, nor does the next one`() {
        val pane = FakeOwner(note("a"))
        pane.open("a")
        screens.read(file, pane)
        pane.open("b")
        assertFalse(screens.doneReading(file, pane))
    }

    @Test fun `a note opened again while its clip is read gets it once`() {
        val pane = FakeOwner(note("a"))
        pane.open("a")
        screens.read(file, pane)
        pane.open("b")
        pane.open("a")
        screens.read(file, pane)
        assertEquals(listOf(true, false), List(2) { screens.doneReading(file, pane) })
    }

    @Test fun `leaving before the clips are looked for forgets the old note's names`() {
        val pane = FakeOwner(note("a"))
        pane.open("a")
        pane.open("b")
        assertEquals(listOf("note|b"), screens.takeKeys(pane))
    }

    @Test fun `with a note in both panes, closing one leaves the other`() {
        val first = FakeOwner(note("a"))
        val second = FakeOwner(note("a"))
        first.open("a")
        second.open("a")
        screens.read(file, second)
        screens.left(first)
        assertSame(second, screens.showing("note|a"))
        assertTrue(screens.doneReading(file, second))
        screens.left(second)
        assertNull(screens.showing("note|a"))
    }

    @Test fun `a note read but not on screen is not shown`() {
        val pane = FakeOwner(note("a"))
        screens.opened(pane, listOf("note|a"), shown = false)
        assertNull(screens.showing("note|a"))
        assertEquals(listOf("note|a"), screens.takeKeys(pane))
    }
}
