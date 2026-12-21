package com.lilybloom.music

import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.ui.lyricvideo.LyricVideoBackground
import com.lilybloom.music.ui.lyricvideo.LyricVideoDuration
import com.lilybloom.music.ui.lyricvideo.LyricVideoFrameRate
import com.lilybloom.music.ui.lyricvideo.LyricVideoOptions
import com.lilybloom.music.ui.lyricvideo.lyricVideoTimeline
import com.lilybloom.music.ui.lyricvideo.songDurationMs
import com.lilybloom.music.ui.lyricvideo.LyricVideoQuality
import com.lilybloom.music.ui.lyricvideo.LyricVideoRatio
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.lyricvideo.LyricVideoFont
import com.lilybloom.music.ui.lyricvideo.LyricVideoStyle
import com.lilybloom.music.ui.lyricvideo.catalogId
import com.lilybloom.music.ui.lyricvideo.lyricVideoFontForCatalogId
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

    @Test fun exportBitrateIsSixMegabitsAt1080p60() {
        // Text over a mostly still ground: 6 Mbps keeps it crisp and a
        // 30 second export near 23 MB, half the old 12 Mbps size.
        // Resolution and frame rate scale proportionally from there.
        fun bitrate(quality: LyricVideoQuality, fps: LyricVideoFrameRate) =
            LyricVideoOptions(quality = quality, frameRate = fps).bitrate
        assertEquals(6_000_000, bitrate(LyricVideoQuality.P1080, LyricVideoFrameRate.FPS60))
        assertEquals(3_000_000, bitrate(LyricVideoQuality.P1080, LyricVideoFrameRate.FPS30))
        assertEquals(12_000_000, bitrate(LyricVideoQuality.P1080, LyricVideoFrameRate.FPS120))
        assertEquals(3_000_000, bitrate(LyricVideoQuality.P720, LyricVideoFrameRate.FPS60))
        assertEquals(2_000_000, bitrate(LyricVideoQuality.P720, LyricVideoFrameRate.FPS24))
    }

    @Test fun activeLineIsTheLastOneStarted() {
        val lines = listOf(0L, 4_000L, 9_000L).mapIndexed { index, start ->
            LyricsShareLine(text = "line $index", subText = null, startMs = start, endMs = start + 3_000L)
        }
        assertEquals(0, activeLineIndex(lines, 0L))
        assertEquals(1, activeLineIndex(lines, 5_000L))
        assertEquals(2, activeLineIndex(lines, 60_000L))
    }

    private fun passage(): List<LyricsShareLine> =
        listOf(0L, 4_000L, 8_000L).mapIndexed { index, start ->
            LyricsShareLine(
                text = "line $index", subText = null,
                startMs = start, endMs = start + 4_000L,
            )
        }

    @Test fun fixedDurationTrimsThePassage() {
        val timeline = lyricVideoTimeline(passage(), targetDurationMs = 10_000L)
        assertEquals(10_000L, timeline?.durationMs)
        assertEquals(listOf(0L to 10_000L), timeline?.segments)
    }

    @Test fun fixedDurationHoldsTheLastLineWhileTheSongPlaysOn() {
        val timeline = lyricVideoTimeline(
            passage(), targetDurationMs = 30_000L, songDurationMs = 180_000L,
        )
        assertEquals(30_000L, timeline?.durationMs)
        assertEquals(30_000L, timeline?.segments?.last()?.second)
    }

    @Test fun holdingStopsAtTheSongsOwnEnd() {
        val timeline = lyricVideoTimeline(
            passage(), targetDurationMs = 600_000L, songDurationMs = 20_000L,
        )
        assertEquals(20_000L, timeline?.durationMs)
    }

    @Test fun autoDurationIsThePassageAsSungWithNoCap() {
        val long = (0 until 60).map { index ->
            LyricsShareLine(
                text = "line $index", subText = null,
                startMs = index * 4_000L, endMs = index * 4_000L + 4_000L,
            )
        }
        // Four minutes of picked lines: past the share card's safety stop,
        // and the lyric video keeps all of it, plus the tail pad.
        assertEquals(240_300L, lyricVideoTimeline(long, targetDurationMs = null)?.durationMs)
    }

    @Test fun durationAndFrameRateChoicesAreUngated() {
        assertEquals(
            listOf(24, 30, 60, 90, 120),
            LyricVideoFrameRate.entries.map { it.fps },
        )
        assertEquals(10_000L, LyricVideoOptions(duration = LyricVideoDuration.S10).targetDurationMs)
        assertEquals(15_000L, LyricVideoOptions(duration = LyricVideoDuration.S15).targetDurationMs)
        assertEquals(30_000L, LyricVideoOptions(duration = LyricVideoDuration.S30).targetDurationMs)
        // A custom length has no upper limit.
        assertEquals(
            3_600_000L,
            LyricVideoOptions(
                duration = LyricVideoDuration.CUSTOM, customDurationSeconds = 3600,
            ).targetDurationMs,
        )
        assertEquals(null, LyricVideoOptions().targetDurationMs)
    }

    @Test fun backgroundsNeverStretchTheSleeve() {
        // No blurred-cover backdrop: the ground is colour, the sleeve
        // lives large inside the card.
        assertTrue(LyricVideoBackground.entries.none { it.name == "BLUR" })
        assertTrue(LyricVideoBackground.entries.contains(LyricVideoBackground.DOMINANT))
        assertTrue(LyricVideoBackground.entries.contains(LyricVideoBackground.CUSTOM))
    }

    @Test fun everyLyricFontChoiceMapsToTheSharedCatalog() {
        // The studio dropdown, Settings and the other modes share one
        // catalog; every built-in choice must round-trip through its id,
        // and the imported choice is the one extra the catalog leaves to
        // the listener's own files.
        val catalogIds = BuiltInLyricFonts.map { it.id }
        assertEquals(catalogIds.size, catalogIds.toSet().size)
        LyricVideoFont.entries.forEach { font ->
            assertEquals(font, lyricVideoFontForCatalogId(font.catalogId))
            if (font != LyricVideoFont.IMPORTED) {
                assertTrue(font.catalogId in catalogIds)
            }
        }
        assertEquals(LyricVideoFont.APP, lyricVideoFontForCatalogId("no-such-font"))
        assertTrue(BuiltInLyricFonts.size >= 10)
    }

    @Test fun pickedLinesSetTheSegmentStartAndEnd() {
        // The preview and export segment is the picked passage: picking
        // later lines moves both ends, and picking none is no timeline
        // at all, which is what keeps an empty selection silent.
        val later = passage().drop(1)
        val timeline = lyricVideoTimeline(later, targetDurationMs = null)
        assertEquals(4_000L, timeline?.segments?.first()?.first)
        assertEquals(12_000L, timeline?.segments?.last()?.second)
        assertEquals(null, lyricVideoTimeline(emptyList(), targetDurationMs = null))
    }

    @Test fun songDurationParsesStatedLengths() {
        assertEquals(225_000L, songDurationMs("3:45"))
        assertEquals(3_723_000L, songDurationMs("1:02:03"))
        assertEquals(null, songDurationMs(null))
        assertEquals(null, songDurationMs("live"))
    }
}
