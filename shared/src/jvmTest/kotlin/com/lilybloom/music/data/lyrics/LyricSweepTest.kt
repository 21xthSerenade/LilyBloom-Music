package com.lilybloom.music.data.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricSweepTest {

    private fun line(
        startMs: Long = 4_000L,
        lastWordEndMs: Long = 6_000L,
    ) = LyricLine(
        timeMs = startMs,
        text = "golden hour",
        words = listOf(
            LyricWord(startMs, startMs + 1_000L, "golden"),
            LyricWord(lastWordEndMs - 400L, lastWordEndMs, "hour"),
        ),
        sungUntilMs = lastWordEndMs,
    )

    private fun sweepAt(line: LyricLine, positionMs: Long, nextStartMs: Long?) =
        lyricSweepPositionMs(
            positionMs,
            line.timeMs,
            line.words.last().endMs,
            line.words.last().startMs,
            nextStartMs,
            completeTail = true,
        )

    @Test
    fun `body of the line reads source timestamps as-is`() {
        val line = line()
        assertEquals(4_000L, sweepAt(line, 4_000L, 6_200L))
        assertEquals(5_000L, sweepAt(line, 5_000L, 6_200L))
        assertTrue(line.revealedChars(sweepAt(line, 5_000L, 6_200L)) < line.text.length)
    }

    @Test
    fun `sweep lands whole before a roomy next line`() {
        val line = line()
        val swept = sweepAt(line, 5_976L, 9_000L)
        assertEquals(6_000L, swept)
        assertEquals(line.text.length.toFloat(), line.revealedChars(swept))
    }

    @Test
    fun `sweep lands whole when the last word ends at the next line`() {
        val line = line()
        val swept = sweepAt(line, 5_976L, 6_000L)
        assertEquals(6_000L, swept)
        assertEquals(line.text.length.toFloat(), line.revealedChars(swept))
    }

    @Test
    fun `sweep lands whole when the last word overruns the next line`() {
        val line = line(lastWordEndMs = 6_800L)
        assertEquals(5_000L, sweepAt(line, 5_000L, 6_200L))
        val swept = sweepAt(line, 6_176L, 6_200L)
        assertEquals(6_800L, swept)
        assertEquals(line.text.length.toFloat(), line.revealedChars(swept))
    }

    @Test
    fun `short and long lines both finish before takeover`() {
        val short = LyricLine(
            timeMs = 1_000L,
            text = "go now",
            words = listOf(LyricWord(1_000L, 1_150L, "go"), LyricWord(1_150L, 1_400L, "now")),
        )
        assertEquals(
            short.text.length.toFloat(),
            short.revealedChars(sweepAt(short, 1_276L, 1_300L)),
        )

        val long = line(startMs = 10_000L, lastWordEndMs = 22_000L)
        assertEquals(
            long.text.length.toFloat(),
            long.revealedChars(sweepAt(long, 19_976L, 20_000L)),
        )
    }

    @Test
    fun `karaoke syllables reach the exact word end`() {
        val line = LyricLine(
            timeMs = 1_000L,
            text = "bloom",
            words = listOf(
                LyricWord(
                    1_000L, 2_000L, "bloom",
                    syllables = listOf(
                        LyricSyllable(1_000L, 1_500L, 0, 2),
                        LyricSyllable(1_500L, 2_000L, 2, 5),
                    ),
                ),
            ),
        )
        assertEquals(5f, line.revealedChars(sweepAt(line, 1_976L, 2_000L)))
    }

    @Test
    fun `every motion style reads a completed sweep at takeover`() {
        val line = line(lastWordEndMs = 6_800L)
        val swept = sweepAt(line, 6_176L, 6_200L)
        for (style in LyricMotionStyle.entries) {
            assertEquals(
                line.text.length.toFloat(),
                line.revealedChars(swept),
                "$style sweep incomplete",
            )
            if (style.isReveal) {
                val sample = sampleLyricMotion(
                    style, line.words.lastIndex,
                    line.words.last().startMs, line.words.last().endMs,
                    line.timeMs, line.words.last().endMs, swept.toFloat(),
                    wordCharCount = line.words.last().text.length,
                )
                assertEquals(1f, sample.reveal, "$style reveal incomplete")
            }
        }
    }

    @Test
    fun `sublyrics finish with the original line`() {
        val source = line(lastWordEndMs = 6_800L)
        val sub = LyricLine(
            timeMs = source.timeMs,
            text = "jam keemasan",
            timingSource = source,
        )
        val swept = sweepAt(source, 6_176L, 6_200L)
        assertEquals(sub.text.length.toFloat(), sub.revealedChars(swept))
    }

    @Test
    fun `sweep position never runs backwards`() {
        val line = line(lastWordEndMs = 6_800L)
        var previous = Long.MIN_VALUE
        for (at in 4_000L..6_200L step 10L) {
            val swept = sweepAt(line, at, 6_200L)
            assertTrue(swept >= at && swept >= previous, "sweep at $at was $swept")
            previous = swept
        }
    }
}
