package com.lilybloom.music

import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.QualityUpgrade
import com.lilybloom.music.playback.StreamChoice
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which of the two quality rows the player menu leads with. */
class PlayerQualityMenuTest {

    private val videoId = "i1o1p_DD6TU"

    @After
    fun tearDown() {
        StreamChoice.forget(videoId)
    }

    /** The reported case: reverted after a failed upgrade, back on YouTube's Opus. */
    @Test
    fun `a track back on YouTube's own stream is offered an upgrade`() {
        StreamChoice.remember(videoId, SourceStream("https://yt/opus"), substituted = false)

        assertTrue(QualityUpgrade.isKnownToBePlayingYouTubesOwn(videoId, rendition = null))
    }

    /** A track actually playing a substitute is the one the revert row is for. */
    @Test
    fun `a track playing a substituted copy is not offered an upgrade`() {
        StreamChoice.remember(videoId, SourceStream("https://tidal/flac"), substituted = true)

        assertFalse(QualityUpgrade.isKnownToBePlayingYouTubesOwn(videoId, rendition = null))
    }

    /** The half that needs the marker. */
    @Test
    fun `an upgraded track keeps its revert row despite the stale YouTube choice`() {
        StreamChoice.remember(videoId, SourceStream("https://yt/opus"), substituted = false)

        assertFalse(QualityUpgrade.isKnownToBePlayingYouTubesOwn(videoId, rendition = "hifi"))
    }

    /** Nothing resolved it in this process and its cache entry carries no origin. */
    @Test
    fun `an unresolved cached track of unknown origin keeps its revert row`() {
        assertFalse(QualityUpgrade.isKnownToBePlayingYouTubesOwn(videoId, rendition = null))
    }

    /** The reported case after a restart: YouTube's Opus replayed straight off disk. */
    @Test
    fun `a track replayed from YouTube's cached copy is offered an upgrade`() {
        assertTrue(
            QualityUpgrade.isKnownToBePlayingYouTubesOwn(
                videoId,
                rendition = null,
                cachedOrigin = AudioCache.Origin.YOUTUBE,
            ),
        )
    }

    /** A cached substitute is still a substitute, and keeps the revert row. */
    @Test
    fun `a track replayed from a substitute's cached copy keeps its revert row`() {
        listOf(AudioCache.Origin.JIOSAAVN, AudioCache.Origin.OTHER).forEach { origin ->
            assertFalse(
                QualityUpgrade.isKnownToBePlayingYouTubesOwn(videoId, rendition = null, cachedOrigin = origin),
            )
        }
    }

    /** What this process resolved outranks the tag a previous one left. */
    @Test
    fun `a substitute resolved this session outranks a YouTube cache tag`() {
        StreamChoice.remember(videoId, SourceStream("https://tidal/flac"), substituted = true)

        assertFalse(
            QualityUpgrade.isKnownToBePlayingYouTubesOwn(
                videoId,
                rendition = null,
                cachedOrigin = AudioCache.Origin.YOUTUBE,
            ),
        )
    }
}
