package com.lilybloom.music

import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.ArtistNameIndex
import com.lilybloom.music.data.model.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Artist credits carried from watch queues and bylines, split out of SearchArtistCreditTest. */
class SearchBylineCreditTest {

    @Test
    fun `watch queue keeps the full artist byline for autoplay and link lookup`() {
        val json = """
        {
          "contents": [{ "playlistPanelVideoRenderer": {
            "videoId": "pull-me-closer",
            "title": { "runs": [{ "text": "Pull Me Closer (feat. JDP)" }] },
            "longBylineText": { "runs": [
              { "text": "BBYX" }, { "text": ", " },
              { "text": "Kenny Can't Dance" }, { "text": ", " },
              { "text": "Carla Frigo" }, { "text": " & " },
              { "text": "Vinny Vibe" }, { "text": " • " },
              { "text": "Pull Me Closer" }
            ] },
            "lengthText": { "runs": [{ "text": "3:03" }] },
            "thumbnail": { "thumbnails": [{ "url": "https://example.test/cover.jpg" }] }
          } }]
        }
        """.trimIndent()

        val song = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json)).single()

        assertEquals("BBYX, Kenny Can't Dance, Carla Frigo & Vinny Vibe", song.artist)
    }

    @Test
    fun `a byline that links every artist keeps every channel`() {
        fun artistRun(name: String, id: String) = """
          { "text": "$name", "navigationEndpoint": { "browseEndpoint": {
            "browseId": "$id", "browseEndpointContextSupportedConfigs": {
              "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
            }
          } } }
        """.trimIndent()
        val json = """
        {
          "contents": [{ "playlistPanelVideoRenderer": {
            "videoId": "pull-me-closer",
            "title": { "runs": [{ "text": "Pull Me Closer" }] },
            "longBylineText": { "runs": [
              ${artistRun("BedeoSa", "UC_BEDEO")}, { "text": ", " },
              ${artistRun("2115", "UC_2115")}, { "text": " & " },
              ${artistRun("Flexxy", "UC_FLEXXY")}, { "text": " • " },
              { "text": "Pull Me Closer", "navigationEndpoint": { "browseEndpoint": {
                "browseId": "MPREb_pull", "browseEndpointContextSupportedConfigs": {
                  "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ALBUM" }
                }
              } } }
            ] },
            "lengthText": { "runs": [{ "text": "3:03" }] },
            "thumbnail": { "thumbnails": [{ "url": "https://example.test/cover.jpg" }] }
          } }]
        }
        """.trimIndent()

        val song = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json)).single()

        assertEquals(listOf("BedeoSa", "2115", "Flexxy"), song.artists.map { it.name })
        assertEquals(
            listOf("UC_BEDEO", "UC_2115", "UC_FLEXXY"),
            song.artists.map { it.browseId },
        )
        assertEquals("UC_BEDEO", song.artistId)
    }

    @Test
    fun `a partly linked byline keeps the linked artists and no others`() {
        ArtistNameIndex.forget()
        fun artistRun(name: String, id: String) = """
          { "text": "$name", "navigationEndpoint": { "browseEndpoint": {
            "browseId": "$id", "browseEndpointContextSupportedConfigs": {
              "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
            }
          } } }
        """.trimIndent()
        val json = """
        {
          "contents": [{ "playlistPanelVideoRenderer": {
            "videoId": "pull-me-closer",
            "title": { "runs": [{ "text": "Pull Me Closer" }] },
            "longBylineText": { "runs": [
              ${artistRun("BedeoSa", "UC_BEDEO")}, { "text": " & " },
              { "text": "2115" }
            ] },
            "lengthText": { "runs": [{ "text": "3:03" }] },
            "thumbnail": { "thumbnails": [{ "url": "https://example.test/cover.jpg" }] }
          } }]
        }
        """.trimIndent()

        val song = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json)).single()

        assertEquals(listOf("BedeoSa"), song.artists.map { it.name })
        assertEquals("BedeoSa & 2115", song.artist)
    }

    @Test
    fun `a name a row named but did not link is filled from what another row linked`() {
        ArtistNameIndex.forget()
        fun artistRun(name: String, id: String) = """
          { "text": "$name", "navigationEndpoint": { "browseEndpoint": {
            "browseId": "$id", "browseEndpointContextSupportedConfigs": {
              "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
            }
          } } }
        """.trimIndent()

        fun watchQueue(byline: String) = """
        {
          "contents": [{ "playlistPanelVideoRenderer": {
            "videoId": "pull-me-closer",
            "title": { "runs": [{ "text": "Pull Me Closer" }] },
            "longBylineText": { "runs": [$byline] },
            "lengthText": { "runs": [{ "text": "3:03" }] },
            "thumbnail": { "thumbnails": [{ "url": "https://example.test/cover.jpg" }] }
          } }]
        }
        """.trimIndent()

        InnertubeParser.parseWatchQueue(
            Json.parseToJsonElement(
                watchQueue("${artistRun("CBW", "UC_CBW")}, { \"text\": \", \" }, ${artistRun("White 2115", "UC_WHITE")}"),
            ),
        )

        val song = InnertubeParser.parseWatchQueue(
            Json.parseToJsonElement(
                watchQueue("${artistRun("CBW", "UC_CBW")}, { \"text\": \", \" }, { \"text\": \"White 2115\" }"),
            ),
        ).single()

        assertEquals(listOf("CBW", "White 2115"), song.artists.map { it.name })
        assertEquals("UC_WHITE", song.artists.first { it.name == "White 2115" }.browseId)
    }
}
