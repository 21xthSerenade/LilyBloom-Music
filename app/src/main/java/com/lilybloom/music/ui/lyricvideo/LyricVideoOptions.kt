package com.lilybloom.music.ui.lyricvideo

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LYRIC_WORD_LEAD_MS
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.ui.player.LineWindow
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.ShareTimeline
import com.lilybloom.music.ui.player.shareTimeline
import com.lilybloom.music.ui.watermark.WatermarkPosition

/**
 * The choices a lyric video is made from, gathered in one value so the sheet,
 * the preview painter and the exporter cannot disagree about what was picked.
 *
 * This feature sits beside the animated lyrics share rather than inside it:
 * the share card is one fixed composition, while a lyric video is a small
 * studio (style, ratio, background, type, quality) over the same picked lines
 * and the same song segment. Nothing here gates rendering by device or plan;
 * every option is offered to everyone, and the exporter simply does the work.
 */

/** How the words are staged in the frame. */
internal enum class LyricVideoStyle {
    /** One line large in the middle, its neighbours small and dim around it. */
    FOCUS,

    /** Every picked line on screen, the sung one lit word by word. */
    LYRICS,

    /** A player card (sleeve, title, progress) with the words beneath it. */
    PLAYER_CARD,

    /**
     * One song as a single player card filling the frame, the way a pressed
     * control bar opens: large sleeve, title, the words scrolling inside the
     * card, progress and transport glyphs, all on one dark scrim.
     */
    CARD,

    /**
     * A code editor filling the whole frame below an upright glass
     * header pill: each lyric line written as real syntax in
     * [LyricVideoOptions.codeLanguage], typed in monospace with syntax
     * colours and a caret, line numbers down the side, the editor
     * screen staged in depth at [LyricVideoOptions.codeDepthPercent]
     * and leaning at [LyricVideoOptions.codeTiltPercent] while a
     * gentle camera follows the caret. The sleeve, title, artist,
     * timer, progress and watermark stay upright in the pill and over
     * the panel; only the code screen is staged.
     */
    CODE_EDITOR,
}

/**
 * The language the code editor staging writes in. The label is the
 * language's proper name and the file name is what the editor's title
 * bar shows, so neither needs translating.
 */
internal enum class LyricCodeLanguage(val label: String, val fileName: String) {
    JAVASCRIPT("JavaScript", "lyrics.js"),
    TYPESCRIPT("TypeScript", "lyrics.ts"),
    PYTHON("Python", "lyrics.py"),
    CSS("CSS", "lyrics.css"),
    RUST("Rust", "lyrics.rs"),
}


/**
 * How the code editor's camera moves, chosen in the studio's Kartu
 * tab and persisted. Every style is deterministic from the sung
 * line's own stamps, so preview and export move identically and the
 * caret is never chased late; they differ only in how the shot
 * travels while the typing lands on time.
 */
enum class LyricCodeCamera {
    /** Twenty chained camera patterns, one per line. Default. */
    FLEXIBLE,

    /** The final34 shot: horizontal follow, straight push-in. */
    HORIZONTAL,

    /** A deeper push-in holding the caret near the centre. */
    ZOOM_CARET,

    /** A slow, shallow push with a wide gentle drift. */
    CINEMATIC,

    /** A slow orbit around the panel, out and back per line. */
    BULLET_TIME,

    /** The sung line holds its size while the file warps behind it. */
    DOLLY_ZOOM,
    ;

    companion object {
        fun fromName(name: String?): LyricCodeCamera =
            entries.firstOrNull { it.name == name } ?: FLEXIBLE
    }
}

/** What one piece of generated code is, for syntax colouring. */
internal enum class CodeTokenKind {
    KEYWORD,
    VARIABLE,
    FUNCTION,
    STRING,
    PROPERTY,
    SELECTOR,
    TYPE,
    NUMBER,
    MACRO,
    PUNCTUATION,
}

/**
 * One piece of a generated code line: a keyword, a name, a lyric word
 * inside its string, a bracket. [spaceBefore] is whether a space stands
 * before it, so `sing("...")` closes up while `const line01 = "..."`
 * breathes; the painter wraps on these pieces and never breaks before
 * a piece that closes against the one before it.
 */
internal data class CodeSegment(
    val text: String,
    val kind: CodeTokenKind,
    val spaceBefore: Boolean = true,
)

