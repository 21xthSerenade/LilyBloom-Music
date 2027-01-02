package com.lilybloom.music.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The remembered resolve owner: real job cancellation on reversal, a
 * newer request, stale attach, and identity-safe track-change cleanup.
 * Song Menu resolves register through the same begin/attach path, so
 * its job is cancelled for real, not only generation-invalidated.
 */
class VersionResolveOwnerTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private class Probe {
        val started = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val gate = CompletableDeferred<Unit>()
    }

    private fun launchProbe(
        owner: VersionResolveOwner,
        token: Long,
        probe: Probe,
        onFinally: () -> Unit = {},
    ): Job {
        val job = scope.launch {
            try {
                probe.started.countDown()
                probe.gate.await()
            } catch (e: CancellationException) {
                probe.cancelled.countDown()
                throw e
            } finally {
                onFinally()
                probe.finished.countDown()
            }
        }
        owner.attach(token, job)
        return job
    }

    private fun CountDownLatch.awaitOrFail() {
        assertTrue(await(5, TimeUnit.SECONDS))
    }

    @Test
    fun reversalCancelsAttachedJobForReal() {
        val owner = VersionResolveOwner()
        val probe = Probe()
        val token = owner.begin("mv", true, "entry-1", toVideo = false)
        launchProbe(owner, token, probe)
        probe.started.awaitOrFail()
        assertTrue(owner.hasActiveJob())
        assertTrue(owner.isCurrent(token, "mv", true, "entry-1"))

        owner.cancelCurrent()

        probe.cancelled.awaitOrFail()
        probe.finished.awaitOrFail()
        assertFalse(owner.isCurrent(token, "mv", true, "entry-1"))
        assertNull(owner.activeRequest())
    }

    @Test
    fun newerRequestCancelsOldAndStaleFinallyKeepsNewBusyState() {
        val owner = VersionResolveOwner()
        var switching = true
        var checking = true
        var alignmentBusy = true
        val oldProbe = Probe()
        val oldToken = owner.begin("mv", true, "entry-1", toVideo = false)
        // Mirrors the switch finally: only the owning token clears busy.
        launchProbe(owner, oldToken, oldProbe) {
            if (owner.isCurrent(oldToken, "mv", true, "entry-1")) {
                switching = false
                checking = false
                alignmentBusy = false
            }
            owner.finish(oldToken)
        }
        oldProbe.started.awaitOrFail()

        // Reversal reset busy, then the new request raised it again.
        switching = true
        checking = true
        alignmentBusy = true
        val newProbe = Probe()
        val newToken = owner.begin("mv", true, "entry-1", toVideo = true)
        launchProbe(owner, newToken, newProbe)

        oldProbe.cancelled.awaitOrFail()
        oldProbe.finished.awaitOrFail()
        // The stale finally never switched off the new request's busy.
        assertTrue(switching)
        assertTrue(checking)
        assertTrue(alignmentBusy)
        assertTrue(owner.isCurrent(newToken, "mv", true, "entry-1"))
        assertFalse(owner.isCurrent(oldToken, "mv", true, "entry-1"))

        newProbe.gate.complete(Unit)
        newProbe.finished.awaitOrFail()
    }

    @Test
    fun staleAttachCancelsJobImmediately() = runBlocking {
        val owner = VersionResolveOwner()
        val staleToken = owner.begin("mv", true, "entry-1", toVideo = false)
        owner.begin("audio", false, "entry-1", toVideo = true)
        val probe = Probe()
        val job = launchProbe(owner, staleToken, probe)
        withTimeout(5_000) { job.join() }
        assertTrue(job.isCancelled)
    }

    @Test
    fun cancelIfOwnedByLeavesOtherEntryRequestAlive() {
        val owner = VersionResolveOwner()
        val probe = Probe()
        val token = owner.begin("same", false, "entry-b", toVideo = true)
        launchProbe(owner, token, probe)
        probe.started.awaitOrFail()

        // Cleanup for entry A must not cancel entry B's resolve.
        assertNull(owner.cancelIfOwnedBy("same", false, "entry-a"))
        assertNull(owner.cancelIfOwnedByEntry("entry-a"))
        assertTrue(owner.isCurrent(token, "same", false, "entry-b"))
        assertEquals(1L, probe.cancelled.count)

        val cancelled = owner.cancelIfOwnedBy("same", false, "entry-b")
        assertEquals("entry-b", cancelled?.queueEntryId)
        probe.cancelled.awaitOrFail()
        probe.finished.awaitOrFail()
    }

    @Test
    fun trackChangeCleanupLeavesNoBusyOrSideEffect() {
        val owner = VersionResolveOwner()
        var switching = true
        var checking = true
        var alignmentBusy = true
        var optimisticEntry: String? = "entry-a"
        var appliedToNewTrack = false
        val probe = Probe()
        val token = owner.begin("mv", true, "entry-a", toVideo = false)
        launchProbe(owner, token, probe) {
            if (owner.isCurrent(token, "mv", true, "entry-a")) {
                switching = false
                checking = false
                alignmentBusy = false
            }
            owner.finish(token)
        }
        probe.started.awaitOrFail()

        // Explicit track-change cleanup, not the stale job's finally.
        val cancelled = owner.cancelIfOwnedBy("mv", true, "entry-a")
        assertEquals("entry-a", cancelled?.queueEntryId)
        if (optimisticEntry == "entry-a") optimisticEntry = null
        switching = false
        checking = false
        alignmentBusy = false

        probe.cancelled.awaitOrFail()
        probe.finished.awaitOrFail()
        // The old resolve finishing late applies nothing to the new track.
        if (owner.isCurrent(token, "mv", true, "entry-a")) appliedToNewTrack = true
        assertFalse(appliedToNewTrack)
        assertFalse(switching)
        assertFalse(checking)
        assertFalse(alignmentBusy)
        assertNull(optimisticEntry)
    }

    @Test
    fun disposeCancelsAndInvalidates() {
        val owner = VersionResolveOwner()
        val probe = Probe()
        val token = owner.begin("audio", false, "entry-1", toVideo = true)
        launchProbe(owner, token, probe)
        probe.started.awaitOrFail()
        owner.dispose()
        probe.cancelled.awaitOrFail()
        probe.finished.awaitOrFail()
        assertFalse(owner.isCurrent(token, "audio", false, "entry-1"))
    }
}
