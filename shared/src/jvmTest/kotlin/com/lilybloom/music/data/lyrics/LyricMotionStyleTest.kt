package com.lilybloom.music.data.lyrics

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricMotionStyleTest {

    @Test
    fun `every style samples finite values before during and after a word`() {
        for (style in LyricMotionStyle.entries) {
            for (position in listOf(-500L, 0L, 250L, 500L, 999L, 1_000L, 2_500L)) {
                val sample = sampleLyricMotion(
                    style, 2, 0L, 1_000L, 0L, 1_000L, position.toFloat(),
                )
                assertTrue(sample.dxEm.isFinite(), "$style dx at $position")
                assertTrue(sample.dyEm.isFinite(), "$style dy at $position")
                assertTrue(sample.scaleX.isFinite(), "$style scaleX at $position")
                assertTrue(sample.scaleY.isFinite(), "$style scaleY at $position")
                assertTrue(sample.rotationDeg.isFinite(), "$style rotation at $position")
                assertTrue(sample.alpha in 0f..1f, "$style alpha at $position")
                assertTrue(sample.reveal in 0f..1f, "$style reveal at $position")
            }
        }
    }

    @Test
    fun `the catalogue holds the eighteen staged styles`() {
        assertEquals(18, LyricMotionStyle.entries.size)
        assertEquals(LyricMotionStyle.KaraokeSweep, LyricMotionStyle.entries.first())
    }

    @Test
    fun `an unknown persisted name falls back to the sweep`() {
        assertEquals(
            LyricMotionStyle.KaraokeSweep,
            LyricMotionStyle.fromName("no-such-style"),
        )
        assertEquals(
            LyricMotionStyle.KaraokeSweep,
            LyricMotionStyle.fromName(null),
        )
        assertEquals(
            LyricMotionStyle.CodeEditor,
            LyricMotionStyle.fromName("CodeEditor"),
        )
    }

    @Test
    fun `typed styles reveal nothing before and everything after`() {
        for (style in listOf(LyricMotionStyle.Typewriter, LyricMotionStyle.CodeEditor)) {
            assertEquals(0f, sampleLyricMotion(style, 0, 1_000L, 2_000L, 1_000L, 2_000L, 500f).reveal)
            val midway = sampleLyricMotion(style, 0, 1_000L, 2_000L, 1_000L, 2_000L, 1_500f).reveal
            assertTrue(midway in 0.4f..0.6f, "$style midway reveal $midway")
            assertEquals(1f, sampleLyricMotion(style, 0, 1_000L, 2_000L, 1_000L, 2_000L, 2_500f).reveal)
        }
    }

    @Test
    fun `staged styles are already visible at the word onset`() {
        // A word from 1000 to 1600: the first frame at its onset
        // must already carry the staging, not the zero of a sine
        // arch that only peaks at mid-word.
        fun at(style: LyricMotionStyle, positionMs: Float) = sampleLyricMotion(
            style, 0, 1_000L, 1_600L, 1_000L, 1_600L, positionMs,
        )
        assertTrue(at(LyricMotionStyle.Zoom, 1_000f).scaleX > 1.10f)
        assertTrue(at(LyricMotionStyle.WordScale, 1_000f).scaleX > 1.05f)
        assertTrue(at(LyricMotionStyle.WordRise, 1_000f).dyEm < -0.08f)
        assertTrue(at(LyricMotionStyle.Bounce, 1_000f).dyEm < -0.10f)
        assertTrue(at(LyricMotionStyle.SplitLetters, 1_000f).dyEm < -0.02f)
        assertTrue(at(LyricMotionStyle.Particles, 1_000f).scaleX > 1.02f)
        assertTrue(at(LyricMotionStyle.WordColor, 1_000f).scaleX > 1.02f)
        assertTrue(at(LyricMotionStyle.Float, 1_000f).scaleX > 1.015f)
        assertTrue(at(LyricMotionStyle.Wave, 1_000f).dyEm < -0.03f)
        assertTrue(abs(at(LyricMotionStyle.Rotate, 1_000f).rotationDeg) > 3f)
        assertTrue(at(LyricMotionStyle.Underline, 1_000f).underline >= 0.16f)
        assertTrue(at(LyricMotionStyle.Glitch, 1_000f).glitch >= 0.55f)
        val shake = at(LyricMotionStyle.BeatShake, 1_000f)
        assertTrue(maxOf(abs(shake.dxEm), abs(shake.dyEm)) > 0.02f)
        val blur = at(LyricMotionStyle.Blur, 1_000f)
        assertTrue(blur.blurEm < 0.06f && blur.alpha > 0.85f)
        assertTrue(at(LyricMotionStyle.Flip, 1_000f).scaleY < 0.85f)
    }

    @Test
    fun `nothing stages before the onset`() {
        // Onset-anchored must not become anticipation: the frame
        // before the word is still at rest, so the sweep and the
        // staging stay on the same stamps.
        for (style in listOf(
            LyricMotionStyle.Zoom,
            LyricMotionStyle.WordScale,
            LyricMotionStyle.Bounce,
            LyricMotionStyle.Rotate,
            LyricMotionStyle.Underline,
            LyricMotionStyle.BeatShake,
            LyricMotionStyle.Particles,
        )) {
            val sample = sampleLyricMotion(
                style, 0, 1_000L, 1_600L, 1_000L, 1_600L, 999f,
                wordCharCount = 5,
            )
            assertTrue(sample.isIdentity, "$style staged before its onset: $sample")
        }
        // The typed styles hide the word before its onset instead
        // of resting it, but they reveal nothing early either.
        for (style in listOf(LyricMotionStyle.Typewriter, LyricMotionStyle.CodeEditor)) {
            val sample = sampleLyricMotion(
                style, 0, 1_000L, 1_600L, 1_000L, 1_600L, 999f,
                wordCharCount = 5,
            )
            assertEquals(0f, sample.reveal)
        }
    }

    @Test
    fun `the envelope peaks near the onset, not at mid-word`() {
        fun zoomAt(positionMs: Float) = sampleLyricMotion(
            LyricMotionStyle.Zoom, 0, 1_000L, 2_000L, 1_000L, 2_000L, positionMs,
        ).scaleX
        // Full strength in the onset frame itself, the frame the
        // sweep lights the word, already releasing after it: an
        // attack after the onset read as the effect arriving late.
        assertTrue(zoomAt(1_000f) >= zoomAt(1_090f))
        assertTrue(zoomAt(1_000f) > zoomAt(1_500f))
        fun bounceAt(positionMs: Float) = abs(
            sampleLyricMotion(
                LyricMotionStyle.Bounce, 0, 1_000L, 2_000L, 1_000L, 2_000L, positionMs,
            ).dyEm,
        )
        assertTrue(bounceAt(1_090f) > bounceAt(1_500f))
        // The blur clears in the onset frame itself, and the flip
        // has landed upright well inside the word.
        val sharp = sampleLyricMotion(
            LyricMotionStyle.Blur, 0, 1_000L, 2_000L, 1_000L, 2_000L, 1_000f,
        )
        assertTrue(sharp.blurEm < 0.001f && sharp.alpha > 0.999f)
        val landed = sampleLyricMotion(
            LyricMotionStyle.Flip, 0, 1_000L, 2_000L, 1_000L, 2_000L, 1_320f,
        )
        assertTrue(abs(landed.scaleY - 1f) < 0.001f && landed.alpha > 0.999f)
    }

    @Test
    fun `typed reveal credits the character being sung from its onset`() {
        for (style in listOf(LyricMotionStyle.Typewriter, LyricMotionStyle.CodeEditor)) {
            fun revealAt(positionMs: Float) = sampleLyricMotion(
                style, 0, 1_000L, 2_000L, 1_000L, 2_000L, positionMs,
                wordCharCount = 5,
            ).reveal
            // Five characters over a second: one slot each, shown
            // from the slot's start, so a floor over the reveal
            // counts the character in progress.
            assertEquals(0f, revealAt(999f))
            assertTrue(revealAt(1_000f) >= 0.2f, "$style first glyph at onset")
            assertTrue(revealAt(1_199f) < 0.4f, "$style still one glyph")
            assertTrue(revealAt(1_200f) >= 0.4f, "$style second glyph on its onset")
            assertEquals(1f, revealAt(2_000f))
        }
    }

    @Test
    fun `split letters cascade from the onset in milliseconds`() {
        // A held word: the last of five letters lands a short
        // cascade after the onset, not past mid-word, and is
        // already lifted in its first frame.
        val last = sampleLyricMotionChar(
            LyricMotionStyle.SplitLetters, 0, 4, 5, 1_000L, 2_000L, 1_120f,
        )
        assertTrue(last.dyEm < -0.10f && last.scaleX > 1.05f)
        val first = sampleLyricMotionChar(
            LyricMotionStyle.SplitLetters, 0, 0, 5, 1_000L, 2_000L, 1_000f,
        )
        assertTrue(first.dyEm < -0.10f && first.alpha > 0.999f)
        val before = sampleLyricMotionChar(
            LyricMotionStyle.SplitLetters, 0, 0, 5, 1_000L, 2_000L, 999f,
        )
        assertTrue(before.isIdentity)
    }

    @Test
    fun `particles attack fast instead of arching`() {
        val sparks = lyricMotionParticles(seed = 42, positionMs = 90f)
        assertTrue(sparks.first().alpha > 0.35f)
    }

    @Test
    fun `particles are capped and deterministic`() {
        val first = lyricMotionParticles(seed = 42, positionMs = 1_234f)
        val again = lyricMotionParticles(seed = 42, positionMs = 1_234f)
        assertEquals(first, again)
        assertTrue(first.size <= LYRIC_MOTION_MAX_PARTICLES)
        assertTrue(first.all { it.alpha in 0f..1f && it.radiusEm > 0f })
        val later = lyricMotionParticles(seed = 42, positionMs = 2_234f)
        assertTrue(first != later)
    }

    @Test
    fun `synthetic words share the span in order`() {
        val words = syntheticLyricWords("your sound in bloom", 1_000L, 5_000L)
        assertEquals(listOf("your", "sound", "in", "bloom"), words.map { it.text })
        assertEquals(1_000L, words.first().startMs)
        assertEquals(5_000L, words.last().endMs)
        for (index in 1 until words.size) {
            assertEquals(words[index - 1].endMs, words[index].startMs)
            assertTrue(words[index].endMs > words[index].startMs)
        }
        assertTrue(syntheticLyricWords("   ", 0L, 1_000L).isEmpty())
    }

    @Test
    fun `the rust tokenizer colours the shapes lyrics take`() {
        val tokens = rustTokens("fn bloom() { sing!(\"la\", 42); } // hush")
        fun kindOf(text: String) = tokens.firstOrNull {
            "fn bloom() { sing!(\"la\", 42); } // hush"
                .substring(it.start, it.end) == text
        }?.kind
        assertEquals(RustTokenKind.Keyword, kindOf("fn"))
        assertEquals(RustTokenKind.Function, kindOf("bloom"))
        assertEquals(RustTokenKind.Macro, kindOf("sing"))
        assertEquals(RustTokenKind.StringLiteral, kindOf("\"la\""))
        assertEquals(RustTokenKind.Number, kindOf("42"))
        assertEquals(RustTokenKind.Comment, kindOf("// hush"))
        val lifetime = rustTokens("let x: &'a str = \"y\";")
        assertTrue(lifetime.any { it.kind == RustTokenKind.Lifetime })
        assertTrue(lifetime.any { it.kind == RustTokenKind.Type })
    }

    @Test
    fun `word colours cycle the palette`() {
        assertEquals(lyricMotionWordColor(0), lyricMotionWordColor(LYRIC_MOTION_PALETTE.size))
        assertTrue(abs(lyricMotionWordColor(1) - lyricMotionWordColor(0)) > 0)
    }
}
