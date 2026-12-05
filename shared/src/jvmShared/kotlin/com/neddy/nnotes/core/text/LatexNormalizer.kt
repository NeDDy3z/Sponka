package com.neddy.nnotes.core.text

import java.text.Normalizer
import java.util.Locale

/**
 * Rewrites LaTeX the renderer does not know into LaTeX it does, so a formula never shows a command
 * in red that KaTeX or amsmath would set. Most commands are macros from [LATEX_MACROS], defined ahead
 * of the formula; only what a macro cannot express is rewritten in place. [display] asks for display form.
 */
fun normalizeLatex(latex: String, display: Boolean = false): String {
    // A line break stands aside as one character, so no pattern takes its second backslash for a command's.
    var s = unwrapMath(PERCENT.replace(latex.replace("\\\\", LINE_BREAK), ::percentSign).replace(VERTICAL_SPACE, ""))
    val own = DEFINITION.findAll(s).map { it.groupValues[1] }.toSet()
    val infix = INFIX_FRACTION.containsMatchIn(s)
    s = LEADING_BACKSPACE.replace(s, "$1")
    if ("\\verb" !in s) s = s.replace(DISPLAY_START, "$LINE_BREAK\\\\[").replace(DISPLAY_END, "\\\\]$LINE_BREAK")
    if ('\\' in s) {
        s = s.replace("\\(", "$").replace("\\)", "$").replace(STARRED_SPACE, "\\\\hspace").replace(BARE_SPACE, "\\\\kern")
            .replace(NEGATED) { negated(it, own) }
            .replace(GLUE, "$1").replace(GLUED_MEASURE, "$1{}")
        s = CHARACTER_CODE.replace(s, ::characterOf)
        s = DISPLAY_CASES.replace(s) { m -> CELL_START.replace(m.value) { it.value + "\\displaystyle " } }
        s = ENVIRONMENT.replace(s) { m -> ENVIRONMENTS[m.groupValues[1] to m.groupValues[2]] ?: m.value }
        s = CD.replace(s) { commutativeDiagram(it.groupValues[1]) }
        s = DELIMITER.replace(s, ::delimiter)
        s = BUILDREL.replace(s, "\\\\overset{$1}")
        s = INFIX_SPACES.replace(s, "$1{}")
        s = NAMED_MATHOP.replace(s, "\\\\operatorname*{$1}")
        s = stackLimits(bracedInfix(s), own)
    }
    s = setLetters(s, own)
    // Braced, so an infix fraction takes the style as a whole rather than in its top half alone.
    if (display) s = if (infix) "\\displaystyle{$s}" else "\\displaystyle $s"
    return (macrosFor(s, own) + s).replace(LINE_BREAK, "\\\\")
}

private const val LINE_BREAK = "\uE000"

private val ROW_COMMENT = Regex("""(\\\\(?:\[[^\]]*\])?)\s*%.*""")

/** [lines] as one, without comments that fill a line or follow its \\. Any other % may be a percent sign, so it stays. */
fun joinLatexLines(lines: List<String>): String {
    val latex = lines.any { '\\' in it }
    return lines.map { it.replace(ROW_COMMENT, "$1").trim() }.filterNot { it.isEmpty() || latex && it.startsWith("%") }.joinToString(" ")
}

/** An unescaped % with the rest of its line, or an address or verbatim text, where it is a plain character. */
private val PERCENT = Regex("""\\(?:url|href)\s*\{[^{}]*\}|\\verb\*?(?![A-Za-z])(.).*?\1|(?<!\\)%(?:[^\n]*\n)?""")

/** A comment runs to the end of its line. With no line after it, it would hide the rest of the formula, so the % is shown. */
private fun percentSign(m: MatchResult): String = when {
    m.value[0] == '\\' -> m.value.replace(BARE_PERCENT, "\\\\%")
    m.value == "%" -> "\\%"
    else -> ""
}

private val BARE_PERCENT = Regex("""(?<!\\)%""")

