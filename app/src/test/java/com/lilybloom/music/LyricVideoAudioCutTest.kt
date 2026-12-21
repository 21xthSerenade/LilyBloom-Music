package com.lilybloom.music

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.ui.lyricvideo.lyricVideoLineBounds
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.shareTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The song under the lyric video must play whole: no cut flush
 * against a lyric stamp at the head, the tail, or a skip, and no
 * line dropped or overlapped into a repeated slice.
 */
class LyricVideoAudioCutTest {

    private fun line(startMs: Long, endMs: Long) =
        LyricsShareLine(text = "la", subText = null, startMs = startMs, endMs = endMs)

    @Test fun aPassageGetsHeadAndTailAir() {
        val timeline = shareTimeline(listOf(line(10_000L, 14_000L), line(14_000L, 18_000L)))!!
        // 150ms before the first stamp, 300ms after the last end, one
        // continuous stretch, windows shifted by the head pad and the
        // last line held through the tail.
        assertEquals(listOf(9_850L to 18_300L), timeline.segments)
        assertEquals(8_450L, timeline.durationMs)
        assertEquals(150_000L, timeline.windows[0].fromUs)
        assertEquals(8_450_000L, timeline.windows[1].toUs)
        // The painter's clock reads the padded bounds too.
        assertEquals(9_850L, timeline.trackMsAt(0L))
        assertEquals(18_300L, timeline.trackMsAt(timeline.durationMs * 1000))
    }

    @Test fun headPadClampsAtTheTrackStart() {
        val timeline = shareTimeline(listOf(line(100L, 4_000L)))!!
        assertEquals(listOf(0L to 4_300L), timeline.segments)
        assertEquals(4_300L, timeline.durationMs)
    }

    @Test fun aSkipPadsBothSidesOfTheJoin() {
        val timeline = shareTimeline(
            listOf(line(10_000L, 14_000L), line(40_000L, 44_000L)),
        )!!
        assertEquals(
            listOf(9_850L to 14_300L, 39_850L to 44_300L),
            timeline.segments,
        )
        assertEquals(4_450L + 4_450L, timeline.durationMs)
        // The second line lights 150ms into its stretch, after the
        // first stretch and its pads.
        assertEquals((4_450L + 150L) * 1000, timeline.windows[1].fromUs)
    }

    @Test fun stretchesSeparatedByLessThanThePadsMerge() {
        // A 200ms gap is not a skip worth cutting for: one take.
        val timeline = shareTimeline(
            listOf(line(10_000L, 14_000L), line(14_200L, 18_000L)),
        )!!
        assertEquals(listOf(9_850L to 18_300L), timeline.segments)
        assertEquals(8_450L, timeline.durationMs)
    }

    @Test fun anOverlappingLinePlaysOnceInOneStretch() {
        // The first line's background vocal runs 1s past the second
        // line's stamp: the overlap must not replay.
        val timeline = shareTimeline(
            listOf(line(10_000L, 15_000L), line(14_000L, 18_000L)),
        )!!
        assertEquals(listOf(9_850L to 18_300L), timeline.segments)
        assertEquals(8_450L, timeline.durationMs)
        // The second line lights at its own stamp inside the stretch.
        assertEquals((150L + 4_000L) * 1000, timeline.windows[1].fromUs)
    }

    @Test fun aVeryShortLineIsKeptNotDropped() {
        val timeline = shareTimeline(listOf(line(10_000L, 10_200L)))
        assertNotNull(timeline)
        assertEquals(1, timeline!!.windows.size)
        // Minimum span, plus both pads.
        assertEquals(listOf(9_850L to 10_600L), timeline.segments)
    }

    @Test fun padsNeverBreakTheSafetyCap() {
        val lines = buildList {
            repeat(20) { i ->
                if (i > 0) {
                    add(
                        LyricsShareLine(
                            text = "", subText = null, isGap = true,
                            startMs = i * 30_000L - 20_000L, endMs = i * 30_000L,
                        ),
                    )
                }
                add(line(i * 30_000L, i * 30_000L + 5_000L))
            }
        }
        val timeline = shareTimeline(lines)!!
        assertTrue("was ${timeline.durationMs} ms", timeline.durationMs <= 180_000L)
    }

    @Test fun boundsHoldPastTheNextStampForABackgroundVocal() {
        val lines = listOf(
            LyricLine(
                timeMs = 10_000L,
                text = "lead",
                background = LyricLine(
                    timeMs = 12_000L,
                    text = "(ooh)",
                    sungUntilMs = 15_500L,
                ),
            ),
            LyricLine(timeMs = 14_000L, text = "next"),
        )
        val bounds = lyricVideoLineBounds(lines)
        assertEquals(10_000L to 15_500L, bounds[0])
    }

    @Test fun boundsHoldForTheLastWordAndAHeldNote() {
        val wordSynced = listOf(
            LyricLine(
                timeMs = 10_000L,
                text = "held",
                words = listOf(LyricWord(9_900L, 22_000L, "held")),
            ),
            LyricLine(timeMs = 30_000L, text = "next"),
        )
        // Earliest word stamp starts it; the word's own end, past
        // the 9s interlude cap, ends it.
        assertEquals(9_900L to 22_000L, lyricVideoLineBounds(wordSynced)[0])

        val stated = listOf(
            LyricLine(timeMs = 10_000L, text = "held", sungUntilMs = 25_000L),
            LyricLine(timeMs = 40_000L, text = "next"),
        )
        assertEquals(10_000L to 25_000L, lyricVideoLineBounds(stated)[0])
    }

    @Test fun boundsWithoutAStatedEndPlayThroughToTheNextLine() {
        val lines = listOf(
            LyricLine(timeMs = 10_000L, text = "one"),
            LyricLine(timeMs = 14_000L, text = "two"),
            LyricLine(timeMs = 60_000L, text = "three"),
        )
        val bounds = lyricVideoLineBounds(lines)
        assertEquals(10_000L to 14_000L, bounds[0])
        // A long interlude does not all ride along with one line.
        assertEquals(14_000L to 23_000L, bounds[1])
        // The last line gets the fallback span.
        assertEquals(60_000L to 65_000L, bounds[2])
    }
}
