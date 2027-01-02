package com.lilybloom.music

import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.AddonSource
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.addon.AddonAuth
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Shared MockWebServer fixture for the addon tests split out of AddonSourceTest. */
abstract class AddonSourceTestBase {

    internal lateinit var server: MockWebServer

    /** What the server answers, per path, set by each test before it runs. */
    internal val routes = mutableMapOf<String, MockResponse>()

    /** Every request the server saw, in order, for assertions about the wire. */
    internal val seen = mutableListOf<RecordedRequest>()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(seen) { seen += request }
                val path = request.requestUrl?.encodedPath.orEmpty()
                return routes[path] ?: MockResponse().setResponseCode(404)
            }
        }
        server.start()
        DeviceCodecs.forced = true
        AppSettings.dolbyAtmos.value = true
        AddonAuth.testHeaders = { _, _ -> mapOf(AddonAuth.TOKEN_HEADER to "test-token", AddonAuth.PROOF_HEADER to "test-proof") }
    }

    @After
    fun tearDown() {
        server.shutdown()
        DeviceCodecs.forced = null
        AppSettings.dolbyAtmos.value = true
        AddonAuth.testHeaders = null
        AddonAuth.refuseForTest(null)
    }

    internal fun route(path: String, response: MockResponse) {
        routes[path] = response
    }

    internal fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    internal fun manifest() = json(
        """{"id":"com.test.addon","name":"Test Addon","version":"2.1.0","lilybloomAuth":true,"resources":["search","stream"]}""",
    )

    internal fun config() = SourceConfig(
        kind = SourceKind.ADDON,
        baseUrl = server.url("/").toString().trimEnd('/'),
    )

    internal fun source() = AddonSource(config())

    /** The URL of the first request the server saw for [path]. */
    internal fun requestFor(path: String) = synchronized(seen) {
        seen.first { it.requestUrl?.encodedPath == path }.requestUrl!!
    }
}
