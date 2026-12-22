package com.lilybloom.music

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricSyllable
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.data.lyrics.adjustedLyricsPositionMs
import com.lilybloom.music.data.lyrics.lyricLinePositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.ui.lyricvideo.activeLineIndex
import com.lilybloom.music.ui.lyricvideo.shiftedLyricsShareLines
import com.lilybloom.music.ui.lyricvideo.timedWords
import com.lilybloom.music.ui.player.LyricsShareLine
import org.junit.Assert.assertEquals
import org.junit.Test

/** One offset sign everywhere: positive delays, negative advances. */
class LyricsOffsetSignTest {

    @Test fun positiveOffsetDelaysEverySurfaceClock() {
        // The player semantics floating, ambient and island now share:
        // at 10s of audio a +1.5s offset reads the lyric clock at 8.5s.
        assertEquals(8_500L, adjustedLyricsPositionMs(10_000L, 1_500))
    }

    @Test fun negativeOffsetAdvancesEverySurfaceClock() {
        assertEquals(11_500L, adjustedLyricsPositionMs(10_000L, -1_500))
        assertEquals(0L, adjustedLyricsPositionMs(500L, 1_500))
    }

    @Test fun lineLeadsWordSweepByDesign() {
        // Line shown 600ms early, sweep 200ms early, offset once.
        assertEquals(10_600L, lyricLinePositionMs(10_000L, 0))
        assertEquals(10_200L, lyricWordPositionMs(10_000L, 0))
        assertEquals(9_100L, lyricLinePositionMs(10_000L, 1_500))
        assertEquals(8_700L, lyricWordPositionMs(10_000L, 1_500))
    }

    private fun passage(): List<LyricsShareLine> = listOf(
        LyricsShareLine(
            text = "golden hour",
            subText = null,
            startMs = 4_000L,
            endMs = 8_000L,
            timing = LyricLine(
                timeMs = 4_000L,
                text = "golden hour",
                words = listOf(
                    LyricWord(
                        4_000L, 5_000L, "golden",
                        syllables = listOf(
                            LyricSyllable(4_000L, 4_500L, 0, 3),
                            LyricSyllable(4_500L, 5_000L, 3, 6),
                        ),
                    ),
                    LyricWord(6_000L, 8_000L, "hour"),
                ),
                sungUntilMs = 8_000L,
                background = LyricLine(timeMs = 5_000L, text = "(ooh)"),
            ),
        ),
        LyricsShareLine(
            text = "next line", subText = null,
            startMs = 9_000L, endMs = 12_000L,
        ),
    )

    @Test fun positiveOffsetDelaysLyricVideoStamps() {
        val shifted = shiftedLyricsShareLines(passage(), offsetMs = 1_500)
        assertEquals(5_300L, shifted[0].startMs)
        assertEquals(9_300L, shifted[0].endMs)
        assertEquals(5_300L, shifted[0].timing?.timeMs)
        assertEquals(9_300L, shifted[0].timing?.sungUntilMs)
        assertEquals(6_300L, shifted[0].timing?.background?.timeMs)
        val words = timedWords(shifted[0])
        assertEquals(5_300L, words[0].startMs)
        assertEquals(7_300L, words[1].startMs)
        assertEquals(
            5_800L,
            shifted[0].timing?.words?.first()?.syllables?.first()?.endMs,
        )
        // The second line activates its 600ms lead before its delayed
        // stamp: at 9.8s of audio it has not taken over, at 10s it has.
        assertEquals(0, activeLineIndex(shifted, 9_800L))
        assertEquals(1, activeLineIndex(shifted, 10_000L))
    }

    @Test fun negativeOffsetAdvancesLyricVideoStamps() {
        val shifted = shiftedLyricsShareLines(passage(), offsetMs = -1_500)
        assertEquals(2_300L, shifted[0].startMs)
        assertEquals(7_300L, shifted[1].startMs)
        assertEquals(1, activeLineIndex(shifted, 8_000L))
        assertEquals(0, activeLineIndex(shiftedLyricsShareLines(passage(), 0), 8_000L))
    }