private fun seg(
    text: String,
    kind: CodeTokenKind,
    spaceBefore: Boolean = true,
): CodeSegment = CodeSegment(text, kind, spaceBefore)

/**
 * The generated file is structured the way written code is: lyric
 * lines live inside a wrapping function (a rule, in CSS), an inner
 * block opens partway through, and the closers dedent back level
 * with their openers, with a blank row between functions. Six lyric
 * lines make one function, so the indent walks right as blocks open
 * and back left as they close instead of every line standing at the
 * file's edge as a loose template. Scaffold rows (openers, closers,
 * the blank row) are generated beside the lyric line they belong to
 * and typed on its clock, so the file is built progressively: a
 * line that has not been sung has not been written yet.
 */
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

/**
 * How many indent levels line [lineIndex] stands in: one inside the
 * wrapping function, two inside its inner block, back to one for the
 * function's last line after the inner block closes.
 */
internal fun codeIndentLevel(
    language: LyricCodeLanguage,
    lineIndex: Int,
): Int = when (codeBlockPosition(lineIndex)) {
    2, 3, 4 -> 2
    else -> 1
}

/**
 * When the code screen's opening syntax is typed, as a window ending
 * exactly at the first lyric's onset, or null when there is no breath
 * to type it in.
 *
 * A song whose first picked line lands after an empty intro used to
 * stand as two blank numbered rows for the whole gap, then show the
 * opener and the lyric together. With a real gap — more than the
 * timeline's own head pad — the opener and the first line's prefix
 * type across it, paced by their character count and landing flush
 * on the first word, so the typing fills the silence instead of the
 * silence standing empty. The pace is capped, so a long intro does
 * not type in slow motion: the window simply starts later, and
 * before it the editor stands clean. With no gap the syntax appears
 * whole with the first word; typing it first would only make the
 * lyric late.
 */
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

/**
 * The scaffold rows written immediately before line [lineIndex]: the
 * wrapping function's opener before its first line, the inner
 * block's opener before the third. Empty for the lines between.
 */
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