/** The commands a formula defines for itself, which must mean what it says they do. */
private val DEFINITION = Regex(
    """\\(?:(?:new|renew|provide)command|DeclareMathOperator|DeclarePairedDelimiter|[gex]?def|let)(?![A-Za-z])\s*\*?\s*\{?\s*\\([A-Za-z]+)""",
)

private val INFIX_FRACTION = Regex("""\\(?:over|atop|above|choose|brace|brack)(?![A-Za-z])""")

/** The library sets the spaces around an infix command, which pushes the two halves out of line. */
private val INFIX_SPACES = Regex("""\s*(\\(?:over|atop|choose|brace|brack))(?![A-Za-z])\s*""")

/** A formula is one line, so vertical space means nothing in it. */
private val VERTICAL_SPACE = Regex("""\\vspace\*?\s*\{[^}]*\}|\\vskip\s*-?[\d.]+\s*[a-z]{2}""")

/** Negative space at the start would push the formula out of its own box, where it is cut off. */
private val LEADING_BACKSPACE = Regex("""((?:^|\\\[)(?:\s|\\displaystyle(?![A-Za-z]))*)\\hspace\*?\s*\{\s*-[^}]*\}""")

/** A displayed formula amid other text stands on a line of its own. */
private val DISPLAY_START = Regex("""(?<=[^\s\uE000])\s*\\\[""")

private val DISPLAY_END = Regex("""\\\]\s*(?=[^\s\uE000])""")

private val STARRED_SPACE = Regex("""\\hspace\s*\*""")

private val BARE_SPACE = Regex("""\\hspace(?=\s*-?[\d.])""")

private val NEGATED = Regex("""\\not(?![A-Za-z])\s*(\\(?!(?:left|right)(?![A-Za-z]))[A-Za-z]+(?![A-Za-z]|\s*\{)|[=<>|])""")

private val NEGATIONS = mapOf(
    "=" to "\\neq{}", "|" to "\\nmid{}", "\\mid" to "\\nmid", "\\parallel" to "\\nparallel", "\\exists" to "\\nexists", "\\in" to "\\notin",
)

/** The library strikes `\not` through with a line too heavy for a small sign; the main font has the slash TeX uses. */
private fun negated(m: MatchResult, own: Set<String>): String {
    val sign = m.groupValues[1]
    return NEGATIONS[sign]?.takeIf { COMMAND.find(it)!!.groupValues[1] !in own } ?: "\\mathrel{\\mathrlap{\\text{\uE020}}{$sign}}"
}

/** The stretch in `\hskip 1em plus 2pt minus 1pt`; a formula has no line to stretch to. */
private val GLUE = Regex("""(\\[hm]skip\s*-?[\d.]+\s*[a-z]{2})(?:\s*(?:plus|minus)\s*-?[\d.]+\s*[a-z]{2,4})+""")

/** `\kern1emx` is legal TeX, but the library takes the letter for part of the measure. */
private val GLUED_MEASURE = Regex("""(\\[hm]?(?:kern|skip)\s*-?[\d.]+\s*(?:em|ex|mu|pt|px|mm|cm|in|bp|pc|dd|cc|sp))(?=[^\s\\{}])""")

private val BUILDREL = Regex("""\\buildrel(?![A-Za-z])(.*?)\\over(?![A-Za-z])""")

private val WRAPPERS = listOf("\\[" to "\\]", "$$" to "$$", "\\(" to "\\)", "$" to "$", "\\begin{math}" to "\\end{math}")

private fun unwrapMath(latex: String): String {
    val s = latex.trim()
    for ((open, close) in WRAPPERS) {
        if (s.length < open.length + close.length || !s.startsWith(open) || !s.endsWith(close)) continue
        val inner = s.substring(open.length, s.length - close.length)
        if (open !in inner && close !in inner) return inner.trim()
    }
    return latex
}

private val CHARACTER_CODE =
    Regex("""\\char\s*(?:"([0-9A-Fa-f]{1,6})|'([0-7]{1,7})|`\\?(.)|(\d{1,7}))\s?|\\unicode\s*\{\s*(?:[xX]([0-9A-Fa-f]{1,6})|(\d{1,7}))\s*\}""")

