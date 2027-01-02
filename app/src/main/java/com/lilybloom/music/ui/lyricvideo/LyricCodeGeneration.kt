package com.lilybloom.music.ui.lyricvideo

internal fun seg(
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
internal fun codeBlockIndex(lineIndex: Int): Int =
    lineIndex / CODE_LINES_PER_FUNCTION

/** The numbered name line [lineIndex] declares: line01, lyric02, verse03. */
internal fun codeName(prefix: String, lineIndex: Int): String =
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
    // The whole intro is typing time, from its first moment until just
    // before the first lyric, so the screen is never idle while music
    // plays and the lyric itself still lands exactly on its stamp.
    return segmentStartMs to
        (firstLyricMs - CODE_TYPING_END_LEAD_MS)
            .coerceAtLeast(segmentStartMs + 1L)
}

/**
 * When the non-lyric code between two sung lines is typed.
 *
 * A gap longer than [CODE_INSTRUMENTAL_MIN_GAP_MS] is an instrumental:
 * typing starts the moment the previous lyric ends, spreads across the
 * whole gap at whatever pace that gap dictates, and finishes just
 * before the next lyric. Shorter pauses keep the ordinary quick
 * opening just before the next line.
 */
internal fun codeInstrumentalTypingWindow(
    previousLyricEndMs: Long,
    nextLyricStartMs: Long,
    bridgeChars: Int,
): Pair<Long, Long>? {
    val gap = nextLyricStartMs - previousLyricEndMs
    if (gap <= CODE_INSTRUMENTAL_MIN_GAP_MS || bridgeChars <= 0) {
        return null
    }
    return previousLyricEndMs to
        (nextLyricStartMs - CODE_TYPING_END_LEAD_MS)
            .coerceAtLeast(previousLyricEndMs + 1L)
}

/** Shortest silence worth typing the opener into, past the head pad. */
internal const val CODE_OPENING_MIN_GAP_MS = 600L

/** A pause longer than this is an instrumental, typed through whole. */
internal const val CODE_INSTRUMENTAL_MIN_GAP_MS = 1_200L

/** Non-lyric typing lands this long before the lyric it leads into. */
internal const val CODE_TYPING_END_LEAD_MS = 180L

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

