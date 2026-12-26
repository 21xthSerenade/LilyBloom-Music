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

/** Addon quality negotiation, split out of AddonSearchTest. */
class AddonQualityNegotiationTest : AddonSourceTestBase() {

    /** With nothing enumerated there is nothing to match against, so the tier goes as-is. */
    @Test
    fun `an addon that enumerates no options is sent the tier verbatim`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.flac"}"""))

        AddonSource(config()).stream("t1", StreamRequest.Lossless)

        assertEquals("LOSSLESS", requestFor("/stream/t1").queryParameter("quality"))
    }

    /** "lossless" on this list is CD quality, so asking for that word would never reach "max". */

    private fun qualityManifest() = json(
        """
        {"id":"a","name":"A","lilybloomAuth":true,"resources":["search","stream"],
         "settings":[{"key":"quality","type":"select","default":"max","perNetwork":true,
           "options":[{"value":"max","label":"MAX"},{"value":"hires","label":"HiRes"},
                      {"value":"lossless","label":"CD"},{"value":"low","label":"Low"}]}]}
        """.trimIndent(),
    )

    @Test
    fun `a picked quality replaces the negotiated one on search and stream`() = runBlocking {
        route("/manifest.json", qualityManifest())
        route("/search", json("""{"tracks":[]}"""))
        route("/stream/t1", json("""{"url":"https://cdn/a.flac"}"""))

        val source = AddonSource(config().copy(pickedQuality = "hires"))
        source.search("hello", limit = 5)
        source.stream("t1", StreamRequest.Lossless)

        assertEquals("hires", requestFor("/search").queryParameter("quality"))
        assertEquals("hires", requestFor("/stream/t1").queryParameter("quality"))
    }

    @Test
    fun `with nothing picked the first listed option is sent`() = runBlocking {
        route("/manifest.json", qualityManifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.flac"}"""))

        AddonSource(config()).stream("t1", StreamRequest.Lossless)

        assertEquals("max", requestFor("/stream/t1").queryParameter("quality"))
    }

    /** A download kept at a lower rung has said what the file may cost. */

    @Test
    fun `a picked quality does not raise a request below the top tier`() = runBlocking {
        route("/manifest.json", qualityManifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.mp3"}"""))

        AddonSource(config().copy(pickedQuality = "hires")).stream("t1", StreamRequest.Capped(128))

        assertEquals("low", requestFor("/stream/t1").queryParameter("quality"))
    }

    @Test
    fun `a pick the addon no longer lists falls back to the first listed option`() = runBlocking {
        route("/manifest.json", qualityManifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.flac"}"""))

        AddonSource(config().copy(pickedQuality = "gone")).stream("t1", StreamRequest.Lossless)

        assertEquals("max", requestFor("/stream/t1").queryParameter("quality"))
    }

    @Test
    fun `the active quality is the pick while it is listed and the first option otherwise`() {
        val options = listOf(AddonQualityOption("max", "MAX"), AddonQualityOption("hires", "HiRes"))
        val listed = config().copy(qualityOptions = options)

        assertEquals("max", listed.activeQuality?.value)
        assertEquals("hires", listed.copy(pickedQuality = "hires").activeQuality?.value)
        assertEquals("max", listed.copy(pickedQuality = "gone").activeQuality?.value)
        assertNull(config().activeQuality)
    }

    @Test
    fun `a pick is dropped once the addon declares no quality options at all`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.flac"}"""))

        AddonSource(config().copy(pickedQuality = "hires")).stream("t1", StreamRequest.Lossless)

        assertEquals("LOSSLESS", requestFor("/stream/t1").queryParameter("quality"))
    }

    /** The editor saves what this returns, so an edit there must not lose the pick made on the. */

    @Test
    fun `re-identifying an addon keeps a pick it still lists and drops one it does not`() = runBlocking {
        route("/manifest.json", qualityManifest())
        val base = config()

        val kept = SourceRegistry.identify(base.baseUrl, base.copy(pickedQuality = "hires")).getOrThrow()
        val dropped = SourceRegistry.identify(base.baseUrl, base.copy(pickedQuality = "gone")).getOrThrow()

        assertEquals("hires", kept.pickedQuality)
        assertNull(dropped.pickedQuality)
    }

    @Test
    fun `a pick still goes out while the manifest is unreachable`() = runBlocking {
        route("/manifest.json", MockResponse().setResponseCode(503))
        route("/stream/t1", json("""{"url":"https://cdn/a.flac"}"""))

        AddonSource(config().copy(pickedQuality = "hires", lilybloomAuth = true)).stream("t1", StreamRequest.Lossless)

        assertEquals("hires", requestFor("/stream/t1").queryParameter("quality"))
    }

    @Test
    fun `a capped request asks for the addon's small tier`() = runBlocking {
        route("/manifest.json", manifest())
        route("/stream/t1", json("""{"url":"https://cdn/a.mp3"}"""))

        AddonSource(config()).stream("t1", StreamRequest.Capped(maxKbps = 64))

        assertEquals("LOW", requestFor("/stream/t1").queryParameter("quality"))
    }

    /** A search made on behalf of a stream asks at the tier that stream will actually be. */

    @Test
    fun `a search behind a capped request asks the addon at that tier`() = runBlocking {
        route("/manifest.json", manifest())
        route("/search", json("""{"tracks":[]}"""))

        AddonSource(config()).search("x", limit = 5, request = StreamRequest.Capped(maxKbps = 64))

        assertEquals("LOW", requestFor("/search").queryParameter("quality"))
    }

    /** Nobody is about to stream from the search box, so it asks for the best rows there are. */

    @Test
    fun `a search with no request behind it still asks for lossless`() = runBlocking {
        route("/manifest.json", manifest())
        route("/search", json("""{"tracks":[]}"""))

        AddonSource(config()).search("x", limit = 5)

        assertEquals("LOSSLESS", requestFor("/search").queryParameter("quality"))
    }
}