private fun characterOf(m: MatchResult): String {
    val (hex, octal, literal, decimal, unicodeHex, unicodeDecimal) = m.destructured
    val code = when {
        literal.isNotEmpty() -> literal[0].code
        octal.isNotEmpty() -> octal.toInt(8)
        hex.isNotEmpty() || unicodeHex.isNotEmpty() -> (hex + unicodeHex).toInt(16)
        else -> (decimal + unicodeDecimal).toInt()
    }
    return if (Character.isValidCodePoint(code)) "\\text{${LITERALS[code] ?: String(Character.toChars(code))}}" else ""
}

private val LITERALS: Map<Int, String> =
    "#$%&_{}".associate { it.code to "\\$it" } + mapOf('\\'.code to "\\backslash", '~'.code to "\\sim", '^'.code to "ˆ")

private val ENVIRONMENT = Regex("""\\(begin|end)\s*\{([A-Za-z]+\*?)\}""")

private val DISPLAY_CASES = Regex("""\\begin\{dr?cases\*?\}(?:(?!\\begin).)*?\\end\{dr?cases\*?\}""", RegexOption.DOT_MATCHES_ALL)

private val CELL_START = Regex("""\\begin\{\w+\*?\}|(?<!\\)&|\uE000(?:\s*\[[^\]]*\])?""")

private val ENVIRONMENTS: Map<Pair<String, String>, String> = buildMap {
    put("begin" to "darray", "\\begin{array}")
    put("end" to "darray", "\\end{array}")
    // The library swaps the two columns of cases and writes an "if" between them.
    for (star in listOf("", "*")) for (display in listOf("", "d")) {
        put("begin" to "${display}cases$star", "\\left\\{\\begin{matrix*}[l]")
        put("end" to "${display}cases$star", "\\end{matrix*}\\right.")
        put("begin" to "${display}rcases$star", "\\left.\\begin{matrix*}[l]")
        put("end" to "${display}rcases$star", "\\end{matrix*}\\right\\}")
    }
    val fences = mapOf("p" to ("(" to ")"), "b" to ("[" to "]"), "B" to ("\\{" to "\\}"), "v" to ("|" to "|"), "V" to ("\\|" to "\\|"))
    for ((letter, fence) in fences) for (star in listOf("", "*")) {
        put("begin" to "${letter}smallmatrix$star", "\\left${fence.first}\\begin{smallmatrix$star}")
        put("end" to "${letter}smallmatrix$star", "\\end{smallmatrix$star}\\right${fence.second}")
    }
}

// --- delimiters ---

private val DELIMITER = Regex("""\\(left|right|middle|[bB]igg?[lrm]?)(?![A-Za-z])\s*(\\[A-Za-z]+|[\[\]<>])""")

private val DELIMITERS = mapOf(
    "\\uparrow" to "↑", "\\downarrow" to "↓", "\\updownarrow" to "↕",
    "\\Uparrow" to "⇑", "\\Downarrow" to "⇓", "\\Updownarrow" to "⇕",
    "\\backslash" to "\\", "\\lbrack" to "[", "\\rbrack" to "]", "[" to "[", "]" to "]",
    "\\lparen" to "(", "\\rparen" to ")", "\\lbrace" to "{", "\\rbrace" to "}",
    "\\langle" to "⟨", "\\rangle" to "⟩", "\\lang" to "⟨", "\\rang" to "⟩",
    "<" to "⟨", ">" to "⟩", "\\lt" to "⟨", "\\gt" to "⟩",
    "\\lfloor" to "⌊", "\\rfloor" to "⌋", "\\lceil" to "⌈", "\\rceil" to "⌉",
    "\\lgroup" to "⟮", "\\rgroup" to "⟯", "\\lmoustache" to "⎰", "\\rmoustache" to "⎱",
    "\\ulcorner" to "┌", "\\urcorner" to "┐", "\\llcorner" to "└", "\\lrcorner" to "┘",
    "\\lvert" to "|", "\\rvert" to "|", "\\vert" to "|", "\\arrowvert" to "|", "\\bracevert" to "|",
    "\\lVert" to "‖", "\\rVert" to "‖", "\\Vert" to "‖", "\\Arrowvert" to "‖",
)