/**
 * The scaffold rows written immediately after line [lineIndex]: the
 * inner block's closer after the fifth line of a function, the
 * function's own closer and a blank row after its last line. A song
 * that ends mid-function still closes what it opened, so the file
 * never stands unclosed; [totalLines] says where the song ends.
 */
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
        // Python closes by dedent alone; the other languages write
        // the brace back level with its opener.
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
        if (language == LyricCodeLanguage.PYTHON && position == 5) {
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

/**
 * The syntax standing before the lyric words of line [lineIndex] in
 * [language], ending where the opening quote of the lyric string
 * begins. The statement belongs inside its function and inner block,
 * and its shape rotates by position and function so a long song
 * reads as written code, not one template stamped down the screen.
 * Operators breathe (`let line01 = "..."`); calls close up
 * (`emit!("..."`).
 */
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
            // The lyric words themselves are the statement, chained
            // as identifiers; the prefix only stages how it stands.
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
                // The f of the f-string; the lyric's own opening
                // quote lands straight after it.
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
        // The last lyric word already closed the chain.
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

/**
 * One lyric [word] as it stands inside the generated string: the
 * opening quote rides the first word and the closing quote the last,
 * so the string wraps word by word with the vocal's own timing.
 * Quotes and backslashes in the lyric itself are escaped, as the
 * language would require.
 */
internal fun codeLyricWordText(word: String, first: Boolean, last: Boolean): String {
    val escaped = word.replace("\\", "\\\\").replace("\"", "\\\"")
    return (if (first) "\"" else "") + escaped + (if (last) "\"" else "")
}


/** Which statement shape line [lineIndex] takes, shared by prefix and words. */
internal fun codeShape(lineIndex: Int): Int =
    (codeBlockPosition(lineIndex) + codeBlockIndex(lineIndex) * 3) % 6

/**
 * One lyric word as a TypeScript identifier: letters only, first
 * letter lowered, a reserved word capitalised out of the grammar's
 * way. [capitalise] joins it onto the word before as camelCase.
 */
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

/**
 * The connectors standing after each lyric word in TypeScript, by
 * statement shape: member chains, calls, assignments, comparisons
 * and camelCase joins, the way the reference editor writes a lyric
 * as identifiers instead of a string. An empty connector joins the
 * next word on in camelCase. Past the listed connectors the chain
 * keeps alternating argument and member until the line ends.
 */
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

/**
 * Word [index] of a TypeScript lyric line as it is typed: the word
 * itself an identifier, joined to its neighbours by the shape's
 * connector, never quoted. The last word closes whatever the chain
 * opened, so the statement always stands complete.
 */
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

/**
 * The syntax colour of [kind] in [language], ARGB on the editor's dark
 * ground. Each language keeps its own editor's accent habits: Python
 * keywords burn orange-red and its strings run pale blue, CSS
 * selectors stand yellow over teal properties, JavaScript and Rust
 * keep the purple keyword and green string their editors are known by.
 */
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

/** The frame's shape, as width to height. */
internal enum class LyricVideoRatio(val widthParts: Int, val heightParts: Int, val label: String) {
    SQUARE(1, 1, "1:1"),
    PORTRAIT(4, 5, "4:5"),
    STORY(9, 16, "9:16"),
    WIDE(16, 9, "16:9"),
}

/**
 * What the card sits on. The colour grounds are the sleeve's own palette,
 * a colour the listener picked, or a neutral; the artwork grounds lay the
 * sleeve itself across the frame — blurred soft, sharp as photographed,
 * or in mono — under a scrim the words' ink is chosen against, so the
 * sleeve as backdrop is a choice the listener makes rather than the only
 * look on offer. The sleeve is loaded at card resolution, large enough
 * that even the sharp ground stays clean at export size.
 */
internal enum class LyricVideoBackground {
    /** Liquid glass over the sleeve's dominant colours. */
    GLASS,

    /** The sleeve's dominant colour, flat. */
    DOMINANT,

    /** A colour the listener picked. */
    CUSTOM,

    /** One flat colour, following the app's light or dark theme. */
    PLAIN,

    /** The sleeve's palette as a soft gradient. */
    GRADIENT,

    /** The sleeve itself, blurred soft across the whole frame. */
    ARTWORK_BLUR,

    /** The sleeve itself, sharp across the whole frame. */
    ARTWORK_SHARP,

    /** The sleeve itself in black and white, neutral under any card. */
    ARTWORK_MONO,

    /** Near black, with the palette kept to a whisper. */
    NOIR,

    /** Near white, whatever the theme: a porcelain ground. */
    PORCELAIN,

    /** Pale neutral pools of the palette, light in both themes. */
    MESH,
}

/** How the card or panel the words sit in is surfaced. */
internal enum class LyricVideoCardStyle {
    /** Translucent liquid glass: the ground glows through, edged in light. */
    GLASS,

    /** An opaque theme surface. */
    SOLID,

    /** Translucent, tinted with the sleeve's accent. */
    TINTED,

    /** Nearly clear, held by its outline alone. */
    OUTLINE,

    /** Opaque white in both themes, with near-black words. */
    PORCELAIN,

    /** Opaque near black in both themes, with white words. */
    NOIR,

    /** A strong white frost: the ground glows through, words stay dark. */
    FROST,

    /** A dark smoke scrim: the ground glows through, words stay white. */
    SMOKE,
}

/** How the word being sung is staged. */
internal enum class LyricVideoEffect {
    /** Bold ink, nothing more. */
    NONE,

    /** Bold ink with a soft glow and a small lift. */
    GLOW,

    /** Swept across in bold ink as it is sung, karaoke style. */
    KARAOKE,

    /** The sung line rides a gentle wave. */
    WAVE,

    /** The sung word swells as it lands. */
    PULSE,

    /** An ink rule draws itself under the sung word. */
    UNDERLINE,

    /** A marker pill sits behind the sung word, type flipped to match it. */
    HIGHLIGHT,

    /** The sung word rises into place as it fades in, no glow. */
    RISE,

    /** Everything unsung dims away; the sung word alone is lit. */
    SPOTLIGHT,

    /** The sung word catches a moving sheen of its own ink. */
    SHIMMER,
}

/**
 * How long the finished video runs. [AUTO] is the picked passage as sung;
 * the fixed lengths and [CUSTOM] trim a longer passage or hold the last
 * line while the song plays on under it. There is no upper limit on a
 * custom length; the song itself is the only end there is.
 */
internal enum class LyricVideoDuration(val seconds: Int?) {
    AUTO(null),
    S10(10),
    S15(15),
    S30(30),
    CUSTOM(null),
}

/** Export frame rates. Every rate is offered to everyone; none is gated. */
internal enum class LyricVideoFrameRate(val fps: Int) {
    FPS24(24),
    FPS30(30),
    FPS60(60),
    FPS90(90),
    FPS120(120),
}

/**
 * The custom background colours on offer, as ARGB: neutrals first, then
 * muted tones that sit quietly under white or near-black words. No
 * saturated violet or pink — the ground is a stage, not the show.
 */
internal val LYRIC_VIDEO_CUSTOM_COLORS: List<Int> = listOf(
    0xFFF8FAFC.toInt(), // near white
    0xFFE7E2D9.toInt(), // porcelain sand
    0xFFD6D3CE.toInt(), // stone
    0xFF8A8D91.toInt(), // mid grey
    0xFF3A3D42.toInt(), // charcoal
    0xFF111114.toInt(), // near black
    0xFF0F766E.toInt(), // muted teal
    0xFF33546D.toInt(), // slate blue
    0xFF5B6236.toInt(), // olive
    0xFF8C4A32.toInt(), // clay
)

/**
 * The face the words are set in: the app's bundled faces, the families
 * Android ships on every device, or a font file the listener imported
 * (see ImportedFonts, shared with the player, island and poster). Every
 * choice is offered to everyone; a family a device lacks falls back to
 * its sans rather than disappearing from the list.
 */
internal enum class LyricVideoFont {
    /** The app's own display face. */
    APP,

    /** The bundled serif, for a quieter card. */
    SERIF,

    /** Whatever sans the device ships. */
    SYSTEM,

    /** The system sans at its light cut. */
    SANS_LIGHT,

    /** The system sans at its medium cut. */
    SANS_MEDIUM,

    /** The condensed sans, for long lines in a narrow card. */
    CONDENSED,

    /** The condensed sans at its light cut. */
    CONDENSED_LIGHT,

    /** The system serif. */
    SYSTEM_SERIF,

    /** Monospace, typewriter style. */
    MONO,

    /** The system cursive hand. */
    CURSIVE,

    /** The casual hand Android ships. */
    CASUAL,

    /** Small caps, where the device carries them. */
    SMALL_CAPS,

    /** The listener's imported TTF/OTF, at [LyricVideoOptions.importedFontPath]. */
    IMPORTED,
}

/** This face's id in the shared lyric font catalog (see ImportedFonts). */
internal val LyricVideoFont.catalogId: String
    get() = when (this) {
        LyricVideoFont.APP -> "app"
        LyricVideoFont.SERIF -> "serif"
        LyricVideoFont.SYSTEM -> "system"
        LyricVideoFont.SANS_LIGHT -> "sans-light"
        LyricVideoFont.SANS_MEDIUM -> "sans-medium"
        LyricVideoFont.CONDENSED -> "condensed"
        LyricVideoFont.CONDENSED_LIGHT -> "condensed-light"
        LyricVideoFont.SYSTEM_SERIF -> "system-serif"
        LyricVideoFont.MONO -> "mono"
        LyricVideoFont.CURSIVE -> "cursive"
        LyricVideoFont.CASUAL -> "casual"
        LyricVideoFont.SMALL_CAPS -> "small-caps"
        LyricVideoFont.IMPORTED -> "imported"
    }

/** The lyric video face for a shared catalog id, app face when unknown. */
internal fun lyricVideoFontForCatalogId(id: String): LyricVideoFont =
    LyricVideoFont.entries.firstOrNull { it.catalogId == id } ?: LyricVideoFont.APP

/** How heavy the words are set. */
internal enum class LyricVideoWeight(val cssWeight: Int) {
    REGULAR(400),
    MEDIUM(500),
    SEMIBOLD(600),
    BOLD(700),
    HEAVY(800),
}

/**
 * Output size, named by its short side the way story tools name it.
 * The bitrate is the 60 fps rate; other frame rates scale from it
 * (see [LyricVideoOptions.bitrate]). A lyric video is text over a
 * mostly still ground, so 6 Mbps at 1080p60 keeps the code crisp
 * with headroom while a 30 second export lands near 23 MB instead
 * of the 46 MB the old 12 Mbps produced; 720p carries half of it.
 */
internal enum class LyricVideoQuality(val shortSide: Int, val label: String, val bitrate: Int) {
    P720(720, "720p", 3_000_000),
    P1080(1080, "1080p", 6_000_000),
}

internal data class LyricVideoOptions(
    val style: LyricVideoStyle = LyricVideoStyle.FOCUS,
    val ratio: LyricVideoRatio = LyricVideoRatio.STORY,
    val background: LyricVideoBackground = LyricVideoBackground.GLASS,
    val cardStyle: LyricVideoCardStyle = LyricVideoCardStyle.GLASS,
    val effect: LyricVideoEffect = LyricVideoEffect.GLOW,

    /**
     * How the sung line moves, the same shared choice the player and the
     * floating lyrics stage. The studio opens at the persisted style and
     * picking another in the effects tab writes it back, so the video
     * and the player never disagree for long. It composes with [effect]:
     * the effect stages the sung word's ink, the motion stages its
     * travel. In the code editor staging the typed syntax is inherent,
     * and a motion style still stages the active line's words over it.
     */
    val motionStyle: LyricMotionStyle = LyricMotionStyle.KaraokeSweep,

    /**
     * How far the code editor screen leans, as a signed percent: 0
     * upright, the ends leaning fully either way, opening at the
     * persisted lean. Only the code screen turns; the artwork, title,
     * artist and watermark stay upright in preview and export alike,
     * which read this one value through the same painter.
     */
    val codeTiltPercent: Int = DEFAULT_CODE_TILT_PERCENT,

    /**
     * How strongly the code editor screen is staged in depth, as a
     * signed percent: 0 flat, the ends at full perspective either way
     * (negative mirrors it), opening at the persisted depth. It
     * composes with [codeTiltPercent]'s lean; both at 0 stand the
     * full-frame editor exactly upright and flat. Only the code
     * screen is staged; the header pill and watermark never move.
     */
    val codeDepthPercent: Int = DEFAULT_CODE_DEPTH_PERCENT,

    /**
     * The language the code editor staging writes its syntax in. It
     * rides the options like every other look choice, so picking
     * another language rebuilds the preview painter (its wrapped code
     * rows are measured from the generated syntax) and the exporter
     * builds from the same value.
     */
    val codeLanguage: LyricCodeLanguage = LyricCodeLanguage.JAVASCRIPT,

    /** How the code camera moves; persisted, preview and export alike. */
    val codeCamera: LyricCodeCamera = LyricCodeCamera.FLEXIBLE,
    /**
     * How strongly the effect stages the sung word, 0 to 2. The middle,
     * 1, is the strength the effects were tuned at; the slider shows it
     * as a signed percent with that middle at 0%, left weaker, right
     * stronger. Preview and export read the same value.
     */
    val effectIntensity: Float = 1f,
    val font: LyricVideoFont = LyricVideoFont.APP,
    /** The imported font's file, when [font] is IMPORTED. Absolute path. */
    val importedFontPath: String? = null,
    val weight: LyricVideoWeight = LyricVideoWeight.BOLD,
    val quality: LyricVideoQuality = LyricVideoQuality.P1080,
    val duration: LyricVideoDuration = LyricVideoDuration.AUTO,
    /** The listener's own length in seconds, when [duration] is CUSTOM. */
    val customDurationSeconds: Int = 20,
    val frameRate: LyricVideoFrameRate = LyricVideoFrameRate.FPS60,
    /** The picked ground colour, when [background] is CUSTOM. ARGB. */
    val customColor: Int = LYRIC_VIDEO_CUSTOM_COLORS.first(),
    /**
     * Where the mandatory LilyBloom Music watermark pill stands. The
     * mark itself is not a choice and the painter always draws it;
     * only its template position can move, shared with the poster
     * studio through one persisted preference. It rides on the
     * options, so the 720p preview painter and the export painter,
     * both built from these options, draw it in the same place.
     */
    val watermarkPosition: WatermarkPosition = WatermarkPosition.BOTTOM_CENTER,
) {
    /** The length asked for, or null when the passage sets it. */
    val targetDurationMs: Long?
        get() = when (duration) {
            LyricVideoDuration.AUTO -> null
            LyricVideoDuration.CUSTOM ->
                customDurationSeconds.coerceAtLeast(MIN_CUSTOM_SECONDS) * 1000L
            else -> duration.seconds!! * 1000L
        }

    /** Encoder bitrate for the quality, scaled with the frame rate. */
    val bitrate: Int
        get() = (quality.bitrate.toLong() * frameRate.fps / 60L)
            .coerceIn(2_000_000L, 40_000_000L).toInt()

    /** Frame width in pixels for [quality] (even, as H.264 requires). */
    val width: Int get() = frameSize().first

    /** Frame height in pixels for [quality] (even, as H.264 requires). */
    val height: Int get() = frameSize().second

    private fun frameSize(): Pair<Int, Int> {
        val short = quality.shortSide
        val w: Int
        val h: Int
        if (ratio.widthParts <= ratio.heightParts) {
            w = short
            h = short * ratio.heightParts / ratio.widthParts
        } else {
            h = short
            w = short * ratio.widthParts / ratio.heightParts
        }
        return (w and 1.inv()) to (h and 1.inv())
    }
}

/** One word of a line and the stretch of the track it is sung over. */
internal data class TimedWord(val text: String, val startMs: Long, val endMs: Long)

/**
 * [line]'s words with a time for each, so the highlight can travel word by
 * word.
 *
 * Providers with word sync (Apple TTML, BetterLyrics, rich sync) already say
 * when every word lands, and those stamps are used as they are. A line-synced
 * provider only stamps the line, so the line's span is shared out between its
 * words in proportion to their length: a long word holds the highlight longer
 * than a short one, which reads close to how the line is actually sung. An
 * unsynced line has no span to share, so its words all sit at zero and the
 * painter draws the line lit rather than pretending to follow a vocal.
 */
internal fun timedWords(line: LyricsShareLine): List<TimedWord> {
    val synced = line.timing?.words.orEmpty().filter { it.text.isNotBlank() }
    if (synced.isNotEmpty()) {
        // Word-sync providers carry the separator inside the word
        // ("word "), and the painter lays its own single space
        // between words: kept, the two stack into a double space.
        return synced.map {
            TimedWord(
                it.text.trim().replace(Regex("\\s+"), " "),
                it.startMs,
                maxOf(it.endMs, it.startMs + 1),
            )
        }
    }
    val words = line.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val start = line.startMs ?: line.timing?.timeMs ?: return words.map { TimedWord(it, 0L, 0L) }
    val end = (line.endMs ?: line.timing?.sungUntilMs ?: (start + words.size * 400L))
        .coerceAtLeast(start + words.size)
    // One extra unit per word for the breath between words, so the last word
    // does not swallow the whole tail of the line.
    val weights = words.map { it.length + 1 }
    val total = weights.sum().coerceAtLeast(1)
    var cursor = start
    return words.mapIndexed { index, word ->
        val span = if (index == words.lastIndex) {
            end - cursor
        } else {
            (end - start) * weights[index] / total
        }.coerceAtLeast(1L)
        TimedWord(word, cursor, cursor + span).also { cursor += span }
    }
}

/**
 * [lines] on the player's lyric-offset timeline.
 *
 * The offset's sign matches the player: positive delays the lyrics,
 * so every lyric stamp moves later by the offset while the audio
 * segment, progress and timer stay exactly where they were. The
 * preview and the export painter both draw these shifted lines, so
 * the correction the listener set in the player is the correction
 * baked into the video. Word, syllable, background-vocal and
 * timing-source stamps move with their line; nothing is clamped, so
 * a negative offset can legitimately start a line before the picked
 * segment, exactly as the player's advanced lyric clock does.
 */
internal fun shiftedLyricsShareLines(
    lines: List<LyricsShareLine>,
    offsetMs: Int,
): List<LyricsShareLine> {
    // The word lead rides under the user's offset: stamps move
    // earlier by the lead, later by a positive offset, once.
    val shift = offsetMs.toLong() - LYRIC_WORD_LEAD_MS
    fun LyricLine.shifted(): LyricLine = copy(
        timeMs = timeMs + shift,
        words = words.map { word ->
            word.copy(
                startMs = word.startMs + shift,
                endMs = word.endMs + shift,
                syllables = word.syllables.map { syllable ->
                    syllable.copy(
                        startMs = syllable.startMs + shift,
                        endMs = syllable.endMs + shift,
                    )
                },
            )
        },
        sungUntilMs = sungUntilMs?.plus(shift),
        background = background?.shifted(),
        timingSource = timingSource?.shifted(),
    )
    return lines.map { line ->
        line.copy(
            startMs = line.startMs?.plus(shift),
            endMs = line.endMs?.plus(shift),
            timing = line.timing?.shifted(),
        )
    }
}

/**
 * Which of [lines] is active at track [positionMs]: the last one whose
 * lead has landed, or the first when the vocal has not reached any of
 * them yet. The stamps already carry the word lead and the user
 * offset, so a line activates its lead beyond the sweep before its
 * stamp, capped on dense lines so the outgoing line is not demoted
 * before it is sung. Gap markers are not in [lines] here; the studio
 * works on sung lines only.
 */
internal fun activeLineIndex(lines: List<LyricsShareLine>, positionMs: Long): Int =
    activeLineIndex(lines, positionMs.toFloat())

/**
 * The same, at sub-millisecond precision: a line becomes active on the
 * first frame whose timestamp reaches its activation, not up to a
 * whole millisecond of frame time later.
 */
internal fun activeLineIndex(lines: List<LyricsShareLine>, positionMs: Float): Int {
    if (lines.isEmpty()) return -1
    var active = 0
    var previousStartMs: Long? = null
    lines.forEachIndexed { index, line ->
        val start = line.startMs ?: line.timing?.timeMs ?: return@forEachIndexed
        if (positionMs >= lyricLineActivationMs(previousStartMs, start)) {
            active = index
        }
        previousStartMs = start
    }
    return active
}

/** The shortest custom length the stepper offers; there is no longest. */
internal const val MIN_CUSTOM_SECONDS = 3

/** A song's stated length ("3:45", "1:02:03") in milliseconds, or null. */
internal fun songDurationMs(durationText: String?): Long? {
    val parts = durationText?.trim()?.split(':')?.map { it.toLongOrNull() ?: return null }
        ?: return null
    if (parts.isEmpty() || parts.size > 3 || parts.any { it < 0L }) return null
    return parts.fold(0L) { total, part -> total * 60L + part } * 1000L
}

/**
 * The picked passage on the video's clock, at the length asked for.
 *
 * The share timeline's own three-minute safety stop does not apply here: a
 * lyric video is as long as its picked lines (or its custom length) say,
 * with no cap. A fixed length shorter than the passage trims the stretches
 * that play; a longer one holds the last line while the song plays on
 * under it, stopping at the song's own end when that is known, so the
 * audio cut never asks past the track. Null when the lines carry no
 * timing, exactly as [shareTimeline] leaves unsynced lyrics.
 */
internal fun lyricVideoTimeline(
    lines: List<LyricsShareLine>,
    targetDurationMs: Long?,
    songDurationMs: Long? = null,
): ShareTimeline? {
    val timeline = shareTimeline(lines, maxMs = Long.MAX_VALUE / 4L) ?: return null
    if (targetDurationMs == null || targetDurationMs == timeline.durationMs) return timeline
    if (targetDurationMs < timeline.durationMs) {
        val segments = mutableListOf<Pair<Long, Long>>()
        var left = targetDurationMs
        for ((start, end) in timeline.segments) {
            if (left <= 0L) break
            val kept = minOf(end - start, left)
            if (kept > 0L) segments += start to (start + kept)
            left -= kept
        }
        val limitUs = targetDurationMs * 1000L
        val windows = timeline.windows.mapNotNull { window ->
            if (window.fromUs >= limitUs) null
            else LineWindow(window.line, window.fromUs, minOf(window.toUs, limitUs))
        }
        return ShareTimeline(segments, windows, targetDurationMs)
    }
    val last = timeline.segments.lastOrNull() ?: return timeline
    val room = songDurationMs?.let { (it - last.second).coerceAtLeast(0L) }
    val extension = minOf(targetDurationMs - timeline.durationMs, room ?: Long.MAX_VALUE)
    if (extension <= 0L) return timeline
    val segments = timeline.segments.dropLast(1) + (last.first to last.second + extension)
    val windows = timeline.windows.mapIndexed { index, window ->
        if (index == timeline.windows.lastIndex) {
            LineWindow(window.line, window.fromUs, window.toUs + extension * 1000L)
        } else {
            window
        }
    }
    return ShareTimeline(segments, windows, timeline.durationMs + extension)
}

/** The code screen's opening lean, before the slider is touched. */
internal const val DEFAULT_CODE_TILT_PERCENT = 0

/** The code screen's opening depth, before the slider is touched. */
internal const val DEFAULT_CODE_DEPTH_PERCENT = 0

/**
 * The lean a percent means, in degrees of screen rotation. The ends of
 * the slider lean far enough to read as a staged screen without tipping
 * the words out of the frame; the middle is upright.
 */
internal fun codeTiltDegrees(percent: Int): Float =
    percent.coerceIn(-100, 100) / 100f * MAX_CODE_TILT_DEGREES

/** The fullest lean either end of the slider asks for. */
internal const val MAX_CODE_TILT_DEGREES = 16f
