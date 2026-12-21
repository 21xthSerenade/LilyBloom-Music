package com.lilybloom.music.ui.lyricvideo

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
    PYTHON("Python", "lyrics.py"),
    CSS("CSS", "lyrics.css"),
    RUST("Rust", "lyrics.rs"),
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
 * Which statement shape line [lineIndex] takes. Six shapes cycle, so
 * the file reads as written code (a declaration, an awaited call, a
 * typed declaration, a function, a condition, an export or match)
 * rather than one template stamped down the screen. Prefix, suffix
 * and indent read the same index, so they always agree.
 */
private fun codeTemplate(lineIndex: Int): Int = ((lineIndex % 12) + 12) % 12

/** The numbered name line [lineIndex] declares: line01, lyric02, verse03. */
private fun codeName(prefix: String, lineIndex: Int): String =
    prefix + (lineIndex + 1).toString().padStart(2, '0')

/**
 * How many indent levels line [lineIndex] stands in: the call inside
 * a block, the keyframe's inner rule and the match arm sit one level
 * in, the rest stand at the file's edge, the way written code does.
 */
internal fun codeIndentLevel(
    language: LyricCodeLanguage,
    lineIndex: Int,
): Int = when (codeTemplate(lineIndex)) {
    1, 4, 7, 10 -> 1
    3, 8 -> if (language == LyricCodeLanguage.CSS) 1 else 0
    11 -> 2
    else -> 0
}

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

/**
 * The syntax standing before the lyric words of line [lineIndex] in
 * [language], ending where the opening quote of the lyric string
 * begins. Operators and assignments breathe (`const line01 = "..."`,
 * `if (line05 === "...")`); calls close up (`sing("...")`). Examples,
 * lyric aside:
 * JavaScript `const line01 = "`, `await emit("`, `let lyric03 = "`,
 * `function verse04() { return "`, `if (line05 === "`,
 * `export const verse06 = () => "`;
 * Python `line01 = "`, `sing("`, `lyric_03: str = "`,
 * `async def verse04(): return "`, `print(f"`, `if line06 == "`;
 * CSS `.line-01 { content: "`, `.lyric-02::after { content: "`,
 * `#verse-03 { --lyric: "`, `@keyframes verse04 { 50% { content: "`,
 * `.line-05 { content: var(--lyric, "`,
 * `.lyric-06::before { content: "`;
 * Rust `let line01 = "`, `emit!("`, `let mut lyric03: &str = "`,
 * `fn verse04() -> &'static str { "`, `match verse05 { _ => "`,
 * `const VERSE06: &str = "`.
 */
