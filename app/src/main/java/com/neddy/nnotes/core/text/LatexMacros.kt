package com.neddy.nnotes.core.text

/** Relations only the AMS font draws, which `\mathbb` is the way to; each with its character. */
private const val AMS_RELATIONS =
    "approxeq ≊ eqsim ≂ leqq ≦ geqq ≧ lneqq ≨ gneqq ≩ lvertneqq \uE00C gvertneqq \uE00D lesseqgtr ⋚ gtreqless ⋛ lesseqqgtr ⪋ " +
        "gtreqqless ⪌ lnapprox ⪉ gnapprox ⪊ preccurlyeq ≼ succcurlyeq ≽ curlyeqprec ⋞ curlyeqsucc ⋟ precneqq ⪵ succneqq ⪶ " +
        "precnapprox ⪹ succnapprox ⪺ subseteqq ⫅ supseteqq ⫆ thicksim ∼ thickapprox ≈ shortmid ∣ shortparallel ∥ " +
        "nshortmid \uE006 nshortparallel \uE007 nleqslant \uE010 ngeqslant \uE00F nsubseteqq \uE016 nsupseteqq \uE018 varsubsetneq \uE01A " +
        "varsupsetneq \uE01B varsubsetneqq \uE017 varsupsetneqq \uE019 leftrightharpoons ⇋ ncong ≆ therefore ∴ because ∵ nleqq \uE011 ngeqq \uE00E npreceq ⋠ nsucceq ⋡ backepsilon ∍ vartriangle △ " +
        "upuparrows ⇈ downdownarrows ⇊ Doteq ≑ leadsto ⇝ gggtr ⋙ llless ⋘ restriction ↾"

private const val AMS_BINARIES = "lhd ⊲ rhd ⊳ unlhd ⊴ unrhd ⊵ doublecap ⋒ doublecup ⋓ barwedge ⊼ veebar ⊻"

private const val AMS_ORDINARIES = "Box □ Diamond ◊ triangledown ▽ maltese ✠ circledR ® yen ¥ textregistered ® digamma ϝ varkappa ϰ nexists ∄ bigstar ★ " +
    "ulcorner ┌ urcorner ┐ llcorner └ lrcorner ┘"

/** Other names for commands the library knows, or that are spelled out in [MACROS]. */
private const val ALIASES =
    "alef aleph alefsym aleph bull bullet clubs clubsuit diamonds diamondsuit hearts heartsuit spades spadesuit " +
        "Dagger ddagger dag dagger ddag ddagger textdagger dagger textdaggerdbl ddagger Darr Downarrow dArr Downarrow darr downarrow " +
        "Uarr Uparrow uArr Uparrow uarr uparrow Harr Leftrightarrow hArr Leftrightarrow harr leftrightarrow Larr Leftarrow " +
        "lArr Leftarrow larr leftarrow Lrarr Leftrightarrow lrArr Leftrightarrow lrarr leftrightarrow Rarr Rightarrow " +
        "rArr Rightarrow rarr rightarrow impliedby Longleftarrow empty emptyset exist exists infin infty isin in image Im real Re " +
        "Join bowtie lang langle rang rangle plusmn pm sdot cdot sub subset sube subseteq supe supseteq thetasym vartheta weierp wp " +
        "sect S mathsection S mathparagraph P mathdollar $ textdollar $ mathunderscore _ textunderscore _ textbackslash backslash " +
        "textbraceleft { textbraceright } textbardbl | Arrowvert Vert arrowvert vert bracevert vert textasciitilde sim " +
        "dotsb cdots dotsi cdots dotsm cdots dotsc ldots dotso ldots mathellipsis ldots intop int ointop oint minuso ominus " +
        "varbigtriangleup bigtriangleup varbigtriangledown bigtriangledown hskip kern mskip mkern mspace mkern strut mathstrut " +
        "bold mathbf mathnormal mathit pmb boldsymbol bfseries bf itshape it em it sl it slshape it mit it rmfamily rm upshape rm " +
        "normalfont rm mdseries rm sffamily sf ttfamily tt hbox text underbar underline wideparen overparen overgroup overparen " +
        "undergroup underparen overlinesegment overbracket underlinesegment underbracket Tiny tiny sixptsize tiny HUGE Huge " +
        "Small small SMALL small textllap mathllap crampedllap mathllap textrlap mathrlap crampedrlap mathrlap textclap mathclap " +
        "crampedclap mathclap crampedsubstack substack shortintertext intertext newline cr centerdot cdot"

