package com.lilybloom.music

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricSyllable
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.data.lyrics.adjustedLyricsPositionMs
import com.lilybloom.music.data.lyrics.lyricLinePositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricPlayingPositionMs
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.ui.lyricvideo.activeLineIndex
import com.lilybloom.music.ui.lyricvideo.shiftedLyricsShareLines
import com.lilybloom.music.ui.lyricvideo.timedWords
import com.lilybloom.music.ui.player.LyricsShareLine
import org.junit.Assert.assertEquals
import org.junit.Test

/** One offset sign everywhere, LRC convention: positive advances, negative delays. */
class LyricsOffsetSignTest {

    @Test fun positiveOffsetAdvancesEverySurfaceClock() {
        assertEquals(11_500L, adjustedLyricsPositionMs(10_000L, 1_500))
    }

    @Test fun negativeOffsetDelaysEverySurfaceClock() {
        assertEquals(8_500L, adjustedLyricsPositionMs(10_000L, -1_500))
        assertEquals(0L, adjustedLyricsPositionMs(500L, -1_500))
    }

    @Test fun zeroHouseShiftEverywhere() {
        // Source timestamps as-is: only the listener offset moves anything.
        assertEquals(10_000L, lyricLinePositionMs(10_000L, 0))
        assertEquals(10_000L, lyricWordPositionMs(10_000L, 0))
        assertEquals(11_500L, lyricLinePositionMs(10_000L, 1_500))
        assertEquals(11_500L, lyricWordPositionMs(10_000L, 1_500))
        assertEquals(8_500L, lyricWordPositionMs(10_000L, -1_500))
    }

    @Test fun lineActivatesAtItsOwnStart() {
        assertEquals(5_000L, lyricLineActivationMs(null, 5_000L))
        assertEquals(5_000L, lyricLineActivationMs(4_900L, 5_000L))
        val lines = listOf(0L, 5_000L, 10_000L)
        assertEquals(0, lyricActiveLineIndex(lines, 4_999L, { it }))
        assertEquals(1, lyricActiveLineIndex(lines, 5_000L, { it }))
        assertEquals(1, lyricActiveLineIndex(lines, 9_999L, { it }))
        assertEquals(2, lyricActiveLineIndex(lines, 10_000L, { it }))
    }

    @Test fun timelineMappingAndSeekInverseRoundTrip() {
        // Video intro 8s longer: lyric time is playing time minus 8s.
        val offset = LyricTimelineMapping.Offset(-8_000L)
        assertEquals(12_000L, lyricTimelinePositionMs(20_000L, offset))
        assertEquals(20_000L, lyricPlayingPositionMs(12_000L, offset))
        val segments = LyricTimelineMapping.Segments(
            VersionTimeMap(
                listOf(
                    VersionTimeMap.Segment(
                        fromStartMs = 8_000L, toStartMs = 0L, durationMs = 180_000L,
                    ),
                ),
            ),
        )
        assertEquals(12_000L, lyricTimelinePositionMs(20_000L, segments))
        assertEquals(20_000L, lyricPlayingPositionMs(12_000L, segments))
        assertEquals(
            12_000L,
            lyricTimelinePositionMs(12_000L, LyricTimelineMapping.Identity),
        )
        assertEquals(
            12_000L,
            lyricPlayingPositionMs(12_000L, LyricTimelineMapping.Unknown),
        )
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

    @Test fun negativeOffsetDelaysLyricVideoStamps() {
        val shifted = shiftedLyricsShareLines(passage(), offsetMs = -1_500)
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
        assertEquals(0, activeLineIndex(shifted, 10_499L))
        assertEquals(1, activeLineIndex(shifted, 10_500L))
    }

    @Test fun positiveOffsetAdvancesLyricVideoStamps() {
        val shifted = shiftedLyricsShareLines(passage(), offsetMs = 1_500)
        assertEquals(2_500L, shifted[0].startMs)
        assertEquals(7_500L, shifted[1].startMs)
        assertEquals(0, activeLineIndex(shifted, 7_499L))
        assertEquals(1, activeLineIndex(shifted, 7_500L))
        assertEquals(0, activeLineIndex(shiftedLyricsShareLines(passage(), 0), 8_000L))
    }

    @Test fun denseLinesActivateAtStart() {
        val dense = shiftedLyricsShareLines(
            listOf(
                LyricsShareLine(text = "one", subText = null, startMs = 4_000L, endMs = 4_400L),
                LyricsShareLine(text = "two", subText = null, startMs = 4_400L, endMs = 6_000L),
            ),
            offsetMs = 0,
        )
        assertEquals(0, activeLineIndex(dense, 4_399L))
        assertEquals(1, activeLineIndex(dense, 4_400L))
        val roomy = shiftedLyricsShareLines(passage(), offsetMs = 0)
        assertEquals(0, activeLineIndex(roomy, 8_999L))
        assertEquals(1, activeLineIndex(roomy, 9_000L))
    }

    @Test fun sweepTailLandsWholeBeforeTakeover() {
        // The body reads source timestamps as-is; only the tail
        // compresses so the sweep reaches the end before handover.
        assertEquals(5_000L, lyricSweepPositionMs(5_000L, 4_000L, 6_000L, 5_600L, 6_200L, completeTail = true))
        assertEquals(6_000L, lyricSweepPositionMs(5_976L, 4_000L, 6_000L, 5_600L, 6_200L, completeTail = true))
        assertEquals(6_000L, lyricSweepPositionMs(5_976L, 4_000L, 6_000L, 5_600L, 6_000L, completeTail = true))
        assertEquals(6_800L, lyricSweepPositionMs(6_176L, 4_000L, 6_800L, 6_400L, 6_200L, completeTail = true))
        assertEquals(5_919L, lyricSweepPositionMs(5_900L, 4_000L, 6_000L, 5_600L, 9_000L, completeTail = true))
        // Surfaces that already sweep whole keep the source clock.
        assertEquals(5_976L, lyricSweepPositionMs(5_976L, 4_000L, 6_000L, 5_600L, 6_000L))
        assertEquals(5_900L, lyricSweepPositionMs(5_900L, 4_000L, 6_000L, 5_600L, 9_000L))
    }

    @Test fun zeroOffsetKeepsSourceStamps() {
        val shifted = shiftedLyricsShareLines(passage(), offsetMs = 0)
        assertEquals(4_000L, shifted[0].startMs)
        assertEquals(9_000L, shifted[1].startMs)
    }
}
