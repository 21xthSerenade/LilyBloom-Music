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
        // Real Indonesian rows state the tally with U+00A0.
        assertEquals(248_000_000L, parseViewCount("248\u00A0jt x ditonton"))
        assertEquals(223_000_000L, parseViewCount("223\u00A0jt x ditonton"))
        assertEquals(966_000_000L, parseViewCount("966\u00A0jt x ditonton"))
        assertEquals(39_000_000L, parseViewCount("39\u00A0jt x ditonton"))
        assertEquals(14_000_000L, parseViewCount("14\u00A0jt x ditonton"))
        assertEquals(4_700_000L, parseViewCount("4,7\u202Frb x ditonton"))
    }

    @Test
    fun localizedTalliesParse() {
        // Subtitles read off anonymous WEB_REMIX rows per hl,
        // 2026-12-29, non-breaking spaces included.
        val cases = mapOf(
            "248\u00A0مليون مشاهدة" to 248_000_000L,
            "26\u00A0ألف مشاهدة" to 26_000L,
            "248\u00A0Mio. Aufrufe" to 248_000_000L,
            "26.264 Aufrufe" to 26_264L,
            "248\u00A0M de visualizaciones" to 248_000_000L,
            "39\u00A0K visualizaciones" to 39_000L,
            "21\u00A0mil\u00A0M reproducciones" to 21_000_000_000L,
            "248\u00A0M de vues" to 248_000_000L,
            "39\u00A0k\u00A0vues" to 39_000L,
            "21\u00A0Md\u00A0lectures" to 21_000_000_000L,
            "24\u00A0क॰ व्यू" to 240_000_000L,
            "39\u00A0हज़ार व्यू" to 39_000L,
            "6\u00A0लाख व्यू" to 600_000L,
            "248\u00A0Mln di visualizzazioni" to 248_000_000L,
            "39K visualizzazioni" to 39_000L,
            "21\u00A0Mld riproduzioni" to 21_000_000_000L,
            "2.4億回視聴" to 240_000_000L,
            "3.9万回視聴" to 39_000L,
            "再生回数 6665万 回" to 66_650_000L,
            "조회수 2.4억회" to 240_000_000L,
            "조회수 3.9만회" to 39_000L,
            "6665만회 재생" to 66_650_000L,
            "357\u00A0mln. weergaven" to 357_000_000L,
            "16K weergaven" to 16_000L,
            "248\u00A0mln wyświetleń" to 248_000_000L,
            "39\u00A0tys. wyświetleń" to 39_000L,
            "248\u00A0mi de visualizações" to 248_000_000L,
            "26\u00A0mil visualizações" to 26_000L,
            "Tocou 21\u00A0bi vezes" to 21_000_000_000L,
            "248\u00A0млн просмотров" to 248_000_000L,
            "39\u00A0тыс. просмотров" to 39_000L,
            "248\u00A0mn visningar" to 248_000_000L,
            "39\u00A0166 visningar" to 39_166L,
            "การดู 3.9 ล้าน ครั้ง" to 3_900_000L,
            "การดู 3.9 หมื่น ครั้ง" to 39_000L,
            "เล่น 66 ล้าน ครั้ง" to 66_000_000L,
            "248\u00A0Mn görüntüleme" to 248_000_000L,
            "39\u00A0B görüntüleme" to 39_000L,
            "248\u00A0Tr lượt xem" to 248_000_000L,
            "39\u00A0N lượt xem" to 39_000L,
            "21\u00A0T lượt phát" to 21_000_000_000L,
            "2.4亿次观看" to 240_000_000L,
            "播放次数：6665万" to 66_650_000L,
            "觀看次數：2.4億次" to 240_000_000L,
            "收看次數：248M 次" to 248_000_000L,
            "66M 次播放" to 66_000_000L,
        )
        for ((subtitle, expected) in cases) {
            assertEquals(expected, parseViewCount(subtitle), subtitle)
        }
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
