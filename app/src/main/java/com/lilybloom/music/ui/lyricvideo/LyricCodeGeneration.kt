package com.lilybloom.music.ui.lyricvideo

private fun seg(
    text: String,
    kind: CodeTokenKind,
    spaceBefore: Boolean = true,
): CodeSegment = CodeSegment(text, kind, spaceBefore)

/** The generated file is structured the way written code is. */
internal const val CODE_LINES_PER_FUNCTION = 6

/** Where line [lineIndex] stands inside its function, 0 to 5. */
internal fun codeBlockPosition(lineIndex: Int): Int =
    ((lineIndex % CODE_LINES_PER_FUNCTION) + CODE_LINES_PER_FUNCTION) %
        CODE_LINES_PER_FUNCTION

/** Which function line [lineIndex] belongs to; shapes rotate by it. */
private fun codeBlockIndex(lineIndex: Int): Int =
    lineIndex / CODE_LINES_PER_FUNCTION

/** The numbered name line [lineIndex] declares: line01, lyric02, verse03. */
private fun codeName(prefix: String, lineIndex: Int): String =
    prefix + (lineIndex + 1).toString().padStart(2, '0')

/** How many indent levels line [lineIndex] stands in: one inside the wrapping function. */
internal fun codeIndentLevel(
    language: LyricCodeLanguage,
    lineIndex: Int,
): Int = when (codeBlockPosition(lineIndex)) {
    2, 3, 4 -> 2
    else -> 1
}

/** When the code screen's opening syntax is typed. */
internal fun codeOpeningTypingWindow(
    segmentStartMs: Long,
    firstLyricMs: Long,
    openingChars: Int,
): Pair<Long, Long>? {
    val gap = firstLyricMs - segmentStartMs
    if (gap < CODE_OPENING_MIN_GAP_MS || openingChars <= 0) return null
    val duration = minOf(
        gap,
        openingChars * CODE_OPENING_MS_PER_CHAR,
    ).coerceAtLeast(CODE_OPENING_MIN_GAP_MS)
    return (firstLyricMs - duration) to firstLyricMs
}

/** Shortest silence worth typing the opener into, past the head pad. */
internal const val CODE_OPENING_MIN_GAP_MS = 600L

/** The opener's typing pace at its slowest, milliseconds per character. */
internal const val CODE_OPENING_MS_PER_CHAR = 60L

/** A lyric word as an identifier the generated code can declare. */
internal fun codeIdentifier(word: String, fallback: String): String {
    val cleaned = word.lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
    return when {
        cleaned.isEmpty() -> fallback
        cleaned.first().isDigit() -> "line_$cleaned"
        cleaned in CODE_RESERVED -> "${cleaned}_line"
        else -> cleaned
    }
}

private val CODE_RESERVED = setOf(
    "if", "else", "for", "while", "return", "const", "let", "var",
    "function", "class", "match", "async", "await", "def", "fn",
    "mut", "use", "in", "is", "and", "or", "not", "true", "false",
)

/** One scaffold row of the generated file: an opener, a closer, blank. */
internal data class CodeScaffoldRow(
    val indent: Int,
    val segments: List<CodeSegment>,
)

private fun scaffoldRow(
    indent: Int,
    vararg segments: CodeSegment,
): CodeScaffoldRow = CodeScaffoldRow(indent, segments.toList())