private fun codePrefixBase(
    language: LyricCodeLanguage,
    lineIndex: Int,
): List<CodeSegment> {
    val kw = CodeTokenKind.KEYWORD
    val variable = CodeTokenKind.VARIABLE
    val function = CodeTokenKind.FUNCTION
    val punct = CodeTokenKind.PUNCTUATION
    val property = CodeTokenKind.PROPERTY
    val selector = CodeTokenKind.SELECTOR
    return when (language) {
        LyricCodeLanguage.JAVASCRIPT -> when (codeTemplate(lineIndex)) {
            0 -> listOf(
                seg("const", kw, spaceBefore = false),
                seg(codeName("line", lineIndex), variable),
                seg("=", punct),
            )
            1 -> listOf(
                seg("await", kw, spaceBefore = false),
                seg("emit", function),
                seg("(", punct, spaceBefore = false),
            )
            2 -> listOf(
                seg("let", kw, spaceBefore = false),
                seg(codeName("lyric", lineIndex), variable),
                seg("=", punct),
            )
            3 -> listOf(
                seg("function", kw, spaceBefore = false),
                seg(codeName("verse", lineIndex), function),
                seg("()", punct, spaceBefore = false),
                seg("{", punct),
                seg("return", kw),
            )
            4 -> listOf(
                seg("if", kw, spaceBefore = false),
                seg("(", punct),
                seg(codeName("line", lineIndex), variable, spaceBefore = false),
                seg("===", punct),
            )
            else -> listOf(
                seg("export", kw, spaceBefore = false),
                seg("const", kw),
                seg(codeName("verse", lineIndex), variable),
                seg("=", punct),
                seg("()", punct),
                seg("=>", punct),
            )
        }
        LyricCodeLanguage.PYTHON -> when (codeTemplate(lineIndex)) {
            0 -> listOf(
                seg(codeName("line", lineIndex), variable, spaceBefore = false),
                seg("=", punct),
            )
            1 -> listOf(
                seg("sing", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            2 -> listOf(
                seg(codeName("lyric_", lineIndex), variable, spaceBefore = false),
                seg(":", punct, spaceBefore = false),
                seg("str", CodeTokenKind.TYPE),
                seg("=", punct),
            )
            3 -> listOf(
                seg("async", kw, spaceBefore = false),
                seg("def", kw),
                seg(codeName("verse", lineIndex), function),
                seg("():", punct, spaceBefore = false),
                seg("return", kw),
            )
            4 -> listOf(
                seg("print", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
                // The f of the f-string; the lyric's own opening
                // quote lands straight after it.
                seg("f", kw, spaceBefore = false),
            )
            else -> listOf(
                seg("if", kw, spaceBefore = false),
                seg(codeName("line", lineIndex), variable),
                seg("==", punct),
            )
        }
        LyricCodeLanguage.CSS -> when (codeTemplate(lineIndex)) {
            0 -> listOf(
                seg(codeName(".line-", lineIndex), selector, spaceBefore = false),
                seg("{", punct),
                seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
            1 -> listOf(
                seg(
                    codeName(".lyric-", lineIndex) + "::after",
                    selector,
                    spaceBefore = false,
                ),
                seg("{", punct),
                seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
            2 -> listOf(
                seg(codeName("#verse-", lineIndex), selector, spaceBefore = false),
                seg("{", punct),
                seg("--lyric", property),
                seg(":", punct, spaceBefore = false),
            )
            3 -> listOf(
                seg("@keyframes", kw, spaceBefore = false),
                seg(codeName("verse", lineIndex), function),
                seg("{", punct),
                seg("50%", CodeTokenKind.NUMBER),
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
                seg("--lyric", property, spaceBefore = false),
                seg(",", punct, spaceBefore = false),
            )
            else -> listOf(
                seg(
                    codeName(".lyric-", lineIndex) + "::before",
                    selector,
                    spaceBefore = false,
                ),
                seg("{", punct),
                seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
        }
        LyricCodeLanguage.RUST -> when (codeTemplate(lineIndex)) {
            0 -> listOf(
                seg("let", kw, spaceBefore = false),
                seg(codeName("line", lineIndex), variable),
                seg("=", punct),
            )
            1 -> listOf(
                seg("emit", CodeTokenKind.MACRO, spaceBefore = false),
                seg("!(", punct, spaceBefore = false),
            )
            2 -> listOf(
                seg("let", kw, spaceBefore = false),
                seg("mut", kw),
                seg(codeName("lyric", lineIndex), variable),
                seg(":", punct, spaceBefore = false),
                seg("&str", CodeTokenKind.TYPE),
                seg("=", punct),
            )
            3 -> listOf(
                seg("fn", kw, spaceBefore = false),
                seg(codeName("verse", lineIndex), function),
                seg("()", punct, spaceBefore = false),
                seg("->", punct),
                seg("&'static", CodeTokenKind.TYPE),
                seg("str", CodeTokenKind.TYPE),
                seg("{", punct),
            )
            4 -> listOf(
                seg("match", kw, spaceBefore = false),
                seg(codeName("verse", lineIndex), variable),
                seg("{", punct),
                seg("_", variable),
                seg("=>", punct),
            )
            else -> listOf(
                seg("const", kw, spaceBefore = false),
                seg(codeName("VERSE", lineIndex), variable),
                seg(":", punct, spaceBefore = false),
                seg("&str", CodeTokenKind.TYPE),
                seg("=", punct),
            )
        }
    }
}


/**
 * The full prefix: twelve constructions per language cycle through
 * the file, the second six written here so a long song never reads
 * as one template stamped down the screen. Identifiers are borrowed
 * from the lyric itself, the way the reference file declares
 * `let and_i =` and `const AND: &str =` from the words it sings.
 */
internal fun codePrefix(
    language: LyricCodeLanguage,
    lineIndex: Int,
    firstWord: String = "",
): List<CodeSegment> {
    val template = codeTemplate(lineIndex)
    if (template < 6) return codePrefixBase(language, lineIndex)
    val kw = CodeTokenKind.KEYWORD
    val variable = CodeTokenKind.VARIABLE
    val function = CodeTokenKind.FUNCTION
    val punct = CodeTokenKind.PUNCTUATION
    val property = CodeTokenKind.PROPERTY
    val selector = CodeTokenKind.SELECTOR
    val ident = codeIdentifier(firstWord, codeName("verse", lineIndex))
    return when (language) {
        LyricCodeLanguage.JAVASCRIPT -> when (template) {
            6 -> listOf(
                seg("const", kw, spaceBefore = false), seg(ident, variable),
                seg("=", punct), seg("await", kw), seg("sing", function),
                seg("(", punct, spaceBefore = false),
            )
            7 -> listOf(
                seg("if", kw, spaceBefore = false),
                seg("(", punct), seg(ident, variable, spaceBefore = false),
                seg(")", punct, spaceBefore = false), seg("return", kw),
            )
            8 -> listOf(
                seg("verses", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("push", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            9 -> listOf(
                seg("export", kw, spaceBefore = false), seg("default", kw),
                seg("()", punct), seg("=>", punct),
            )
            10 -> listOf(
                seg("const", kw, spaceBefore = false), seg(ident, variable),
                seg("=", punct), seg("heart", variable),
                seg(".", punct, spaceBefore = false),
                seg("when", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            else -> listOf(
                seg("await", kw, spaceBefore = false),
                seg("Promise", CodeTokenKind.TYPE),
                seg(".", punct, spaceBefore = false),
                seg("all", function, spaceBefore = false),
                seg("([", punct, spaceBefore = false),
                seg("sing", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
        }
        LyricCodeLanguage.PYTHON -> when (template) {
            6 -> listOf(
                seg("async", kw, spaceBefore = false), seg("with", kw),
                seg("sing", function), seg("(", punct, spaceBefore = false),
            )
            7 -> listOf(
                seg("if", kw, spaceBefore = false), seg(ident, variable),
                seg(":", punct, spaceBefore = false), seg("return", kw),
            )
            8 -> listOf(
                seg("verses", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("append", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            9 -> listOf(
                seg("return", kw, spaceBefore = false), seg("await", kw),
                seg("sing", function), seg("(", punct, spaceBefore = false),
            )
            10 -> listOf(
                seg("with", kw, spaceBefore = false),
                seg("open", function),
                seg("(", punct, spaceBefore = false),
                seg("\"lyrics.txt\"", CodeTokenKind.STRING, spaceBefore = false),
                seg(")", punct, spaceBefore = false), seg("as", kw),
                seg("f", variable), seg(":", punct, spaceBefore = false),
                seg("f", variable),
                seg(".", punct, spaceBefore = false),
                seg("write", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            else -> listOf(
                seg("print", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
                seg("f", kw, spaceBefore = false),
            )
        }
        LyricCodeLanguage.CSS -> when (template) {
            6 -> listOf(
                seg(codeName(".verse-", lineIndex) + ":hover", selector, spaceBefore = false),
                seg("{", punct), seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
            7 -> listOf(
                seg("@media", kw, spaceBefore = false),
                seg("(min-width:", punct), seg("600px", CodeTokenKind.NUMBER),
                seg(")", punct, spaceBefore = false), seg("{", punct),
                seg(codeName(".line-", lineIndex), selector),
                seg("{", punct), seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
            8 -> listOf(
                seg(codeName(".line-", lineIndex), selector, spaceBefore = false),
                seg("{", punct), seg("--verse", property),
                seg(":", punct, spaceBefore = false),
            )
            9 -> listOf(
                seg("body[data-verse]", selector, spaceBefore = false),
                seg(codeName(".line-", lineIndex) + "::after", selector),
                seg("{", punct), seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
            10 -> listOf(
                seg(codeName(".verse-", lineIndex), selector, spaceBefore = false),
                seg("{", punct), seg("font-family", property),
                seg(":", punct, spaceBefore = false),
            )
            else -> listOf(
                seg("@supports", kw, spaceBefore = false),
                seg("(display:", punct), seg("grid", CodeTokenKind.TYPE),
                seg(")", punct, spaceBefore = false), seg("{", punct),
                seg(codeName(".verse-", lineIndex), selector),
                seg("{", punct), seg("content", property),
                seg(":", punct, spaceBefore = false),
            )
        }
        LyricCodeLanguage.RUST -> when (template) {
            6 -> listOf(
                seg("let", kw, spaceBefore = false), seg(ident, variable),
                seg("=", punct), seg("heart", variable),
                seg(".", punct, spaceBefore = false),
                seg("when", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            7 -> listOf(
                seg("if", kw, spaceBefore = false), seg(ident, variable),
                seg(".", punct, spaceBefore = false),
                seg("is_open", function, spaceBefore = false),
                seg("()", punct, spaceBefore = false), seg("{", punct),
                seg("emit", CodeTokenKind.MACRO),
                seg("!(", punct, spaceBefore = false),
            )
            8 -> listOf(
                seg("verses", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("push", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            9 -> listOf(
                seg("and", variable, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("when", function, spaceBefore = false),
                seg("(", punct, spaceBefore = false),
            )
            10 -> listOf(
                seg("let", kw, spaceBefore = false), seg(ident, variable),
                seg("=", punct), seg("sing", function),
                seg("(", punct, spaceBefore = false),
            )
            else -> listOf(
                seg("match", kw, spaceBefore = false),
                seg("heart", variable), seg("{", punct),
                seg("Heart::Open", CodeTokenKind.TYPE),
                seg("=>", punct), seg("emit", CodeTokenKind.MACRO),
                seg("!(", punct, spaceBefore = false),
            )
        }
    }
}

/** The closing syntax for [codePrefix]'s twelve constructions. */
internal fun codeSuffix(
    language: LyricCodeLanguage,
    lineIndex: Int,
): List<CodeSegment> {
    val template = codeTemplate(lineIndex)
    if (template < 6) return codeSuffixBase(language, lineIndex)
    val punct = CodeTokenKind.PUNCTUATION
    fun close(vararg texts: String): List<CodeSegment> =
        texts.mapIndexed { index, text ->
            seg(text, punct, spaceBefore = index > 0 && text == "}")
        }
    return when (language) {
        LyricCodeLanguage.JAVASCRIPT -> when (template) {
            6, 8, 10 -> close(");")
            7, 9 -> close(";")
            else -> close(")])", ";")
        }
        LyricCodeLanguage.PYTHON -> when (template) {
            6 -> listOf(
                seg(")", punct, spaceBefore = false),
                seg("as", CodeTokenKind.KEYWORD),
                seg(codeName("verse", lineIndex), CodeTokenKind.VARIABLE),
                seg(":", punct, spaceBefore = false),
            )
            8, 9, 10, 11 -> close(")")
            else -> emptyList()
        }
        LyricCodeLanguage.CSS -> when (template) {
            7, 11 -> close(";", "}", "}")
            8 -> listOf(
                seg(";", punct, spaceBefore = false),
                seg("animation", CodeTokenKind.PROPERTY),
                seg(":", punct, spaceBefore = false),
                seg("bloom", CodeTokenKind.FUNCTION),
                seg("3s", CodeTokenKind.NUMBER),
                seg("ease", CodeTokenKind.TYPE),
                seg(";", punct, spaceBefore = false),
                seg("}", punct),
            )
            10 -> listOf(
                seg(",", punct, spaceBefore = false),
                seg("serif", CodeTokenKind.TYPE),
                seg(";", punct, spaceBefore = false),
                seg("}", punct),
            )
            else -> close(";", "}")
        }
        LyricCodeLanguage.RUST -> when (template) {
            7 -> close(");", "}")
            10 -> listOf(
                seg(")", punct, spaceBefore = false),
                seg(".", punct, spaceBefore = false),
                seg("await", CodeTokenKind.KEYWORD, spaceBefore = false),
                seg(";", punct, spaceBefore = false),
            )
            11 -> listOf(
                seg(")", punct, spaceBefore = false),
                seg(",", punct, spaceBefore = false),
                seg("_", CodeTokenKind.VARIABLE),
                seg("=>", punct),
                seg("{}", punct),
                seg("}", punct),
            )
            else -> close(");")
        }
    }
}

/**
 * The syntax closing line [lineIndex] after its lyric string's closing
 * quote, per [codePrefix]'s shape: `";`, `");`, `"; }`, `") { play(); }`
 * for the JavaScript condition, a bare `"` in Python, `": sing()` for
 * its condition, `"; } }` closing a keyframe, `",` closing a match arm.
 */
private fun codeSuffixBase(
    language: LyricCodeLanguage,
    lineIndex: Int,
): List<CodeSegment> {
    val punct = CodeTokenKind.PUNCTUATION
    return when (language) {
        LyricCodeLanguage.JAVASCRIPT -> when (codeTemplate(lineIndex)) {
            1 -> listOf(seg(");", punct, spaceBefore = false))
            3 -> listOf(seg(";", punct, spaceBefore = false), seg("}", punct))
            4 -> listOf(
                seg(")", punct, spaceBefore = false),
                seg("{", punct),
                seg("play", CodeTokenKind.FUNCTION),
                seg("();", punct, spaceBefore = false),
                seg("}", punct),
            )
            else -> listOf(seg(";", punct, spaceBefore = false))
        }
        LyricCodeLanguage.PYTHON -> when (codeTemplate(lineIndex)) {
            1, 4 -> listOf(seg(")", punct, spaceBefore = false))
            5 -> listOf(
                seg(":", punct, spaceBefore = false),
                seg("sing", CodeTokenKind.FUNCTION),
                seg("()", punct, spaceBefore = false),
            )
            else -> emptyList()
        }
        LyricCodeLanguage.CSS -> when (codeTemplate(lineIndex)) {
            3 -> listOf(
                seg(";", punct, spaceBefore = false),
                seg("}", punct),
                seg("}", punct),
            )
            4 -> listOf(
                seg(")", punct, spaceBefore = false),
                seg(";", punct, spaceBefore = false),
                seg("}", punct),
            )
            5 -> listOf(
                seg(";", punct, spaceBefore = false),
                seg("opacity", CodeTokenKind.PROPERTY),
                seg(":", punct, spaceBefore = false),
                seg("1", CodeTokenKind.NUMBER),
                seg(";", punct, spaceBefore = false),
                seg("}", punct),
            )
            else -> listOf(seg(";", punct, spaceBefore = false), seg("}", punct))
        }
        LyricCodeLanguage.RUST -> when (codeTemplate(lineIndex)) {
            1 -> listOf(seg(");", punct, spaceBefore = false))
            3 -> listOf(seg("}", punct))
            4 -> listOf(seg(",", punct, spaceBefore = false), seg("}", punct))
            else -> listOf(seg(";", punct, spaceBefore = false))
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

/** Output size, named by its short side the way story tools name it. */
internal enum class LyricVideoQuality(val shortSide: Int, val label: String, val bitrate: Int) {
    P720(720, "720p", 6_000_000),
    P1080(1080, "1080p", 12_000_000),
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
 * Which of [lines] is being sung at [positionMs]: the last one that has
 * started, or the first when the vocal has not reached any of them yet.
 * Gap markers are not in [lines] here; the studio works on sung lines only.
 */
internal fun activeLineIndex(lines: List<LyricsShareLine>, positionMs: Long): Int =
    activeLineIndex(lines, positionMs.toFloat())

/**
 * The same, at sub-millisecond precision: a line becomes active on the
 * first frame whose timestamp reaches its start, not up to a whole
 * millisecond of frame time later.
 */
internal fun activeLineIndex(lines: List<LyricsShareLine>, positionMs: Float): Int {
    if (lines.isEmpty()) return -1
    var active = 0
    lines.forEachIndexed { index, line ->
        val start = line.startMs ?: line.timing?.timeMs ?: return@forEachIndexed
        if (positionMs >= start) active = index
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
internal const val DEFAULT_CODE_TILT_PERCENT = 55

/** The code screen's opening depth, before the slider is touched. */
internal const val DEFAULT_CODE_DEPTH_PERCENT = 55

/**
 * The lean a percent means, in degrees of screen rotation. The ends of
 * the slider lean far enough to read as a staged screen without tipping
 * the words out of the frame; the middle is upright.
 */
internal fun codeTiltDegrees(percent: Int): Float =
    percent.coerceIn(-100, 100) / 100f * MAX_CODE_TILT_DEGREES

/** The fullest lean either end of the slider asks for. */
internal const val MAX_CODE_TILT_DEGREES = 16f
