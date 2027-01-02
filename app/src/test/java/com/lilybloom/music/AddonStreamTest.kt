package com.lilybloom.music

import com.lilybloom.music.data.sources.AddonSource
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.sources.StreamRequest
import com.lilybloom.music.playback.StreamContainer
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Addon stream routing, format declaration, and refusals. */
class AddonStreamTest : AddonSourceTestBase() {

    /** An id is a path segment, not string concatenation, or it can rewrite the request. */
    @Test
    fun `a track id containing a slash stays one path segment`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/a%2Fb%3Fc", json("""{"url":"https://cdn/a.flac"}"""))

        val stream = AddonSource(config()).stream("a/b?c", StreamRequest.Lossless)

        assertNotNull("the id was not encoded into a single segment", stream)
    }

    @Test
    fun `the routing fields become the format the player is told about`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/stream/t1",
            json(
                """
                {"url":"https://cdn.example.com/a.flac","format":"flac","quality":"lossless",
                 "codec":"flac","container":"flac","manifest":"none","encrypted":false,
                 "sampleRate":96000,"bitDepth":24}
                """.trimIndent(),
            ),
        )

        val stream = AddonSource(config()).stream("t1", StreamRequest.Lossless)!!

        assertEquals("https://cdn.example.com/a.flac", stream.url)
        assertEquals("flac", stream.format.codec)
        assertEquals(96000, stream.format.sampleRateHz)
        assertEquals(24, stream.format.bitDepth)
        assertEquals(true, stream.format.isLossless)
    }

    /** The case the whole `manifest` field exists for. */
    @Test
    fun `an extensionless HLS playlist is declared to the player rather than sniffed`() = runBlocking {
        val url = "https://cdn.example.com/dash/t1"
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"$url","format":"flac","codec":"flac","manifest":"hls"}"""))

        assertNull(StreamContainer.manifestMimeOf("https://cdn.example.com/dash/never-declared"))

        AddonSource(config()).stream("t1", StreamRequest.Lossless)

        assertEquals("application/x-mpegURL", StreamContainer.manifestMimeOf(url))
    }

    @Test
    fun `a declared dash transport is passed on too`() = runBlocking {
        val url = "https://cdn.example.com/play/t2"
        route("/manifest.json", manifest())
        route("/stream/t2", json("""{"url":"$url","manifest":"dash"}"""))

        AddonSource(config()).stream("t2", StreamRequest.Lossless)

        assertEquals("application/dash+xml", StreamContainer.manifestMimeOf(url))
    }

    /** This app never sends `?drm=`, so an encrypted answer is an addon ignoring the protocol. */
    @Test
    fun `an encrypted rendition is refused`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/stream/t1",
            json("""{"url":"https://cdn/a.mpd","encrypted":"widevine","manifest":"dash"}"""),
        )
        assertNull(AddonSource(config()).stream("t1", StreamRequest.Lossless))
    }

    @Test
    fun `encrypted false is not treated as encrypted`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.flac","encrypted":false}"""))
        assertNotNull(AddonSource(config()).stream("t1", StreamRequest.Lossless))
    }

    /** A URL the player's own parser would refuse costs nothing to refuse here. */
    @Test
    fun `a malformed stream URL is refused before the player sees it`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"/relative/path.flac"}"""))
        assertNull(AddonSource(config()).stream("t1", StreamRequest.Lossless))
    }

    /** A 404 on stream is the addon saying it doesn't hold the track. */
    @Test
    fun `a stream 404 is a miss, not a crash`() = runBlocking {
        route("/manifest.json", manifest())
        assertNull(AddonSource(config()).stream("nope", StreamRequest.Lossless))
    }

    /** An addon serving permanent direct links may treat `/stream` as optional. */
    @Test
    fun `the search row's own URL is used when the stream endpoint has nothing`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/search",
            json(
                """{"tracks":[{"id":"t1","title":"S","artist":"A","duration":180,
                   "streamURL":"https://cdn.example.com/direct.mp3","format":"mp3"}]}""",
            ),
        )

        val source = AddonSource(config())
        source.search("s", limit = 5)
        val stream = source.stream("t1", StreamRequest.Best)!!

        assertEquals("https://cdn.example.com/direct.mp3", stream.url)
        assertEquals("mp3", stream.format.codec)
        assertEquals(180, stream.durationSec)
    }

    @Test
    fun `with no row remembered and no stream answer there is nothing to play`() = runBlocking {
        route("/manifest.json", manifest())
        assertNull(AddonSource(config()).stream("unknown", StreamRequest.Best))
    }

    /** The duration the catalogue claimed travels with the stream. */
    @Test
    fun `a searched row's duration reaches the stream it produces`() = runBlocking {
        route("/manifest.json", manifest())
        route("/search", json("""{"tracks":[{"id":"t1","title":"S","artist":"A","duration":242}]}"""))
        route("/stream/t1", json("""{"url":"https://cdn/a.flac","codec":"flac"}"""))

        val source = AddonSource(config())
        source.search("s", limit = 5)

        assertEquals(242, source.stream("t1", StreamRequest.Lossless)!!.durationSec)
    }

    /** A 429 must not read as "this addon does not have the track". */
    @Test
    fun `a rate-limited request is waited out and retried`() = runBlocking {
        route("/manifest.json", manifest())
        val answers = ArrayDeque(
            listOf(
                MockResponse().setResponseCode(429).setHeader("Retry-After", "0"),
                json("""{"url":"https://cdn/a.flac","codec":"flac"}"""),
            ),
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(seen) { seen += request }
                val path = request.requestUrl?.encodedPath.orEmpty()
                if (path == "/stream/t1") return answers.removeFirst()
                return routes[path] ?: MockResponse().setResponseCode(404)
            }
        }

        val stream = AddonSource(config()).stream("t1", StreamRequest.Lossless)

        assertNotNull("a 429 should be retried, not reported as a miss", stream)
        assertEquals(0, answers.size)
    }

    /** An addon that states nothing still has to produce a usable format. */
    @Test
    fun `a bare answer still yields what can be inferred from the URL`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn.example.com/track.128.mp3"}"""))

        val format = AddonSource(config()).stream("t1", StreamRequest.Best)!!.format

        assertEquals("mp3", format.codec)
        assertEquals(false, format.isLossless)
    }

    @Test
    fun `a bitrate in bits per second is read as kbps`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.mp3","codec":"mp3","bitrate":320000}"""))
        assertEquals(320, AddonSource(config()).stream("t1", StreamRequest.Best)!!.format.kbps)
    }

    @Test
    fun `a bitrate already in kbps is left alone`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.flac","codec":"flac","bitrate":1411}"""))
        assertEquals(1411, AddonSource(config()).stream("t1", StreamRequest.Lossless)!!.format.kbps)
    }

    /** An immersive rendition is routinely the only one an addon will give for a track. */
    @Test
    fun `an Atmos rendition is refused on a device that cannot decode it`() = runBlocking {
        DeviceCodecs.forced = false
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.mp4","codec":"eac3_joc","quality":"Dolby Atmos"}"""))

        assertNull(AddonSource(config()).stream("t1", StreamRequest.Lossless))
    }

    @Test
    fun `an Atmos rendition plays on a device that can decode it`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.mp4","codec":"eac3-joc","quality":"Dolby Atmos"}"""))

        val stream = AddonSource(config()).stream("t1", StreamRequest.Lossless)
        assertNotNull(stream)
        assertTrue(stream!!.format.isDolbyAtmos)
    }

    /** The one that matters. */
    @Test
    fun `a real Tidal Hi-Res answer routes to DASH on the strength of its format field`() = runBlocking {
        val url = "https://im-fa.manifest.tidal.com/1/manifests/Egk0MTc1OTQ2NzEYAigBMAJY3onUY2CHaGoIUExBWUJBQ0s"
        route("/manifest.json", manifest())
        route(
            "/stream/t1",
            json(
                """
                {"url":"$url","format":"dash","quality":"Tidal · Hi-Res FLAC (DASH)",
                 "streamQuality":"[Tidal] HI_RES_LOSSLESS","provider":"Tidal","expiresAt":1788633325}
                """.trimIndent(),
            ),
        )

        val stream = AddonSource(config()).stream("t1", StreamRequest.Lossless)!!

        assertEquals(url, stream.url)
        assertEquals("application/dash+xml", StreamContainer.manifestMimeOf(url))
        assertEquals("flac", stream.format.codec)
        assertEquals(true, stream.format.isLossless)
    }

    /** The same addon's JioSaavn backend answers with `format: "mp4"`. */
    @Test
    fun `a container in the format field is not mistaken for a transport`() = runBlocking {
        val url = "https://aac.saavncdn.com/601/b81082b74fa06e4596b5b111b0115d1a_320.mp4"
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"$url","format":"mp4","quality":"320kbps","provider":"JioSaavn"}"""))

        val stream = AddonSource(config()).stream("t1", StreamRequest.Best)!!

        assertNull("mp4 is a container, not a manifest", StreamContainer.manifestMimeOf(url))
        assertEquals(320, stream.format.kbps)
        assertEquals("mp4", stream.format.codec)
        assertEquals(false, stream.format.isLossless)
    }

    /** Two of that addon's backends answer a track they cannot serve with `HTTP 200` and an. */
    @Test
    fun `a 200 carrying an error and no url is a miss`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"error":"Deezer ARL required — set it in the setup page"}"""))
        assertNull(AddonSource(config()).stream("t1", StreamRequest.Lossless))
    }

    /** That addon answers an unknown id with a 502, not the 404 the spec implies. */
    @Test
    fun `a gateway error on an unknown id is a miss rather than a crash`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/nope", MockResponse().setResponseCode(502))
        assertNull(AddonSource(config()).stream("nope", StreamRequest.Lossless))
    }

    /** Real rows: a colon inside the id, and artwork under two different keys. */
    @Test
    fun `real search rows survive their provider-prefixed ids`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/search",
            json(
                """
                {"tracks":[{"id":"tidal:417594671","sourceId":"417594671","title":"Daylight",
                  "artist":"David Kushner","album":"Daylight","albumId":"417594670",
                  "albumArtworkURL":"https://resources.tidal.com/images/x/1080x1080.jpg",
                  "trackNumber":1,"duration":212,"format":"flac","isrc":"QZXDB2300005",
                  "audioQuality":"LOSSLESS","provider":"Tidal","audioModes":["STEREO"]}],
                 "albums":[],"artists":[],"playlists":[]}
                """.trimIndent(),
            ),
        )

        val songs = AddonSource(config()).search("daylight", limit = 5)

        assertEquals(1, songs.size)
        assertEquals("LOSSLESS", songs[0].sourceQuality)
        assertEquals("3:32", songs[0].durationText)
        assertTrue(songs[0].videoId.endsWith("::tidal:417594671"))
        assertEquals("https://resources.tidal.com/images/x/1080x1080.jpg", songs[0].thumbnailUrl)
    }

    /** A free-text label is where a Hi-Res addon states its resolution, if anywhere. */
    @Test
    fun `bit depth and sample rate are read out of a free-text quality label`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/stream/t1",
            json("""{"url":"https://cdn/a","format":"dash","quality":"FLAC 24-bit / 96 kHz"}"""),
        )

        val format = AddonSource(config()).stream("t1", StreamRequest.Lossless)!!.format

        assertEquals(24, format.bitDepth)
        assertEquals(96000, format.sampleRateHz)
    }

    @Test
    fun `a URL nobody declared is still judged on its extension`() {
        assertEquals(
            "application/x-mpegURL",
            StreamContainer.manifestMimeOf("https://cdn.example.com/audio/playlist.m3u8"),
        )
        assertEquals(
            "application/dash+xml",
            StreamContainer.manifestMimeOf("https://cdn.example.com/audio/manifest.mpd?token=abc"),
        )
        assertNull(StreamContainer.manifestMimeOf("https://cdn.example.com/audio/track.flac"))
        assertNull(StreamContainer.manifestMimeOf("https://cdn.example.com/audio/track"))
    }
}
