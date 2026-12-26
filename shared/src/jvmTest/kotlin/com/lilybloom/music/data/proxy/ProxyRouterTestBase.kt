package com.lilybloom.music.data.proxy

import com.lilybloom.music.data.Http
import java.net.InetSocketAddress
import java.net.Proxy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.assertEquals

/** Shared endpoints, router reset, and route assertions for the proxy tests. */
abstract class ProxyRouterTestBase {

    internal val global = ProxyConfig(
        enabled = true,
        protocol = ProxyProtocol.HTTP,
        host = "192.0.2.10",
        port = 8080,
    )

    internal val custom = ProxyConfig(
        enabled = true,
        protocol = ProxyProtocol.SOCKS5,
        host = "198.51.100.7",
        port = 1080,
    )

    @BeforeTest
    fun resetRouter() {
        ProxyRouter.setTemporaryAuth(null)
        ProxyRouter.setGlobal(ProxyConfig())
        ProxyRouter.setSourceRoutes(emptyList())
    }

    @AfterTest
    fun resetRouterAgain() {
        ProxyRouter.setTemporaryAuth(null)
        ProxyRouter.setGlobal(ProxyConfig())
        ProxyRouter.setSourceRoutes(emptyList())
        Http.evictConnections()
    }

    internal fun assertDirect(proxy: Proxy) {
        assertEquals(Proxy.Type.DIRECT, proxy.type())
    }

    internal fun assertProxy(proxy: Proxy, expected: ProxyConfig) {
        assertEquals(expected.toJavaProxy().type(), proxy.type())
        val address = proxy.address() as InetSocketAddress
        assertEquals(expected.host, address.hostString)
        assertEquals(expected.port, address.port)
    }
}
