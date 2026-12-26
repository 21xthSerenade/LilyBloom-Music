package com.lilybloom.music

import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.ArtistNameIndex
import com.lilybloom.music.data.model.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Artist credits carried from search rows, shelves, albums, and watch queues. */
class SearchArtistCreditTest {

    @Test
    fun `search song keeps artists that have no browse link`() {
        val json = """
        {
          "contents": [{
            "musicResponsiveListItemRenderer": {
              "playlistItemData": { "videoId": "pull-me-closer" },
              "flexColumns": [
                { "musicResponsiveListItemFlexColumnRenderer": {
                  "text": { "runs": [{ "text": "Pull Me Closer (feat. JDP)" }] }
                } },
                { "musicResponsiveListItemFlexColumnRenderer": {
                  "text": { "runs": [
                    { "text": "Song" }, { "text": " • " },
                    { "text": "BBYX", "navigationEndpoint": { "browseEndpoint": {
                      "browseId": "UC_BBYX", "browseEndpointContextSupportedConfigs": {
                        "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
                      }
                    } } },
                    { "text": ", " },
                    { "text": "Kenny Can't Dance", "navigationEndpoint": { "browseEndpoint": {
                      "browseId": "UC_KENNY", "browseEndpointContextSupportedConfigs": {
                        "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
                      }
                    } } },
                    { "text": ", " }, { "text": "Carla Frigo" },
                    { "text": " & " }, { "text": "Vinny Vibe" },
                    { "text": " • " }, { "text": "3:03" }
                  ] }
                } }
              ]
            }
          }]
        }
        """.trimIndent()

        val song = InnertubeParser.parseSearchSongs(Json.parseToJsonElement(json).jsonObject).single()

        assertEquals("BBYX, Kenny Can't Dance, Carla Frigo, Vinny Vibe", song.artist)
        assertEquals("UC_BBYX", song.artistId)
    }

    @Test
    fun `promoted song keeps every artist in a partially linked credit`() {
        val json = """
        {
          "contents": [{ "musicCardShelfRenderer": {
            "title": { "runs": [{ "text": "Pull Me Closer (feat. JDP)" }] },
            "subtitle": { "runs": [
              { "text": "Song" }, { "text": " • " },
              { "text": "BBYX", "navigationEndpoint": { "browseEndpoint": {
                "browseId": "UC_BBYX", "browseEndpointContextSupportedConfigs": {
                  "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
                }
              } } },
              { "text": ", " }, { "text": "Kenny Can't Dance" },
              { "text": ", " }, { "text": "Carla Frigo" },
              { "text": " & " }, { "text": "Vinny Vibe" },
              { "text": " • " }, { "text": "3:03" }
            ] },
            "onTap": { "watchEndpoint": { "videoId": "pull-me-closer" } }
          } }]
        }
        """.trimIndent()

        val song = InnertubeParser.parseSearchPage(Json.parseToJsonElement(json).jsonObject)
            .rows.filterIsInstance<SearchResult.TopTrack>().single().song

        assertEquals("BBYX, Kenny Can't Dance, Carla Frigo, Vinny Vibe", song.artist)
    }

    @Test
    fun `shelf subtitle conversion preserves the complete artist segment`() {
        assertEquals(
            "BBYX, Kenny Can't Dance, Carla Frigo & Vinny Vibe",
            InnertubeParser.artistFromSubtitle(
                "Song • BBYX, Kenny Can't Dance, Carla Frigo & Vinny Vibe • 3:03",
            ),
        )
    }

    @Test
    fun `album rows inherit every artist from the release header`() {
        val json = """
        {
          "header": { "musicResponsiveHeaderRenderer": {
            "title": { "runs": [{ "text": "Pull Me Closer" }] },
            "straplineTextOne": { "runs": [
              { "text": "BBYX", "navigationEndpoint": { "browseEndpoint": {
                "browseId": "UC_BBYX", "browseEndpointContextSupportedConfigs": {
                  "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
                }
              } } },
              { "text": ", " }, { "text": "Kenny Can't Dance" },
              { "text": ", " }, { "text": "Carla Frigo" },
              { "text": " & " }, { "text": "Vinny Vibe" }
            ] },
            "subtitle": { "runs": [
              { "text": "Album" }, { "text": " • " }, { "text": "2026" }
            ] }
          } },
          "contents": [{ "musicResponsiveListItemRenderer": {
            "playlistItemData": { "videoId": "pull-me-closer" },
            "flexColumns": [{ "musicResponsiveListItemFlexColumnRenderer": {
              "text": { "runs": [{ "text": "Pull Me Closer (feat. JDP)" }] }
            } }]
          } }]
        }
        """.trimIndent()

        val song = InnertubeParser.collectSongsDeep(Json.parseToJsonElement(json)).single()

        assertEquals("BBYX, Kenny Can't Dance, Carla Frigo, Vinny Vibe", song.artist)
        assertEquals("UC_BBYX", song.artistId)
    }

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
