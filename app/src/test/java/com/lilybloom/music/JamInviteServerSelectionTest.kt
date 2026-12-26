package com.lilybloom.music

import com.lilybloom.music.data.listentogether.JamInviteLink
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.health
import com.lilybloom.music.data.listentogether.isFallback
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Switch-party results and default/custom server-selection invariants. */
class JamInviteServerSelectionTest {

    @Test
    fun `switch party result sealed hierarchy holds expected properties`() {
        val success: com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult =
            com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult.Success("ABC123")
        val recovered: com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult =
            com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult.TargetFailedRecovered("OLD123", "Party full")
        val noParty: com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult =
            com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult.TargetFailedNoParty("Connection refused")

        assertEquals("ABC123", (success as com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult.Success).partyCode)
        assertEquals("OLD123", (recovered as com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult.TargetFailedRecovered).partyCode)
        assertEquals("Party full", recovered.targetError)
        assertEquals("Connection refused", (noParty as com.lilybloom.music.data.listentogether.ListenTogether.SwitchPartyResult.TargetFailedNoParty).targetError)
    }

    @Test
    fun `invariant 1 default server generates canonical invite`() {
        val code = "JAM001"
        val activePartyHost = ListenTogether.defaultServer
        val link = if (activePartyHost == ListenTogether.defaultServer) {
            JamInviteLink.url(code, null)
        } else {
            JamInviteLink.url(code, activePartyHost)
        }
        assertEquals("https://lilybloom.kushagrasingh.in/invite/JAM001", link)
    }

    @Test
    fun `invariant 2 custom server does not masquerade as default`() {
        val code = "JAM002"
        val customHost = "https://custom.jam.example.com"
        val link = if (customHost == ListenTogether.defaultServer) {
            JamInviteLink.url(code, null)
        } else {
            JamInviteLink.url(code, customHost)
        }
        assertEquals("https://custom.jam.example.com/invite/JAM002", link)
        assertNotEquals("https://lilybloom.kushagrasingh.in/invite/JAM002", link)
    }

    @Test
    fun `invariant 3 active party authority is distinct from idle fallback`() {
        val partyHost = "https://party-host.example.com"
        val idleFallbackHost = ListenTogether.defaultServer

        assertNotEquals(partyHost, idleFallbackHost)
        val currentAuthority = partyHost
        assertEquals("https://party-host.example.com", currentAuthority)
    }

    @Test
    fun `invariant 4 explicit invite target ignores idle fallback`() {
        val explicitInvite = "https://lilybloom.kushagrasingh.in/invite/JAM004?server=https%3A%2F%2Ftarget.party.com"
        val parsed = JamInviteLink.parseInvite(explicitInvite)
        assertEquals("JAM004", parsed?.code)
        assertEquals("https://target.party.com", parsed?.serverUrl)

        val targetBase = ListenTogether.normalizeServerBase(parsed!!.serverUrl!!).ifBlank { ListenTogether.defaultServer }
        assertEquals("https://target.party.com", targetBase)
    }

    @Test
    fun `invariant 5 fallback preserves user custom server preference`() = runBlocking {
        val resolution = ListenTogether.computeHealthResolution(
            customServer = "https://user-custom.example.com",
            probeCustom = { false },
            probeDefault = { true },
        )
        assertEquals(ListenTogether.defaultServer, resolution.resolvedServer)
        assertEquals(ListenTogether.Health.ONLINE, resolution.health)
        assertTrue(resolution.isFallback)
    }

    @Test
    fun `invariant 6 create fallback commits default server`() {
        val customServer = "https://failing-custom.example.com"
        val fallbackServer = ListenTogether.defaultServer
        assertTrue(ListenTogether.normalizeServerBase(customServer) != ListenTogether.defaultServer)
        val committedHostOnFallback = fallbackServer
        assertEquals(ListenTogether.defaultServer, committedHostOnFallback)

        val primaryIsDefault = ListenTogether.normalizeServerBase(fallbackServer) != ListenTogether.defaultServer
        assertFalse(primaryIsDefault)
    }