/** Brackets the fonts lack, each drawn as two that they have. */
private val DOUBLE_DELIMITERS = mapOf(
    "\\llbracket" to ("[" to "["), "\\rrbracket" to ("]" to "]"),
    "\\lBrace" to ("\\{" to "["), "\\rBrace" to ("]" to "\\}"),
)

/** The library knows few delimiter names and takes `\left]` for `(`; `\verb` hands it the very character. */
private fun delimiter(m: MatchResult): String {
    val (size, name) = m.destructured
    DOUBLE_DELIMITERS[name]?.let { (first, second) -> return "\\$size$first\\mkern-6mu\\$size$second" }
    val char = DELIMITERS[name] ?: return m.value
    return "\\$size\\verb!$char!"
}

// --- infix fractions and limits ---

private val BRACED_INFIX = Regex("""\\(brace|brack)(?![A-Za-z])""")

/** Whatever opens, closes or divides a part of a formula. */
private val BOUNDARY = Regex(
    """(\{|\\left(?![A-Za-z])\s*(?:\\verb!.!|\\[A-Za-z]+|\\?.)|\\begin\s*\{[^{}]*\}(?:\s*\[[^\]]*\])?(?:\s*\{[lcr|@ ]*\})?)|""" +
        """(\}|\\right(?![A-Za-z])|\\end(?![A-Za-z]))|([&$]|\uE000)|\\.""",
)

/** `{n \brace k}` as an `\atop` between braces: the library has the infix, but not with fences. */
private fun bracedInfix(latex: String): String {
    val m = BRACED_INFIX.find(latex) ?: return latex
    val starts = arrayListOf(0)
    var end = latex.length
    var depth = 0
    for (b in BOUNDARY.findAll(latex)) {
        val opens = b.groups[1] != null
        val closes = b.groups[2] != null
        val divides = b.groups[3] != null
        if (b.range.first < m.range.first) {
            if (opens) starts.add(b.range.last + 1)
            if (closes && starts.size > 1) starts.removeAt(starts.lastIndex)
            if (divides) starts[starts.lastIndex] = b.range.last + 1
        } else if (b.range.first > m.range.first) {
            if (depth == 0 && (closes || divides)) {
                end = b.range.first
                break
            }
            if (opens) depth++
            if (closes) depth--
        }
    }
    val start = starts.last()
    val (left, right) = if (m.groupValues[1] == "brace") "\\{" to "\\}" else "[" to "]"
    val top = latex.substring(start, m.range.first)
    return bracedInfix(latex.substring(0, start) + "\\left$left{$top\\atop" + latex.substring(m.range.last + 1, end) + "}\\right$right" + latex.substring(end))
}

private val LIMIT_HEAD = Regex("""\\(?:(?:mathop|operatorname\*)\s*(?=\{)|(varlimsup|varliminf|varinjlim|varprojlim|injlim|projlim|argmax|argmin)(?![A-Za-z]))""")

private val LIMITS = Regex("""\s*(?:\\(?:no)?limits(?![A-Za-z])\s*)*([_^])\s*""")

private val NAMED_MATHOP = Regex("""\\mathop\s*\{\s*\\(?:mathrm|text|operatorname)\s*\{([A-Za-z]+)\}\s*\}""")

private val PLAIN_OPERATOR = Regex("""\{\s*(?:[^\\{}\sÀ-ỿ]*|\\[A-Za-z]+\s*|\\(?:text|operatorname)\s*\{[^\\{}À-ỿ]*\}\s*)\}""")

