package com.lilybloom.music

import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.AddonSource
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.sources.StreamRequest
import com.lilybloom.music.playback.StreamContainer
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Atmos hint and immersive-row recognition. */
class AddonAtmosTest : AddonSourceTestBase() {

    /** The hint that makes Atmos reachable at all. */
    @Test
    fun `the atmos hint travels on search and stream when the device and the user both want it`() =
        runBlocking {
            route("/manifest.json", manifest())
            route("/search", json("""{"tracks":[]}"""))
            route("/stream/t1", json("""{"url":"https://cdn/a.flac","codec":"flac"}"""))

            val source = AddonSource(config())
            source.search("x", limit = 5)
            source.stream("t1", StreamRequest.Lossless)

            assertEquals("auto", requestFor("/search").queryParameter("atmos"))
            assertEquals("auto", requestFor("/stream/t1").queryParameter("atmos"))
        }

    /** Switched off in Settings is a real preference. */
    @Test
    fun `no atmos hint is sent when the setting is off`() = runBlocking {
        AppSettings.dolbyAtmos.value = false
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.flac","codec":"flac"}"""))

        AddonSource(config()).stream("t1", StreamRequest.Lossless)

        assertNull(requestFor("/stream/t1").queryParameter("atmos"))
    }

    /** A device with no E-AC-3 decoder would only have to refuse what it asked for. */
    @Test
    fun `no atmos hint is sent when the device cannot decode it`() = runBlocking {
        DeviceCodecs.forced = false
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.flac","codec":"flac"}"""))

        AddonSource(config()).stream("t1", StreamRequest.Lossless)

        assertNull(requestFor("/stream/t1").queryParameter("atmos"))
    }

    /** An addon that declared its own `atmos` setting has already said what it wants. */
    @Test
    fun `a declared atmos default is not overridden by the hint`() = runBlocking {
        route(
            "/manifest.json",
            json(
                """
                {"id":"a","name":"A","lilybloomAuth":true,"resources":["search","stream","settings"],
                 "settings":[{"key":"atmos","type":"select","default":"only",
                              "options":[{"value":"only"},{"value":"auto"},{"value":"off"}]}]}
                """.trimIndent(),
            ),
        )
        route("/stream/t1", json("""{"url":"https://cdn/a.flac","codec":"flac"}"""))

        AddonSource(config()).stream("t1", StreamRequest.Lossless)

        assertEquals("only", requestFor("/stream/t1").queryParameter("atmos"))
    }

    /** The whole path, against the payload a real Atmos-capable addon sends. */
    @Test
    fun `asking for atmos gets an immersive answer the player is told how to open`() = runBlocking {
        val url = "https://cdn.example.com/dash/tidal-atmos"
        route("/manifest.json", manifest())
        server.dispatcher = atmosDispatcher(url)

        val stream = AddonSource(config()).stream("t1", StreamRequest.Lossless)!!

        assertEquals(url, stream.url)
        assertEquals("eac3-joc", stream.format.codec)
        assertTrue(stream.format.isDolbyAtmos)
        assertEquals("Dolby Atmos", stream.format.summary)
        assertEquals(false, stream.format.isLossless)
        assertEquals("application/dash+xml", StreamContainer.manifestMimeOf(url))
    }

    /** The same addon, the same track, with the setting off: no hint. */
    @Test
    fun `without the hint the same addon answers with the stereo ladder`() = runBlocking {
        AppSettings.dolbyAtmos.value = false
        route("/manifest.json", manifest())
        server.dispatcher = atmosDispatcher("https://cdn.example.com/dash/tidal-atmos")

        val stream = AddonSource(config()).stream("t1", StreamRequest.Lossless)!!

        assertEquals("flac", stream.format.codec)
        assertEquals(true, stream.format.isLossless)
        assertFalse(stream.format.isDolbyAtmos)
    }

    /** The two rows a real Tidal-backed addon returns for one song, verbatim (September 2026). */
    @Test
    fun `a Tidal immersive row is tagged as Atmos and not as its LOW bitrate label`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/search",
            json(
                """
                {"tracks":[
                  {"id":"tidal:479222720","title":"Gehra Hua","artist":"Shashwat Sachdev",
                   "album":"Dhurandhar","duration":362,"format":"flac",
                   "audioQuality":"LOSSLESS","audioModes":["STEREO"],"provider":"Tidal"},
                  {"id":"tidal:527739156","title":"Gehra Hua (From \"Dhurandhar\")",
                   "artist":"Shashwat Sachdev","album":"Dhurandhar","duration":362,"format":"dash",
                   "audioQuality":"LOW","audioModes":["DOLBY_ATMOS"],"atmos":true,"provider":"Tidal"}
                ]}
                """.trimIndent(),
            ),
        )

        val songs = AddonSource(config()).search("gehra hua", limit = 10)

        assertEquals(2, songs.size)
        assertEquals("LOSSLESS", songs[0].sourceQuality)
        assertEquals("DOLBY", songs[1].sourceQuality)
    }

    /** `audioModes` alone carries it when no addon sets the explicit flag. */
    @Test
    fun `an immersive row is recognised from audioModes with no atmos flag`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/search",
            json(
                """{"tracks":[{"id":"t1","title":"S","artist":"A","duration":200,
                   "audioQuality":"LOW","audioModes":["DOLBY_ATMOS"]}]}""",
            ),
        )

        assertEquals("DOLBY", AddonSource(config()).search("s", limit = 5)[0].sourceQuality)
    }

    /** A plain stereo row is untouched by any of this. */
    @Test
    fun `a stereo row keeps the tier its label states`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/search",
            json(
                """{"tracks":[{"id":"t1","title":"S","artist":"A","duration":200,
                   "audioQuality":"LOW","audioModes":["STEREO"],"format":"mp3"}]}""",
            ),
        )

        assertEquals("LOW", AddonSource(config()).search("s", limit = 5)[0].sourceQuality)
    }

    /** Hi-res is one tier with 16-bit lossless for ranking. */
    @Test
    fun `a hi-res row stays lossless but is flagged hi-res for its badge`() = runBlocking {
        route("/manifest.json", manifest())
        route(
            "/search",
            json(
                """{"tracks":[
                  {"id":"t1","title":"S","artist":"A","duration":247,"audioQuality":"HI_RES_LOSSLESS","format":"dash"},
                  {"id":"t2","title":"S","artist":"A","duration":247,"audioQuality":"LOSSLESS","format":"flac"},
                  {"id":"t3","title":"S","artist":"A","duration":247,"audioQuality":"HI_RES_LOSSLESS","audioModes":["DOLBY_ATMOS"]}
                ]}""",
            ),
        )

        val songs = AddonSource(config()).search("s", limit = 5)

        assertEquals("LOSSLESS", songs[0].sourceQuality)
        assertTrue(songs[0].sourceHiRes)
        assertEquals("LOSSLESS", songs[1].sourceQuality)
        assertFalse(songs[1].sourceHiRes)
        assertEquals("DOLBY", songs[2].sourceQuality)
        assertFalse(songs[2].sourceHiRes)
    }

    /** The stereo row picked from the Addons search. */
    @Test
    fun `a picked stereo row is asked for without the atmos hint and plays stereo`() = runBlocking {
        server.dispatcher = atmosDispatcher("https://cdn.example.com/dash/tidal-atmos")
        route("/manifest.json", manifest())

        val picked = AddonSource(config()).stream("t1", StreamRequest.Lossless, stereoOnly = true)!!

        assertNull(requestFor("/stream/t1").queryParameter("atmos"))
        assertFalse(picked.format.isDolbyAtmos)
        assertEquals("flac", picked.format.codec)
    }

    /** The ordinary path — matching, upgrades — still offers the addon Atmos. */
    @Test
    fun `an unpicked stream still carries the atmos hint`() = runBlocking {
        server.dispatcher = atmosDispatcher("https://cdn.example.com/dash/tidal-atmos")
        route("/manifest.json", manifest())

        val stream = AddonSource(config()).stream("t1", StreamRequest.Lossless)!!

        assertEquals("auto", requestFor("/stream/t1").queryParameter("atmos"))
        assertTrue(stream.format.isDolbyAtmos)
    }

    /** A declared `atmos` setting is turned to its own "off" for a picked stereo row. */
    @Test
    fun `a picked stereo row sends the declared atmos setting's off value`() = runBlocking {
        route(
            "/manifest.json",
            json(
                """
                {"id":"a","name":"A","lilybloomAuth":true,"resources":["search","stream","settings"],
                 "settings":[{"key":"atmos","type":"select","default":"auto",
                              "options":[{"value":"only"},{"value":"auto"},{"value":"off"}]}]}
                """.trimIndent(),
            ),
        )
        route("/stream/t1", json("""{"url":"https://cdn/a.flac","codec":"flac"}"""))

        AddonSource(config()).stream("t1", StreamRequest.Lossless, stereoOnly = true)

        assertEquals("off", requestFor("/stream/t1").queryParameter("atmos"))
    }

    /** A server answering `?atmos=auto` the way the spec describes. */
    private fun atmosDispatcher(atmosUrl: String) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            synchronized(seen) { seen += request }
            val url = request.requestUrl
            val path = url?.encodedPath.orEmpty()
            if (!path.startsWith("/stream/")) return routes[path] ?: MockResponse().setResponseCode(404)
            return if (url?.queryParameter("atmos") == "auto") {
                json(
                    """
                    {"url":"$atmosUrl","format":"dash","quality":"Tidal · Dolby Atmos",
                     "streamQuality":"[Tidal] DOLBY_ATMOS","codec":"eac3_joc","container":"mp4",
                     "manifest":"dash","sampleRate":48000,"atmos":true,"encrypted":false}
                    """.trimIndent(),
                )
            } else {
                json("""{"url":"https://cdn.example.com/a.flac","codec":"flac","container":"flac"}""")
            }
        }
    }
}
