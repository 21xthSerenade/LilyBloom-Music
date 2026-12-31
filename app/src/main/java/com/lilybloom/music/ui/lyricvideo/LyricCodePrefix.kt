package com.lilybloom.music.ui.lyricvideo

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
        LyricCodeLanguage.KOTLIN -> when (shape) {
            0 -> listOf(seg("val", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("add", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            3 -> listOf(seg("val", kw, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg(":", punct, spaceBefore = false), seg("String", type), seg("=", punct))
            4 -> listOf(seg("heart", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("whenOpen", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.GO -> when (shape) {
            0 -> listOf(seg(ident, variable, spaceBefore = false), seg(":=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg("=", punct), seg("append", function), seg("(", punct, spaceBefore = false), seg("verses", variable, spaceBefore = false), seg(",", punct, spaceBefore = false))
            3 -> listOf(seg("var", kw, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg("string", type), seg("=", punct))
            4 -> listOf(seg("fmt", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("Println", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.JAVA -> when (shape) {
            0 -> listOf(seg("String", type, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("add", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            3 -> listOf(seg("var", kw, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg("=", punct), seg("sing", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("System", type, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("out", property, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("println", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.CPP -> when (shape) {
            0 -> listOf(seg("auto", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("push_back", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            3 -> listOf(seg("const", kw, spaceBefore = false), seg("std::string&", type), seg(codeName("lyric", lineIndex), variable), seg("=", punct))
            4 -> listOf(seg("std", variable, spaceBefore = false), seg("::", punct, spaceBefore = false), seg("cout", property, spaceBefore = false), seg("<<", punct))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.PHP -> when (shape) {
            0 -> listOf(seg("$" + ident, variable, spaceBefore = false), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("$" + "verses[]", variable, spaceBefore = false), seg("=", punct))
            3 -> listOf(seg("$" + codeName("lyric", lineIndex), variable, spaceBefore = false), seg("=", punct), seg("sing", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("echo", kw, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.SWIFT -> when (shape) {
            0 -> listOf(seg("let", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("append", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            3 -> listOf(seg("var", kw, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg(":", punct, spaceBefore = false), seg("String", type), seg("=", punct))
            4 -> listOf(seg("print", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("await", kw), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.RUBY -> when (shape) {
            0 -> listOf(seg(ident, variable, spaceBefore = false), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg("<<", punct))
            3 -> listOf(seg(codeName("lyric_", lineIndex), variable, spaceBefore = false), seg("=", punct), seg("sing", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("puts", function, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.SQL -> when (shape) {
            0 -> listOf(seg("SELECT", kw, spaceBefore = false))
            1 -> listOf(seg("INSERT", kw, spaceBefore = false), seg("INTO", kw), seg("verses", variable), seg("VALUES", kw), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("UPDATE", kw, spaceBefore = false), seg("heart", variable), seg("SET", kw), seg("lyric", property), seg("=", punct))
            3 -> listOf(seg("SELECT", kw, spaceBefore = false), seg(codeName("lyric", lineIndex), property), seg("FROM", kw), seg("songs", variable), seg("WHERE", kw), seg("line", property), seg("=", punct))
            4 -> listOf(seg("DELETE", kw, spaceBefore = false), seg("FROM", kw), seg("silence", variable), seg("WHERE", kw), seg("verse", property), seg("=", punct))
            else -> listOf(seg("SELECT", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.HTML -> when (shape) {
            0 -> listOf(seg("<p", selector, spaceBefore = false), seg("class=", property), seg("\"" + codeName("line-", lineIndex) + "\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
            1 -> listOf(seg("<section", selector, spaceBefore = false), seg("data-verse=", property), seg("\"" + (lineIndex + 1) + "\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
            2 -> listOf(seg("<span", selector, spaceBefore = false), seg("class=", property), seg("\"lyric\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
            3 -> listOf(seg("<h2", selector, spaceBefore = false), seg("class=", property), seg("\"chorus\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
            4 -> listOf(seg("<blockquote", selector, spaceBefore = false), seg("cite=", property), seg("\"heart\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
            else -> listOf(seg("<li", selector, spaceBefore = false), seg("class=", property), seg("\"verse\"", CodeTokenKind.STRING, spaceBefore = false), seg(">", punct, spaceBefore = false))
        }
        LyricCodeLanguage.BASH -> when (shape) {
            0 -> listOf(seg(ident, variable, spaceBefore = false), seg("=", punct, spaceBefore = false))
            1 -> listOf(seg("emit", function, spaceBefore = false))
            2 -> listOf(seg("verses+=(", variable, spaceBefore = false))
            3 -> listOf(seg(codeName("lyric_", lineIndex), variable, spaceBefore = false), seg("=", punct, spaceBefore = false), seg("$" + "(sing", function, spaceBefore = false))
            4 -> listOf(seg("echo", function, spaceBefore = false))
            else -> listOf(seg("printf", function, spaceBefore = false), seg("\"%s\\n\"", CodeTokenKind.STRING))
        }
    }
}
