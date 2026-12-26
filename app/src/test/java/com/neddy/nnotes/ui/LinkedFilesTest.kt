package com.neddy.nnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkedFilesTest {

    private fun file(name: String, id: String) = BrowseEntry(name, id, isDir = false)
    private fun dir(id: String) = BrowseEntry(id, id, isDir = true)

    @Test
    fun findsTheNearestFileAndReadsOnlyTheFoldersItNeeds() {
        val tree = mapOf(
            "root" to listOf(dir("a"), dir("b")),
            "a" to listOf(dir("a/deep"), file("Pic.png", "a/Pic.png")),
            "b" to listOf(file("other.png", "b/other.png")),
            "a/deep" to listOf(file("pic.png", "a/deep/pic.png"), dir("root")),
        )
        val read = ArrayList<String>()
        val files = LinkedFiles("root", { read.add(it); tree[it].orEmpty() }, { it.documentUri })
        assertEquals("a/Pic.png", files.find("pic.png")?.documentUri)
        // The top folder and the first at the next level held it: the rest stay unread.
        assertEquals(listOf("root", "a"), read)
        assertEquals("b/other.png", files.find("OTHER.png")?.documentUri)
        // A missing name walks the rest once, a folder link back to the top included, and stops.
        assertNull(files.find("none.png"))
        assertEquals(listOf("root", "a", "b", "a/deep"), read)
    }
}
