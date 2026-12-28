package com.lilybloom.music

import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * View tallies on real search rows, through the public parser the
 * app module test task executes. Subtitles were read off anonymous
 * WEB_REMIX rows per hl on 2026-12-29, non-breaking spaces kept.
 */
class ViewTallyParserTest {

    private fun rowViews(subtitle: String): Long? {
        val escaped = subtitle.replace("\\", "\\\\").replace("\"", "\\\"")
        val json = """
        {
          "contents": [
            {
              "musicResponsiveListItemRenderer": {
                "playlistItemData": { "videoId": "tallyRow1" },
                "flexColumns": [
                  {
                    "musicResponsiveListItemFlexColumnRenderer": {
                      "text": { "runs": [{ "text": "Nightmare" }] }
                    }
                  },
                  {
                    "musicResponsiveListItemFlexColumnRenderer": {
                      "text": { "runs": [{ "text": "$escaped" }] }
                    }
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()
        val page = InnertubeParser.parseSearchPage(
            Json.parseToJsonElement(json).jsonObject,
            includeVideos = true,
        )
        return page.rows.filterIsInstance<SearchResult.Track>()
            .firstOrNull()?.song?.viewCount
    }

    @Test
    fun `indonesian non-breaking space tallies parse`() {
        assertEquals(248_000_000L, rowViews("Video • Avenged Sevenfold • 248\u00A0jt x ditonton"))
        assertEquals(223_000_000L, rowViews("Video • Avenged Sevenfold • 223\u00A0jt x ditonton"))
        assertEquals(966_000_000L, rowViews("Video • TWICE • 966\u00A0jt x ditonton"))
        assertEquals(39_000_000L, rowViews("Video • eill • 39\u00A0jt x ditonton"))
        assertEquals(14_000_000L, rowViews("Video • Avenged Sevenfold • 14\u00A0jt x ditonton"))
    }

    @Test
    fun `localized tallies parse per target language`() {
        val cases = mapOf(
            "248M views" to 248_000_000L,
            "248\u00A0مليون مشاهدة" to 248_000_000L,
            "248\u00A0Mio. Aufrufe" to 248_000_000L,
            "248\u00A0M de visualizaciones" to 248_000_000L,
            "248\u00A0M de vues" to 248_000_000L,
            "24\u00A0क॰ व्यू" to 240_000_000L,
            "248\u00A0Mln di visualizzazioni" to 248_000_000L,
            "2.4億回視聴" to 240_000_000L,
            "조회수 2.4억회" to 240_000_000L,
            "357\u00A0mln. weergaven" to 357_000_000L,
            "248\u00A0mln wyświetleń" to 248_000_000L,
            "248\u00A0mi de visualizações" to 248_000_000L,
            "248\u00A0млн просмотров" to 248_000_000L,
            "248\u00A0mn visningar" to 248_000_000L,
            "การดู 3.9 ล้าน ครั้ง" to 3_900_000L,
            "248\u00A0Mn görüntüleme" to 248_000_000L,
            "248\u00A0Tr lượt xem" to 248_000_000L,
            "2.4亿次观看" to 240_000_000L,
            "觀看次數：2.4億次" to 240_000_000L,
            "收看次數：248M 次" to 248_000_000L,
            "39\u00A0rb x ditonton" to 39_000L,
            "39K views" to 39_000L,
        )
        for ((subtitle, expected) in cases) {
            assertEquals(subtitle, expected, rowViews("Video • Artist • $subtitle"))
        }
    }
}