/** The scaffold rows written immediately before line [lineIndex]. */
internal fun codeScaffoldBefore(
    language: LyricCodeLanguage,
    lineIndex: Int,
    firstWord: String = "",
): List<CodeScaffoldRow> {
    val kw = CodeTokenKind.KEYWORD
    val variable = CodeTokenKind.VARIABLE
    val function = CodeTokenKind.FUNCTION
    val punct = CodeTokenKind.PUNCTUATION
    val selector = CodeTokenKind.SELECTOR
    val type = CodeTokenKind.TYPE
    val ident = codeIdentifier(firstWord, codeName("verse", lineIndex))
    val block = codeBlockIndex(lineIndex)
    return when (codeBlockPosition(lineIndex)) {
        0 -> listOf(
            when (language) {
                LyricCodeLanguage.JAVASCRIPT -> if (block % 2 == 0) {
                    scaffoldRow(
                        0,
                        seg("async", kw, spaceBefore = false),
                        seg("function", kw),
                        seg(codeName("verse", lineIndex), function),
                        seg("()", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                } else {
                    scaffoldRow(
                        0,
                        seg("export", kw, spaceBefore = false),
                        seg("const", kw),
                        seg(codeName("chorus", lineIndex), variable),
                        seg("=", punct),
                        seg("async", kw),
                        seg("()", punct),
                        seg("=>", punct),
                        seg("{", punct),
                    )
                }
                LyricCodeLanguage.TYPESCRIPT -> if (block % 2 == 0) {
                    scaffoldRow(
                        0,
                        seg("export", kw, spaceBefore = false),
                        seg("function", kw),
                        seg(
                            codeTypescriptName(
                                firstWord, codeName("verse", lineIndex),
                            ),
                            function,
                        ),
                        seg("(", punct, spaceBefore = false),
                        seg("heart", variable, spaceBefore = false),
                        seg(":", punct, spaceBefore = false),
                        seg("Heart", type),
                        seg("):", punct, spaceBefore = false),
                        seg("void", type),
                        seg("{", punct),
                    )
                } else {
                    scaffoldRow(
                        0,
                        seg("const", kw, spaceBefore = false),
                        seg(
                            codeTypescriptName(
                                firstWord, codeName("chorus", lineIndex),
                            ),
                            variable,
                        ),
                        seg("=", punct),
                        seg("async", kw),
                        seg("(", punct),
                        seg("heart", variable, spaceBefore = false),
                        seg(":", punct, spaceBefore = false),
                        seg("Heart", type),
                        seg("):", punct, spaceBefore = false),
                        seg("Promise", type),
                        seg("<void>", punct, spaceBefore = false),
                        seg("=>", punct),
                        seg("{", punct),
                    )
                }
                LyricCodeLanguage.PYTHON -> if (block % 2 == 0) {
                    scaffoldRow(
                        0,
                        seg("async", kw, spaceBefore = false),
                        seg("def", kw),
                        seg(codeName("verse_", lineIndex), function),
                        seg("():", punct, spaceBefore = false),
                    )
                } else {
                    scaffoldRow(
                        0,
                        seg("def", kw, spaceBefore = false),
                        seg(codeName("chorus_", lineIndex), function),
                        seg("(", punct, spaceBefore = false),
                        seg("heart", variable, spaceBefore = false),
                        seg("):", punct, spaceBefore = false),
                    )
                }
                LyricCodeLanguage.CSS -> if (block % 2 == 0) {
                    scaffoldRow(
                        0,
                        seg("@media", kw, spaceBefore = false),
                        seg("(min-width:", punct),
                        seg("600px", CodeTokenKind.NUMBER),
                        seg(")", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                } else {
                    scaffoldRow(
                        0,
                        seg("@supports", kw, spaceBefore = false),
                        seg("(display:", punct),
                        seg("grid", type),
                        seg(")", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                }
                LyricCodeLanguage.RUST -> if (block % 2 == 0) {
                    scaffoldRow(
                        0,
                        seg("async", kw, spaceBefore = false),
                        seg("fn", kw),
                        seg(codeName("verse", lineIndex), function),
                        seg("()", punct, spaceBefore = false),
                        seg("->", punct),
                        seg("Result", type),
                        seg("<()>", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                } else {
                    scaffoldRow(
                        0,
                        seg("fn", kw, spaceBefore = false),
                        seg(codeName("chorus", lineIndex), function),
                        seg("(", punct, spaceBefore = false),
                        seg("heart", variable, spaceBefore = false),
                        seg(":", punct, spaceBefore = false),
                        seg("&Heart", type),
                        seg(")", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                }
            },
        )
        2 -> listOf(
            when (language) {
                LyricCodeLanguage.JAVASCRIPT -> if (block % 2 == 0) {
                    scaffoldRow(
                        1,
                        seg("if", kw, spaceBefore = false),
                        seg("(", punct),
                        seg(ident, variable, spaceBefore = false),
                        seg(".", punct, spaceBefore = false),
                        seg("isOpen", function, spaceBefore = false),
                        seg("())", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                } else {
                    scaffoldRow(
                        1,
                        seg("for", kw, spaceBefore = false),
                        seg("(", punct),
                        seg("const", kw, spaceBefore = false),
                        seg("line", variable),
                        seg("of", kw),
                        seg("verses", variable),
                        seg(")", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                }
                LyricCodeLanguage.TYPESCRIPT -> if (block % 2 == 0) {
                    scaffoldRow(
                        1,
                        seg("if", kw, spaceBefore = false),
                        seg("(", punct),
                        seg(
                            codeTypescriptName(
                                firstWord, codeName("verse", lineIndex),
                            ),
                            variable, spaceBefore = false,
                        ),
                        seg(".", punct, spaceBefore = false),
                        seg("isOpen", function, spaceBefore = false),
                        seg("()", punct, spaceBefore = false),
                        seg(">", punct),
                        seg("exceeds", function),
                        seg("(", punct, spaceBefore = false),
                        seg("heart", variable, spaceBefore = false),
                        seg(",", punct, spaceBefore = false),
                        seg("love", variable),
                        seg("))", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                } else {
                    scaffoldRow(
                        1,
                        seg("for", kw, spaceBefore = false),
                        seg("(", punct),
                        seg("const", kw, spaceBefore = false),
                        seg("line", variable),
                        seg("of", kw),
                        seg("verses", variable),
                        seg(")", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                }
                LyricCodeLanguage.PYTHON -> if (block % 2 == 0) {
                    scaffoldRow(
                        1,
                        seg("if", kw, spaceBefore = false),
                        seg(ident, variable),
                        seg(".", punct, spaceBefore = false),
                        seg("is_open", function, spaceBefore = false),
                        seg("():", punct, spaceBefore = false),
                    )
                } else {
                    scaffoldRow(
                        1,
                        seg("async", kw, spaceBefore = false),
                        seg("with", kw),
                        seg("sing", function),
                        seg("(", punct, spaceBefore = false),
                        seg("heart", variable, spaceBefore = false),
                        seg(")", punct, spaceBefore = false),
                        seg("as", kw),
                        seg("verse", variable),
                        seg(":", punct, spaceBefore = false),
                    )
                }
                LyricCodeLanguage.CSS -> if (block % 2 == 0) {
                    scaffoldRow(
                        1,
                        seg(
                            codeName(".verse-", lineIndex) + ":hover",
                            selector, spaceBefore = false,
                        ),
                        seg("{", punct),
                    )
                } else {
                    scaffoldRow(
                        1,
                        seg("@keyframes", kw, spaceBefore = false),
                        seg(codeName("bloom", lineIndex), function),
                        seg("{", punct),
                    )
                }
                LyricCodeLanguage.RUST -> if (block % 2 == 0) {
                    scaffoldRow(
                        1,
                        seg("if", kw, spaceBefore = false),
                        seg(ident, variable),
                        seg(".", punct, spaceBefore = false),
                        seg("is_open", function, spaceBefore = false),
                        seg("()", punct, spaceBefore = false),
                        seg("{", punct),
                    )
                } else {
                    scaffoldRow(
                        1,
                        seg("match", kw, spaceBefore = false),
                        seg("heart", variable),
                        seg("{", punct),
                    )
                }
            },
        )
        else -> emptyList()
    }
}

/** The scaffold rows written immediately after line [lineIndex]. */
internal fun codeScaffoldAfter(
    language: LyricCodeLanguage,
    lineIndex: Int,
    totalLines: Int,
): List<CodeScaffoldRow> {
    val kw = CodeTokenKind.KEYWORD
    val punct = CodeTokenKind.PUNCTUATION
    val last = lineIndex >= totalLines - 1
    val position = codeBlockPosition(lineIndex)
    val rows = mutableListOf<CodeScaffoldRow>()
    fun closer(indent: Int) {
        if (language != LyricCodeLanguage.PYTHON) {
            rows += scaffoldRow(indent, seg("}", punct, spaceBefore = false))
        }
    }
    if (position == 4 || (last && position in 2..4)) closer(1)
    if (position == 5 || last) {
        if (language == LyricCodeLanguage.RUST && position == 5) {
            rows += scaffoldRow(
                1,
                seg("Ok", CodeTokenKind.TYPE, spaceBefore = false),
                seg("(());", punct, spaceBefore = false),
            )
        }
        if (language == LyricCodeLanguage.PYTHON && (position == 5 || last)) {
            rows += scaffoldRow(
                1,
                seg("return", kw, spaceBefore = false),
                seg("verses", CodeTokenKind.VARIABLE),
            )
        }
        closer(0)
        if (!last) rows += CodeScaffoldRow(0, emptyList())
    }
    return rows
}

/** The syntax standing before the lyric words of line [lineIndex] in [language]. */
internal fun codePrefix(
    language: LyricCodeLanguage,
    lineIndex: Int,
    firstWord: String = "",
): List<CodeSegment> {
    val kw = CodeTokenKind.KEYWORD
    val variable = CodeTokenKind.VARIABLE
    val function = CodeTokenKind.FUNCTION
    val punct = CodeTokenKind.PUNCTUATION
    val property = CodeTokenKind.PROPERTY
    val selector = CodeTokenKind.SELECTOR
    val type = CodeTokenKind.TYPE
    val ident = codeIdentifier(firstWord, codeName("verse", lineIndex))
    val shape = (codeBlockPosition(lineIndex) +
        codeBlockIndex(lineIndex) * 3) % 6
    return when (language) {
        LyricCodeLanguage.JAVASCRIPT -> when (shape) {
            0 -> listOf(
                seg("const", kw, spaceBefore = false),
                seg(ident, variable),
                seg("=", punct),
            )
            1 -> listOf(
                seg("await", kw, spaceBefore = false),
                seg("emit", function),
                seg("(", punct, spaceBefore = false),
            )
            2 -> listOf(
                seg("verses", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("push", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            3 -> listOf(
                seg("let", kw, spaceBefore = false),
                seg(codeName("lyric", lineIndex), variable),
                seg("=", punct),
                seg("await", kw),
                seg("sing", function),
                seg("(", punct, spaceBefore = false),
            )
            4 -> listOf(
                seg("heart", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("when", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            else -> listOf(
                seg("return", kw, spaceBefore = false),
                seg("await", kw),
                seg("sing", function),
                seg("(", punct, spaceBefore = false),
            )
        }
        LyricCodeLanguage.TYPESCRIPT -> when (shape) {
            0 -> emptyList()
            1 -> listOf(
                seg("const", kw, spaceBefore = false),
                seg(codeName("result", lineIndex), variable),
                seg(":", punct, spaceBefore = false),
                seg("boolean", type),
                seg("=", punct),
            )
            2 -> listOf(seg("await", kw, spaceBefore = false))
            3 -> listOf(seg("return", kw, spaceBefore = false))
            4 -> emptyList()
            else -> listOf(seg("void", kw, spaceBefore = false))
        }
        LyricCodeLanguage.PYTHON -> when (shape) {
            0 -> listOf(
                seg(ident, variable, spaceBefore = false),
                seg("=", punct),
            )
            1 -> listOf(
                seg("await", kw, spaceBefore = false),
                seg("emit", function),
                seg("(", punct, spaceBefore = false),
            )
            2 -> listOf(
                seg("verses", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("append", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            3 -> listOf(
                seg(codeName("lyric_", lineIndex), variable, spaceBefore = false),
                seg(":", punct, spaceBefore = false),
                seg("str", type),
                seg("=", punct),
            )
            4 -> listOf(
                seg("print", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
                seg("f", kw, spaceBefore = false),
            )
            else -> listOf(
                seg("return", kw, spaceBefore = false),
                seg("await", kw),
                seg("sing", function),
                seg("(", punct, spaceBefore = false),
            )
        }
        LyricCodeLanguage.CSS -> when (shape) {
            0 -> listOf(
                seg(codeName(".line-", lineIndex), selector, spaceBefore = false),
                seg("{", punct),
                seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
            1 -> listOf(
                seg(
                    codeName(".lyric-", lineIndex) + "::after",
                    selector, spaceBefore = false,
                ),
                seg("{", punct),
                seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
            2 -> listOf(
                seg(codeName(".verse-", lineIndex), selector, spaceBefore = false),
                seg("{", punct),
                seg("--lyric", property),
                seg(":", punct, spaceBefore = false),
            )
            3 -> listOf(
                seg("50%", CodeTokenKind.NUMBER, spaceBefore = false),
                seg("{", punct),
                seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
            4 -> listOf(
                seg(codeName(".line-", lineIndex), selector, spaceBefore = false),
                seg("{", punct),
                seg("content", property),
                seg(":", punct, spaceBefore = false),
                seg("var", function),
                seg("(", punct, spaceBefore = false),
                seg("--verse", property, spaceBefore = false),
                seg(",", punct, spaceBefore = false),
            )
            else -> listOf(
                seg(
                    codeName(".lyric-", lineIndex) + "::before",
                    selector, spaceBefore = false,
                ),
                seg("{", punct),
                seg("font-family", property),
                seg(":", punct, spaceBefore = false),
            )
        }
        LyricCodeLanguage.RUST -> when (shape) {
            0 -> listOf(
                seg("let", kw, spaceBefore = false),
                seg(ident, variable),
                seg("=", punct),
            )
            1 -> listOf(
                seg("emit", CodeTokenKind.MACRO, spaceBefore = false),
                seg("!(", punct, spaceBefore = false),
            )
            2 -> listOf(
                seg("verses", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("push", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            3 -> listOf(
                seg("let", kw, spaceBefore = false),
                seg("mut", kw),
                seg(codeName("lyric", lineIndex), variable),
                seg(":", punct, spaceBefore = false),
                seg("&str", type),
                seg("=", punct),
            )
            4 -> listOf(
                seg("heart", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("when", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            else -> listOf(
                seg("let", kw, spaceBefore = false),
                seg(codeName("verse", lineIndex), variable),
                seg("=", punct),
                seg("sing", function),
                seg("(", punct, spaceBefore = false),
            )
        }
    }
}

/** The closing syntax for [codePrefix]'s statement shapes. */
internal fun codeSuffix(
    language: LyricCodeLanguage,
    lineIndex: Int,
): List<CodeSegment> {
    val punct = CodeTokenKind.PUNCTUATION
    val shape = (codeBlockPosition(lineIndex) +
        codeBlockIndex(lineIndex) * 3) % 6
    fun close(vararg texts: String): List<CodeSegment> =
        texts.mapIndexed { index, text ->
            seg(text, punct, spaceBefore = index > 0 && text == "}")
        }
    return when (language) {
        LyricCodeLanguage.JAVASCRIPT -> when (shape) {
            0 -> close(";")
            else -> close(");")
        }
        LyricCodeLanguage.TYPESCRIPT -> emptyList()
        LyricCodeLanguage.PYTHON -> when (shape) {
            0, 3 -> emptyList()
            else -> close(")")
        }
        LyricCodeLanguage.CSS -> when (shape) {
            4 -> close(");", "}")
            5 -> listOf(
                seg(",", punct, spaceBefore = false),
                seg("serif", CodeTokenKind.TYPE),
                seg(";", punct, spaceBefore = false),
                seg("}", punct),
            )
            else -> close(";", "}")
        }
        LyricCodeLanguage.RUST -> when (shape) {
            0, 3 -> close(";")
            5 -> listOf(
                seg(")", punct, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("await", CodeTokenKind.KEYWORD, spaceBefore = false),
                seg(";", punct, spaceBefore = false),
            )
            else -> close(");")
        }
    }
}

/** One lyric [word] as it stands inside the generated string. */
internal fun codeLyricWordText(word: String, first: Boolean, last: Boolean): String {
    val escaped = word.replace("\\", "\\\\").replace("\"", "\\\"")
    return (if (first) "\"" else "") + escaped + (if (last) "\"" else "")
}


/** Which statement shape line [lineIndex] takes, shared by prefix and words. */
internal fun codeShape(lineIndex: Int): Int =
    (codeBlockPosition(lineIndex) + codeBlockIndex(lineIndex) * 3) % 6

/** One lyric word as a TypeScript identifier: letters only, first letter lowered. */
internal fun codeTypescriptIdentifier(word: String, capitalise: Boolean): String {
    val cleaned = word.filter { it.isLetterOrDigit() }
    if (cleaned.isEmpty()) return if (capitalise) "Line" else "line"
    val base = if (cleaned.first().isDigit()) "line$cleaned" else cleaned
    val lowered = base.replaceFirstChar { it.lowercase() }
    val safe = if (lowered in CODE_RESERVED) {
        lowered.replaceFirstChar { it.uppercase() }
    } else {
        lowered
    }
    return if (capitalise) safe.replaceFirstChar { it.uppercase() } else safe
}

/** The connectors standing after each lyric word in TypeScript. */
private fun codeTypescriptConnectors(shape: Int): List<String> = when (shape) {
    0 -> listOf(".", ".", "(", ", ", ").", "(", ", ", ").")
    1 -> listOf(".", " = ", ".", "(", ", ", ").", "(")
    2 -> listOf("(", ", ", ".", ", ", ").", "(", ", ")
    3 -> listOf(".", "()", " > ", "(", ", ", ") && ", ".", "(")
    4 -> listOf("", "", "(", ".", ", ", ").", "(")
    else -> listOf(".", "(", ", ", ")?.", "(", ", ", ").")
}

/** The connector after word [index] of a TypeScript line, or its close. */
private fun codeTypescriptConnector(
    shape: Int,
    index: Int,
    last: Boolean,
): String {
    val listed = codeTypescriptConnectors(shape)
    fun at(i: Int): String = listed.getOrElse(i) {
        if ((i - listed.size) % 2 == 0) ", " else ")."
    }
    if (!last) return at(index)
    var depth = 0
    for (i in 0 until index) {
        depth += at(i).count { it == '(' } - at(i).count { it == ')' }
    }
    return ")".repeat(depth.coerceAtLeast(0)) + ";"
}

/** Word [index] of a TypeScript lyric line as it is typed: the word itself an identifier. */
internal fun codeTypescriptWordText(
    word: String,
    index: Int,
    last: Boolean,
    lineIndex: Int,
): String {
    val shape = codeShape(lineIndex)
    val joined = index > 0 &&
        codeTypescriptConnector(shape, index - 1, last = false).isEmpty()
    return codeTypescriptIdentifier(word, capitalise = joined) +
        codeTypescriptConnector(shape, index, last)
}

/** How word [index] of a TypeScript line is coloured: call, member, name. */
internal fun codeTypescriptWordKind(index: Int, lineIndex: Int): CodeTokenKind {
    val shape = codeShape(lineIndex)
    val after = codeTypescriptConnector(shape, index, last = false)
    val before = if (index == 0) {
        ""
    } else {
        codeTypescriptConnector(shape, index - 1, last = false)
    }
    return when {
        after == "(" || after == "()" -> CodeTokenKind.FUNCTION
        before.endsWith(".") -> CodeTokenKind.PROPERTY
        else -> CodeTokenKind.VARIABLE
    }
}

/** The first two lyric words joined as one camelCase name. */
internal fun codeTypescriptName(words: String, fallback: String): String {
    val pieces = words.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (pieces.isEmpty()) return fallback
    return pieces.take(2).mapIndexed { index, piece ->
        codeTypescriptIdentifier(piece, capitalise = index > 0)
    }.joinToString("")
}

/** The syntax colour of [kind] in [language], ARGB on the editor's dark ground. */
internal fun codeTokenColor(language: LyricCodeLanguage, kind: CodeTokenKind): Int =
    when (language) {
        LyricCodeLanguage.JAVASCRIPT -> when (kind) {
            CodeTokenKind.KEYWORD -> 0xFFC792EA.toInt()
            CodeTokenKind.VARIABLE -> 0xFFD6DEEB.toInt()
            CodeTokenKind.FUNCTION -> 0xFF82AAFF.toInt()
            CodeTokenKind.STRING -> 0xFFC3E88D.toInt()
            CodeTokenKind.PROPERTY -> 0xFF7FDBCA.toInt()
            CodeTokenKind.SELECTOR -> 0xFFFFCB6B.toInt()
            CodeTokenKind.TYPE -> 0xFF82AAFF.toInt()
            CodeTokenKind.NUMBER -> 0xFFF78C6C.toInt()
            CodeTokenKind.MACRO -> 0xFFFFCB6B.toInt()
            CodeTokenKind.PUNCTUATION -> 0xFF89DDFF.toInt()
        }
        LyricCodeLanguage.TYPESCRIPT -> when (kind) {
            CodeTokenKind.KEYWORD -> 0xFFC586C0.toInt()
            CodeTokenKind.VARIABLE -> 0xFF9CDCFE.toInt()
            CodeTokenKind.FUNCTION -> 0xFFF97583.toInt()
            CodeTokenKind.STRING -> 0xFFCE9178.toInt()
            CodeTokenKind.PROPERTY -> 0xFF4EC9B0.toInt()
            CodeTokenKind.SELECTOR -> 0xFFFFCB6B.toInt()
            CodeTokenKind.TYPE -> 0xFF4EC9B0.toInt()
            CodeTokenKind.NUMBER -> 0xFFB5CEA8.toInt()
            CodeTokenKind.MACRO -> 0xFFDCDCAA.toInt()
            CodeTokenKind.PUNCTUATION -> 0xFFD4D4D4.toInt()
        }
        LyricCodeLanguage.PYTHON -> when (kind) {
            CodeTokenKind.KEYWORD -> 0xFFFF7B72.toInt()
            CodeTokenKind.VARIABLE -> 0xFFFFA657.toInt()
            CodeTokenKind.FUNCTION -> 0xFFD2A8FF.toInt()
            CodeTokenKind.STRING -> 0xFFA5D6FF.toInt()
            CodeTokenKind.PROPERTY -> 0xFF79C0FF.toInt()
            CodeTokenKind.SELECTOR -> 0xFFFFCB6B.toInt()
            CodeTokenKind.TYPE -> 0xFF7EE787.toInt()
            CodeTokenKind.NUMBER -> 0xFF79C0FF.toInt()
            CodeTokenKind.MACRO -> 0xFFD2A8FF.toInt()
            CodeTokenKind.PUNCTUATION -> 0xFFC9D1D9.toInt()
        }
        LyricCodeLanguage.CSS -> when (kind) {
            CodeTokenKind.KEYWORD -> 0xFFC792EA.toInt()
            CodeTokenKind.VARIABLE -> 0xFFD6DEEB.toInt()
            CodeTokenKind.FUNCTION -> 0xFF82AAFF.toInt()
            CodeTokenKind.STRING -> 0xFFC3E88D.toInt()
            CodeTokenKind.PROPERTY -> 0xFF7FDBCA.toInt()
            CodeTokenKind.SELECTOR -> 0xFFFFCB6B.toInt()
            CodeTokenKind.TYPE -> 0xFF82AAFF.toInt()
            CodeTokenKind.NUMBER -> 0xFFF78C6C.toInt()
            CodeTokenKind.MACRO -> 0xFFFFCB6B.toInt()
            CodeTokenKind.PUNCTUATION -> 0xFF89DDFF.toInt()
        }
        LyricCodeLanguage.RUST -> when (kind) {
            CodeTokenKind.KEYWORD -> 0xFFC792EA.toInt()
            CodeTokenKind.VARIABLE -> 0xFFD6DEEB.toInt()
            CodeTokenKind.FUNCTION -> 0xFFADD7FF.toInt()
            CodeTokenKind.STRING -> 0xFFC3E88D.toInt()
            CodeTokenKind.PROPERTY -> 0xFF7FDBCA.toInt()
            CodeTokenKind.SELECTOR -> 0xFFFFCB6B.toInt()
            CodeTokenKind.TYPE -> 0xFF82AAFF.toInt()
            CodeTokenKind.NUMBER -> 0xFFF78C6C.toInt()
            CodeTokenKind.MACRO -> 0xFFFFCB6B.toInt()
            CodeTokenKind.PUNCTUATION -> 0xFF89DDFF.toInt()
        }
    }
