package com.lilybloom.music.data.lyrics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** One deterministic spark: offsets in ems from the word's centre. */
data class LyricParticle(
    val dxEm: Float,
    val dyEm: Float,
    val radiusEm: Float,
    val alpha: Float,
    val colorArgb: Int,
)

/** The most sparks any surface draws for one word. */
const val LYRIC_MOTION_MAX_PARTICLES = 18

/** The sparks over a word at [positionMs], capped and deterministic: the same seed and moment
 * always give the same field, so the preview, the export and a seek back all agree, and a weak
 * phone pays for at most [LYRIC_MOTION_MAX_PARTICLES] circles. */
fun lyricMotionParticles(
    seed: Int,
    positionMs: Float,
    count: Int = LYRIC_MOTION_MAX_PARTICLES,
): List<LyricParticle> {
    val kept = count.coerceIn(0, LYRIC_MOTION_MAX_PARTICLES)
    return (0 until kept).map { index ->
        val period = 900f + (index % 5) * 260f
        val phase = ((positionMs + index * 173f) % period) / period
        val spread = lyricMotionHash(seed * 31 + index, 7L)
        val drift = lyricMotionHash(seed * 37 + index, 11L)
        LyricParticle(
            dxEm = spread * 0.55f + drift * 0.22f * phase,
            dyEm = -0.15f - phase * 0.85f,
            radiusEm = 0.020f + 0.022f * abs(drift),
            alpha = (minOf(1f, phase * 5f) * (1f - phase) *
                (1.5f - 0.5f * (1f - phase)) * 0.85f).coerceIn(0f, 1f),
            colorArgb = lyricMotionWordColor(seed + index),
        )
    }
}


/** Where a line the provider only stamped as a whole is taken to end. */
fun syntheticLyricLineEndMs(text: String, startMs: Long, knownEndMs: Long?): Long =
    knownEndMs?.takeIf { it > startMs }
        ?: (startMs + (text.length * 160L).coerceIn(1_200L, 4_500L))

/** Word timings for a line the provider only stamped as a whole. */
fun syntheticLyricWords(text: String, startMs: Long, endMs: Long): List<LyricWord> {
    val pieces = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (pieces.isEmpty()) return emptyList()
    val end = endMs.coerceAtLeast(startMs + pieces.size)
    val weights = pieces.map { it.length + 1 }
    val total = weights.sum().coerceAtLeast(1)
    var cursor = startMs
    return pieces.mapIndexed { index, piece ->
        val span = if (index == pieces.lastIndex) {
            end - cursor
        } else {
            (end - startMs) * weights[index] / total
        }.coerceAtLeast(1L)
        LyricWord(cursor, cursor + span, piece).also { cursor += span }
    }
}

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
