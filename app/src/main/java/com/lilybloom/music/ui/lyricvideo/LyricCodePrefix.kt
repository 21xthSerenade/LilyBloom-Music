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
        LyricCodeLanguage.C -> when (shape) {
            0 -> listOf(seg("const", kw, spaceBefore = false), seg("char*", type), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg("[", punct, spaceBefore = false), seg("count++", variable, spaceBefore = false), seg("]", punct, spaceBefore = false), seg("=", punct))
            3 -> listOf(seg("char*", type, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg("=", punct), seg("sing", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("printf", function, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("\"%s\\n\",", CodeTokenKind.STRING, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.CSHARP -> when (shape) {
            0 -> listOf(seg("var", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("await", kw, spaceBefore = false), seg("EmitAsync", function), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("Add", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            3 -> listOf(seg("string", type, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg("=", punct), seg("await", kw), seg("SingAsync", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("Console", type, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("WriteLine", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("await", kw), seg("SingAsync", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.DART -> when (shape) {
            0 -> listOf(seg("final", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("await", kw, spaceBefore = false), seg("emit", function), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("add", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            3 -> listOf(seg("String", type, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg("=", punct), seg("await", kw), seg("sing", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("print", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.LUA -> when (shape) {
            0 -> listOf(seg("local", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("table", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("insert", function, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("verses", variable, spaceBefore = false), seg(",", punct, spaceBefore = false))
            3 -> listOf(seg("local", kw, spaceBefore = false), seg(codeName("lyric_", lineIndex), variable), seg("=", punct), seg("sing", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("print", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.HASKELL -> when (shape) {
            0 -> listOf(seg("let", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg("++", punct), seg("[", punct, spaceBefore = false))
            3 -> listOf(seg(codeName("lyric", lineIndex), variable, spaceBefore = false), seg("::", punct), seg("String", type), seg("=", punct))
            4 -> listOf(seg("putStrLn", function, spaceBefore = false))
            else -> listOf(seg("sing", function, spaceBefore = false), seg("$", punct))
        }
        LyricCodeLanguage.ELIXIR -> when (shape) {
            0 -> listOf(seg(ident, variable, spaceBefore = false), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg("=", punct), seg("verses", variable), seg("++", punct), seg("[", punct, spaceBefore = false))
            3 -> listOf(seg(codeName("lyric_", lineIndex), variable, spaceBefore = false), seg("=", punct), seg("sing", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("IO", type, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("puts", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("heart", variable, spaceBefore = false), seg("|>", punct), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.ZIG -> when (shape) {
            0 -> listOf(seg("const", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("try", kw, spaceBefore = false), seg("emit", function), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("try", kw, spaceBefore = false), seg("verses", variable), seg(".", punct, spaceBefore = false), seg("append", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            3 -> listOf(seg("const", kw, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg(":", punct, spaceBefore = false), seg("[]const u8", type), seg("=", punct))
            4 -> listOf(seg("std", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("debug", property, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("print", function, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("\"{s}\\n\",", CodeTokenKind.STRING, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("try", kw), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.OBJC -> when (shape) {
            0 -> listOf(seg("NSString", type, spaceBefore = false), seg("*", punct, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("[heart", variable, spaceBefore = false), seg("emit", function), seg(":", punct, spaceBefore = false))
            2 -> listOf(seg("[verses", variable, spaceBefore = false), seg("addObject", function), seg(":", punct, spaceBefore = false))
            3 -> listOf(seg("NSString", type, spaceBefore = false), seg("*", punct, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg("=", punct), seg("[heart", variable), seg("sing", function), seg(":", punct, spaceBefore = false))
            4 -> listOf(seg("NSLog", function, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("@\"%@\",", CodeTokenKind.STRING, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("[heart", variable), seg("sing", function), seg(":", punct, spaceBefore = false))
        }
        LyricCodeLanguage.SCSS -> when (shape) {
            0 -> listOf(seg(codeName(".line-", lineIndex), selector, spaceBefore = false), seg("{", punct), seg("content", property), seg(":", punct, spaceBefore = false))
            1 -> listOf(seg("$" + codeName("lyric-", lineIndex), variable, spaceBefore = false), seg(":", punct, spaceBefore = false))
            2 -> listOf(seg(codeName(".verse-", lineIndex), selector, spaceBefore = false), seg("{", punct), seg("&::after", selector), seg("{", punct), seg("content", property), seg(":", punct, spaceBefore = false))
            3 -> listOf(seg("@mixin", kw, spaceBefore = false), seg(codeName("sing-", lineIndex), function), seg("{", punct), seg("content", property), seg(":", punct, spaceBefore = false))
            4 -> listOf(seg(codeName(".lyric-", lineIndex), selector, spaceBefore = false), seg("{", punct), seg("font-family", property), seg(":", punct, spaceBefore = false))
            else -> listOf(seg("$" + "heart", variable, spaceBefore = false), seg(":", punct, spaceBefore = false))
        }
        LyricCodeLanguage.GRAPHQL -> when (shape) {
            0 -> listOf(seg("verse", property, spaceBefore = false), seg(":", punct, spaceBefore = false))
            1 -> listOf(seg("sing", function, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("line", property, spaceBefore = false), seg(":", punct, spaceBefore = false))
            2 -> listOf(seg("lyrics", property, spaceBefore = false), seg("{", punct), seg("line", property), seg(":", punct, spaceBefore = false))
            3 -> listOf(seg("chorus", property, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("verse", property, spaceBefore = false), seg(":", punct, spaceBefore = false))
            4 -> listOf(seg("heart", property, spaceBefore = false), seg("{", punct), seg("feeling", property), seg(":", punct, spaceBefore = false))
            else -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("text", property, spaceBefore = false), seg(":", punct, spaceBefore = false))
        }
        LyricCodeLanguage.YAML -> when (shape) {
            0 -> listOf(seg(codeName("verse_", lineIndex), property, spaceBefore = false), seg(":", punct, spaceBefore = false))
            1 -> listOf(seg("-", punct, spaceBefore = false), seg("line", property), seg(":", punct, spaceBefore = false))
            2 -> listOf(seg("lyric", property, spaceBefore = false), seg(":", punct, spaceBefore = false))
            3 -> listOf(seg(codeName("chorus_", lineIndex), property, spaceBefore = false), seg(":", punct, spaceBefore = false))
            4 -> listOf(seg("-", punct, spaceBefore = false), seg("heart", property), seg(":", punct, spaceBefore = false))
            else -> listOf(seg("sing", property, spaceBefore = false), seg(":", punct, spaceBefore = false))
        }
        LyricCodeLanguage.ASSEMBLY -> when (shape) {
            0 -> listOf(seg("mov", kw, spaceBefore = false), seg("rsi,", variable), seg("offset", kw))
            1 -> listOf(seg("call", kw, spaceBefore = false), seg("emit", function))
            2 -> listOf(seg("lea", kw, spaceBefore = false), seg("rdi,", variable), seg("[verses]", variable))
            3 -> listOf(seg(codeName("lyric_", lineIndex), selector, spaceBefore = false), seg("db", kw))
            4 -> listOf(seg("mov", kw, spaceBefore = false), seg("rdx,", variable), seg("len", variable))
            else -> listOf(seg("jmp", kw, spaceBefore = false), seg("sing", function))
        }
        LyricCodeLanguage.SCALA -> when (shape) {
            0 -> listOf(seg("val", kw, spaceBefore = false), seg(ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("verses", variable, spaceBefore = false), seg("+=", punct))
            3 -> listOf(seg("val", kw, spaceBefore = false), seg(codeName("lyric", lineIndex), variable), seg(":", punct, spaceBefore = false), seg("String", type), seg("=", punct))
            4 -> listOf(seg("println", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("heart", variable, spaceBefore = false), seg(".", punct, spaceBefore = false), seg("sing", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.PERL -> when (shape) {
            0 -> listOf(seg("my", kw, spaceBefore = false), seg("$" + ident, variable), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("push", function, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("@verses", variable, spaceBefore = false), seg(",", punct, spaceBefore = false))
            3 -> listOf(seg("my", kw, spaceBefore = false), seg("$" + codeName("lyric_", lineIndex), variable), seg("=", punct), seg("sing", function), seg("(", punct, spaceBefore = false))
            4 -> listOf(seg("print", function, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
        LyricCodeLanguage.JULIA -> when (shape) {
            0 -> listOf(seg(ident, variable, spaceBefore = false), seg("=", punct))
            1 -> listOf(seg("emit", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            2 -> listOf(seg("push!", function, spaceBefore = false), seg("(", punct, spaceBefore = false), seg("verses", variable, spaceBefore = false), seg(",", punct, spaceBefore = false))
            3 -> listOf(seg(codeName("lyric_", lineIndex), variable, spaceBefore = false), seg("::", punct, spaceBefore = false), seg("String", type, spaceBefore = false), seg("=", punct))
            4 -> listOf(seg("println", function, spaceBefore = false), seg("(", punct, spaceBefore = false))
            else -> listOf(seg("return", kw, spaceBefore = false), seg("sing", function), seg("(", punct, spaceBefore = false))
        }
    }
}
