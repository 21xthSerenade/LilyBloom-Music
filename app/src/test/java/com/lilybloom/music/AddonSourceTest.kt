package com.lilybloom.music

import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceHealth
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.StreamRequest
import com.lilybloom.music.data.sources.addon.AddonAuth
import com.lilybloom.music.data.sources.addon.AddonClient
import com.lilybloom.music.data.sources.addon.AddonException
import com.lilybloom.music.data.sources.addon.AddonUnavailable
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The addon protocol, end to end, against a real HTTP server. */
class AddonSourceTest : AddonSourceTestBase() {

    /** Both forms of the address people actually paste have to land on the same base. */
    @Test
    fun `normalizeBase accepts every form of the address a user might paste`() {
        val expected = "https://addon.example.com"
        assertEquals(expected, AddonClient.normalizeBase("https://addon.example.com"))
        assertEquals(expected, AddonClient.normalizeBase("https://addon.example.com/"))
        assertEquals(expected, AddonClient.normalizeBase("  https://addon.example.com//  "))
        assertEquals(expected, AddonClient.normalizeBase("https://addon.example.com/manifest.json"))
        assertEquals(expected, AddonClient.normalizeBase("https://addon.example.com/MANIFEST.JSON"))
    }

    /** A token lives *in the path*, and every later call has to carry it. */
    @Test
    fun `normalizeBase keeps a token-bearing path intact`() {
        assertEquals(
            "https://addon.example.com/abc123",
            AddonClient.normalizeBase("https://addon.example.com/abc123/manifest.json"),
        )
    }

    /** The path is the credential, so the path is what a log line must not carry. */
    @Test
    fun `redact hides the token in the path and keeps the host`() {
        assertEquals(
            "https://addon.example.com/***",
            AddonClient.redact("https://addon.example.com/secret-token/stream/42"),
        )
        assertEquals("***", AddonClient.redact("not a url"))
    }

    @Test
    fun `a well-formed manifest reports healthy with its name and version`() = runBlocking {
        route("/manifest.json", manifest())
        val health = source().health()
        assertTrue("expected Ok, got $health", health is SourceHealth.Ok)
        assertEquals("Test Addon v2.1.0", (health as SourceHealth.Ok).detail)
    }

    /** An addon that cannot be *searched* has nothing to offer. */
    @Test
    fun `an addon that cannot be searched is rejected, not merely unreachable`() = runBlocking {
        route("/manifest.json", json("""{"id":"x","name":"X","lilybloomAuth":true,"resources":["stream"]}"""))
        val health = source().health()
        assertTrue("expected Rejected, got $health", health is SourceHealth.Rejected)
        assertTrue((health as SourceHealth.Rejected).reason.contains("needs search"))
    }

    /** Stream is not required. */
    @Test
    fun `an addon that declares search but not stream is accepted`() = runBlocking {
        route("/manifest.json", json("""{"id":"x","name":"X","lilybloomAuth":true,"resources":["search"]}"""))
        assertTrue(source().health() is SourceHealth.Ok)
    }

    /** An addon that never published a manifest still answers a search, so it is healthy. */
    @Test
    fun `an addon with no manifest is healthy when its search endpoint answers`() = runBlocking {
        route("/search", json("""{"tracks":[{"id":"t1","title":"S","artist":"A"}]}"""))

        val health = source().health()

        assertTrue("expected Ok, got $health", health is SourceHealth.Ok)
    }

    private fun outdatedManifest() = json(
        """{"id":"com.test.old","name":"Old Addon","version":"1.0.0","resources":["search","stream"]}""",
    )

    /** Flagged on the sources row, not refused: the health line reads as for any working addon. */
    @Test
    fun `a manifest without lilybloomAuth is still healthy`() = runBlocking {
        route("/manifest.json", outdatedManifest())

        val health = source().health()

        assertTrue("expected Ok, got $health", health is SourceHealth.Ok)
    }

    /** Out of date, but working: searched and streamed from as before. */
    @Test
    fun `an out-of-date addon is still searched and streamed without credentials`() = runBlocking {
        route("/manifest.json", outdatedManifest())
        route("/search", json("""{"tracks":[{"id":"t1","title":"S","artist":"A"}]}"""))
        route("/stream/t1", json("""{"url":"https://cdn/a.flac"}"""))
        AddonAuth.refuseForTest("LilyBloom Music couldn't verify this device: The bootloader is unlocked")
        val source = source()

        assertEquals(1, source.search("S", 10, false, null).size)
        assertNotNull(source.stream("t1", StreamRequest.Lossless))
        val sent = synchronized(seen) { seen.toList() }
        assertTrue(sent.none { it.getHeader(AddonAuth.TOKEN_HEADER) != null })
    }

