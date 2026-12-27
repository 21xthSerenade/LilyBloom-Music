package com.lilybloom.music

import com.lilybloom.music.ui.player.SingleFlight
import com.lilybloom.music.ui.player.VideoSourceClaim
import com.lilybloom.music.ui.player.VideoSourceClaimKey
import com.lilybloom.music.ui.player.VideoSourceInstallDecision
import com.lilybloom.music.ui.player.VideoSourceOwnership
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * VID-08: eager preparation and a foreground load share one fetch
 * (SingleFlight) but only one owner may unload/install. Continuation
 * order is forced with gates, never with sleeps: background-first and
 * foreground-first must both end in one foreground install with
 * playWhenReady, watchdog, and sync started exactly once.
 */
class VideoSourceOwnershipTest {

    /** The player side effects prepareResolvedStream performs per install. */
    private class FakePlayer {
        var generation = 0
        var unloads = 0
        var installs = 0
        var installedCap = 0
        var playWhenReady = false
        var watchdogStarts = 0
        var syncStarts = 0

        fun unload() {
            unloads++
            generation++
            playWhenReady = false
        }

        fun install(cap: Int, foreground: Boolean) {
            installs++
            installedCap = cap
            playWhenReady = foreground
            if (foreground) {
                watchdogStarts++
                syncStarts++
            }
        }

        fun activate() {
            playWhenReady = true
            watchdogStarts++
            syncStarts++
        }
    }

    private fun key(cap: Int = 480) = VideoSourceClaimKey(
        sessionGeneration = 7,
        sourceVideoId = "audio",
        videoId = "official",
        cap = cap,
    )

    /**
     * One race run. Preparation starts first and joins the gated
     * fetch; the tap promotes it; the foreground load claims ownership
     * and unloads before the fetch lands. [backgroundFirst] forces
     * which continuation reaches the install decision first.
     */
    private fun race(backgroundFirst: Boolean) = runTest {
        val ownership = VideoSourceOwnership()
        val player = FakePlayer()
        val fetches = AtomicInteger(0)
        val fetchGate = CompletableDeferred<Unit>()
        val flight = SingleFlight<Pair<String, Int>, String>(backgroundScope)
        val backgroundGate = CompletableDeferred<Unit>()
        val foregroundGate = CompletableDeferred<Unit>()

        val preparationClaim = ownership.beginPreparation(key(), foreground = false)
        val preparation = async {
            val stream = flight.join("official" to 480) {
                fetches.incrementAndGet()
                fetchGate.await()
                "stream"
            }.await()
            backgroundGate.await()
            when (ownership.preparationDecision(preparationClaim, surfacePresent = true)) {
                VideoSourceInstallDecision.INSTALL_FOREGROUND -> {
                    player.unload()
                    player.install(480, foreground = true)
                    ownership.markInstalled(preparationClaim, player.generation)
                }
                VideoSourceInstallDecision.INSTALL_BACKGROUND -> {
                    player.unload()
                    player.install(480, foreground = false)
                    ownership.markInstalled(preparationClaim, player.generation)
                }
                VideoSourceInstallDecision.WARM_INSTALLED,
                VideoSourceInstallDecision.YIELD,
                -> Unit // No unload, no install, no generation bump.
            }
            stream
        }
        runCurrent()

        // Tap promotes the active session; the surface load then claims
        // foreground ownership and performs the one unload.
        assertTrue(ownership.promotePreparation(7, "official", desiredCap = 480))
        assertTrue(preparationClaim.foreground)
        val loadClaim = ownership.beginForegroundLoad(key())
        player.unload()
        val loadGeneration = player.generation
        val foreground = async {
            val stream = flight.join("official" to 480) {
                fetches.incrementAndGet()
                "second-fetch"
            }.await()
            foregroundGate.await()
            if (ownership.foregroundMayInstall(loadClaim, loadGeneration, player.generation)) {
                player.install(480, foreground = true)
                ownership.markInstalled(loadClaim, loadGeneration)
            }
            stream
        }
        runCurrent()

        fetchGate.complete(Unit)
        runCurrent()
        if (backgroundFirst) {
            backgroundGate.complete(Unit)
            runCurrent()
            // Background continuation ran first and yielded: the
            // foreground generation is untouched, nothing installed
            // paused, watchdog/sync not yet started by background.
            assertEquals(loadGeneration, player.generation)
            assertEquals(1, player.unloads)
            assertEquals(0, player.installs)
            assertFalse(player.playWhenReady)
            foregroundGate.complete(Unit)
        } else {
            foregroundGate.complete(Unit)
            runCurrent()
            assertEquals(1, player.installs)
            assertTrue(player.playWhenReady)
            backgroundGate.complete(Unit)
        }
        runCurrent()
        preparation.await()
        foreground.await()

        // Exactly one fetch, one unload, one foreground install.
        assertEquals(1, fetches.get())
        assertEquals(1, player.unloads)
        assertEquals(1, player.installs)
        assertEquals(480, player.installedCap)
        assertEquals(loadGeneration, player.generation)
        assertTrue(player.playWhenReady)
        assertEquals(1, player.watchdogStarts)
        assertEquals(1, player.syncStarts)
        assertTrue(loadClaim.installed)
    }