/** Puts the limits of an operator the library cannot stack them on, such as `\varlimsup`, above and below it by hand. */
private fun stackLimits(latex: String, own: Set<String>): String {
    val out = StringBuilder(latex.length)
    var i = 0
    while (true) {
        val m = LIMIT_HEAD.find(latex, i) ?: break
        out.append(latex, i, m.range.first)
        i = m.range.last + 1
        var operator = m.value
        if (m.groupValues[1] in own) {
            out.append(operator)
            continue
        }
        if (m.groupValues[1].isEmpty()) {
            val end = argumentEnd(latex, i)
            val argument = latex.substring(i, end)
            i = end
            if (PLAIN_OPERATOR.matches(argument)) {
                out.append(operator).append(argument)
                continue
            }
            operator = (if ("name" in operator) "\\mathrm" else "") + stackLimits(argument, own)
        }
        val scripts = HashMap<String, String>()
        while (true) {
            val script = LIMITS.matchAt(latex, i) ?: break
            if (script.groupValues[1] in scripts) break
            val end = argumentEnd(latex, script.range.last + 1)
            scripts[script.groupValues[1]] = stackLimits(latex.substring(script.range.last + 1, end), own)
            i = end
        }
        if (scripts.isEmpty() && own.isNotEmpty() && "name" in m.value) {
            // Most likely the body of a definition: its limits come where it is used, and only the library can stack those.
            out.append(m.value).append(latex, m.range.last + 1, i)
            continue
        }
        scripts["_"]?.let { operator = "\\underset{$it}{$operator}" }
        scripts["^"]?.let { operator = "\\overset{$it}{$operator}" }
        out.append("\\mathinner{").append(operator).append('}')
    }
    return out.append(latex, i, latex.length).toString()
}

/** Where the argument at [from] ends: a group, a command or one character. */
private fun argumentEnd(s: String, from: Int): Int {
    var i = from
    while (i < s.length && s[i].isWhitespace()) i++
    return when {
        i >= s.length -> s.length
        s[i] == '{' -> minOf(groupEnd(s, i + 1) + 1, s.length)
        s[i] == '\\' -> commandEnd(s, i)
        else -> i + Character.charCount(s.codePointAt(i))
    }
}

private fun commandEnd(s: String, backslash: Int): Int {
    var i = backslash + 1
    while (i < s.length && isLatinLetter(s[i])) i++
    return if (i == backslash + 1) minOf(i + 1, s.length) else i
}

private fun isLatinLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'

/** The index of the brace closing the group [from] is in, or the end of [s]. */
private fun groupEnd(s: String, from: Int): Int {
    var depth = 0
    var i = from
    while (i < s.length) {
        when (s[i]) {
            '\\' -> i++
            '{' -> depth++
            '}' -> if (depth-- == 0) return i
        }
        i++
    }
    return s.length
}

// --- commutative diagrams ---

private val CD = Regex("""\\begin\s*\{CD\}(.*?)\\end\s*\{CD\}""", RegexOption.DOT_MATCHES_ALL)

private val VERTICAL_ARROW = Regex("""^\s*@[VA|.]""")

/** An amscd diagram as an array, a column for each object and each arrow between two. */
private fun commutativeDiagram(body: String): String {
    val rows = body.split(LINE_BREAK).map { row ->
        val cells = ArrayList<String>()
        val vertical = VERTICAL_ARROW.containsMatchIn(row)
        var i = 0
        var cell = StringBuilder()
        while (i < row.length) {
            if (row[i] != '@' || i + 1 >= row.length) {
                cell.append(row[i++])
                continue
            }
            val kind = row[i + 1]
            i += 2
            if (!vertical) cells.add(cell.toString()) else if (cells.isNotEmpty()) cells.add("")
            cell = StringBuilder()
            val labels = if (kind in "<>VA") List(2) {
                val end = labelEnd(row, i, kind)
                row.substring(i, end).also { i = minOf(end + 1, row.length) }
            } else listOf("", "")
            cells.add(diagramArrow(kind, labels[0], labels[1]))
        }
        if (!vertical) cells.add(cell.toString())
        cells
    }.filter { cells -> cells.any { it.isNotBlank() } }
    val columns = rows.maxOfOrNull { it.size } ?: return ""
    return "\\begin{array}{${"c".repeat(columns)}}" + rows.joinToString(LINE_BREAK) { it.joinToString("&") } + "\\end{array}"
}

