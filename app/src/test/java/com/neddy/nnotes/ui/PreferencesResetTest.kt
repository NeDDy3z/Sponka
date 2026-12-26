package com.neddy.nnotes.ui

import com.neddy.nnotes.settings.Preferences
import org.junit.Assert.assertEquals
import org.junit.Test

class PreferencesResetTest {
    private val pages = listOf(
        GENERAL_RESETS, appearanceResets(code = true), INPUT_RESETS, toolbarResets(null), OCR_RESETS,
        NEW_NOTE_RESETS, HOME_RESETS, EXPORT_IMPORT_RESETS, PERFORMANCE_RESETS, SYNC_RESETS,
    )

    @Test fun resettingDefaultsChangesNothing() =
        assertEquals(Preferences(), pages.flatten().fold(Preferences()) { p, s -> s.prefs(p) })

    @Test fun aSectionLeavesTheOthersAlone() {
        val changed = Preferences(oneFingerDrag = "lasso", twoFingerTap = "undo", penButtonTool = "pan")
        assertEquals(changed.copy(oneFingerDrag = "pan"), INPUT_RESETS.first().prefs(changed))
    }

    @Test fun everythingResetKeepsTheAccountAndTheUsersOwnData() {
        val own = Preferences(cloudService = "dropbox", hiddenItems = setOf("a"), readerPositions = mapOf("b" to 0.5f))
        val changed = own.copy(uiAppearance = "oled", syncDirection = "up", sidebarHome = false, trashDays = 7, pageTrashDays = 7, cacheMemoryMb = 512, newNoteTool = "pen")
        assertEquals(own, pages.flatten().fold(changed) { p, s -> s.prefs(p) })
    }
}
