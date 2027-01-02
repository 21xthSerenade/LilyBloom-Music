package com.lilybloom.music.data.lyrics

/** What a piece of code is, for syntax colouring. */
enum class RustTokenKind {
    Keyword,
    Type,
    Function,
    StringLiteral,
    Number,
    Macro,
    Lifetime,
    Comment,
    Punctuation,
    Identifier,
}

/** One coloured piece of a line: [start] until [end] of the text. */
data class RustToken(val start: Int, val end: Int, val kind: RustTokenKind)

/** The syntax colours, one per kind, in a dark editor's palette. */
fun rustTokenColor(kind: RustTokenKind): Int = when (kind) {
    RustTokenKind.Keyword -> 0xFFC792EA.toInt()
    RustTokenKind.Type -> 0xFF82AAFF.toInt()
    RustTokenKind.Function -> 0xFFADD7FF.toInt()
    RustTokenKind.StringLiteral -> 0xFFC3E88D.toInt()
    RustTokenKind.Number -> 0xFFF78C6C.toInt()
    RustTokenKind.Macro -> 0xFFFFCB6B.toInt()
    RustTokenKind.Lifetime -> 0xFFFF9CAC.toInt()
    RustTokenKind.Comment -> 0xFF697098.toInt()
    RustTokenKind.Punctuation -> 0xFF89DDFF.toInt()
    RustTokenKind.Identifier -> 0xFFD6DEEB.toInt()
}

private val RUST_KEYWORDS = setOf(
    "as", "async", "await", "break", "const", "continue", "crate", "dyn",
    "else", "enum", "extern", "false", "fn", "for", "if", "impl", "in",
    "let", "loop", "match", "mod", "move", "mut", "pub", "ref", "return",
    "self", "Self", "static", "struct", "super", "trait", "true", "type",
    "unsafe", "use", "where", "while",
)

private val RUST_TYPES = setOf(
    "bool", "char", "str", "String", "Vec", "Option", "Result", "Box",
    "Some", "None", "Ok", "Err", "i8", "i16", "i32", "i64", "i128",
    "isize", "u8", "u16", "u32", "u64", "u128", "usize", "f32", "f64",
)

/** Splits [text] into Rust-flavoured tokens for syntax colouring. */
fun rustTokens(text: String): List<RustToken> {
    val tokens = mutableListOf<RustToken>()
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        when {
            ch.isWhitespace() -> i++
            ch == '/' && text.getOrNull(i + 1) == '/' -> {
                tokens += RustToken(i, text.length, RustTokenKind.Comment)
                i = text.length
            }
            ch == '"' || ch == '\'' && text.getOrNull(i + 2) == '\'' -> {
                val close = text.indexOf(ch, i + 1)
                val end = if (close >= 0) close + 1 else text.length
                tokens += RustToken(i, end, RustTokenKind.StringLiteral)
                i = end
            }
            ch == '\'' && (text.getOrNull(i + 1)?.isLetter() == true) -> {
                var end = i + 1
                while (end < text.length &&
                    (text[end].isLetterOrDigit() || text[end] == '_')
                ) end++
                tokens += RustToken(i, end, RustTokenKind.Lifetime)
                i = end
            }
            ch.isDigit() -> {
                var end = i
                while (end < text.length &&
                    (text[end].isDigit() || text[end] == '.' || text[end] == '_')
                ) end++
                tokens += RustToken(i, end, RustTokenKind.Number)
                i = end
            }
            ch.isLetter() || ch == '_' -> {
                var end = i
                while (end < text.length &&
                    (text[end].isLetterOrDigit() || text[end] == '_')
                ) end++
                val word = text.substring(i, end)
                val next = text.getOrNull(end)
                val kind = when {
                    word in RUST_KEYWORDS -> RustTokenKind.Keyword
                    word in RUST_TYPES || word.first().isUpperCase() ->
                        RustTokenKind.Type
                    next == '!' -> RustTokenKind.Macro
                    next == '(' -> RustTokenKind.Function
                    else -> RustTokenKind.Identifier
                }
                tokens += RustToken(i, end, kind)
                i = end
            }
            else -> {
                tokens += RustToken(i, i + 1, RustTokenKind.Punctuation)
                i++
            }
        }
    }
    return tokens
}