    @Test
    fun `background continuation first yields to foreground owner`() = race(backgroundFirst = true)

    @Test
    fun `foreground continuation first installs and background yields`() =
        race(backgroundFirst = false)

    @Test
    fun `tap promotion is readable at preparation completion`() = runTest {
        val ownership = VideoSourceOwnership()
        val player = FakePlayer()
        val fetchGate = CompletableDeferred<Unit>()
        val flight = SingleFlight<Pair<String, Int>, String>(backgroundScope)
        // Launched as background; the captured launch value is false.
        val claim = ownership.beginPreparation(key(), foreground = false)
        val preparation = async {
            flight.join("official" to 480) {
                fetchGate.await()
                "stream"
            }.await()
            when (ownership.preparationDecision(claim, surfacePresent = true)) {
                VideoSourceInstallDecision.INSTALL_FOREGROUND -> {
                    player.unload()
                    player.install(480, foreground = true)
                    ownership.markInstalled(claim, player.generation)
                }
                VideoSourceInstallDecision.INSTALL_BACKGROUND -> {
                    player.unload()
                    player.install(480, foreground = false)
                    ownership.markInstalled(claim, player.generation)
                }
                else -> Unit
            }
        }
        runCurrent()
        // Tap before any foreground load claims: promotion alone must
        // turn the completion into a foreground install.
        assertTrue(ownership.promotePreparation(7, "audio", desiredCap = 480))
        fetchGate.complete(Unit)
        runCurrent()
        preparation.await()
        assertEquals(1, player.unloads)
        assertEquals(1, player.installs)
        assertTrue(player.playWhenReady)
        assertEquals(1, player.watchdogStarts)
        assertEquals(1, player.syncStarts)
        assertTrue(claim.installed)
        assertTrue(claim.foreground)
    }

    @Test
    fun `background install stays paused until activation promotes it`() = runTest {
        val ownership = VideoSourceOwnership()
        val player = FakePlayer()
        val claim = ownership.beginPreparation(key(), foreground = false)
        val decision = ownership.preparationDecision(claim, surfacePresent = false)
        assertEquals(VideoSourceInstallDecision.INSTALL_BACKGROUND, decision)
        player.unload()
        player.install(480, foreground = false)
        ownership.markInstalled(claim, player.generation)
        assertFalse(player.playWhenReady)
        assertEquals(0, player.watchdogStarts)
        assertEquals(0, player.syncStarts)

        // A second preparation for the installed video/cap only warms.
        val warmClaim = ownership.beginPreparation(key(), foreground = false)
        assertEquals(
            VideoSourceInstallDecision.WARM_INSTALLED,
            ownership.preparationDecision(warmClaim, surfacePresent = false),
        )
        assertEquals(1, player.installs)

        // Tap activation promotes the installed owner, no reinstall.
        val promoted = ownership.promoteInstalled("official", 480, player.generation)
        assertTrue(promoted === claim)
        player.activate()
        assertTrue(player.playWhenReady)
        assertEquals(1, player.watchdogStarts)
        assertEquals(1, player.syncStarts)
        assertEquals(1, player.installs)
        assertEquals(1, player.unloads)
    }

