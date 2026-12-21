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
        assertEquals(RustTokenKind.KEYWORD, kindOf("fn"))
        assertEquals(RustTokenKind.FUNCTION, kindOf("bloom"))
        assertEquals(RustTokenKind.MACRO, kindOf("sing"))
        assertEquals(RustTokenKind.STRING, kindOf("\"la\""))
        assertEquals(RustTokenKind.NUMBER, kindOf("42"))
        assertEquals(RustTokenKind.COMMENT, kindOf("// hush"))
        val lifetime = rustTokens("let x: &'a str = \"y\";")
        assertTrue(lifetime.any { it.kind == RustTokenKind.LIFETIME })
        assertTrue(lifetime.any { it.kind == RustTokenKind.TYPE })
    }

    @Test
    fun `word colours cycle the palette`() {
        assertEquals(lyricMotionWordColor(0), lyricMotionWordColor(LYRIC_MOTION_PALETTE.size))
        assertTrue(abs(lyricMotionWordColor(1) - lyricMotionWordColor(0)) > 0)
    }
}
