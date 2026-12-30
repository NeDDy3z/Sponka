package com.neddy.nnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedContentTest {
    private fun read(text: String, title: String? = null) = SharedContent.ofText(text, title)?.let { it.text to it.link }

    @Test fun aBareAddressTakesItsPagesTitle() {
        assertEquals("Example" to "https://example.com/a", read(" https://example.com/a\n", "Example"))
        assertEquals("https://example.com" to "https://example.com", read("https://example.com", " "))
    }

    @Test fun textKeepsItsWordsAndFindsItsLink() {
        assertEquals("Look: https://example.com now" to "https://example.com", read("Look: https://example.com now", "Title"))
        assertEquals("just words" to null, read("just words", "Title"))
        assertNull(read("  "))
    }
}