private fun labelEnd(row: String, from: Int, arrow: Char): Int {
    var i = from
    while (i < row.length && row[i] != arrow) i = if (row[i] == '{') groupEnd(row, i + 1) + 1 else i + 1
    return minOf(i, row.length)
}

private fun diagramArrow(kind: Char, first: String, second: String): String = when (kind) {
    '>' -> "\\xrightarrow[$second]{\\;$first\\;}"
    '<' -> "\\xleftarrow[$second]{\\;$first\\;}"
    '=' -> "\\xlongequal{\\quad}"
    'V' -> "{\\scriptstyle $first}\\Big\\downarrow{\\scriptstyle $second}"
    'A' -> "{\\scriptstyle $first}\\Big\\uparrow{\\scriptstyle $second}"
    '|' -> "\\Big\\|"
    else -> ""
}.let { DELIMITER.replace(it, ::delimiter) }

// --- letters and signs ---

private val ACCENTS = mapOf(
    '\u0300' to "grave", '\u0301' to "acute", '\u0302' to "hat", '\u0303' to "tilde", '\u0304' to "bar",
    '\u0306' to "breve", '\u0307' to "dot", '\u0308' to "ddot", '\u030A' to "mathring", '\u030C' to "check",
)

/** An accent the main font holds as a character of its own, and how wide it is in em. */
private class Mark(val glyph: Char, val width: Double)

private val MARKS = mapOf(
    '\u0300' to Mark('ˋ', 0.5), '\u0301' to Mark('ˊ', 0.5), '\u0302' to Mark('ˆ', 0.5), '\u0303' to Mark('˜', 0.5),
    '\u0304' to Mark('ˉ', 0.5), '\u0306' to Mark('˘', 0.5), '\u0307' to Mark('˙', 0.278), '\u0308' to Mark('¨', 0.5),
    '\u030A' to Mark('˚', 0.75), '\u030B' to Mark('˝', 0.5), '\u030C' to Mark('ˇ', 0.5),
    '\u0323' to Mark('.', 0.278), '\u0326' to Mark(',', 0.278), '\u0327' to Mark('¸', 0.444), '\u0328' to Mark('˛', 0.33),
)

/** Marks that hang under the letter, and how far each must drop to do so. */
private val LOW_MARKS = mapOf('\u0323' to -0.25, '\u0326' to -0.3, '\u0327' to 0.0, '\u0328' to 0.0)

/** Letters with a stroke: the letter, the mark that crosses it, and where that goes in em. */
private val STROKED = mapOf(
    'ł' to "{\\rlap{\\kern-0.16em\\raisebox{-0.26em}{ˊ}}l}", 'Ł' to "{\\rlap{\\kern-0.12em\\raisebox{-0.24em}{ˊ}}L}",
    'đ' to "{\\rlap{\\kern0.18em\\raisebox{0.02em}{ˉ}}d}", 'Đ' to "{\\rlap{\\kern-0.08em\\raisebox{-0.22em}{ˉ}}D}",
)

/** Widths of the main font's letters in thousandths of an em, a-z then A-Z. */
private val LETTER_WIDTHS = intArrayOf(
    500, 556, 444, 556, 444, 306, 500, 556, 278, 306, 528, 278, 833, 556, 500, 556, 528, 392, 394, 389, 556, 528, 722, 528, 528, 444,
    750, 708, 722, 764, 681, 653, 785, 750, 361, 514, 778, 625, 917, 750, 778, 681, 778, 736, 556, 722, 750, 750, 1028, 750, 750, 611,
)

private val TEXT_ACCENTS = mapOf(
    '`' to '\u0300', '\'' to '\u0301', '^' to '\u0302', '~' to '\u0303', '=' to '\u0304', 'u' to '\u0306', '.' to '\u0307',
    '"' to '\u0308', 'r' to '\u030A', 'H' to '\u030B', 'v' to '\u030C', 'd' to '\u0323', 'c' to '\u0327', 'k' to '\u0328',
)

