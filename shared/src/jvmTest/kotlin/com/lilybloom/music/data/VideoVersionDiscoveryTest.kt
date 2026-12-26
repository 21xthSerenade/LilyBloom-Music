package com.lilybloom.music.data

import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.TrackMatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Characterization of the Glass Stage verdict on TWICE's "What is Love?":
 * the official MV exists, but the plain Videos searches never surface it
 * on the first page, and the official-source rows they do surface are
 * not eligible. Discovery must fall back to a video-intent phrasing.
 */
class VideoVersionDiscoveryTest {

    private val audio = Song(
        videoId = "audio1",
        title = "What is Love?",
        artist = "TWICE",
        thumbnailUrl = null,
        durationText = "3:29",
    )

    private fun candidate(
        id: String,
        title: String,
        artist: String = "TWICE",
        duration: String? = "3:44",
        official: Boolean = true,
    ) = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = null,
        durationText = duration,
        isVideo = true,
        isOfficialMusicVideo = official,
    )

    @Test
    fun plainQueriesRunFirstThenVideoIntentFallback() {
        val queries = videoVersionQueries(TrackMatcher.targetOf(audio))

        assertEquals(
            listOf(
                "what is love twice",
                "what is love",
                "what is love twice official music video",
                "what is love official music video",
            ),
            queries,
        )
    }

    @Test
    fun officialMusicVideoMatchesDespiteVisualIntroDrift() {
        val mv = candidate("omv1", "What is Love?")
        val upload = candidate(
            "ugc1", "TWICE (트와이스) - What is Love? [가사/Lyrics]",
            artist = "웅키", duration = "3:29", official = false,
        )
        // Official-source row: exact title, artist and runtime, still ineligible.
        val officialSource = candidate("osm1", "What is Love?", duration = "3:29", official = false)

        val match = bestOfficialVideo(
            listOf(upload, officialSource, mv),
            TrackMatcher.targetOf(audio),
        )

        assertEquals("omv1", match?.videoId)
    }

    @Test
    fun mvPackagedTitleMatches() {
        val mv = candidate("omv1", "TWICE 'What is Love?' M/V")

        val match = bestOfficialVideo(listOf(mv), TrackMatcher.targetOf(audio))

        assertEquals("omv1", match?.videoId)
    }

    @Test
    fun officialSourceOnlyIsNotAVideoVersion() {
        val officialSource = candidate("osm1", "What is Love?", duration = "3:29", official = false)

        assertNull(bestOfficialVideo(listOf(officialSource), TrackMatcher.targetOf(audio)))
    }

    @Test
    fun choreographyUploadRanksBelowTheMusicVideo() {
        // Closer runtime than the MV, so plain ranking alone would pick it.
        val choreography = candidate("omv2", "What is Love? Choreography Video", duration = "3:29")
        val mv = candidate("omv1", "What is Love?")

        val match = bestOfficialVideo(
            listOf(choreography, mv),
            TrackMatcher.targetOf(audio),
        )

        assertEquals("omv1", match?.videoId)
    }

    @Test
    fun topicAudioPairsToOfficialArtistChannelMv() {
        val topicAudio = audio.copy(artist = "TWICE - Topic")
        val mv = candidate("omv1", "What is Love?")

        // The Topic suffix is not part of the artist worth searching for.
        assertEquals(
            listOf(
                "what is love twice",
                "what is love",
                "what is love twice official music video",
                "what is love official music video",
            ),
            videoVersionQueries(TrackMatcher.targetOf(topicAudio)),
        )
        assertEquals(
            "omv1",
            bestOfficialVideo(listOf(mv), TrackMatcher.targetOf(topicAudio))?.videoId,
        )
    }

    @Test
    fun generatedLabelAudioPairsToOfficialArtistChannelMv() {
        val mv = candidate("omv1", "TWICE 'What is Love?' M/V")
        // Same title, official too, but another recording far enough away.
        val otherMv = candidate("omv9", "What Is Love", artist = "Haddaway", duration = "4:01")
        val lyricUpload = candidate(
            "ugc1", "TWICE - What is Love? (Color Coded Lyrics)",
            artist = "fan channel", duration = "3:29", official = false,
        )
        val coverUpload = candidate(
            "ugc2", "What is Love? Cover",
            artist = "fan channel", duration = "3:29", official = false,
        )

        for (label in listOf(
            "JYP Entertainment",
            "Warner Music Korea",
            "Sony Music Entertainment",
            "HYBE LABELS",
            "Republic Records",
            "SMTOWN",
        )) {
            val labelAudio = audio.copy(artist = label)
            // A label credit is not matched as the artist; it only
            // steers the last search phrasing to the label's roster.
            assertEquals(
                listOf(
                    "what is love",
                    "what is love official music video",
                    "what is love ${label.lowercase()} official music video",
                ),
                videoVersionQueries(TrackMatcher.targetOf(labelAudio)),
                label,
            )
            assertEquals(
                "omv1",
                bestOfficialVideo(
                    listOf(lyricUpload, coverUpload, otherMv, mv),
                    TrackMatcher.targetOf(labelAudio),
                )?.videoId,
                label,
            )
            // Without the artist MV, nothing else is substituted.
            assertNull(
                bestOfficialVideo(
                    listOf(lyricUpload, coverUpload, otherMv),
                    TrackMatcher.targetOf(labelAudio),
                ),
                label,
            )
        }
    }

    @Test
    fun creditedArtistWinsOverGeneratedLabelCredit() {
        val labelAudio = audio.copy(
            artist = "JYP Entertainment",
            artists = listOf(ArtistRef("TWICE")),
        )
        val mv = candidate("omv1", "What is Love?")

        assertEquals("TWICE", videoTargetOf(labelAudio).artist)
        assertEquals(
            "what is love twice",
            videoVersionQueries(videoTargetOf(labelAudio)).first(),
        )
        assertEquals(
            "omv1",
            bestOfficialVideo(listOf(mv), videoTargetOf(labelAudio))?.videoId,
        )
    }

    @Test
    fun generatedLabelAudioRejectsLyricAndCoverPackaging() {
        val labelAudio = audio.copy(artist = "JYP Entertainment")
        val lyricVideo = candidate("omv2", "What is Love? (Lyrics)", duration = "3:29")
        val coverVideo = candidate("omv3", "What is Love? Cover", duration = "3:29")

        assertNull(
            bestOfficialVideo(
                listOf(lyricVideo, coverVideo),
                TrackMatcher.targetOf(labelAudio),
            ),
        )
    }

    @Test
    fun artistCreditMismatchStillRejectsAnotherArtistsMv() {
        // Waiving artist agreement is only for generated credits: a real
        // artist credit that disagrees keeps the strict matcher verdict.
        val otherMv = candidate("omv9", "What Is Love", artist = "Haddaway", duration = "3:44")

        assertNull(bestOfficialVideo(listOf(otherMv), TrackMatcher.targetOf(audio)))
    }

    @Test
    fun choreographyUploadStandsInWhenItIsTheOnlyOfficialVideo() {
        val choreography = candidate("omv2", "What is Love? Choreography Video", duration = "3:29")

        val match = bestOfficialVideo(listOf(choreography), TrackMatcher.targetOf(audio))

        assertEquals("omv2", match?.videoId)
    }
}
