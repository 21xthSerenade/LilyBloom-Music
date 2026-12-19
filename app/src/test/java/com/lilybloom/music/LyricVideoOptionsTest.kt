package com.lilybloom.music

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.ui.lyricvideo.LyricVideoOptions
import com.lilybloom.music.ui.lyricvideo.LyricVideoQuality
import com.lilybloom.music.ui.lyricvideo.LyricVideoRatio
import com.lilybloom.music.ui.lyricvideo.LyricVideoStyle
import com.lilybloom.music.ui.lyricvideo.activeLineIndex
import com.lilybloom.music.ui.lyricvideo.timedWords
import com.lilybloom.music.ui.player.LyricsShareLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lyric video studio's timing and sizing rules, without a canvas. */
class LyricVideoOptionsTest {

    @Test fun wordStampsAreUsedAsTheyAre() {
        val line = LyricsShareLine(
            text = "golden hour",
            subText = null,
            startMs = 1_000L,
            endMs = 3_000L,
            timing = LyricLine(
                timeMs = 1_000L,
                text = "golden hour",
                words = listOf(
                    LyricWord(1_000L, 1_800L, "golden"),
                    LyricWord(2_200L, 3_000L, "hour"),
                ),
            ),
        )
        val words = timedWords(line)
        assertEquals(2, words.size)
        assertEquals(1_000L, words[0].startMs)
        assertEquals(1_800L, words[0].endMs)
        assertEquals(2_200L, words[1].startMs)
    }

    @Test fun lineSyncIsSharedOutByWordLength() {
        val line = LyricsShareLine(
            text = "a longerword",
            subText = null,
            startMs = 0L,
            endMs = 6_000L,
        )
        val words = timedWords(line)
        assertEquals(2, words.size)
        assertEquals(0L, words[0].startMs)
        // The long word holds the highlight far longer than the short one,
        // and together they cover the line exactly.
        assertTrue(words[1].endMs - words[1].startMs > words[0].endMs - words[0].startMs)
        assertEquals(words[0].endMs, words[1].startMs)
        assertEquals(6_000L, words[1].endMs)
    }

    @Test fun unsyncedWordsCarryNoTime() {
        val line = LyricsShareLine(text = "no timing here", subText = null)
        assertTrue(timedWords(line).all { it.startMs == 0L && it.endMs == 0L })
    }

    @Test fun frameSizesFollowRatioAndQuality() {
        fun size(ratio: LyricVideoRatio, quality: LyricVideoQuality): Pair<Int, Int> {
            val options = LyricVideoOptions(ratio = ratio, quality = quality)
            return options.width to options.height
        }
        assertEquals(1080 to 1920, size(LyricVideoRatio.STORY, LyricVideoQuality.P1080))
        assertEquals(720 to 1280, size(LyricVideoRatio.STORY, LyricVideoQuality.P720))
        assertEquals(1920 to 1080, size(LyricVideoRatio.WIDE, LyricVideoQuality.P1080))
        assertEquals(1080 to 1080, size(LyricVideoRatio.SQUARE, LyricVideoQuality.P1080))
        assertEquals(720 to 900, size(LyricVideoRatio.PORTRAIT, LyricVideoQuality.P720))
    }

    @Test fun stylesIncludeTheFullScreenCard() {
        assertEquals(4, LyricVideoStyle.entries.size)
        assertEquals(LyricVideoStyle.CARD, LyricVideoStyle.entries.last())
        // Every ratio and quality stays available to the card; nothing gates it.
        LyricVideoRatio.entries.forEach { ratio ->
            LyricVideoQuality.entries.forEach { quality ->
                val options = LyricVideoOptions(
                    style = LyricVideoStyle.CARD, ratio = ratio, quality = quality,
                )
                assertTrue(options.width > 0 && options.height > 0)
                assertEquals(0, options.width % 2)
                assertEquals(0, options.height % 2)
            }
        }
    }

    @Test fun activeLineIsTheLastOneStarted() {
        val lines = listOf(0L, 4_000L, 9_000L).mapIndexed { index, start ->
            LyricsShareLine(text = "line $index", subText = null, startMs = start, endMs = start + 3_000L)
        }
        assertEquals(0, activeLineIndex(lines, 0L))
        assertEquals(1, activeLineIndex(lines, 5_000L))
        assertEquals(2, activeLineIndex(lines, 60_000L))
    }
}