private val TEXT_ACCENT = Regex("""\\(?:([`'^~=."])\s*|([urHvdck])(?![A-Za-z])\s*)(?:\{\s*\\?([A-Za-z])\s*\}|\\([ij])(?![A-Za-z])\s?|([A-Za-z]))""")

/** What must reach the library as typed: names, measures and arguments it reads as a plain string. */
private val VERBATIM = Regex(
    """\\verb\*?(?![A-Za-z])(.).*?\1|\uE000\s*\[[^\]]*\]|\\[hm]?(?:kern|skip)\s*\{?\s*-?|""" +
        """\\(?:begin|end|label|ref|eqref|href|url|tag|color|textcolor|colorbox|fcolorbox|ce|cf|pu|num|si|SI|qty|unit|ang|""" +
        """hspace|mspace|cline|raisebox|rule|enclose|bbox)\*?(?![A-Za-z])\s*(?:\[[^\]]*\]\s*)?(?:\{[^{}]*(?:\{[^{}]*\}[^{}]*)*\})?""",
)

private val OPERATOR_NAME = Regex("""\\operatorname(?![A-Za-z])\*?\s*(?=\{)""")

private val TEXT_COMMAND =
    Regex("""\\(?:text(?:bf|it|rm|sf|tt|sl|sc|md|up|normal)?|emph|[mhf]box|(?:sub)*section\*?|intertext|shortintertext)\s*(?=\{)""")

private val UPRIGHT_COMMAND = Regex("""\\math(?:rm|bf|sf|tt|it)\s*(?=\{)""")

/** How letters are being set: maths italics, maths in an upright font, or prose. */
private enum class Setting { MATH, UPRIGHT, TEXT }

/**
 * The maths fonts hold no accented letters, and the system font filling in for one looks out of place,
 * so each is set as a plain letter under an accent the fonts do hold. A hyphen in maths becomes a minus.
 */
private fun setLetters(latex: String, own: Set<String>): String {
    var s = TEXT_ACCENT.replace(latex) { m ->
        val (symbol, letter, braced, dotless, bare) = m.destructured
        if (letter in own) m.value else braced + dotless + bare + TEXT_ACCENTS.getValue((symbol + letter)[0])
    }
    if (s.any { it in '\u0300'..'\u036F' }) s = Normalizer.normalize(s, Normalizer.Form.NFC)
    return if ("\\operatorname" in s || s.any { it == '-' || it.code >= 0xC0 }) setLetters(s, Setting.MATH) else s
}

private fun setLetters(s: String, around: Setting): String {
    val out = StringBuilder(s.length + 16)
    var setting = around
    var i = 0
    fun argument(command: String, inside: Setting) {
        val from = i + command.length
        i = argumentEnd(s, from)
        out.append(command).append(setLetters(s.substring(from, i), inside))
    }
    while (i < s.length) {
        val c = s[i]
        val verbatim = if (c == '\\' || c == LINE_BREAK[0]) VERBATIM.matchAt(s, i) else null
        if (verbatim != null) {
            out.append(verbatim.value)
            i = verbatim.range.last + 1
        } else if (c == '\\') {
            val text = TEXT_COMMAND.matchAt(s, i)
            val upright = UPRIGHT_COMMAND.matchAt(s, i)
            val operator = OPERATOR_NAME.matchAt(s, i)
            when {
                text != null -> argument(text.value, Setting.TEXT)
                upright != null -> argument(upright.value, Setting.UPRIGHT)
                operator != null -> {
                    val end = argumentEnd(s, operator.range.last + 1)
                    val name = s.substring(operator.range.last + 1, end)
                    // The library reads an operator's name as a plain string, which would lose accents and spaces.
                    if ('*' !in operator.value && name.any { it.code >= 0xC0 || it.isWhitespace() || it == '\\' }) out.append("\\mathinner{\\mathrm").append(setLetters(name, Setting.UPRIGHT)).append('}')
                    else out.append(operator.value).append(name)
                    i = end
                }
                else -> commandEnd(s, i).let { end ->
                    out.append(s, i, end)
                    i = end
                }
            }
        } else {
            i++
            when {
                c == '$' && around == Setting.TEXT -> {
                    setting = if (setting == Setting.TEXT) Setting.MATH else Setting.TEXT
                    out.append(c)
                }
                c == '-' && setting != Setting.TEXT -> out.append(if (i < s.length && isLatinLetter(s[i])) "\\minus{}" else "\\minus")
                else -> out.append(accentedLetter(c, setting))
            }
        }
    }
    return out.toString()
}