    @Test fun denseLinesCapTheLead() {
        // Lines 400ms apart: the successor's lead caps at 200ms, so it
        // takes over halfway through its predecessor instead of 200ms
        // before that predecessor is sung.
        val dense = shiftedLyricsShareLines(
            listOf(
                LyricsShareLine(text = "one", subText = null, startMs = 4_000L, endMs = 4_400L),
                LyricsShareLine(text = "two", subText = null, startMs = 4_400L, endMs = 6_000L),
            ),
            offsetMs = 0,
        )
        assertEquals(0, activeLineIndex(dense, 4_199L))
        assertEquals(1, activeLineIndex(dense, 4_200L))
        // A line with room keeps the full 600ms lead.
        val roomy = shiftedLyricsShareLines(passage(), offsetMs = 0)
        assertEquals(0, activeLineIndex(roomy, 8_399L))
        assertEquals(1, activeLineIndex(roomy, 8_400L))
    }

    @Test fun sweepTailLandsExactlyAtTakeover() {
        // Line 4.0-6.0s, last word from 5.6s, next line at 6.2s
        // activating at 5.8s on the word clock: the sweep runs true
        // until the tail, then lands whole in the same instant the
        // next line takes over. No finished-line hold before the
        // jump, and no cut word either: the tail eases into the
        // landing, so the last 30fps frame before it already stands
        // within a few milliseconds of word time from whole.
        assertEquals(5_000L, lyricSweepPositionMs(5_000L, 4_000L, 6_000L, 5_600L, 6_200L))
        // Not whole 90ms early any more, and still moving there.
        val ninetyEarly = lyricSweepPositionMs(5_710L, 4_000L, 6_000L, 5_600L, 6_200L)
        assertEquals(true, ninetyEarly < 6_000L)
        assertEquals(
            true,
            lyricSweepPositionMs(5_740L, 4_000L, 6_000L, 5_600L, 6_200L) > ninetyEarly,
        )
        // One frame before the takeover the last word is near-whole,
        // and at the takeover it is exactly whole.
        val lastFrame = lyricSweepPositionMs(5_767L, 4_000L, 6_000L, 5_600L, 6_200L)
        assertEquals(true, lastFrame >= 5_975L && lastFrame < 6_000L)
        assertEquals(6_000L, lyricSweepPositionMs(5_800L, 4_000L, 6_000L, 5_600L, 6_200L))
        val midTail = lyricSweepPositionMs(5_650L, 4_000L, 6_000L, 5_600L, 6_200L)
        assertEquals(true, midTail > 5_650L)
        // The tail never runs behind the song's clock or backwards.
        var previous = 0L
        for (at in 4_000L..5_800L step 10L) {
            val swept = lyricSweepPositionMs(at, 4_000L, 6_000L, 5_600L, 6_200L)
            assertEquals(true, swept >= at && swept >= previous)
            previous = swept
        }
        // A fast line whose last word runs well past the takeover
        // (1.7s here) still finishes whole, at the takeover itself.
        assertEquals(
            true,
            lyricSweepPositionMs(1_610L, 0L, 2_000L, 1_600L, 2_100L) < 2_000L,
        )
        assertEquals(
            2_000L,
            lyricSweepPositionMs(1_700L, 0L, 2_000L, 1_600L, 2_100L),
        )
        // Roomy lines keep the song's own clock untouched, past
        // their end as well as before it.
        assertEquals(5_900L, lyricSweepPositionMs(5_900L, 4_000L, 6_000L, 5_600L, 9_000L))
        assertEquals(6_100L, lyricSweepPositionMs(6_100L, 4_000L, 6_000L, 5_600L, 9_000L))
    }

    @Test fun zeroOffsetStillCarriesTheWordLead() {
        val shifted = shiftedLyricsShareLines(passage(), offsetMs = 0)
        assertEquals(3_800L, shifted[0].startMs)
        assertEquals(8_800L, shifted[1].startMs)
    }
}
