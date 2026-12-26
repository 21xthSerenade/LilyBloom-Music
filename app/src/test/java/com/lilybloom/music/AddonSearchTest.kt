package com.lilybloom.music

import com.lilybloom.music.data.sources.AddonSource
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.StreamRequest
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.data.sources.addon.AddonQualityOption
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Addon search requests, caching, and settings. */
class AddonSearchTest : AddonSourceTestBase() {

    @Test
    fun `search maps rows to songs tagged with this source`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/search",
            json(
                """
                {"tracks":[
                  {"id":"t1","title":"Song One","artist":"Artist","album":"Album",
                   "duration":245,"artworkURL":"https://cdn/x.jpg","format":"flac"},
                  {"id":"t2","title":"Song Two","artist":"Artist","duration":61,"format":"mp3"}
                ]}
                """.trimIndent(),
            ),
        )

        val config = config()
        val songs = AddonSource(config).search("song", limit = 10)

        assertEquals(2, songs.size)
        assertEquals("Song One", songs[0].title)
        assertEquals("Album", songs[0].albumName)
        assertEquals("https://cdn/x.jpg", songs[0].thumbnailUrl)
        assertEquals("4:05", songs[0].durationText)
        assertEquals("LOSSLESS", songs[0].sourceQuality)
        assertEquals("1:01", songs[1].durationText)
        assertEquals("HIGH", songs[1].sourceQuality)
        assertTrue(songs[0].videoId.startsWith("src:${config.id}::"))
        assertTrue(songs[0].videoId.endsWith("::t1"))
    }

    /** A row with no id can never be streamed, so it is not offered as a result. */

    @Test
    fun `search drops rows with no id or no title`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/search",
            json("""{"tracks":[{"id":"","title":"No id"},{"id":"t","title":""},{"id":"ok","title":"Fine"}]}"""),
        )
        val songs = AddonSource(config()).search("x", limit = 10)
        assertEquals(1, songs.size)
        assertEquals("Fine", songs[0].title)
    }

    @Test
    fun `search honours the caller's limit`() = runBlocking {
        route("/manifest.json", manifest())
        val rows = (1..20).joinToString(",") { """{"id":"t$it","title":"Song $it","artist":"A"}""" }
        route("/search", json("""{"tracks":[$rows]}"""))
        assertEquals(3, AddonSource(config()).search("x", limit = 3).size)
    }

    @Test
    fun `an unreachable addon returns no results rather than throwing`() = runBlocking {
        route("/manifest.json", manifest())
        assertTrue(AddonSource(config()).search("x", limit = 5).isEmpty())
    }

    @Test
    fun `manual refresh asks again after a cached empty search`() = runBlocking {
        route("/manifest.json", manifest())
        route("/search", json("""{"tracks":[]}"""))
        val source = AddonSource(config())

        assertTrue(source.search("song", limit = 5).isEmpty())
        route(
            "/search",
            json("""{"tracks":[{"id":"recovered","title":"Song","artist":"Artist"}]}"""),
        )
        assertTrue(source.search("song", limit = 5).isEmpty())

        source.clearCompletedTrackCalls()
        val refreshed = source.search("song", limit = 5)

        assertEquals(listOf("Song"), refreshed.map { it.title })
        assertEquals(2, synchronized(seen) { seen.count { it.requestUrl?.encodedPath == "/search" } })
    }

    @Test
    fun `manual refresh asks again for a cached stream URL`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/track", json("""{"url":"https://cdn/old.flac","codec":"flac"}"""))
        val source = AddonSource(config())

        assertEquals("https://cdn/old.flac", source.stream("track", StreamRequest.Lossless)?.url)
        route("/stream/track", json("""{"url":"https://cdn/new.flac","codec":"flac"}"""))
        assertEquals("https://cdn/old.flac", source.stream("track", StreamRequest.Lossless)?.url)

        source.clearCompletedTrackCalls()
        val refreshed = source.stream("track", StreamRequest.Lossless)

        assertEquals("https://cdn/new.flac", refreshed?.url)
        assertEquals(2, synchronized(seen) { seen.count { it.requestUrl?.encodedPath == "/stream/track" } })
    }

    /** A declared default has to reach the addon. */

    @Test
    fun `declared setting defaults travel with the request and quality overrides them`() = runBlocking {
        route(
            "/manifest.json",
            json(
                """
                {"id":"a","name":"A","lilybloomAuth":true,"resources":["search","stream","settings"],
                 "settings":[
                   {"key":"quality","type":"select","default":"normal",
                    "options":[{"value":"lossless"},{"value":"high"},{"value":"normal"}]},
                   {"key":"region","type":"text","default":"US"},
                   {"key":"preferOpus","type":"toggle","default":true}
                 ]}
                """.trimIndent(),
            ),
        )
        route("/search", json("""{"tracks":[]}"""))

        AddonSource(config()).search("hello", limit = 5)

        val url = requestFor("/search")
        assertEquals("hello", url.queryParameter("q"))
        assertEquals("US", url.queryParameter("region"))
        assertEquals("true", url.queryParameter("preferOpus"))
        assertEquals("lossless", url.queryParameter("quality"))
    }

    @Test
    fun `a search for a known track sends its title and artist apart from q`() = runBlocking {
        route("/search", json("""{"tracks":[]}"""))

        AddonSource(config()).search(
            "it might be you ian kiong",
            limit = 5,
            target = TrackMatcher.Target("It Might Be You", "Ian Kiong"),
        )

        val url = requestFor("/search")
        assertEquals("it might be you ian kiong", url.queryParameter("q"))
        assertEquals("It Might Be You", url.queryParameter("title"))
        assertEquals("Ian Kiong", url.queryParameter("artist"))
    }

    @Test
    fun `a typed search sends no title or artist`() = runBlocking {
        route("/search", json("""{"tracks":[]}"""))

        AddonSource(config()).search("it might be you", limit = 5)

        val url = requestFor("/search")
        assertNull(url.queryParameter("title"))
        assertNull(url.queryParameter("artist"))
    }

}
