package com.lilybloom.music.data.lyrics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * How the sung line moves, chosen once and shared by every surface that
 * draws lyrics: the player, the fullscreen panel, the floating popup and
 * the lyric video (preview and export alike). One persisted choice, so a
 * style picked beside the translate button is the style the floating
 * lyrics and the next lyric video open with.
 *
 * [KaraokeSweep] is the shipped look and the default: the light travels
 * through the words as they are sung, each word lifting a little as it
 * lands. Every other style stages the same word timings differently;
 * none of them changes when a word is sung, only how it is drawn.
 */
enum class LyricMotionStyle {
    /** The shipped sweep: sung characters lit, the rest held back. */
    KaraokeSweep,

    /** Each word rises as it lands and settles above the line. */
    WordRise,

    /** The line rides a travelling wave, word by word. */
    Wave,

    /** The sung word zooms toward the reader and falls back. */
    Zoom,

    /** Unsung words sit blurred and sharpen as they are sung. */
    Blur,

    /** The sung word glitches: jitter, chromatic split, flicker. */
    Glitch,

    /** Each word hops as it lands. */
    Bounce,

    /** The line is typed out character by character, caret and all. */
    Typewriter,

    /** Each word flips into place around its horizontal axis. */
    Flip,

    /** Words tilt and settle as they are sung. */
    Rotate,

    /** The sung word swells gently, then rests. */
    WordScale,

    /** Every word carries its own colour, lit as it is sung. */
    WordColor,

    /** A rule draws itself under the word being sung. */
    Underline,

    /** The whole line drifts, as if floating. */
    Float,

    /** Deterministic sparks rise off the word being sung. */
    Particles,

    /** A short shake on every word onset, like a beat. */
    BeatShake,

    /** Words arrive letter by letter, staggered. */
    SplitLetters,

    /**
     * A Rust code editor: monospace, syntax colours, the line typed in
     * with a caret, as if the lyric were being written as code.
     */
    CodeEditor,
    ;

    /** Typed styles hide what has not been sung yet instead of dimming it. */
    val isReveal: Boolean get() = this == Typewriter || this == CodeEditor

    /**
     * Styles that keep moving between word onsets, so a surface that
     * repaints on buckets (the floating popup's poll) must bucket time
     * itself rather than only the revealed character count.
     */
    val isContinuous: Boolean
        get() = when (this) {
            Wave, Glitch, Float, Particles, Rotate -> true
            else -> false
        }

    companion object {
        /** The persisted name back to a style; unknown names rest at the sweep. */
        fun fromName(name: String?): LyricMotionStyle =
            entries.firstOrNull { it.name == name } ?: KaraokeSweep
    }
}

/**
 * One word's staging at one moment, in font-relative units so the player
 * (dp), the floating popup (spans) and the video painter (pixels) all
 * read the same numbers. Identity is [dxEm] and [dyEm] zero, scales one,
 * no rotation, full alpha, no colour, no rule, no blur, fully revealed.
 */
data class LyricMotionSample(
    val dxEm: Float = 0f,
    val dyEm: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f,
    val alpha: Float = 1f,
    /** ARGB the word is inked in, or null for the surface's own ink. */
    val colorArgb: Int? = null,
    /** How much of the underline rule is drawn, 0..1. */
    val underline: Float = 0f,
    /** Blur radius in ems, for the unsung tail of the blur style. */
    val blurEm: Float = 0f,
    /** How much of the word is revealed, 0..1, for the typed styles. */
    val reveal: Float = 1f,
    /** Chromatic split strength 0..1, for the glitch style. */
    val glitch: Float = 0f,
) {
    val isIdentity: Boolean
        get() = abs(dxEm) < 0.001f && abs(dyEm) < 0.001f &&
            abs(scaleX - 1f) < 0.001f && abs(scaleY - 1f) < 0.001f &&
            abs(rotationDeg) < 0.01f && alpha > 0.999f &&
            colorArgb == null && underline <= 0.001f &&
            blurEm <= 0.001f && reveal >= 0.999f && glitch <= 0.001f
}

