package com.lilybloom.music.ui.lyricvideo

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
        LyricCodeLanguage.KOTLIN -> when (shape) {
            0, 3 -> emptyList()
            else -> close(")")
        }
        LyricCodeLanguage.GO -> when (shape) {
            0, 3 -> emptyList()
            else -> close(")")
        }
        LyricCodeLanguage.JAVA -> when (shape) {
            0 -> close(";")
            else -> close(");")
        }
        LyricCodeLanguage.CPP -> when (shape) {
            0, 3 -> close(";")
            4 -> listOf(
                seg("<<", punct),
                seg("std::endl", CodeTokenKind.PROPERTY),
                seg(";", punct, spaceBefore = false),
            )
            else -> close(");")
        }
        LyricCodeLanguage.PHP -> when (shape) {
            0, 2, 4 -> close(";")
            else -> close(");")
        }
        LyricCodeLanguage.SWIFT -> when (shape) {
            0, 3 -> emptyList()
            else -> close(")")
        }
        LyricCodeLanguage.RUBY -> when (shape) {
            0, 2, 4 -> emptyList()
            else -> close(")")
        }
        LyricCodeLanguage.SQL -> when (shape) {
            1, 5 -> close(");")
            else -> close(";")
        }
        LyricCodeLanguage.HTML -> when (shape) {
            0 -> close("</p>")
            1 -> close("</section>")
            2 -> close("</span>")
            3 -> close("</h2>")
            4 -> close("</blockquote>")
            else -> close("</li>")
        }
        LyricCodeLanguage.BASH -> when (shape) {
            2 -> close(")")
            3 -> close(")")
            else -> emptyList()
        }
        LyricCodeLanguage.C, LyricCodeLanguage.CSHARP,
        LyricCodeLanguage.DART, LyricCodeLanguage.ZIG -> when (shape) {
            0 -> close(";")
            else -> close(");")
        }
        LyricCodeLanguage.LUA, LyricCodeLanguage.ELIXIR -> when (shape) {
            0 -> emptyList()
            else -> close(")")
        }
        LyricCodeLanguage.HASKELL -> when (shape) {
            2 -> close("]")
            else -> emptyList()
        }
        LyricCodeLanguage.OBJC -> when (shape) {
            0 -> close(";")
            4 -> close(");")
            else -> close("];")
        }
        LyricCodeLanguage.SCSS -> when (shape) {
            1, 5 -> close(";")
            2 -> close(";", "}", "}")
            4 -> listOf(
                seg(",", punct, spaceBefore = false),
                seg("serif", CodeTokenKind.TYPE),
                seg(";", punct, spaceBefore = false),
                seg("}", punct),
            )
            else -> close(";", "}")
        }
        LyricCodeLanguage.GRAPHQL -> when (shape) {
            1, 3, 5 -> close(")")
            2, 4 -> close("}")
            else -> emptyList()
        }
        LyricCodeLanguage.YAML, LyricCodeLanguage.ASSEMBLY ->
            emptyList()
        LyricCodeLanguage.SCALA -> when (shape) {
            0, 2, 3 -> emptyList()
            else -> close(")")
        }
        LyricCodeLanguage.PERL -> when (shape) {
            0, 4 -> close(";")
            else -> close(");")
        }
        LyricCodeLanguage.JULIA -> when (shape) {
            0, 3 -> emptyList()
            else -> close(")")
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
        LyricCodeLanguage.KOTLIN, LyricCodeLanguage.SWIFT,
        LyricCodeLanguage.GO, LyricCodeLanguage.JAVA,
        LyricCodeLanguage.CPP, LyricCodeLanguage.PHP,
        LyricCodeLanguage.RUBY, LyricCodeLanguage.SQL,
        LyricCodeLanguage.HTML, LyricCodeLanguage.BASH,
        LyricCodeLanguage.C, LyricCodeLanguage.CSHARP,
        LyricCodeLanguage.DART, LyricCodeLanguage.LUA,
        LyricCodeLanguage.HASKELL, LyricCodeLanguage.ELIXIR,
        LyricCodeLanguage.ZIG, LyricCodeLanguage.OBJC,
        LyricCodeLanguage.SCSS, LyricCodeLanguage.GRAPHQL,
        LyricCodeLanguage.YAML, LyricCodeLanguage.ASSEMBLY,
        LyricCodeLanguage.SCALA, LyricCodeLanguage.PERL,
        LyricCodeLanguage.JULIA ->
            when (kind) {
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
    }
