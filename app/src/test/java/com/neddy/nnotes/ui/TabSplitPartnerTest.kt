package com.neddy.nnotes.ui

import com.neddy.nnotes.settings.OpenTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which tab the shown one opens beside from its menu. */
class TabSplitPartnerTest {

    private fun tab(id: String, pair: String? = null) = OpenTab(uri = id, name = "$id.xnote", pair = pair)

    private val tabs = listOf(tab("a"), tab("b"), tab("c"), tab("d"))

    @Test
    fun takesTheTabShownLast() {
        assertEquals("a", splitPartner(tabs, active = 2, onScreen = setOf(2), history = listOf("d", "a", "c"))?.uri)
    }

    @Test
    fun skipsTabsOnScreenOrInASplit() {
        val paired = listOf(tab("a", pair = "b"), tab("b"), tab("c"), tab("d"))
        assertEquals("d", splitPartner(paired, active = 2, onScreen = setOf(2), history = listOf("d", "a", "b", "c"))?.uri)
    }

    @Test
    fun withoutHistoryTakesTheNextTabAndWraps() {
        assertEquals("c", splitPartner(tabs, active = 1, onScreen = setOf(1), history = emptyList())?.uri)
        assertEquals("a", splitPartner(tabs, active = 3, onScreen = setOf(3), history = emptyList())?.uri)
    }

    @Test
    fun noneWhenNoOtherTabIsFree() {
        assertNull(splitPartner(listOf(tab("a"), tab("b")), active = 0, onScreen = setOf(0, 1), history = listOf("b")))
    }
}
