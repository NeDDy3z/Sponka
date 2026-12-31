package com.neddy.nnotes.platform

import com.neddy.nnotes.settings.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatConverterTest {
    @Test fun aTakenNameGetsANumber() {
        assertEquals("dir/a.spkn", FormatConverter.freePath("dir/a.xnote", setOf("a.spkn")))
        assertEquals("dir/A_2.spkn", FormatConverter.freePath("dir/A.xnote", setOf("dir/a.spkn", "dir/a_1.spkn")))
        assertEquals("b.spkc", FormatConverter.freePath("b.xcanvas", setOf("b.spkn")))
    }

    @Test fun theChoiceToConvertStaysUnsetUntilMade() {
        assertNull(Preferences.fromJson(Preferences().toJson()).autoConvert)
        for (v in listOf(true, false)) assertEquals(v, Preferences.fromJson(Preferences(autoConvert = v).toJson()).autoConvert)
    }
}
