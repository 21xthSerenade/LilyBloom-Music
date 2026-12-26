package com.lilybloom.music.data.proxy

import com.lilybloom.music.data.Http
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Routing is the part that cannot be checked by reading a settings screen. */
class ProxyRouterTest : ProxyRouterTestBase() {

    @Test
    fun `no proxy configured means a direct connection`() {
        assertDirect(ProxyRouter.proxyFor(URI("https://music.example/album")))
    }

    @Test
    fun `the global proxy applies to every host`() {
        ProxyRouter.setGlobal(global)
        assertProxy(ProxyRouter.proxyFor(URI("https://music.example/album")), global)
        assertProxy(ProxyRouter.proxyFor(URI("http://another.example/")), global)
    }

    @Test
    fun `a disabled proxy is a direct connection even when it has an endpoint`() {
        ProxyRouter.setGlobal(global.copy(enabled = false))
        assertDirect(ProxyRouter.proxyFor(URI("https://music.example/album")))
    }

    /** Failing closed has to fail the call, not the app. */
    @Test
    fun `an invalid proxy fails the call as an IO error`() {
        ProxyRouter.setGlobal(global.copy(host = "bad host"))
        val request = okhttp3.Request.Builder().url("https://music.example/album").build()
        assertFailsWith<ProxyConfigurationException> {
            com.lilybloom.music.data.Http.transportClient.newCall(request).execute().close()
        }
    }

    /** A hop the interceptor cannot see, such as a redirect, still never goes direct. */
    @Test
    fun `the selector points a broken route at a dead end, not a direct connection`() {
        ProxyRouter.setGlobal(global.copy(host = "bad host"))
        val chosen = ProxyRouter.selector.select(URI("https://music.example/album")).single()
        kotlin.test.assertNotEquals(Proxy.NO_PROXY, chosen)
        val address = chosen.address() as java.net.InetSocketAddress
        kotlin.test.assertTrue(address.hostString.endsWith(".invalid"))
    }

    @Test
    fun `an enabled but invalid proxy fails closed`() {
        ProxyRouter.setGlobal(global.copy(host = "bad host"))
        assertFailsWith<ProxyConfigurationException> {
            ProxyRouter.proxyFor(URI("https://music.example/album"))
        }
    }

    @Test
    fun `a source can inherit, bypass, or replace the global proxy`() {
        ProxyRouter.setGlobal(global)
        ProxyRouter.setSourceRoutes(
            listOf(
                SourceRoute("inherit", "inherit.example", ProxyMode.INHERIT, ProxyConfig()),
                SourceRoute("direct", "direct.example", ProxyMode.DIRECT, ProxyConfig()),
                SourceRoute("custom", "custom.example", ProxyMode.CUSTOM, custom),
            ),
        )

        assertProxy(ProxyRouter.proxyFor(URI("https://inherit.example/")), global)
        assertDirect(ProxyRouter.proxyFor(URI("https://direct.example/")))
        assertProxy(ProxyRouter.proxyFor(URI("https://custom.example/")), custom)
        assertProxy(ProxyRouter.proxyFor(URI("https://unrelated.example/")), global)
    }

    @Test
    fun `a stream host learned from a source keeps that source's route`() {
        ProxyRouter.setSourceRoutes(
            listOf(SourceRoute("tidal", "tidal.example", ProxyMode.CUSTOM, custom)),
        )

        ProxyRouter.rememberStreamHost("tidal", "https://cdn.tidal.example/audio/1.flac")

        assertProxy(ProxyRouter.proxyFor(URI("https://cdn.tidal.example/audio/1.flac")), custom)
        assertProxy(ProxyRouter.proxyFor(URI("https://tidal.example/")), custom)
        assertDirect(ProxyRouter.proxyFor(URI("https://youtube.example/")))
    }

    @Test
    fun `an unknown source cannot add a stream route`() {
        ProxyRouter.rememberStreamHost("missing", "https://cdn.example/audio")
        assertDirect(ProxyRouter.proxyFor(URI("https://cdn.example/audio")))
    }

    @Test
    fun `a scoped source routes a host it has not registered`() {
        ProxyRouter.setGlobal(global)
        ProxyRouter.setSourceRoutes(
            listOf(
                SourceRoute("tidal", "tidal.example", ProxyMode.CUSTOM, custom),
                SourceRoute("qobuz", "qobuz.example", ProxyMode.DIRECT, ProxyConfig()),
            ),
        )

        ProxyRouter.withSource("tidal") {
            assertProxy(ProxyRouter.proxyFor(URI("https://redirect.example/")), custom)
        }
        ProxyRouter.withSource("qobuz") {
            assertDirect(ProxyRouter.proxyFor(URI("https://redirect.example/")))
        }
        assertProxy(ProxyRouter.proxyFor(URI("https://redirect.example/")), global)
    }

    @Test
    fun `host matching ignores case and IPv6 brackets`() {
        assertEquals("cdn.example.com", ProxyRouter.hostOf("https://CDN.Example.COM/a"))
        assertEquals("2001:db8::1", ProxyRouter.hostOf("https://[2001:db8::1]/a"))
        assertNull(ProxyRouter.hostOf("not a url"))
    }

    @Test
    fun `replacing the same routes reports no change`() {
        val routes = listOf(SourceRoute("a", "a.example", ProxyMode.DIRECT, ProxyConfig()))
        assertTrue(ProxyRouter.setSourceRoutes(routes))
        assertFalse(ProxyRouter.setSourceRoutes(routes))
    }

    @Test
    fun `an unrelated publish keeps a learned stream host`() {
        val routes = listOf(SourceRoute("tidal", "tidal.example", ProxyMode.CUSTOM, custom))
        ProxyRouter.setSourceRoutes(routes)
        ProxyRouter.rememberStreamHost("tidal", "https://cdn.tidal.example/audio/1.flac")

        assertFalse(ProxyRouter.setSourceRoutes(routes))
        assertProxy(ProxyRouter.proxyFor(URI("https://cdn.tidal.example/audio/1.flac")), custom)
    }

    @Test
    fun `changing a route forgets the old stream hosts`() {
        val before = listOf(SourceRoute("tidal", "tidal.example", ProxyMode.CUSTOM, custom))
        ProxyRouter.setSourceRoutes(before)
        ProxyRouter.rememberStreamHost("tidal", "https://cdn.tidal.example/audio/1.flac")

        val after = listOf(SourceRoute("tidal", "tidal.example", ProxyMode.DIRECT, ProxyConfig()))
        assertTrue(ProxyRouter.setSourceRoutes(after))
        assertDirect(ProxyRouter.proxyFor(URI("https://cdn.tidal.example/audio/1.flac")))
    }

    @Test
    fun `an invalid custom route fails closed instead of falling back`() {
        ProxyRouter.setGlobal(global)
        ProxyRouter.setSourceRoutes(
            listOf(
                SourceRoute(
                    "broken",
                    "broken.example",
                    ProxyMode.CUSTOM,
                    ProxyConfig(enabled = true, host = "", port = 0),
                ),
            ),
        )
        assertFailsWith<ProxyConfigurationException> {
            ProxyRouter.proxyFor(URI("https://broken.example/"))
        }
    }
}
