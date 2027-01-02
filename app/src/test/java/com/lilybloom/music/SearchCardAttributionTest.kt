package com.lilybloom.music

import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Explicit badges and credit/top-result attribution under search cards. */
class SearchCardAttributionTest {

    @Test
    fun `YouTube explicit badge is carried onto the song`() {
        fun row(id: String, badge: String) = """
          {
            "musicResponsiveListItemRenderer": {
              "playlistItemData": { "videoId": "$id" },
              "flexColumns": [
                { "musicResponsiveListItemFlexColumnRenderer": {
                  "text": { "runs": [{ "text": "Starboy" }] }
                } },
                { "musicResponsiveListItemFlexColumnRenderer": {
                  "text": { "runs": [{ "text": "The Weeknd" }, { "text": " • " }, { "text": "3:50" }] }
                } }
              ],
              "badges": $badge
            }
          }
        """.trimIndent()
        val explicitBadge = """[{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}]"""
        val json = """{"contents":[${row("explicit", explicitBadge)},${row("clean", "[]") }]}"""

        val songs = InnertubeParser.parseSearchSongs(Json.parseToJsonElement(json).jsonObject)

        assertTrue(songs.first { it.videoId == "explicit" }.isExplicit == true)
        assertNull(songs.first { it.videoId == "clean" }.isExplicit)
    }

    /** Searching an artist promotes them to a card and hangs three of their songs off it. */
    @Test
    fun `songs under an artist card inherit the card's credit`() {
        val json = """
        {
          "contents": [
            {
              "musicCardShelfRenderer": {
                "title": { "runs": [{ "text": "MC STAN" }] },
                "subtitle": { "runs": [{ "text": "Artist • 12.3M monthly audience" }] },
                "onTap": {
                  "browseEndpoint": {
                    "browseId": "UCXPnAUkxJtng8M_5yWuSTjw",
                    "browseEndpointContextSupportedConfigs": {
                      "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
                    }
                  }
                },
                "contents": [
                  {
                    "musicResponsiveListItemRenderer": {
                      "playlistItemData": { "videoId": "basti" },
                      "flexColumns": [
                        { "musicResponsiveListItemFlexColumnRenderer": {
                          "text": { "runs": [{ "text": "Basti Ka Hasti" }] }
                        } },
                        { "musicResponsiveListItemFlexColumnRenderer": {
                          "text": { "runs": [{ "text": "Song" }, { "text": " • " }, { "text": "3:16" }] }
                        } }
                      ]
                    }
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val page = InnertubeParser.parseSearchPage(Json.parseToJsonElement(json).jsonObject)

        val artist = (page.rows.first { it is SearchResult.Browse } as SearchResult.Browse).item
        assertEquals(BrowseType.ARTIST, artist.type)
        val song = page.rows.filterIsInstance<SearchResult.Track>().single().song
        assertEquals("basti", song.videoId)
        assertEquals("MC STAN", song.artist)
        assertEquals("UCXPnAUkxJtng8M_5yWuSTjw", song.artistId)
        assertNull(song.albumId)
    }

    /** The other card shape lists *related* uploads rather than its own. */
    @Test
    fun `rows under a song card keep their own credit`() {
        val json = """
        {
          "contents": [
            {
              "musicCardShelfRenderer": {
                "title": { "runs": [{ "text": "Shape of You" }] },
                "subtitle": { "runs": [
                  { "text": "Song" }, { "text": " • " },
                  { "text": "Ed Sheeran", "navigationEndpoint": { "browseEndpoint": {
                    "browseId": "UC_ED",
                    "browseEndpointContextSupportedConfigs": {
                      "browseEndpointContextMusicConfig": { "pageType": "MUSIC_PAGE_TYPE_ARTIST" }
                    }
                  } } },
                  { "text": " • " }, { "text": "4:24" }
                ] },
                "onTap": { "watchEndpoint": { "videoId": "shape" } },
                "contents": [
                  {
                    "musicResponsiveListItemRenderer": {
                      "playlistItemData": { "videoId": "cover" },
                      "flexColumns": [
                        { "musicResponsiveListItemFlexColumnRenderer": {
                          "text": { "runs": [{ "text": "Shape of you (Classical Dance)" }] }
                        } },
                        { "musicResponsiveListItemFlexColumnRenderer": {
                          "text": { "runs": [
                            { "text": "Pratibimb Productions" }, { "text": " • " }, { "text": "3:37" }
                          ] }
                        } }
                      ]
                    }
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val page = InnertubeParser.parseSearchPage(Json.parseToJsonElement(json).jsonObject)

        val songs = page.rows.filterIsInstance<SearchResult.Track>().map { it.song } +
            page.rows.filterIsInstance<SearchResult.TopTrack>().map { it.song }
        assertEquals("Ed Sheeran", songs.first { it.videoId == "shape" }.artist)
        assertEquals("Pratibimb Productions", songs.first { it.videoId == "cover" }.artist)
        assertNull(songs.first { it.videoId == "cover" }.artistId)
    }

    /** Signed out, "tum hi ho" promotes an uncatalogued "Episode" upload over the song itself. */
    @Test
    fun `an uncatalogued episode card does not take the top result`() {
        val json = """
        {
          "contents": [
            {
              "musicCardShelfRenderer": {
                "title": { "runs": [{ "text": "Tum Hi Ho" }] },
                "subtitle": { "runs": [
                  { "text": "Episode" }, { "text": " • " }, { "text": "Mar 23, 2013" },
                  { "text": " • " }, { "text": "Arijit Singh" }
                ] },
                "onTap": { "browseEndpoint": {
                  "browseId": "MPEDNUo8CKI34o4",
                  "browseEndpointContextSupportedConfigs": {
                    "browseEndpointContextMusicConfig": {
                      "pageType": "MUSIC_PAGE_TYPE_NON_MUSIC_AUDIO_TRACK_PAGE"
                    }
                  }
                } }
              }
            },
            {
              "musicResponsiveListItemRenderer": {
                "playlistItemData": { "videoId": "tumhiho" },
                "flexColumns": [
                  { "musicResponsiveListItemFlexColumnRenderer": {
                    "text": { "runs": [{ "text": "Tum Hi Ho" }] }
                  } },
                  { "musicResponsiveListItemFlexColumnRenderer": {
                    "text": { "runs": [
                      { "text": "Song" }, { "text": " • " }, { "text": "Arijit Singh" }
                    ] }
                  } }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val page = InnertubeParser.parseSearchPage(Json.parseToJsonElement(json).jsonObject)

        assertTrue(page.rows.none { it is SearchResult.Browse })
        assertEquals("tumhiho", (page.rows.first() as SearchResult.Track).song.videoId)
    }
}