    /** A manifest that says `false` is the same as one that says nothing. */
    @Test
    fun `lilybloomAuth false is out of date but still searched`() = runBlocking {
        route(
            "/manifest.json",
            json("""{"id":"x","name":"X","lilybloomAuth":false,"resources":["search","stream"]}"""),
        )
        route("/search", json("""{"tracks":[{"id":"t1","title":"S","artist":"A"}]}"""))

        assertEquals(1, source().search("S", 10, false, null).size)
    }

    /** The sources screen and the add dialog both read this. */
    @Test
    fun `a device the auth service refuses is reported in its words`() = runBlocking {
        route("/manifest.json", manifest())
        AddonAuth.testHeaders = { _, _ ->
            throw AddonException("LilyBloom Music couldn't verify this device: The bootloader is unlocked")
        }

        val health = source().health()

        assertTrue("expected Rejected, got $health", health is SourceHealth.Rejected)
        assertEquals(
            "LilyBloom Music couldn't verify this device: The bootloader is unlocked",
            (health as SourceHealth.Rejected).reason,
        )
    }

    @Test
    fun `an auth service that can't be reached reads as unreachable`() = runBlocking {
        route("/manifest.json", manifest())
        AddonAuth.testHeaders = { _, _ -> throw AddonUnavailable("Couldn't reach LilyBloom Music's addon verification service") }

        assertTrue(source().health() is SourceHealth.Unreachable)
    }

    /** One refusal, not one failed request per query per pass. */
    @Test
    fun `while the device is refused an addon is not asked to search or stream`() = runBlocking {
        route("/manifest.json", manifest())
        route("/search", json("""{"tracks":[{"id":"t1","title":"S","artist":"A"}]}"""))
        route("/stream/t1", json("""{"url":"https://cdn/a.flac"}"""))
        AddonAuth.refuseForTest("LilyBloom Music couldn't verify this device: revoked")
        val source = source()

        assertTrue(source.search("S", 10, false, null).isEmpty())
        assertTrue(source.search("S A", 10, false, null).isEmpty())
        assertNull(source.stream("t1", StreamRequest.Lossless))
        val asked = synchronized(seen) { seen.map { it.requestUrl?.encodedPath } }
        assertEquals(listOf("/manifest.json"), asked.distinct())

        AddonAuth.refuseForTest(null)
        assertEquals(1, source.search("S", 10, false, null).size)
    }

    /** A manifest that is down for a minute doesn't stop the addon being searched. */
    @Test
    fun `an addon is still searched while its manifest is down`() = runBlocking {
        route("/manifest.json", MockResponse().setResponseCode(503))
        route("/search", json("""{"tracks":[{"id":"t1","title":"S","artist":"A"}]}"""))

        assertEquals(1, source().search("S", 10, false, null).size)
    }

    @Test
    fun `identify records whether the manifest declares lilybloomAuth`() = runBlocking {
        route("/manifest.json", manifest())
        assertEquals(true, SourceRegistry.identify(config().baseUrl).getOrThrow().lilybloomAuth)

        route("/manifest.json", outdatedManifest())
        assertEquals(false, SourceRegistry.identify(config().baseUrl).getOrThrow().lilybloomAuth)
    }

    @Test
    fun `only an addon known to lack lilybloomAuth counts as needing an update`() {
        assertTrue(SourceConfig(kind = SourceKind.ADDON, lilybloomAuth = false).needsAddonUpdate)
        assertFalse(SourceConfig(kind = SourceKind.ADDON, lilybloomAuth = true).needsAddonUpdate)
        assertFalse(SourceConfig(kind = SourceKind.ADDON, lilybloomAuth = null).needsAddonUpdate)
        assertFalse(SourceConfig(kind = SourceKind.CUSTOM_MODULE, lilybloomAuth = false).needsAddonUpdate)
    }

    @Test
    fun `a URL that answers with something other than a manifest is rejected`() = runBlocking {
        route("/manifest.json", json("""{"hello":"world"}"""))
        assertTrue(source().health() is SourceHealth.Rejected)
    }

    /** A missing manifest is the one 404 that is not a miss. */
    @Test
    fun `no manifest at the URL is rejected rather than reported as a miss`() = runBlocking {
        val health = source().health()
        assertTrue("expected Rejected, got $health", health is SourceHealth.Rejected)
    }

    /** A server that is simply down is worth trying again, and says so differently. */
    @Test
    fun `a server error reads as unreachable`() = runBlocking {
        route("/manifest.json", MockResponse().setResponseCode(503))
        assertTrue(source().health() is SourceHealth.Unreachable)
    }

    @Test
    fun `an addon URL is stored normalised so two spellings are one source`() {
        assertEquals(
            AddonClient.normalizeBase("https://a.example.com/manifest.json"),
            AddonClient.normalizeBase("https://a.example.com/"),
        )
        assertFalse(AddonClient.normalizeBase("https://a.example.com/").endsWith("/"))
    }
}