private fun accentedLetter(c: Char, setting: Setting): String {
    if (c.code < 0xC0 || !c.isLetter()) return c.toString()
    if (c in "ÆØßæøŒœ") return if (setting == Setting.MATH) "\\text{$c}" else c.toString()
    STROKED[c]?.let { return if (setting == Setting.MATH) "\\text{$it}" else it }
    val parts = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
    val base = parts[0]
    val marks = parts.drop(1)
    if (marks.isEmpty() || !isLatinLetter(base) || marks.any { it !in MARKS }) return c.toString()
    // These carry their caron as an apostrophe.
    if (marks == "\u030C" && base in "dtlL") return "{$base\\kern-0.08em\\text{’}}"
    val (low, high) = marks.partition { it in LOW_MARKS }
    var out = when {
        high.isEmpty() -> base.toString()
        base == 'i' -> "\\imath{}"
        base == 'j' -> "\\jmath{}"
        else -> base.toString()
    }
    for (mark in low) out = overlaid(out, base, mark, LOW_MARKS.getValue(mark), setting)
    high.forEachIndexed { level, mark ->
        val accent = ACCENTS[mark]
        out = if (setting == Setting.MATH && accent != null) "\\$accent{$out}"
        else overlaid(out, base, mark, level * 0.2 + if (base.isUpperCase() || base in "bdfhklt") 0.25 else 0.0, setting)
    }
    return out
}

/** [letter] with [mark] printed over it, centred on [base] and [raise] em up. */
private fun overlaid(letter: String, base: Char, mark: Char, raise: Double, setting: Setting): String {
    val m = MARKS.getValue(mark)
    val width = LETTER_WIDTHS[if (base.isUpperCase()) base - 'A' + 26 else base - 'a'] / 1000.0
    val glyph = if (setting == Setting.MATH) "\\text{${m.glyph}}" else "{${m.glyph}}"
    val placed = if (raise == 0.0) glyph else "\\raisebox{${em(raise)}}{$glyph}"
    return "{\\rlap{\\kern${em((width - m.width) / 2)}$placed}$letter}"
}

private fun em(value: Double): String = String.format(Locale.ROOT, "%.3fem", value)

// --- macros ---

private val COMMAND = Regex("""\\([A-Za-z]+)""")

/**
 * Definitions for the commands [latex] uses, and for those their bodies use in turn. A body that needs
 * a command the formula defines anew gets the original under another name, or the two could call each other.
 */
private fun macrosFor(latex: String, own: Set<String>): String {
    val used = LinkedHashSet<String>()
    val originals = StringBuilder()
    fun collect(source: String, inBody: Boolean) {
        for (m in COMMAND.findAll(source)) {
            val name = m.groupValues[1]
            if (name in own && !inBody) continue
            val definition = LATEX_MACROS[name]
            if (definition == null && name !in own) continue
            if (!used.add(name)) continue
            if (definition != null) collect(definition, true) else originals.append("\\let\\original$name\\$name")
        }
    }
    collect(latex, false)
    return originals.toString() + used.mapNotNull { LATEX_MACROS[it] }.joinToString("") { definition ->
        COMMAND.replace(definition) { if (it.groupValues[1] in own) "\\original${it.groupValues[1]}" else it.value }
    }
}