/** Commands that ask for nothing a formula on a page can show. */
private const val IGNORED = "relax protect noindent centering nobreak displaylimits hfill hfil vfill vfil null " +
    "smallskip medskip bigskip bigbreak par long adjustlimits oldstyle leavevmode"

private const val OPERATORS = "arcctg arctg ch cosec cotg ctg cth sh tg th csch sech"

private const val LIMIT_OPERATORS = "Pr plim"

/** The colon relations of mathtools and colonequals, spelled in characters the fonts hold. */
private const val COLON_RELATIONS =
    "vcentcolon : vcentercolon : ordinarycolon : ratio : dblcolon :: coloncolon :: coloneqq := colonequals := coloneq := " +
        "Coloneqq ::= coloncolonequals ::= eqqcolon =: equalscolon =: eqcolon =: Eqqcolon =:: equalscoloncolon =:: " +
        "colonminus :− colondash :− Coloneq ::− Colondash ::− coloncolonminus ::− minuscolon −: dashcolon −: " +
        "Eqcolon −:: Dashcolon −:: minuscoloncolon −:: colonapprox :≈ Colonapprox ::≈ coloncolonapprox ::≈ colonsim :∼ " +
        "Colonsim ::∼ coloncolonsim ::∼ approxcolon ≈: Approxcolon ≈:: approxcoloncolon ≈:: simcolon ∼: Simcolon ∼:: simcoloncolon ∼::"

/** Stacked in place of the arrows the library cannot stretch. */
private const val FIXED_ARROWS =
    "xleftharpoonup leftharpoonup xleftharpoondown leftharpoondown xrightharpoonup rightharpoonup xrightharpoondown rightharpoondown " +
        "xleftrightharpoons leftrightharpoons xrightleftharpoons rightleftharpoons xtwoheadleftarrow twoheadleftarrow " +
        "xtwoheadrightarrow twoheadrightarrow xtofrom rightleftarrows"

