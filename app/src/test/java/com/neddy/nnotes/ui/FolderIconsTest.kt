package com.neddy.nnotes.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderIconsTest {
    private fun found(query: String) = FOLDER_ICONS.filter { it.matches(query) }.map { it.id }

    @Test fun everyIconIsStoredUnderItsOwnName() = assertEquals(FOLDER_ICONS.size, FOLDER_ICONS.map { it.id }.toSet().size)

    @Test fun searchFindsNamesAndWords() {
        assertTrue("Calculate" in found("MATH"))
        assertTrue("School" in found(" school "))
        assertEquals(listOf("LocalPizza"), found("pizza food"))
        assertEquals(FOLDER_ICONS.size, found("").size)
        assertEquals(emptyList<String>(), found("zzz"))
    }
}
