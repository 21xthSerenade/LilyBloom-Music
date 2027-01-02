package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.model.VersionTimeMap
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VersionPairTest {

    /** One queue row, typed as YouTube types it on the row's watch endpoint. */
    private fun panel(videoId: String, title: String, type: String, byline: String): String = """
        {
          "playlistPanelVideoRenderer": {
            "videoId": "$videoId",
            "title": { "runs": [ { "text": "$title" } ] },
            "longBylineText": { "runs": [ { "text": "$byline" } ] },
            "navigationEndpoint": { "watchEndpoint": {
              "videoId": "$videoId",
              "watchEndpointMusicSupportedConfigs": { "watchEndpointMusicConfig": { "musicVideoType": "$type" } }
            } }
          }
        }"""

    private val video = panel("omv1", "Song (Official Video)", "MUSIC_VIDEO_TYPE_OMV", "Artist • 10M views")
    private val audio = panel("atv1", "Song", "MUSIC_VIDEO_TYPE_ATV", "Artist • Album • 2024")

    private val segments = """
        "segmentMap": { "segment": [
          { "primaryVideoStartTimeMilliseconds": "12000",
            "counterpartVideoStartTimeMilliseconds": "0",
            "durationMilliseconds": "180000" }
        ] }"""

    private fun wrapper(primary: String, counterpart: String, segmentMap: String = segments) = Json.parseToJsonElement(
        """
        { "contents": [ { "playlistPanelVideoWrapperRenderer": {
            "primaryRenderer": $primary,
            "counterpart": [ { "counterpartRenderer": $counterpart${if (segmentMap.isBlank()) "" else ",$segmentMap"} } ]
        } } ] }""",
    )

    @Test
    fun videoAsPrimary_givesTheSongAndItsMap() {
        val pair = InnertubeParser.parseVersionPair(wrapper(video, audio), "omv1", wantAudio = true)!!

        assertEquals("atv1", pair.song.videoId)
        assertFalse(pair.song.isVideo)
        assertEquals(30_000L, pair.timeMap!!.map(42_000L))
    }

    @Test
    fun trackAsCounterpart_readsTheMapBackwards() {
        val songFirst = Json.parseToJsonElement(
            """
            { "contents": [ { "playlistPanelVideoWrapperRenderer": {
                "primaryRenderer": $audio,
                "counterpart": [ { "counterpartRenderer": $video, "segmentMap": { "segment": [
                  { "primaryVideoStartTimeMilliseconds": 0,
                    "counterpartVideoStartTimeMilliseconds": 12000,
                    "durationMilliseconds": 180000 } ] } } ]
            } } ] }""",
        )
        val pair = InnertubeParser.parseVersionPair(songFirst, "omv1", wantAudio = true)!!

        assertEquals("atv1", pair.song.videoId)
        assertEquals(30_000L, pair.timeMap!!.map(42_000L))
    }

    @Test
    fun songToVideo() {
        val pair = InnertubeParser.parseVersionPair(wrapper(video, audio), "atv1", wantAudio = false)!!

        assertEquals("omv1", pair.song.videoId)
        assertTrue(pair.song.isVideo)
        assertTrue(pair.song.isOfficialMusicVideo)
        assertEquals(42_000L, pair.timeMap!!.map(30_000L))
    }

    @Test
    fun userGeneratedVideoIsNotOffered() {
        val upload = panel(
            "ugc1", "Song (Lyrics)", "MUSIC_VIDEO_TYPE_UGC", "Random Channel • 10M views",
        )
        assertNull(InnertubeParser.parseVersionPair(wrapper(upload, audio), "atv1", wantAudio = false))
    }

    @Test
    fun wrongKindIsNotOffered() {
        assertNull(InnertubeParser.parseVersionPair(wrapper(audio, video), "atv1", wantAudio = true))
    }

    @Test
    fun pairWithoutSegmentsStillPairs() {
        val pair = InnertubeParser.parseVersionPair(wrapper(video, audio, segmentMap = ""), "omv1", wantAudio = true)!!

        assertEquals("atv1", pair.song.videoId)
        assertNull(pair.timeMap)
    }

    @Test
    fun unpairedQueueGivesNothing() {
        val plain = Json.parseToJsonElement("""{ "contents": [ $video ] }""")
        assertNull(InnertubeParser.parseVersionPair(plain, "omv1", wantAudio = true))
    }

    @Test
    fun timeMap_landsWhereTheMusicResumesOutsideAStretch() {
        val map = VersionTimeMap(
            listOf(
                VersionTimeMap.Segment(fromStartMs = 10_000, toStartMs = 0, durationMs = 60_000),
                VersionTimeMap.Segment(fromStartMs = 90_000, toStartMs = 60_000, durationMs = 60_000),
            ),
        )

        assertEquals(0L, map.map(3_000L))
        assertEquals(50_000L, map.map(60_000L))
        assertEquals(60_000L, map.map(80_000L))
        assertEquals(90_000L, map.map(120_000L))
        assertEquals(120_000L, map.map(200_000L))
        assertEquals(120_000L, map.inverted().map(90_000L))
    }

    @Test
    fun musicalMap_extrapolatesInstrumentalIntroInsteadOfLockingToZero() {
        // Audio intro 20s, video segment starts at 0: tap at 2s is
        // musically 18s before the target content, not a playing 0.
        val map = VersionTimeMap(
            listOf(VersionTimeMap.Segment(fromStartMs = 20_000, toStartMs = 0, durationMs = 60_000)),
        )
        assertEquals(-18_000L, map.mapMusical(2_000L))
        assertEquals(18_000L, map.holdMsAt(2_000L))
        assertEquals(0L, map.holdPositionMsAt(2_000L))
        assertEquals(0L, map.mapMusical(20_000L))
        assertEquals(0L, map.holdMsAt(20_000L))
        assertEquals(1_000L, map.mapMusical(21_000L))
        // Outro keeps advancing instead of locking to the segment end.
        assertEquals(65_000L, map.mapMusical(85_000L))
    }

    @Test
    fun musicalMap_walksTargetIntroAndHoldsExhaustedGap() {
        val map = VersionTimeMap(
            listOf(
                VersionTimeMap.Segment(fromStartMs = 20_000, toStartMs = 5_000, durationMs = 60_000),
                VersionTimeMap.Segment(fromStartMs = 90_000, toStartMs = 65_000, durationMs = 60_000),
            ),
        )
        // Target intro exists from source 15s; before that, hold.
        assertEquals(-15_000L, map.mapMusical(0L))
        assertEquals(15_000L, map.holdMsAt(0L))
        assertEquals(5_000L, map.holdPositionMsAt(0L))
        assertEquals(0L, map.mapMusical(15_000L))
        assertEquals(0L, map.holdMsAt(15_000L))
        assertEquals(2_500L, map.mapMusical(17_500L))
        // Source-only gap 80s..90s, target gap already exhausted at 65s:
        // hold the junction frame until the next shared stretch.
        assertEquals(65_000L, map.mapMusical(85_000L))
        assertEquals(5_000L, map.holdMsAt(85_000L))
        assertEquals(65_000L, map.mapMusical(90_000L))
        assertEquals(0L, map.holdMsAt(90_000L))
    }

    @Test
    fun watchOmvWithoutViewsBylineIsStillVideo() {
        val omv = panel("omv2", "Song", "MUSIC_VIDEO_TYPE_OMV", "Artist • Album • 2024")
        val pair = InnertubeParser.parseVersionPair(wrapper(omv, audio), "atv1", wantAudio = false)!!
        assertTrue(pair.song.isVideo)
        assertTrue(pair.song.isOfficialMusicVideo)
    }
}
