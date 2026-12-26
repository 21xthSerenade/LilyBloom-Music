package com.lilybloom.music.data.proxy

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** SOCKS5 carrying requests, with and without authentication. */
class ProxySocks5Test : ProxyRouterTestBase() {

    @Test
    fun `socks5 carries a request without authentication`() {
        val target = MockWebServer()
        target.enqueue(MockResponse().setResponseCode(204))
        target.start()
        TestSocks5Proxy().use { socks ->
            try {
                val result = runBlocking {
                    ProxyTester.test(
                        ProxyConfig(
                            enabled = true,
                            protocol = ProxyProtocol.SOCKS5,
                            host = "127.0.0.1",
                            port = socks.port,
                        ),
                        targetUrl = target.url("/").toString(),
                    )
                }
                assertTrue(result.isSuccess, result.exceptionOrNull()?.message)
            } finally {
                target.shutdown()
            }
        }
    }

    @Test
    fun `socks5 username and password reach the proxy`() {
        val target = MockWebServer()
        target.enqueue(MockResponse().setResponseCode(204))
        target.start()
        TestSocks5Proxy(username = "alice", password = "hunter2").use { socks ->
            try {
                val result = runBlocking {
                    ProxyTester.test(
                        ProxyConfig(
                            enabled = true,
                            protocol = ProxyProtocol.SOCKS5,
                            host = "127.0.0.1",
                            port = socks.port,
                            username = "alice",
                            password = "hunter2",
                        ),
                        targetUrl = target.url("/").toString(),
                    )
                }
                assertTrue(result.isSuccess, result.exceptionOrNull()?.message)
                assertTrue(socks.sawCredentials.await(5, TimeUnit.SECONDS))
                assertEquals("alice" to "hunter2", socks.credentials)
            } finally {
                target.shutdown()
            }
        }
    }
}
