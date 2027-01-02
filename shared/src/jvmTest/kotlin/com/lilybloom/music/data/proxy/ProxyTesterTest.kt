package com.lilybloom.music.data.proxy

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.net.Proxy
import java.net.ServerSocket
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The proxy tester, isolated from the app's global route. */
class ProxyTesterTest : ProxyRouterTestBase() {

    @Test
    fun `the tester can use a proxy without changing the app's global route`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(204))
        server.start()
        try {
            val result = runBlocking {
                ProxyTester.test(
                    ProxyConfig(
                        enabled = true,
                        host = server.url("/").host,
                        port = server.url("/").port,
                    ),
                    targetUrl = "http://target.invalid/",
                )
            }
            assertTrue(result.isSuccess, result.exceptionOrNull()?.message)
            assertDirect(ProxyRouter.proxyFor(URI("https://music.example/")))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `the tester reports a rejected proxy login`() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse()
                    .setResponseCode(407)
                    .setHeader("Proxy-Authenticate", "Basic realm=\"test\"")
        }
        server.start()
        try {
            val result = runBlocking {
                ProxyTester.test(
                    ProxyConfig(
                        enabled = true,
                        host = server.url("/").host,
                        port = server.url("/").port,
                        username = "alice",
                        password = "wrong",
                    ),
                    targetUrl = "http://target.invalid/",
                )
            }
            assertTrue(result.isFailure)
            assertTrue(
                result.exceptionOrNull()?.message.orEmpty().contains("authentication", ignoreCase = true),
                result.exceptionOrNull()?.message,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `the tester connects directly when there is no proxy`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(204))
        server.start()
        try {
            val result = runBlocking { ProxyTester.test(null, server.url("/").toString()) }
            assertTrue(result.isSuccess, result.exceptionOrNull()?.message)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `the tester treats a disabled endpoint as direct`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(204))
        server.start()
        try {
            val result = runBlocking {
                ProxyTester.test(
                    ProxyConfig(enabled = false, host = "bad host", port = 70_000),
                    targetUrl = server.url("/").toString(),
                )
            }
            assertTrue(result.isSuccess, result.exceptionOrNull()?.message)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `the tester rejects an invalid endpoint before opening a socket`() {
        val result = runBlocking {
            ProxyTester.test(ProxyConfig(enabled = true, host = "bad host", port = 8080))
        }
        assertTrue(result.isFailure)
        assertEquals("HOST_INVALID", result.exceptionOrNull()?.message)
    }

    @Test
    fun `the tester reports an unavailable proxy`() {
        val port = ServerSocket(0).use { it.localPort }
        val result = runBlocking {
            ProxyTester.test(
                ProxyConfig(enabled = true, host = "127.0.0.1", port = port),
                targetUrl = "http://music.example/",
            )
        }
        assertTrue(result.isFailure)
    }
}