/** The word colours, in order, shared by every surface. */
val LYRIC_MOTION_PALETTE: List<Int> = listOf(
    0xFFFFD166.toInt(), // amber
    0xFF6EE7B7.toInt(), // mint
    0xFF7DD3FC.toInt(), // sky
    0xFFF9A8D4.toInt(), // rose
    0xFFC4B5FD.toInt(), // violet
    0xFFFCA5A5.toInt(), // coral
    0xFFA3E635.toInt(), // lime
    0xFFFDBA74.toInt(), // peach
)

/** The colour word [index] carries in the word-colour style. */
fun lyricMotionWordColor(index: Int): Int =
    LYRIC_MOTION_PALETTE[((index % LYRIC_MOTION_PALETTE.size) +
        LYRIC_MOTION_PALETTE.size) % LYRIC_MOTION_PALETTE.size]

private fun smooth(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/** Deterministic jitter in -1..1 from a seed and a time bucket. */
fun lyricMotionHash(seed: Int, bucket: Long): Float {
    var h = seed * 0x9E3779B1.toInt() xor (bucket * 0x85EBCA6BL).toInt()
    h = h xor (h ushr 13)
    h *= 0xC2B2AE35.toInt()
    h = h xor (h ushr 16)
    return (h and 0xFFFF) / 32767.5f - 1f
}

/**
 * How word [wordIndex] of a line is staged at [positionMs].
 *
 * Pure arithmetic on the word's own stamps: no clocks, no state, no
 * allocation beyond the sample, so a frame costs a handful of multiplies
 * per word however weak the phone. [strength] scales the travel, never
 * the timing; the video studio's effect slider drives it, the player
 * leaves it at one.
 */
@Suppress("LongParameterList")
fun sampleLyricMotion(
    style: LyricMotionStyle,
    wordIndex: Int,
    wordStartMs: Long,
    wordEndMs: Long,
    lineStartMs: Long,
    lineEndMs: Long,
    positionMs: Float,
    strength: Float = 1f,
): LyricMotionSample {
    if (style == LyricMotionStyle.KaraokeSweep) return LyricMotionSample()
    val s = strength.coerceIn(0f, 2f)
    val span = (wordEndMs - wordStartMs).coerceAtLeast(1L).toFloat()
    val through = ((positionMs - wordStartMs) / span).coerceIn(0f, 1f)
    val active = positionMs >= wordStartMs && positionMs < wordEndMs
    val sung = positionMs >= wordEndMs
    val lineActive = positionMs >= lineStartMs && positionMs < lineEndMs
    val envelope = if (active) sin(PI.toFloat() * through) else 0f
    val ageMs = positionMs - wordStartMs
    return when (style) {
        LyricMotionStyle.KaraokeSweep -> LyricMotionSample()
        LyricMotionStyle.WordRise -> {
            // Up as it lands, then a long settle that keeps a trace of
            // the rise so a sung line does not sit dead flat.
            val lift = when {
                active -> smooth(through)
                sung -> 0.35f + 0.65f *
                    (1f - ((positionMs - wordEndMs) / 700f).coerceIn(0f, 1f))
                else -> 0f
            }
            LyricMotionSample(dyEm = -0.20f * s * lift)
        }
        LyricMotionStyle.Wave -> {
            if (!lineActive) LyricMotionSample()
            else {
                val phase = positionMs / 230f + wordIndex * 0.85f
                LyricMotionSample(
                    dyEm = sin(phase) * 0.085f * s,
                    rotationDeg = cos(phase) * 2.2f * s,
                )
            }
        }
        LyricMotionStyle.Zoom -> LyricMotionSample(
            dyEm = -0.05f * s * envelope,
            scaleX = 1f + 0.30f * s * envelope,
            scaleY = 1f + 0.30f * s * envelope,
        )
        LyricMotionStyle.Blur -> when {
            sung -> LyricMotionSample()
            active -> LyricMotionSample(
                blurEm = 0.10f * s * (1f - smooth(through)),
                alpha = 0.72f + 0.28f * through,
            )
            else -> LyricMotionSample(blurEm = 0.10f * s, alpha = 0.72f)
        }
        LyricMotionStyle.Glitch -> {
            if (!active) LyricMotionSample()
            else {
                val bucket = (positionMs / 70f).toLong()
                val burst = if (abs(lyricMotionHash(wordIndex, bucket / 3)) > 0.35f) 1f else 0.35f
                LyricMotionSample(
                    dxEm = lyricMotionHash(wordIndex * 3 + 1, bucket) * 0.055f * s * burst,
                    dyEm = lyricMotionHash(wordIndex * 5 + 2, bucket) * 0.030f * s * burst,
                    rotationDeg = lyricMotionHash(wordIndex * 7 + 3, bucket) * 1.6f * s * burst,
                    alpha = 0.82f + 0.18f * abs(lyricMotionHash(wordIndex, bucket + 9)),
                    glitch = burst * s.coerceAtMost(1f),
                )
            }
        }
        LyricMotionStyle.Bounce -> {
            // One hop on the word, a smaller echo just after it ends.
            val hop = when {
                active -> sin(PI.toFloat() * through)
                sung && positionMs - wordEndMs < 320f ->
                    0.35f * sin(PI.toFloat() * (positionMs - wordEndMs) / 320f)
                else -> 0f
            }
            LyricMotionSample(
                dyEm = -0.26f * s * hop,
                scaleY = 1f + 0.06f * s * hop,
            )
        }
        LyricMotionStyle.Typewriter, LyricMotionStyle.CodeEditor -> {
            val reveal = when {
                sung -> 1f
                active -> through
                else -> 0f
            }
            LyricMotionSample(reveal = reveal, alpha = if (reveal <= 0f) 0f else 1f)
        }
        LyricMotionStyle.Flip -> {
            if (!active) LyricMotionSample()
            else {
                // A full turn around the horizontal axis over the first
                // three fifths of the word, never quite edge-on.
                val t = (through / 0.6f).coerceIn(0f, 1f)
                val scaleY = cos(PI.toFloat() * t)
                LyricMotionSample(
                    dyEm = -0.04f * s * sin(PI.toFloat() * t),
                    scaleY = if (abs(scaleY) < 0.10f) {
                        if (scaleY < 0f) -0.10f else 0.10f
                    } else {
                        scaleY
                    },
                    alpha = 0.55f + 0.45f * abs(scaleY),
                )
            }
        }
        LyricMotionStyle.Rotate -> {
            val tilt = when {
                active -> sin(PI.toFloat() * through) *
                    (if (wordIndex % 2 == 0) 1f else -1f)
                lineActive && !sung -> 0.25f
                else -> 0f
            }
            LyricMotionSample(
                dyEm = -0.03f * s * abs(tilt),
                rotationDeg = 7f * s * tilt,
            )
        }
        LyricMotionStyle.WordScale -> LyricMotionSample(
            dyEm = -0.02f * s * envelope,
            scaleX = 1f + 0.15f * s * envelope,
            scaleY = 1f + 0.15f * s * envelope,
        )
        LyricMotionStyle.WordColor -> LyricMotionSample(
            dyEm = -0.03f * s * envelope,
            scaleX = 1f + 0.05f * s * envelope,
            scaleY = 1f + 0.05f * s * envelope,
            colorArgb = lyricMotionWordColor(wordIndex),
        )
        LyricMotionStyle.Underline -> LyricMotionSample(
            dyEm = -0.02f * s * envelope,
            underline = if (active) through else 0f,
        )
        LyricMotionStyle.Float -> {
            if (!lineActive) LyricMotionSample()
            else {
                val phase = positionMs / 880f + wordIndex * 0.35f
                LyricMotionSample(
                    dxEm = cos(phase * 0.7f) * 0.018f * s,
                    dyEm = sin(phase) * 0.070f * s,
                    rotationDeg = sin(phase * 0.8f) * 1.3f * s,
                )
            }
        }
        LyricMotionStyle.Particles -> LyricMotionSample(
            dyEm = -0.03f * s * envelope,
            scaleX = 1f + 0.06f * s * envelope,
            scaleY = 1f + 0.06f * s * envelope,
        )
        LyricMotionStyle.BeatShake -> {
            val decay = (1f - ageMs / 280f).coerceIn(0f, 1f)
            if (ageMs < 0f || decay <= 0f) LyricMotionSample()
            else {
                val bucket = (positionMs / 45f).toLong()
                LyricMotionSample(
                    dxEm = lyricMotionHash(wordIndex * 11 + 4, bucket) * 0.060f * s * decay,
                    dyEm = lyricMotionHash(wordIndex * 13 + 6, bucket) * 0.045f * s * decay,
                    rotationDeg = lyricMotionHash(wordIndex * 17 + 8, bucket) * 2.4f * s * decay,
                )
            }
        }
        LyricMotionStyle.SplitLetters -> LyricMotionSample(
            dyEm = -0.05f * s * envelope,
        )
    }
}

/**
 * One letter's staging inside its word, for the styles that move letters
 * rather than words. [charIndex] counts into the word; the stagger is a
 * share of the word's own span, so a quick word's letters still arrive
 * in order and a held word's wave has room to travel.
 */
@Suppress("LongParameterList")
fun sampleLyricMotionChar(
    style: LyricMotionStyle,
    wordIndex: Int,
    charIndex: Int,
    charCount: Int,
    wordStartMs: Long,
    wordEndMs: Long,
    positionMs: Float,
    strength: Float = 1f,
): LyricMotionSample {
    val s = strength.coerceIn(0f, 2f)
    val span = (wordEndMs - wordStartMs).coerceAtLeast(1L).toFloat()
    val stagger = if (charCount > 1) {
        charIndex.toFloat() / charCount * 0.55f
    } else {
        0f
    }
    val local = ((positionMs - wordStartMs) / span - stagger) /
        (1f - stagger).coerceAtLeast(0.2f)
    val through = local.coerceIn(0f, 1f)
    return when (style) {
        LyricMotionStyle.SplitLetters -> {
            val rise = when {
                positionMs < wordStartMs -> 0f
                local >= 1f -> 0.30f
                else -> smooth(through)
            }
            val swell = if (local in 0f..1f) sin(PI.toFloat() * through) else 0f
            LyricMotionSample(
                dyEm = (-0.22f * rise - 0.05f * swell) * s,
                scaleX = 1f + 0.16f * s * swell,
                scaleY = 1f + 0.16f * s * swell,
                alpha = if (positionMs < wordStartMs) 0.55f else 1f,
            )
        }
        LyricMotionStyle.Wave -> {
            val phase = positionMs / 230f + wordIndex * 0.85f + charIndex * 0.45f
            LyricMotionSample(dyEm = sin(phase) * 0.085f * s)
        }
        else -> sampleLyricMotion(
            style, wordIndex, wordStartMs, wordEndMs,
            wordStartMs, wordEndMs, positionMs, strength,
        )
    }
}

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

/**
 * The sparks over a word at [positionMs], capped and deterministic: the
 * same seed and moment always give the same field, so the preview, the
 * export and a seek back all agree, and a weak phone pays for at most
 * [LYRIC_MOTION_MAX_PARTICLES] circles. Each spark loops on its own
 * period, rising and fading; [seed] is the word's identity in its line.
 */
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
            alpha = sin(PI.toFloat() * phase).coerceIn(0f, 1f) * 0.85f,
            colorArgb = lyricMotionWordColor(seed + index),
        )
    }
}

/**
 * Word timings for a line the provider only stamped as a whole: the span
 * shared out in proportion to word length, the same sharing the lyric
 * video painter uses, so a motion style still has words to stage.
 * [text] is split on whitespace; the returned words carry the pieces as
 * they appear, so callers can find each piece in the line by walking.
 */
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

/**
 * Splits [text] into Rust-flavoured tokens for syntax colouring. Lyrics
 * are not Rust, so this is deliberately forgiving: words that are Rust
 * keywords, types or macros colour as such, capitalised words read as
 * types, a word before a bracket reads as a call, quoted stretches are
 * strings, digits are numbers, and everything else rests as an
 * identifier. Whitespace belongs to no token.
 */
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
