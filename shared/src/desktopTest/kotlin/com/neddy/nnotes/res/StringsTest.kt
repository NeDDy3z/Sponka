package com.neddy.nnotes.res

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The strings converted from Android resources read back as Android showed them. */
class StringsTest {
    private val saved = Locale.getDefault()

    @Before fun english() = Locale.setDefault(Locale.ENGLISH)

    @After fun restore() = Locale.setDefault(saved)

    @Test fun positionalArgumentsAndLiteralPercent() {
        assertEquals("Opacity  40%", str(Res.string.caption_opacity_percent, 40))
        assertEquals("3:05 PM", str(Res.string.clock_12h, 3, "05", str(Res.string.pm)))
    }

    @Test fun quotedWhitespaceAndApostrophesSurvive() {
        assertEquals("  (default)", str(Res.string.default_suffix))
        assertEquals("Don't filter images", str(Res.string.caption_keep_images))
    }

    @Test fun pluralsAndArrays() {
        assertEquals("1 day ago", plural(Res.plurals.days_ago, 1, 1))
        assertEquals("5 days ago", plural(Res.plurals.days_ago, 5, 5))
        assertEquals("March", strArray(Res.array.months)[2])
    }

    @Test fun translationFollowsTheLocale() {
        Locale.setDefault(Locale.forLanguageTag("cs"))
        assertEquals("Dnes", str(Res.string.today))
        assertEquals("před 3 dny", plural(Res.plurals.days_ago, 3, 3))
    }
}
