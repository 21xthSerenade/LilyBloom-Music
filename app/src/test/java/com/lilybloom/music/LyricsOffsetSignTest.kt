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
        assertEquals(8_500L, adjustedLyricsPositionMs(10_000L, 1_500))
    }

    @Test fun negativeOffsetAdvancesEverySurfaceClock() {
        assertEquals(11_500L, adjustedLyricsPositionMs(10_000L, -1_500))
        assertEquals(0L, adjustedLyricsPositionMs(500L, 1_500))
    }

    @Test fun lineLeadsAndKaraokeWordsKeepTheirStamps() {
        assertEquals(10_200L, lyricLinePositionMs(10_000L, 0))
        assertEquals(10_000L, lyricWordPositionMs(10_000L, 0))
        assertEquals(8_700L, lyricLinePositionMs(10_000L, 1_500))
        assertEquals(8_500L, lyricWordPositionMs(10_000L, 1_500))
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
        assertEquals(5_500L, shifted[0].startMs)
        assertEquals(9_500L, shifted[0].endMs)
        assertEquals(5_500L, shifted[0].timing?.timeMs)
        assertEquals(9_500L, shifted[0].timing?.sungUntilMs)
        assertEquals(6_500L, shifted[0].timing?.background?.timeMs)
        val words = timedWords(shifted[0])
        assertEquals(5_500L, words[0].startMs)
        assertEquals(7_500L, words[1].startMs)
        assertEquals(
            6_000L,
            shifted[0].timing?.words?.first()?.syllables?.first()?.endMs,
        )
        assertEquals(0, activeLineIndex(shifted, 10_299L))
        assertEquals(1, activeLineIndex(shifted, 10_300L))
    }

    @Test fun negativeOffsetAdvancesLyricVideoStamps() {
        val shifted = shiftedLyricsShareLines(passage(), offsetMs = -1_500)
        assertEquals(2_500L, shifted[0].startMs)
        assertEquals(7_500L, shifted[1].startMs)
        assertEquals(1, activeLineIndex(shifted, 8_000L))
        assertEquals(0, activeLineIndex(shiftedLyricsShareLines(passage(), 0), 8_000L))
    }

    @Test fun denseLinesCapTheLead() {
        val dense = shiftedLyricsShareLines(
            listOf(
                LyricsShareLine(text = "one", subText = null, startMs = 4_000L, endMs = 4_400L),
                LyricsShareLine(text = "two", subText = null, startMs = 4_400L, endMs = 6_000L),
            ),
            offsetMs = 0,
        )
        assertEquals(0, activeLineIndex(dense, 4_199L))
        assertEquals(1, activeLineIndex(dense, 4_200L))
        val roomy = shiftedLyricsShareLines(passage(), offsetMs = 0)
        assertEquals(0, activeLineIndex(roomy, 8_799L))
        assertEquals(1, activeLineIndex(roomy, 8_800L))
    }

    @Test fun sweepTailLandsExactlyAtTakeover() {
        assertEquals(5_000L, lyricSweepPositionMs(5_000L, 4_000L, 6_000L, 5_600L, 6_000L))
        val ninetyEarly = lyricSweepPositionMs(5_710L, 4_000L, 6_000L, 5_600L, 6_000L)
        assertEquals(true, ninetyEarly < 6_000L)
        assertEquals(
            true,
            lyricSweepPositionMs(5_740L, 4_000L, 6_000L, 5_600L, 6_000L) > ninetyEarly,
        )
        val lastFrame = lyricSweepPositionMs(5_767L, 4_000L, 6_000L, 5_600L, 6_000L)
        assertEquals(true, lastFrame >= 5_975L && lastFrame < 6_000L)
        assertEquals(6_000L, lyricSweepPositionMs(5_800L, 4_000L, 6_000L, 5_600L, 6_000L))
        val midTail = lyricSweepPositionMs(5_650L, 4_000L, 6_000L, 5_600L, 6_000L)
        assertEquals(true, midTail > 5_650L)
        var previous = 0L
        for (at in 4_000L..5_800L step 10L) {
            val swept = lyricSweepPositionMs(at, 4_000L, 6_000L, 5_600L, 6_000L)
            assertEquals(true, swept >= at && swept >= previous)
            previous = swept
        }
        assertEquals(
            true,
            lyricSweepPositionMs(1_610L, 0L, 2_000L, 1_600L, 2_100L) < 2_000L,
        )
        assertEquals(
            2_000L,
            lyricSweepPositionMs(1_900L, 0L, 2_000L, 1_600L, 2_100L),
        )
        assertEquals(5_900L, lyricSweepPositionMs(5_900L, 4_000L, 6_000L, 5_600L, 9_000L))
        assertEquals(6_100L, lyricSweepPositionMs(6_100L, 4_000L, 6_000L, 5_600L, 9_000L))
    }

    @Test fun zeroOffsetKeepsWordStampsExactly() {
        val shifted = shiftedLyricsShareLines(passage(), offsetMs = 0)
        assertEquals(4_000L, shifted[0].startMs)
        assertEquals(9_000L, shifted[1].startMs)
    }
}