    @Test
    fun `stale cap preparation cannot install before desired cap load`() = runTest {
        val ownership = VideoSourceOwnership()
        val player = FakePlayer()
        val staleClaim = ownership.beginPreparation(key(cap = 720), foreground = false)
        // Tap wants the fixed 480p target; the 720p preparation is
        // invalidated instead of promoted, so it can never install
        // first and no automatic upgrade sneaks in.
        assertFalse(ownership.promotePreparation(7, "official", desiredCap = 480))
        assertEquals(
            VideoSourceInstallDecision.YIELD,
            ownership.preparationDecision(staleClaim, surfacePresent = true),
        )
        val loadClaim = ownership.beginForegroundLoad(key(cap = 480))
        player.unload()
        assertTrue(
            ownership.foregroundMayInstall(loadClaim, player.generation, player.generation),
        )
        player.install(480, foreground = true)
        ownership.markInstalled(loadClaim, player.generation)
        assertEquals(480, player.installedCap)
        assertEquals(1, player.installs)
        assertTrue(player.playWhenReady)
    }

    @Test
    fun `pending preparation reclaims only if released before it completes`() = runTest {
        val ownership = VideoSourceOwnership()
        val player = FakePlayer()
        val preparationClaim = ownership.beginPreparation(key(), foreground = false)
        val loadClaim = ownership.beginForegroundLoad(key())
        player.unload()
        // Audio reversal releases the foreground owner before the
        // preparation fetch lands: preparation may prepare paused.
        ownership.clearCurrent()
        assertEquals(
            VideoSourceInstallDecision.INSTALL_BACKGROUND,
            ownership.preparationDecision(preparationClaim, surfacePresent = false),
        )
        player.unload()
        player.install(480, foreground = false)
        ownership.markInstalled(preparationClaim, player.generation)
        assertFalse(player.playWhenReady)
        assertFalse(loadClaim.installed)

        // But a preparation that already yielded to a foreground
        // install is spent: releasing later never resurrects it.
        val ownership2 = VideoSourceOwnership()
        val preparation2 = ownership2.beginPreparation(key(), foreground = false)
        val load2 = ownership2.beginForegroundLoad(key())
        ownership2.markInstalled(load2, generation = 3)
        assertEquals(
            VideoSourceInstallDecision.WARM_INSTALLED,
            ownership2.preparationDecision(preparation2, surfacePresent = true),
        )
        ownership2.clearCurrent()
        assertEquals(
            VideoSourceInstallDecision.YIELD,
            ownership2.preparationDecision(preparation2, surfacePresent = true),
        )
    }

    @Test
    fun `superseded session and terminal verdict spend preparation tokens`() {
        val ownership = VideoSourceOwnership()
        val claim: VideoSourceClaim = ownership.beginPreparation(key(), foreground = false)
        ownership.invalidatePreparationSession(7)
        assertEquals(
            VideoSourceInstallDecision.YIELD,
            ownership.preparationDecision(claim, surfacePresent = true),
        )

        val ownership2 = VideoSourceOwnership()
        val pending = ownership2.beginPreparation(key(), foreground = false)
        ownership2.beginForegroundLoad(key())
        ownership2.invalidatePending("official")
        ownership2.clearCurrent(clearPending = true)
        assertEquals(
            VideoSourceInstallDecision.YIELD,
            ownership2.preparationDecision(pending, surfacePresent = true),
        )
    }
}