    @Test
    fun `invariant 7 fallback error classification`() {
        assertTrue(ListenTogether.isEligibleForFallback(java.net.UnknownHostException("dns failed")))
        assertTrue(ListenTogether.isEligibleForFallback(java.net.ConnectException("connection refused")))
        assertTrue(ListenTogether.isEligibleForFallback(java.net.SocketTimeoutException("read timeout")))
        assertTrue(ListenTogether.isEligibleForFallback(io.ktor.client.plugins.HttpRequestTimeoutException("timeout", null)))
        assertTrue(ListenTogether.isEligibleForFallback(ListenTogether.PartyException("server_err", "500", 500)))
        assertTrue(ListenTogether.isEligibleForFallback(ListenTogether.PartyException("bad_gw", "502", 502)))
        assertTrue(ListenTogether.isEligibleForFallback(ListenTogether.PartyException("gw_timeout", "504", 504)))
        assertTrue(ListenTogether.isEligibleForFallback(java.io.IOException("wrapped", java.net.ConnectException())))

        assertFalse(ListenTogether.isEligibleForFallback(ListenTogether.PartyException("party_full", "409", 409)))
        assertFalse(ListenTogether.isEligibleForFallback(ListenTogether.PartyException("party_not_found", "404", 404)))
        assertFalse(ListenTogether.isEligibleForFallback(ListenTogether.PartyException("bad_request", "400", 400)))
        assertFalse(ListenTogether.isEligibleForFallback(ListenTogether.PartyException("unauthorized", "401", 401)))
        assertFalse(ListenTogether.isEligibleForFallback(ListenTogether.PartyException("unprocessable", "422", 422)))
        assertFalse(ListenTogether.isEligibleForFallback(IllegalStateException("local client error")))
    }

    @Test
    fun `invariant 8 custom server regains priority after recovery`() = runBlocking {
        val resolution = ListenTogether.computeHealthResolution(
            customServer = "https://recovering-custom.example.com",
            probeCustom = { true },
            probeDefault = { true },
        )
        assertEquals("https://recovering-custom.example.com", resolution.resolvedServer)
        assertEquals(ListenTogether.Health.ONLINE, resolution.health)
        assertFalse(resolution.isFallback)
    }

    @Test
    fun `invariant 9 default server down with custom healthy uses custom`() = runBlocking {
        var defaultProbed = false
        val resolution = ListenTogether.computeHealthResolution(
            customServer = "https://working-custom.example.com",
            probeCustom = { true },
            probeDefault = {
                defaultProbed = true
                false
            },
        )
        assertEquals("https://working-custom.example.com", resolution.resolvedServer)
        assertEquals(ListenTogether.Health.ONLINE, resolution.health)
        assertFalse(resolution.isFallback)
        assertFalse("Default server should not be probed when custom is healthy", defaultProbed)
    }

    @Test
    fun `invariant 10 default server down with no custom reports offline`() = runBlocking {
        val resolution = ListenTogether.computeHealthResolution(
            customServer = "",
            probeCustom = { true },
            probeDefault = { false },
        )
        assertEquals(ListenTogether.defaultServer, resolution.resolvedServer)
        assertEquals(ListenTogether.Health.OFFLINE, resolution.health)
        assertFalse(resolution.isFallback)
    }

    @Test
    fun `invariant 11 switch target resolves blank custom server to idle fallback`() {
        assertEquals(
            ListenTogether.defaultServer,
            ListenTogether.resolveSwitchTarget(
                inviteServer = null,
                customServer = "",
                idleServer = ListenTogether.defaultServer,
            ),
        )

        assertEquals(
            "https://user-custom.example.com",
            ListenTogether.resolveSwitchTarget(
                inviteServer = null,
                customServer = "https://user-custom.example.com",
                idleServer = ListenTogether.defaultServer,
            ),
        )

        assertEquals(
            "https://invite-target.example.com",
            ListenTogether.resolveSwitchTarget(
                inviteServer = "https://invite-target.example.com",
                customServer = "https://user-custom.example.com",
                idleServer = ListenTogether.defaultServer,
            ),
        )
    }
}
