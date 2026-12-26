package com.neddy.nnotes.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {

    private fun styled(md: String) = releaseNotesText(md, Color.Blue)

    @Test fun headingsAndBulletsLoseTheirMarks() {
        val s = styled("## New\n- Added pens\n  - nested\n* Fixed bugs\n")
        assertEquals("New\n• Added pens\n    • nested\n• Fixed bugs", s.text)
        assertTrue(s.spanStyles.any { it.item.fontWeight == FontWeight.Bold && s.text.substring(it.start, it.end) == "New" })
    }

    @Test fun inlineStylesWrapTheirText() {
        val s = styled("**bold** *it* _it2_ ~~gone~~ <u>under</u> snake_case_name")
        assertEquals("bold it it2 gone under snake_case_name", s.text)
        fun span(word: String) = s.spanStyles.filter { s.text.substring(it.start, it.end) == word }.map { it.item }
        assertEquals(FontWeight.Bold, span("bold").single().fontWeight)
        assertEquals(FontStyle.Italic, span("it").single().fontStyle)
        assertEquals(FontStyle.Italic, span("it2").single().fontStyle)
        assertEquals(TextDecoration.LineThrough, span("gone").single().textDecoration)
        assertEquals(TextDecoration.Underline, span("under").single().textDecoration)
        assertTrue(span("case").isEmpty())
    }

    @Test fun linksPointAtTheirUrl() {
        val s = styled("See [the docs](https://example.com/a) or https://example.com/b.")
        assertEquals("See the docs or https://example.com/b.", s.text)
        val urls = s.getLinkAnnotations(0, s.length).map { (it.item as LinkAnnotation.Url).url }
        assertEquals(listOf("https://example.com/a", "https://example.com/b"), urls)
    }
}