/** One full definition a line. */
private val MACROS = """
\newcommand{\lt}{<}
\newcommand{\gt}{>}
\newcommand{\N}{\mathbb{N}}
\newcommand{\natnums}{\mathbb{N}}
\newcommand{\Z}{\mathbb{Z}}
\newcommand{\R}{\mathbb{R}}
\newcommand{\Reals}{\mathbb{R}}
\newcommand{\reals}{\mathbb{R}}
\newcommand{\Complex}{\mathbb{C}}
\newcommand{\cnums}{\mathbb{C}}
\newcommand{\And}{\mathrel{\&}}
\newcommand{\surd}{\mathrm{√}}
\newcommand{\smallint}{\mathrm{∫}}
\newcommand{\neq}{\mathrel{\mathrlap{\text{}}{=}}}
\newcommand{\ne}{\mathrel{\mathrlap{\text{}}{=}}}
\newcommand{\notin}{\mathrel{\mathrlap{\kern-0.055em\text{}}{\in}}}
\newcommand{\nsubset}{\mathrel{\mathrlap{\text{}}{\subset}}}
\newcommand{\nsupset}{\mathrel{\mathrlap{\text{}}{\supset}}}
\newcommand{\models}{\mathrel{⊨}}
\newcommand{\preceq}{\mathrel{⪯}}
\newcommand{\succeq}{\mathrel{⪰}}
\newcommand{\bullet}{\mathbin{∙}}
\newcommand{\diamond}{\mathbin{⋄}}
\newcommand{\bigcirc}{\mathbin{◯}}
\newcommand{\amalg}{\mathbin{⨿}}
\newcommand{\triangleright}{\mathbin{▹}}
\newcommand{\triangleleft}{\mathbin{◃}}
\newcommand{\Bbbk}{\mathbb{k}}
\newcommand{\iiiint}{\int\mkern-12mu\iiint}
\newcommand{\doteq}{\mathrel{≐}}
\newcommand{\colon}{\mathpunct{:}\,}
\newcommand{\ldotp}{\mathpunct{.}}
\newcommand{\iddots}{⋰}
\newcommand{\pounds}{\text{£}}
\newcommand{\mathsterling}{\text{£}}
\newcommand{\textsterling}{\text{£}}
\newcommand{\copyright}{\text{©}}
\newcommand{\lparen}{(}
\newcommand{\rparen}{)}
\newcommand{\lq}{\text{‘}}
\newcommand{\rq}{\text{’}}
\newcommand{\lBrace}{\mathopen{\{\mkern-3.2mu[}}
\newcommand{\rBrace}{\mathclose{]\mkern-3.2mu\}}}
\newcommand{\llbracket}{\mathopen{[\mkern-3.2mu[}}
\newcommand{\rrbracket}{\mathclose{]\mkern-3.2mu]}}
\newcommand{\mapsfrom}{\mathrel{\leftarrow\mkern-3mu\text{|}}}
\newcommand{\origof}{\mathrel{\circ\mkern-3mu\text{–}\mkern-3mu\bullet}}
\newcommand{\imageof}{\mathrel{\bullet\mkern-3mu\text{–}\mkern-3mu\circ}}
\newcommand{\nobreakspace}{\ }
\newcommand{\notni}{\mathrel{\mathrlap{\text{}}{\ni}}}
\newcommand{\nuparrow}{\not\uparrow}
\newcommand{\ndownarrow}{\not\downarrow}
\newcommand{\bigtimes}{\mathop{\times}}
\newcommand{\textasciicircum}{\text{ˆ}}
\newcommand{\textbar}{\text{|}}
\newcommand{\textdegree}{\text{°}}
\newcommand{\textellipsis}{\text{…}}
\newcommand{\textemdash}{\text{—}}
\newcommand{\textendash}{\text{–}}
\newcommand{\textgreater}{\text{>}}
\newcommand{\textless}{\text{<}}
\newcommand{\textquotedblleft}{\text{“}}
\newcommand{\textquotedblright}{\text{”}}
\newcommand{\textquoteleft}{\text{‘}}
\newcommand{\textquoteright}{\text{’}}
\newcommand{\textvisiblespace}{\texttt{␣}}
\newcommand{\AA}{\text{{\rlap{\raisebox{0.25em}{˚}}A}}}
\newcommand{\aa}{\text{{\rlap{\kern-0.125em{˚}}a}}}
\newcommand{\AE}{\text{Æ}}
\newcommand{\ae}{\text{æ}}
\newcommand{\OE}{\text{Œ}}
\newcommand{\oe}{\text{œ}}
\newcommand{\O}{\text{Ø}}
\newcommand{\o}{\text{ø}}
\newcommand{\ss}{\text{ß}}
\newcommand{\i}{\text{ı}}
\newcommand{\j}{\text{ȷ}}
\newcommand{\L}{\text{Ł}}
\newcommand{\l}{\text{ł}}
\newcommand{\TeX}{\text{T\kern-0.17em\raisebox{-0.22em}{E}\kern-0.13em{X}}}
\newcommand{\LaTeX}{\text{L\kern-0.22em\raisebox{0.2em}{\scriptsize{A}}\kern-0.15em{T}\kern-0.17em\raisebox{-0.22em}{E}\kern-0.13em{X}}}
\newcommand{\KaTeX}{\text{K\kern-0.1em\raisebox{0.2em}{\scriptsize{A}}\kern-0.15em{T}\kern-0.17em\raisebox{-0.22em}{E}\kern-0.13em{X}}}
\newcommand{\varlimsup}{\overline{\mathrm{lim}}}
\newcommand{\varliminf}{\underline{\mathrm{lim}}}
\newcommand{\varinjlim}{\underrightarrow{\mathrm{lim}}}
\newcommand{\varprojlim}{\underleftarrow{\mathrm{lim}}}
\newcommand{\argmax}{\mathrm{arg\,max}}
\newcommand{\argmin}{\mathrm{arg\,min}}
\newcommand{\injlim}{\mathrm{inj\,lim}}
\newcommand{\projlim}{\mathrm{proj\,lim}}
\newcommand{\operatornamewithlimits}{\operatorname*}
\newcommand{\pod}[1]{\quad(#1)}
\newcommand{\set}[1]{\{\,#1\,\}}
\newcommand{\Set}[1]{\left\{\,#1\,\right\}}
\newcommand{\Ketbra}[2]{\left|#1\right\rangle\left\langle#2\right|}
\newcommand{\ketbra}[2]{|#1\rangle\langle#2|}
\newcommand{\angl}[1]{\enclose{top,right}{#1}}
\newcommand{\angln}{\enclose{top,right}{n}}
\newcommand{\phase}[1]{\underline{/{#1}}}
\newcommand{\sout}[1]{\enclose{horizontalstrike}{#1}}
\newcommand{\cancelto}[2]{\cancel{#2}^{#1}}
\newcommand{\textcircled}[1]{\circled{#1}}
\newcommand{\ddddot}[1]{\overset{....}{#1}}
\newcommand{\utilde}[1]{\underset{\sim}{#1}}
\newcommand{\overleftharpoon}[1]{\overset{\leftharpoonup}{#1}}
\newcommand{\overrightharpoon}[1]{\overset{\rightharpoonup}{#1}}
\newcommand{\Overrightarrow}[1]{\overset{\Rightarrow}{#1}}
\newcommand{\underleftrightarrow}[1]{\underset{\longleftrightarrow}{#1}}
\newcommand{\skew}[3]{#2{#3}}
\newcommand{\vcenter}[1]{{#1}}
\newcommand{\htmlClass}[2]{#2}
\newcommand{\htmlData}[2]{#2}
\newcommand{\htmlId}[2]{#2}
\newcommand{\htmlStyle}[2]{#2}
\newcommand{\class}[2]{#2}
\newcommand{\cssId}[2]{#2}
\newcommand{\style}[2]{#2}
\newcommand{\mathmbox}[1]{{#1}}
\newcommand{\shoveleft}[1]{#1}
\newcommand{\shoveright}[1]{#1}
\newcommand{\vdotswithin}[1]{\vdots}
\newcommand{\shortvdotswithin}[1]{\vdots}
\newcommand{\xmathstrut}[2][]{\mathstrut}
\newcommand{\xlongrightarrow}[2][]{\xrightarrow[#1]{\;#2\;}}
\newcommand{\xLongrightarrow}[2][]{\xRightarrow[#1]{\;#2\;}}
\newcommand{\xlongleftarrow}[2][]{\xleftarrow[#1]{\;#2\;}}
\newcommand{\xLongleftarrow}[2][]{\xLeftarrow[#1]{\;#2\;}}
\newcommand{\matrix}[1]{\begin{matrix}#1\end{matrix}}
\newcommand{\pmatrix}[1]{\begin{pmatrix}#1\end{pmatrix}}
\newcommand{\cases}[1]{\left\{\begin{matrix*}[l]#1\end{matrix*}\right.}
\newcommand{\eqalign}[1]{\begin{aligned}#1\end{aligned}}
\newcommand{\displaylines}[1]{\begin{gathered}#1\end{gathered}}
\def\root#1\of#2{\sqrt[#1]{#2}}
\def\raise#1\hbox#2{\raisebox{#1}{\text{#2}}}
\def\lower#1\hbox#2{\raisebox{-#1}{\text{#2}}}
"""