internal val CODE_RESERVED = setOf(
    "if", "else", "for", "while", "return", "const", "let", "var",
    "function", "class", "match", "async", "await", "def", "fn",
    "mut", "use", "in", "is", "and", "or", "not", "true", "false",
    "object", "trait", "my", "sub", "package", "module", "struct",
    "begin", "end", "local",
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
    val property = CodeTokenKind.PROPERTY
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
                LyricCodeLanguage.KOTLIN -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("suspend", kw, spaceBefore = false), seg("fun", kw), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(0, seg("fun", kw, spaceBefore = false), seg(codeName("chorus", lineIndex), function), seg("(", punct, spaceBefore = false), seg("heart", variable, spaceBefore = false), seg(":", punct, spaceBefore = false), seg("Heart", type), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.GO -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("func", kw, spaceBefore = false), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(0, seg("func", kw, spaceBefore = false), seg(codeName("chorus", lineIndex), function), seg("(", punct, spaceBefore = false), seg("heart", variable, spaceBefore = false), seg("*Heart", type), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.JAVA -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("static", kw, spaceBefore = false), seg("void", type), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(0, seg("static", kw, spaceBefore = false), seg("String", type), seg(codeName("chorus", lineIndex), function), seg("(", punct, spaceBefore = false), seg("Heart", type, spaceBefore = false), seg("heart", variable), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.CPP -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("void", type, spaceBefore = false), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(0, seg("std::string", type, spaceBefore = false), seg(codeName("chorus", lineIndex), function), seg("(", punct, spaceBefore = false), seg("const", kw, spaceBefore = false), seg("Heart&", type), seg("heart", variable), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.PHP -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("function", kw, spaceBefore = false), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(0, seg("function", kw, spaceBefore = false), seg(codeName("chorus", lineIndex), function), seg("(", punct, spaceBefore = false), seg("$" + "heart", variable, spaceBefore = false), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.SWIFT -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("func", kw, spaceBefore = false), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("async", kw), seg("{", punct))
                } else {
                    scaffoldRow(0, seg("func", kw, spaceBefore = false), seg(codeName("chorus", lineIndex), function), seg("(", punct, spaceBefore = false), seg("heart", variable, spaceBefore = false), seg(":", punct, spaceBefore = false), seg("Heart", type), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.RUBY -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("def", kw, spaceBefore = false), seg(codeName("verse_", lineIndex), function))
                } else {
                    scaffoldRow(0, seg("def", kw, spaceBefore = false), seg(codeName("chorus_", lineIndex), function), seg("(", punct, spaceBefore = false), seg("heart", variable, spaceBefore = false), seg(")", punct, spaceBefore = false))
                }
                LyricCodeLanguage.SQL -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("--", punct, spaceBefore = false), seg(codeName("verse", lineIndex), function))
                } else {
                    scaffoldRow(0, seg("BEGIN", kw, spaceBefore = false), seg(";", punct, spaceBefore = false))
                }
                LyricCodeLanguage.HTML -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("<section", selector, spaceBefore = false), seg("class=", property), seg("\"verse\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
                } else {
                    scaffoldRow(0, seg("<article", selector, spaceBefore = false), seg("class=", property), seg("\"chorus\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
                }
                LyricCodeLanguage.BASH -> if (block % 2 == 0) {
                    scaffoldRow(0, seg(codeName("verse_", lineIndex), function, spaceBefore = false), seg("()", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(0, seg(codeName("chorus_", lineIndex), function, spaceBefore = false), seg("()", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.C -> scaffoldRow(0, seg("void", type, spaceBefore = false), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.CSHARP -> scaffoldRow(0, seg("async", kw, spaceBefore = false), seg("Task", type), seg(codeName("Verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.DART -> scaffoldRow(0, seg("Future", type, spaceBefore = false), seg("<void>", punct, spaceBefore = false), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("async", kw), seg("{", punct))
                LyricCodeLanguage.LUA -> scaffoldRow(0, seg("local", kw, spaceBefore = false), seg("function", kw), seg(codeName("verse_", lineIndex), function), seg("()", punct, spaceBefore = false))
                LyricCodeLanguage.HASKELL -> scaffoldRow(0, seg(codeName("verse", lineIndex), function, spaceBefore = false), seg("::", punct), seg("IO", type), seg("()", punct, spaceBefore = false))
                LyricCodeLanguage.ELIXIR -> scaffoldRow(0, seg("def", kw, spaceBefore = false), seg(codeName("verse_", lineIndex), function), seg("do", kw))
                LyricCodeLanguage.ZIG -> scaffoldRow(0, seg("fn", kw, spaceBefore = false), seg(codeName("verse", lineIndex), function), seg("()", punct, spaceBefore = false), seg("!void", type), seg("{", punct))
                LyricCodeLanguage.OBJC -> scaffoldRow(0, seg("-", punct, spaceBefore = false), seg("(void)", type), seg(codeName("verse", lineIndex), function), seg("{", punct))
                LyricCodeLanguage.SCSS -> scaffoldRow(0, seg("@media", kw, spaceBefore = false), seg("(min-width:", punct), seg("600px", CodeTokenKind.NUMBER), seg(")", punct, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.GRAPHQL -> scaffoldRow(0, seg("query", kw, spaceBefore = false), seg(codeName("Verse", lineIndex), function), seg("{", punct))
                LyricCodeLanguage.YAML -> scaffoldRow(0, seg(codeName("song_", lineIndex), property, spaceBefore = false), seg(":", punct, spaceBefore = false))
                LyricCodeLanguage.ASSEMBLY -> scaffoldRow(0, seg(codeName("verse_", lineIndex), selector, spaceBefore = false), seg(":", punct, spaceBefore = false))
                LyricCodeLanguage.SCALA -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("object", kw, spaceBefore = false), seg("Lyrics", type), seg("{", punct))
                } else {
                    scaffoldRow(0, seg("def", kw, spaceBefore = false), seg(codeName("chorus", lineIndex), function), seg("(", punct, spaceBefore = false), seg("heart", variable, spaceBefore = false), seg(":", punct, spaceBefore = false), seg("Heart", type), seg("):", punct, spaceBefore = false), seg("Unit", type), seg("=", punct), seg("{", punct))
                }
                LyricCodeLanguage.PERL -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("use", kw, spaceBefore = false), seg("strict", function), seg(";", punct, spaceBefore = false), seg("sub", kw), seg(codeName("verse_", lineIndex), function), seg("{", punct))
                } else {
                    scaffoldRow(0, seg("use", kw, spaceBefore = false), seg("warnings", function), seg(";", punct, spaceBefore = false), seg("sub", kw), seg(codeName("chorus_", lineIndex), function), seg("{", punct), seg("my", kw), seg("(\$heart)", variable), seg("=", punct), seg("@_", variable), seg(";", punct, spaceBefore = false))
                }
                LyricCodeLanguage.JULIA -> if (block % 2 == 0) {
                    scaffoldRow(0, seg("function", kw, spaceBefore = false), seg(codeName("verse_", lineIndex), function), seg("()", punct, spaceBefore = false))
                } else {
                    scaffoldRow(0, seg("function", kw, spaceBefore = false), seg(codeName("chorus_", lineIndex), function), seg("(", punct, spaceBefore = false), seg("heart", variable, spaceBefore = false), seg(")", punct, spaceBefore = false))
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
                LyricCodeLanguage.KOTLIN -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg(ident, variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("isOpen", function, spaceBefore = false), seg(")", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(1, seg("for", kw, spaceBefore = false), seg("(", punct), seg("line", variable, spaceBefore = false), seg("in", kw), seg("verses", variable), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.GO -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg(ident, variable), seg(".", punct, spaceBefore = false), seg("IsOpen", function, spaceBefore = false), seg("()", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(1, seg("for", kw, spaceBefore = false), seg("_,", variable), seg("line", variable), seg(":=", punct), seg("range", kw), seg("verses", variable), seg("{", punct))
                }
                LyricCodeLanguage.JAVA -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg(ident, variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("isOpen", function, spaceBefore = false), seg("())", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(1, seg("for", kw, spaceBefore = false), seg("(", punct), seg("var", kw, spaceBefore = false), seg("line", variable), seg(":", punct), seg("verses", variable), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.CPP -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg(ident, variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("is_open", function, spaceBefore = false), seg("())", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(1, seg("for", kw, spaceBefore = false), seg("(", punct), seg("const", kw, spaceBefore = false), seg("auto&", type), seg("line", variable), seg(":", punct), seg("verses", variable), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.PHP -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg("$" + ident, variable, spaceBefore = false), seg("->", punct, spaceBefore = false), seg("isOpen", function, spaceBefore = false), seg("())", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(1, seg("foreach", kw, spaceBefore = false), seg("(", punct), seg("$" + "verses", variable, spaceBefore = false), seg("as", kw), seg("$" + "line", variable), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.SWIFT -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg(ident, variable), seg(".", punct, spaceBefore = false), seg("isOpen", function, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(1, seg("for", kw, spaceBefore = false), seg("line", variable), seg("in", kw), seg("verses", variable), seg("{", punct))
                }
                LyricCodeLanguage.RUBY -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg(ident, variable), seg(".", punct, spaceBefore = false), seg("open?", function, spaceBefore = false))
                } else {
                    scaffoldRow(1, seg("verses", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("each", function, spaceBefore = false), seg("do", kw), seg("|line|", variable))
                }
                LyricCodeLanguage.SQL -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("WHERE", kw, spaceBefore = false), seg("heart", property), seg("=", punct), seg("'open'", CodeTokenKind.STRING))
                } else {
                    scaffoldRow(1, seg("ORDER", kw, spaceBefore = false), seg("BY", kw), seg("line", property))
                }
                LyricCodeLanguage.HTML -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("<div", selector, spaceBefore = false), seg("class=", property), seg("\"lyrics\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
                } else {
                    scaffoldRow(1, seg("<ul", selector, spaceBefore = false), seg("class=", property), seg("\"verses\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
                }
                LyricCodeLanguage.BASH -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("[[", punct), seg("-n", kw), seg("$" + ident, variable), seg("]];", punct), seg("then", kw))
                } else {
                    scaffoldRow(1, seg("for", kw, spaceBefore = false), seg("line", variable), seg("in", kw), seg("\"$" + "{verses[@]}\"", CodeTokenKind.STRING), seg(";", punct, spaceBefore = false), seg("do", kw))
                }
                LyricCodeLanguage.C -> scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg(ident, variable, spaceBefore = false), seg(")", punct, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.CSHARP -> scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg(ident, variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("IsOpen", function, spaceBefore = false), seg(")", punct, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.DART -> scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg(ident, variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("isOpen", function, spaceBefore = false), seg(")", punct, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.LUA -> scaffoldRow(1, seg("if", kw, spaceBefore = false), seg(ident, variable), seg("then", kw))
                LyricCodeLanguage.HASKELL -> scaffoldRow(1, seg("case", kw, spaceBefore = false), seg("heart", variable), seg("of", kw))
                LyricCodeLanguage.ELIXIR -> scaffoldRow(1, seg("if", kw, spaceBefore = false), seg(ident, variable), seg("do", kw))
                LyricCodeLanguage.ZIG -> scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg(ident, variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("is_open", function, spaceBefore = false), seg(")", punct, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.OBJC -> scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg("[heart", variable, spaceBefore = false), seg("isOpen", function), seg("])", punct, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.SCSS -> scaffoldRow(1, seg(codeName(".verse-", lineIndex) + ":hover", selector, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.GRAPHQL -> scaffoldRow(1, seg("lyrics", property, spaceBefore = false), seg("{", punct))
                LyricCodeLanguage.YAML -> scaffoldRow(1, seg("verses", property, spaceBefore = false), seg(":", punct, spaceBefore = false))
                LyricCodeLanguage.ASSEMBLY -> scaffoldRow(1, seg("cmp", kw, spaceBefore = false), seg("rax,", variable), seg("0", CodeTokenKind.NUMBER), seg(";", punct, spaceBefore = false), seg("je", kw), seg("done", function))
                LyricCodeLanguage.SCALA -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("def", kw, spaceBefore = false), seg(codeName("verse", lineIndex), function), seg("():", punct, spaceBefore = false), seg("Unit", type), seg("=", punct), seg("{", punct))
                } else {
                    scaffoldRow(1, seg("for", kw, spaceBefore = false), seg("(", punct), seg("line", variable, spaceBefore = false), seg("<-", punct), seg("verses", variable), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.PERL -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("(", punct), seg("$" + ident, variable, spaceBefore = false), seg(")", punct, spaceBefore = false), seg("{", punct))
                } else {
                    scaffoldRow(1, seg("foreach", kw, spaceBefore = false), seg("my", kw), seg("$" + "line", variable), seg("(", punct), seg("@verses", variable, spaceBefore = false), seg(")", punct, spaceBefore = false), seg("{", punct))
                }
                LyricCodeLanguage.JULIA -> if (block % 2 == 0) {
                    scaffoldRow(1, seg("if", kw, spaceBefore = false), seg("isopen", function), seg("(", punct, spaceBefore = false), seg(ident, variable, spaceBefore = false), seg(")", punct, spaceBefore = false))
                } else {
                    scaffoldRow(1, seg("for", kw, spaceBefore = false), seg("line", variable), seg("in", kw), seg("verses", variable))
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
        when (language) {
            LyricCodeLanguage.PYTHON, LyricCodeLanguage.SQL,
            LyricCodeLanguage.YAML, LyricCodeLanguage.ASSEMBLY,
            LyricCodeLanguage.HASKELL -> Unit
            LyricCodeLanguage.RUBY, LyricCodeLanguage.LUA,
            LyricCodeLanguage.ELIXIR, LyricCodeLanguage.JULIA ->
                rows += scaffoldRow(
                    indent, seg("end", kw, spaceBefore = false),
                )
            LyricCodeLanguage.HTML -> rows += scaffoldRow(
                indent,
                seg(
                    if (indent == 0) "</section>" else "</div>",
                    CodeTokenKind.SELECTOR, spaceBefore = false,
                ),
            )
            LyricCodeLanguage.BASH -> rows += scaffoldRow(
                indent,
                seg(
                    if (indent == 0) "}" else "fi",
                    kw, spaceBefore = false,
                ),
            )
            else -> rows += scaffoldRow(
                indent, seg("}", punct, spaceBefore = false),
            )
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

