package com.neddy.nnotes.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

private val HEADING = Regex("""^(#{1,6})\s+(.*)$""")
private val BULLET = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val INLINE = Regex(
    """\*\*(.+?)\*\*|__(.+?)__|~~(.+?)~~|<u>(.+?)</u>|\[([^\]]+)]\(([^)\s]+)\)""" +
        """|(?<![\w*])\*(?![\s*])(.+?)(?<![\s*])\*(?!\*)|(?<!\w)_(?![\s_])(.+?)(?<!\s)_(?!\w)|(https?://[^\s)]*[^\s).,;:!?])""",
)

/**
 * Release notes markdown as styled text: headings, bullets, bold, italic, underline (`<u>`),
 * strikethrough and links. Anything else stays as written.
 */
fun releaseNotesText(markdown: String, link: Color): AnnotatedString = buildAnnotatedString {
    val links = TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline))
    val lines = markdown.replace("\r\n", "\n").trim().lines()
    lines.forEachIndexed { i, line ->
        val heading = HEADING.matchEntire(line)
        val bullet = BULLET.matchEntire(line)
        when {
            heading != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = (18 - heading.groupValues[1].length).coerceAtLeast(14).sp)) {
                inline(heading.groupValues[2], links)
            }
            bullet != null -> {
                append("    ".repeat(bullet.groupValues[1].length / 2) + "• ")
                inline(bullet.groupValues[2], links)
            }
            else -> inline(line, links)
        }
        if (i < lines.lastIndex) append('\n')
    }
}

private fun AnnotatedString.Builder.inline(text: String, links: TextLinkStyles) {
    var at = 0
    for (m in INLINE.findAll(text)) {
        append(text.substring(at, m.range.first))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(g[1], links) }
            g[2].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { inline(g[2], links) }
            g[3].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { inline(g[3], links) }
            g[4].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { inline(g[4], links) }
            g[5].isNotEmpty() -> withLink(LinkAnnotation.Url(g[6], links)) { inline(g[5], links) }
            g[7].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { inline(g[7], links) }
            g[8].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { inline(g[8], links) }
            else -> withLink(LinkAnnotation.Url(g[9], links)) { append(g[9]) }
        }
        at = m.range.last + 1
    }
    append(text.substring(at))
}