/** What the renderer is missing, as the full TeX definition of each command by name. */
internal val LATEX_MACROS: Map<String, String> = buildMap {
    fun define(name: String, body: String) = put(name, "\\newcommand{\\$name}{$body}")
    fun pairs(list: String) = list.split(' ').chunked(2)
    for ((name, char) in pairs(AMS_RELATIONS)) define(name, "\\mathrel{\\mathbb{$char}}")
    for ((name, char) in pairs(AMS_BINARIES)) define(name, "\\mathbin{\\mathbb{$char}}")
    for ((name, char) in pairs(AMS_ORDINARIES)) define(name, "\\mathbb{$char}")
    for ((name, known) in pairs(ALIASES)) define(name, "\\$known")
    for (name in IGNORED.split(' ')) define(name, "")
    for (name in OPERATORS.split(' ')) define(name, "\\operatorname{$name}")
    for (name in LIMIT_OPERATORS.split(' ')) define(name, "\\operatorname*{$name}")
    // Braces keep the colon from being spaced as punctuation.
    for ((name, chars) in pairs(COLON_RELATIONS)) define(name, "\\mathrel{${chars.map { "{$it}" }.joinToString("")}}")
    for ((name, arrow) in pairs(FIXED_ARROWS)) {
        put(name, "\\newcommand{\\$name}[2][]{\\mathrel{\\overset{#2}{\\underset{#1}{\\$arrow}}}}")
    }
    for (line in MACROS.trim().lines()) put(line.substringAfter("\\newcommand{\\").substringAfter("\\def\\").takeWhile(Char::isLetter), line)
}
