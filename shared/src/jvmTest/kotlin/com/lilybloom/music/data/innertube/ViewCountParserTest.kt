package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.mergeVideoCandidates
import com.lilybloom.music.data.model.Song
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewCountParserTest {

    @Test
    fun englishTalliesParse() {
        assertEquals(1_200_000L, parseViewCount("Video • TWICE • 1.2M views • 3:44"))
        assertEquals(12_000L, parseViewCount("12K views"))
        assertEquals(3_400_000_000L, parseViewCount("3.4B views"))
        assertEquals(1_234L, parseViewCount("1,234 views"))
        assertEquals(456_000_000L, parseViewCount("456M plays"))
        assertEquals(987L, parseViewCount("987 views"))
    }

    @Test
    fun indonesianTalliesParse() {
        assertEquals(1_200_000L, parseViewCount("Video • TWICE • 1,2 jt x ditonton • 3.44"))
        assertEquals(345_000L, parseViewCount("345 rb penayangan"))
        // M is miliar in Indonesian, million in English.
        assertEquals(1_200_000_000L, parseViewCount("1,2 M penayangan"))
        assertEquals(1_234L, parseViewCount("1.234 x ditonton"))
        assertEquals(12_000_000L, parseViewCount("12 jt x ditonton"))
        assertEquals(2_500_000_000_000L, parseViewCount("2,5 T penayangan"))
    }

    @Test
    fun nonBreakingSpaceTalliesParse() {
        // Real Indonesian subtitles join the tally with U+00A0.
        assertEquals(248_000_000L, parseViewCount("248\u00A0jt x ditonton"))
        assertEquals(223_000_000L, parseViewCount("223\u00A0jt x ditonton"))
        assertEquals(966_000_000L, parseViewCount("966\u00A0jt x ditonton"))
        assertEquals(39_000_000L, parseViewCount("39\u202Fjt\u00A0x\u202Fditonton"))
        assertEquals(14_000_000L, parseViewCount("14\u00A0jt x ditonton"))
        assertEquals(78_000L, parseViewCount("78\u00A0rb x ditonton"))
    }

    @Test
    fun unknownTalliesStayUnknown() {
        assertNull(parseViewCount(null))
        assertNull(parseViewCount(""))
        assertNull(parseViewCount("TWICE • What is Love? • 3:44"))
        assertNull(parseViewCount("No views"))
        assertNull(parseViewCount("2024"))
    }

    @Test
    fun pairRowCarriesItsTallyAndOfficialSourceType() {
        fun panel(id: String, type: String, byline: String) = """
            { "playlistPanelVideoRenderer": {
                "videoId": "$id",
                "title": { "runs": [ { "text": "Afterlife" } ] },
                "longBylineText": { "runs": [ { "text": "$byline" } ] },
                "navigationEndpoint": { "watchEndpoint": {
                  "videoId": "$id",
                  "watchEndpointMusicSupportedConfigs": {
                    "watchEndpointMusicConfig": { "musicVideoType": "$type" } }
                } }
            } }
        """
        val root = Json.parseToJsonElement(
            """{ "contents": [ { "playlistPanelVideoWrapperRenderer": {
                "primaryRenderer": ${panel("atv1", "MUSIC_VIDEO_TYPE_ATV", "Avenged Sevenfold • Afterlife • 2007")},
                "counterpart": [ { "counterpartRenderer":
                    ${panel("osm1", "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC", "Avenged Sevenfold • 10 jt x ditonton")} } ]
            } } ] }""",
        )
        // Official-source is not OMV, so it is never the paired video.
        assertNull(InnertubeParser.parseVersionPair(root, "atv1", wantAudio = false))
        val songs = InnertubeParser.parseWatchQueue(root)
        val officialSource = songs.firstOrNull { it.videoId == "osm1" }
        assertTrue(officialSource?.isOfficialSource == true)
        assertEquals(10_000_000L, officialSource?.viewCount)
    }

    @Test
    fun duplicateCandidatesMergeLargestTally() {
        fun row(views: Long?) = Song(
            videoId = "omv1",
            title = "What is Love?",
            artist = "TWICE",
            thumbnailUrl = null,
            durationText = "3:44",
            isVideo = true,
            isOfficialMusicVideo = true,
            viewCount = views,
        )
        val merged = mergeVideoCandidates(listOf(row(2_000_000), row(null), row(700_000_000)))
        assertEquals(700_000_000L, merged.single().viewCount)
        assertNull(mergeVideoCandidates(listOf(row(null))).single().viewCount)
    }
}
