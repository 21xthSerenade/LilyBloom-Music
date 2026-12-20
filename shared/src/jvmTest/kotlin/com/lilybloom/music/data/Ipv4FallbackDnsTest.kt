package com.lilybloom.music.data

import okhttp3.Dns
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The IPv4 fallback behind [Http.noteConnectionRefused]: after a refused
 * stream connection the shared resolver hands out IPv4 answers only, for a
 * bounded window, so the one retry — and the fetch after it — agree on the
 * address family.
 */
class Ipv4FallbackDnsTest {

    private val ipv4 = InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 1))
    private val ipv6 = InetAddress.getByAddress(
        byteArrayOf(0x20, 0x01, 0x0d, 0xb8.toByte()) + ByteArray(12),
    )

    private fun dnsOf(vararg addresses: InetAddress, nowMs: () -> Long = { 0L }) =
        Ipv4FallbackDns(Dns { addresses.toList() }, nowMs)

    @Test
    fun unarmedItHandsOutEveryAnswer() {
        val dns = dnsOf(ipv6, ipv4)
        assertEquals(listOf(ipv6, ipv4), dns.lookup("example.com"))
        assertFalse(dns.isForcing)
    }

    @Test
    fun armedItHandsOutIpv4Only() {
        val dns = dnsOf(ipv6, ipv4)
        assertTrue(dns.arm(60_000L))
        assertTrue(dns.isForcing)
        assertEquals(listOf(ipv4), dns.lookup("example.com"))
    }

    @Test
    fun aNameWithNoIpv4AnswerKeepsItsIpv6() {
        // Forcing must never turn a reachable host into an unreachable one.
        val dns = dnsOf(ipv6)
        dns.arm(60_000L)
        assertEquals(listOf(ipv6), dns.lookup("example.com"))
    }

    @Test
    fun armingTwiceIsRefusedSoTheRetryIsBounded() {
        // The second refusal happened on IPv4 already; arming again would
        // extend the window forever on a network that is simply down.
        var now = 0L
        val dns = dnsOf(ipv4, nowMs = { now })
        assertTrue(dns.arm(60_000L))
        now = 30_000L
        assertFalse(dns.arm(60_000L))
        now = 60_001L
        assertFalse(dns.isForcing)
        // Once the window lapses, a fresh refusal may arm it again.
        assertTrue(dns.arm(60_000L))
    }

    @Test
    fun aRefusedConnectionIsRecognisedThroughWrappers() {
        assertTrue(Http.isConnectionRefused(ConnectException("Connection refused")))
        assertTrue(
            Http.isConnectionRefused(
                IOException("fetch failed", ConnectException("Connection refused")),
            ),
        )
        assertTrue(Http.isConnectionRefused(IOException("Connection refused: /192.0.2.1:443")))
        assertFalse(Http.isConnectionRefused(IOException("timeout")))
        assertFalse(Http.isConnectionRefused(IOException("HTTP 403")))
    }
}
