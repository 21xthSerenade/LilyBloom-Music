package com.lilybloom.music.data.proxy

import com.lilybloom.music.data.Http
import okhttp3.Credentials
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.net.Proxy
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** HTTP proxy credentials and fail-closed custom endpoints. */
class ProxyHttpAuthTest : ProxyRouterTestBase() {

    @Test
    fun `http proxy credentials answer a 407 once`() {
        val server = MockWebServer()
        var calls = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                calls++
                return if (request.getHeader("Proxy-Authorization") == null) {
                    MockResponse()
                        .setResponseCode(407)
                        .setHeader("Proxy-Authenticate", "Basic realm=\"test\"")
                } else {
                    MockResponse().setResponseCode(200).setBody("ok")
                }
            }
        }
        server.start()
        try {
            ProxyRouter.setGlobal(
                ProxyConfig(
                    enabled = true,
                    host = server.url("/").host,
                    port = server.url("/").port,
                    username = "alice",
                    password = "hunter2",
                ),
            )
            Http.evictConnections()

            Http.client.newCall(Request.Builder().url("http://target.invalid/test").build())
                .execute()
                .use { response ->
                    assertEquals(200, response.code)
                }

            assertEquals(2, calls)
            val first = server.takeRequest()
            val second = server.takeRequest()
            assertNull(first.getHeader("Proxy-Authorization"))
            assertEquals(
                Credentials.basic("alice", "hunter2"),
                second.getHeader("Proxy-Authorization"),
            )
        } finally {
            server.shutdown()
            ProxyRouter.setGlobal(ProxyConfig())
            Http.evictConnections()
        }
    }

    @Test
    fun `a source's credentials win at a proxy the app also uses`() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Proxy-Authorization") == Credentials.basic("source", "source-pass")) {
                    MockResponse().setResponseCode(200)
                } else {
                    MockResponse()
                        .setResponseCode(407)
                        .setHeader("Proxy-Authenticate", "Basic realm=\"test\"")
                }
        }
        server.start()
        try {
            val endpoint = ProxyConfig(
                enabled = true,
                host = server.url("/").host,
                port = server.url("/").port,
            )
            ProxyRouter.setGlobal(
                endpoint.copy(username = "global", password = "global-pass"),
            )
            ProxyRouter.setSourceRoutes(
                listOf(
                    SourceRoute(
                        "source",
                        "source.example",
                        ProxyMode.CUSTOM,
                        endpoint.copy(username = "source", password = "source-pass"),
                    ),
                ),
            )
            Http.evictConnections()

            Http.client.newCall(Request.Builder().url("http://source.example/test").build())
                .execute()
                .use { response ->
                    assertEquals(200, response.code)
                }
        } finally {
            server.shutdown()
            ProxyRouter.setGlobal(ProxyConfig())
            ProxyRouter.setSourceRoutes(emptyList())
            Http.evictConnections()
        }
    }

    @Test
    fun `a custom route with a disabled endpoint fails closed`() {
        ProxyRouter.setSourceRoutes(
            listOf(
                SourceRoute(
                    "disabled",
                    "disabled.example",
                    ProxyMode.CUSTOM,
                    ProxyConfig(enabled = false, host = "127.0.0.1", port = 8080),
                ),
            ),
        )
        assertFailsWith<ProxyConfigurationException> {
            ProxyRouter.proxyFor(URI("https://disabled.example/"))
        }
    }
}
