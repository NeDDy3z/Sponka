package com.neddy.nnotes.core.text

import com.hrm.latex.parser.IncrementalLatexParser
import com.hrm.latex.parser.LatexParser
import com.hrm.latex.parser.model.LatexNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexNormalizerTest {

    /** Commands no formula here can show, with the reason. */
    private val unsupported = buildMap {
        for (c in listOf("includegraphics")) put(c, "a formula has no files to take an image from")
        for (c in listOf("reflectbox", "mathreflectbox")) put(c, "the renderer cannot mirror")
        for (c in listOf("lhook", "rhook", "mapstochar", "braceld", "bracelu", "bracerd", "braceru")) put(c, "a piece of a glyph, not a symbol")
        for (c in listOf("leftarrowfill", "rightarrowfill", "downbracefill", "upbracefill")) put(c, "fills a line, and a formula has none")
        for (c in listOf(
            "DeclarePairedDelimiterX", "DeclarePairedDelimiterXPP", "DeclarePairedDelimiters", "DeclarePairedDelimitersX",
            "DeclarePairedDelimitersXPP", "MakeAboxedCommand", "mathtoolsset", "newtagform", "renewtagform", "usetagform", "refeq",
            "MTFlushSpaceAbove", "MTFlushSpaceBelow", "MTThinColon", "ArrowBetweenLines", "mathmakebox",
        )) put(c, "mathtools document setup or layout")
        for (c in listOf("Rule", "Space", "mmlToken")) put(c, "exists only in MathJax")
    }

    private fun resource(name: String) = checkNotNull(javaClass.getResource("/latex/$name")).readText()

    private val katex = resource("katex-examples.txt").lines().filter { it.isNotBlank() }

    private fun parse(latex: String, display: Boolean = false) = LatexParser().parseWithDiagnostics(normalizeLatex(latex, display))

    private fun parseAsTheAppDoes(latex: String): LatexNode.Document =
        IncrementalLatexParser().apply { append(normalizeLatex(latex)) }.getCurrentDocument()

    private fun unknown(latex: String): Set<String> = parseAsTheAppDoes(latex).fold(emptySet()) { found, n ->
        when {
            n is LatexNode.Command -> found + n.name
            n is LatexNode.Environment && n.name !in setOf("equation", "equation*") -> found + n.name
            else -> found
        }
    }

    @Test
    fun everyKatexExampleParses() {
        val failed = katex.filter { latex ->
            (unknown(latex) - unsupported.keys).isNotEmpty() || parse(latex).diagnostics.isNotEmpty()
        }
        assertEquals(emptyList<String>(), failed)
    }

    @Test
    fun everyLatexAndAmsCommandIsKnown() {
        val commands = resource("latex-ams-commands.txt").split(Regex("\\s+")).filter { it.isNotEmpty() }
        assertTrue(commands.size > 600)
        assertEquals(emptySet<String>(), commands.flatMap { unknown(it) }.toSet() - unsupported.keys)
    }

    @Test
    fun everyMacroParses() {
        for (name in LATEX_MACROS.keys) assertEquals(name, emptySet<String>(), unknown("\\$name{a}{b}{c}"))
    }

    @Test
    fun halfTypedFormulasNeverThrow() {
        val more = listOf("\\begin{CD}A @>a>> B \\\\ @VbVV @AAcA\\end{CD}", "\\text{\\'{e} příliš}", "\\mathop{\\overline{x}}\\limits_{a}^b", "{n \\brace k}")
        for (latex in katex + more) for (end in 0..latex.length) parse(latex.substring(0, end), display = true)
    }

    @Test
    fun leavesPlainFormulasAlone() {
        for (s in listOf("", "a+b", "\\frac{a}{b}", "\\sqrt{x^2+1}", "a \\\\ b", "a\\\\(b)")) assertEquals(s, normalizeLatex(s))
        assertEquals("\\displaystyle x^2", normalizeLatex("x^2", display = true))
    }

    @Test
    fun definesOnlyTheMacrosUsed() {
        assertEquals("\\newcommand{\\N}{\\mathbb{N}}n\\in \\N", normalizeLatex("n\\in \\N"))
    }

    @Test
    fun aDefinitionOfTheUsersOwnWins() {
        val symbols = parse("\\newcommand{\\d}{\\mathrm{d}} \\d x").document.fold(false) { found, n -> found || n is LatexNode.Style }
        assertTrue(symbols)
    }

    @Test
    fun unwrapsWhatAnEditorPutsAroundAFormula() {
        for (s in listOf("\\[ x \\]", "$\$x$$", "\\(x\\)", "\$x\$", "\\begin{math}x\\end{math}")) assertEquals(s, "x", normalizeLatex(s))
    }

    @Test
    fun spaces() {
        assertEquals("a\\hspace{1cm}b", normalizeLatex("a\\hspace*{1cm}b"))
        assertEquals("x", normalizeLatex("\\[ \\hspace{-2cm}x \\]").trim())
        assertEquals("a b", normalizeLatex("a\\vspace{-0.5cm} b"))
    }

    @Test
    fun hyphenIsAMinusOnlyInMaths() {
        assertEquals("a\\minus{}b", normalizeLatex("a-b"))
        assertEquals("x^{\\minus1}", normalizeLatex("x^{-1}"))
        for (s in listOf("\\text{well-known}", "x\\hspace{-1cm}", "\\kern-3mu", "a\\\\[-2pt]b", "\\ce{CO3^2-}")) assertEquals(s, normalizeLatex(s))
        assertEquals("\\text{a-b \$c\\minus{}d\$ e-f}", normalizeLatex("\\text{a-b \$c-d\$ e-f}"))
    }

    @Test
    fun accentedLettersComeApart() {
        assertEquals("\\acute{e}", normalizeLatex("é"))
        assertEquals("\\acute{e}", normalizeLatex("\\'{e}"))
        assertEquals("\\acute{\\imath{}}", normalizeLatex("\\'{\\i}"))
        assertEquals("\\text{{\\rlap{\\kern-0.028em{ˊ}}e}}", normalizeLatex("\\text{é}"))
        assertEquals("\\text{Масса}", normalizeLatex("\\text{Масса}"))
        assertEquals("\\label{é}", normalizeLatex("\\label{é}"))
    }

    @Test
    fun infixFractionsTakeTheirWholeGroup() {
        assertEquals("x+{a\\over{}b}", normalizeLatex("x+{a \\over b}"))
        assertEquals("\\displaystyle{a\\over{}b}", normalizeLatex("a \\over b", display = true))
        assertEquals("{\\left\\{{n\\atop{}k}\\right\\}}", normalizeLatex("{n \\brace k}"))
    }

    @Test
    fun reversedBracketsStayReversed() {
        val fence = parse("\\left]0,1\\right[").document.fold(null as LatexNode.Delimited?) { found, n -> found ?: n as? LatexNode.Delimited }
        assertEquals("]" to "[", fence!!.left to fence.right)
    }

    @Test
    fun casesKeepTheirColumns() {
        assertFalse(parse("\\begin{cases}x & x>0\\\\y & z\\end{cases}").document.fold(false) { found, n -> found || n is LatexNode.Cases })
    }

    @Test
    fun joinedLinesLoseOnlyWholeCommentLinesAndThoseAfterARow() {
        assertEquals("a & 5\\% \\\\ b", joinLatexLines(listOf(" a & 5\\% \\\\ % first", " % all of it", "", "b")))
        assertEquals("Sale is 50% off today \\alpha = 3", joinLatexLines(listOf("Sale is 50% off today", "\\alpha = 3")))
        assertEquals("100% \\alpha b", joinLatexLines(listOf("100% \\alpha", "b")))
        assertEquals("\\url{a%20b} x", joinLatexLines(listOf("\\url{a%20b} x")))
        assertEquals("a \\\\[2pt] b \\\\ \\% c", joinLatexLines(listOf("a \\\\[2pt]% gap", "b \\\\ \\% c")))
        assertEquals("% of x", joinLatexLines(listOf("% of", "x")))
    }

    @Test
    fun aPercentSignHidesNothingAfterIt() {
        assertEquals("50\\% \\alpha x", normalizeLatex("50% \\alpha x"))
        assertEquals("5\\% x", normalizeLatex("5\\% x"))
        assertEquals("\\url{a\\%20b} x", normalizeLatex("\\url{a%20b} x"))
        assertEquals("a + b", normalizeLatex("a + % why\nb"))
    }

    @Test
    fun aFormulasOwnDefinitionsStandAsWritten() {
        for (s in listOf(
            "\\newcommand{\\argmax}{\\operatorname*{argmax}}\\argmax_x f",
            "\\newcommand{\\argmax}{\\operatorname*{arg\\,max}}\\argmax_x f",
            "\\DeclareMathOperator*{\\argmax}{argmax}\\argmax_x f",
            "\\newcommand\\argmin{\\mathrm{argmin}}\\argmin_x f",
            "\\renewcommand{\\varlimsup}{\\limsup}\\varlimsup_x f",
            "\\providecommand{\\R}{\\mathbf{R}}\\R",
            "\\DeclareMathOperator{\\d}{d}\\d x",
            "\\providecommand{\\v}[1]{\\mathbf{#1}}\\v{x}",
            "\\def\\R{\\mathbf{R}}\\R",
            "\\let\\R\\alpha\\R",
        )) {
            assertEquals(s, normalizeLatex(s))
            assertTrue(s, parse(s).diagnostics.isEmpty() && unknown(s).isEmpty())
        }
    }

    @Test
    fun aRedefinedCommandNeverCallsItself() {
        val negations = listOf(
            "\\newcommand{\\neq}{\\not=}a\\neq b", "\\renewcommand{\\notin}{\\not\\in}x\\notin A", "\\newcommand{\\nmid}{\\not\\mid}a\\nmid b",
        )
        val macros = LATEX_MACROS.flatMap { (name, definition) ->
            val body = definition.replaceFirst("\\newcommand", "").replaceFirst("\\def", "")
            Regex("""\\([A-Za-z]+)""").findAll(body).map { it.groupValues[1] }.filter { it != name }
                .map { "\\newcommand{\\$it}{\\$name{a}{b}{c}}\\$it" }
        }
        val looping = (negations + macros).filter { s -> parse(s).diagnostics.any { "expansion" in it.message } }
        assertEquals(emptyList<String>(), looping)
    }

    @Test
    fun aBracedInfixStaysInItsCell() {
        assertEquals("a&\\left\\{{n\\atop{}k}\\right\\}&b", normalizeLatex("a&n \\brace k&b"))
        assertEquals("a\\\\\\left[{n\\atop{}k}\\right]\\\\b", normalizeLatex("a\\\\n \\brack k\\\\b"))
        assertEquals("\\left(\\left\\{{n\\atop{}k}\\right\\}\\right)", normalizeLatex("\\left(n \\brace k\\right)"))
        assertEquals("\\begin{matrix}\\left\\{{n\\atop{}k}\\right\\}\\end{matrix}", normalizeLatex("\\begin{matrix}n \\brace k\\end{matrix}"))
    }

    @Test
    fun rulesAndVerbatimTextKeepTheirCharacters() {
        for (s in listOf("\\begin{array}{cc}\\cline{1-2}a&b\\end{array}", "\\verb|a\\[b\\]-c| d", "\\not\\mathbf{a}", "\\not\\left(a\\right)"))
            assertEquals(s, normalizeLatex(s))
    }

    @Test
    fun bareFractionArgumentsTakeOneTokenEach() {
        for ((bare, braced) in listOf("\\frac12" to "\\frac{1}{2}", "\\frac x2" to "\\frac{x}{2}", "\\frac\\pi2x" to "\\frac{\\pi}{2}x"))
            assertEquals(shape(parseAsTheAppDoes(braced)), shape(parseAsTheAppDoes(bare)))
    }

    /** [root] without its groups and positions: each fraction with its halves, and the letters and signs in order. */
    private fun shape(root: LatexNode): String = root.fold("") { found, n ->
        found + when (n) {
            is LatexNode.Fraction -> "(${shape(n.numerator)}/${shape(n.denominator)})"
            is LatexNode.Text -> n.content.trim()
            is LatexNode.Symbol -> n.symbol
            else -> ""
        }
    }
}
