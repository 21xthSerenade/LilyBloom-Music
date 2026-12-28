package com.lilybloom.music

import com.lilybloom.music.ui.player.WatchdogAction
import com.lilybloom.music.ui.player.explicitVideoReload
import com.lilybloom.music.ui.player.renderFrameDeadlineMs
import com.lilybloom.music.ui.player.watchdogAction
import com.lilybloom.music.ui.player.watchdogWakeDelayMs
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoWatchdogScheduleTest {

    @Test
    fun `decoder at zero does not cut first frame wait short`() = runTest {
        var actedAtMs = -1L
        val watchdog = async {
            var nowMs = 0L
            while (true) {
                val wakeMs = watchdogWakeDelayMs(
                    nowMs = nowMs,
                    firstFrameDeadlineMs = 8_000L,
                    attachedAtMs = 0L,
                    decoderInitializedAtMs = 0L,
                    readyToRenderAtMs = null,
                )
                if (wakeMs == 0L) {
                    actedAtMs = nowMs
                    break
                }
                delay(wakeMs)
                nowMs += wakeMs
            }
        }
        advanceTimeBy(7_999L)
        runCurrent()
        assertFalse(watchdog.isCompleted)
        advanceTimeBy(1L)
        runCurrent()
        assertTrue(watchdog.isCompleted)
        assertEquals(8_000L, actedAtMs)
    }

    @Test
    fun `ready evidence starts its own render deadline`() {
        assertEquals(5_000L, renderFrameDeadlineMs(0L, 0L, 1_000L))
        assertEquals(
            7_000L,
            watchdogWakeDelayMs(1_000L, 8_000L, 0L, 0L, 1_000L),
        )
        // Evidence before a new attachment starts at that attachment.
        assertEquals(9_000L, renderFrameDeadlineMs(5_000L, 0L, 1_000L))
    }

    @Test
    fun `progressing buffer extends decoder-only deadline but not ready deadline`() {
        assertEquals(
            8_000L,
            watchdogWakeDelayMs(4_000L, 12_000L, 0L, 0L, null),
        )
        assertEquals(
            WatchdogAction.Wait,
            watchdogAction(
                bufferingProgressing = true,
                extensionsUsed = 0,
                retries = 0,
                hasNextCap = true,
                nextCapCached = true,
                ladderSize = 2,
                decoderInitialized = true,
                renderTimeoutExpired = true,
            ),
        )
        assertEquals(8_000L, renderFrameDeadlineMs(0L, 0L, null, extensionsUsed = 1))
        assertEquals(
            8_000L,
            watchdogWakeDelayMs(4_000L, 12_000L, 0L, 0L, null, extensionsUsed = 1),
        )
        assertEquals(
            WatchdogAction.GiveUp,
            watchdogAction(
                bufferingProgressing = true,
                extensionsUsed = 99,
                retries = 1,
                hasNextCap = false,
                nextCapCached = false,
                ladderSize = 2,
                decoderInitialized = true,
                readyToRender = true,
                renderTimeoutExpired = true,
                currentlyBuffering = true,
            ),
        )
        assertEquals(
            WatchdogAction.StepDownCached,
            watchdogAction(
                bufferingProgressing = true,
                extensionsUsed = 0,
                retries = 0,
                hasNextCap = true,
                nextCapCached = true,
                ladderSize = 2,
                decoderInitialized = true,
                readyToRender = true,
                renderTimeoutExpired = true,
            ),
        )
        assertEquals(4_000L, renderFrameDeadlineMs(0L, 0L, 0L, extensionsUsed = 1))
    }

    @Test
    fun `new attachment gets its own deadline`() {
        // Old attachment would act at 4s; B attaches at 3s with the
        // decoder already initialized, so B acts at 7s.
        assertEquals(4_000L, watchdogWakeDelayMs(4_000L, 8_000L, 0L, 0L, null))
        assertEquals(
            4_000L,
            watchdogWakeDelayMs(4_000L, 8_000L, 3_000L, 0L, null),
        )
    }

    @Test
    fun `reattachment acts at four seconds without buffer extensions`() {
        assertEquals(
            4_000L,
            watchdogWakeDelayMs(0L, 4_000L, 0L, 0L, null),
        )
        assertEquals(
            WatchdogAction.StepDownCached,
            watchdogAction(
                bufferingProgressing = true,
                extensionsUsed = 0,
                retries = 0,
                hasNextCap = true,
                nextCapCached = true,
                ladderSize = 2,
                decoderInitialized = true,
                renderTimeoutExpired = true,
                currentlyBuffering = true,
                reattachment = true,
            ),
        )
    }

    @Test
    fun `explicit tap reloads shown video without a valid frame`() {
        assertTrue(explicitVideoReload(false, "mv", "mv", frameOn = false, ready = false))
        assertFalse(explicitVideoReload(false, "mv", "mv", frameOn = true, ready = true))
        assertFalse(explicitVideoReload(false, null, "mv", frameOn = false, ready = false))
        assertFalse(
            explicitVideoReload(
                false, "mv", "mv", frameOn = false, ready = true,
                attachmentAgeMs = 1_000L, watchdogActive = true,
            ),
        )
        assertTrue(
            explicitVideoReload(
                false, "mv", "mv", frameOn = false, ready = true,
                attachmentAgeMs = 4_000L, watchdogActive = true,
            ),
        )
        assertEquals(
            1_000L,
            watchdogWakeDelayMs(
                nowMs = 3_000L, firstFrameDeadlineMs = 4_000L, attachedAtMs = 0L,
                decoderInitializedAtMs = 0L, readyToRenderAtMs = 3_000L,
                reattachDeadlineMs = 4_000L,
            ),
        )
    }

    @Test
    fun `first frame cancellation stops the watchdog wait`() = runTest {
        var acted = false
        val watchdog = async {
            delay(watchdogWakeDelayMs(0L, 8_000L, 0L, 0L, null))
            acted = true
        }
        advanceTimeBy(1_000L)
        runCurrent()
        watchdog.cancel()
        advanceTimeBy(10_000L)
        runCurrent()
        assertFalse(acted)
    }

    @Test
    fun `without decoder evidence polling preserves buffer extension policy`() = runTest {
        var nowMs = 0L
        var firstFrameDeadlineMs = 8_000L
        var extensions = 0
        val watchdog = async {
            while (true) {
                val wakeMs = watchdogWakeDelayMs(
                    nowMs = nowMs,
                    firstFrameDeadlineMs = firstFrameDeadlineMs,
                    attachedAtMs = 0L,
                    decoderInitializedAtMs = null,
                    readyToRenderAtMs = null,
                )
                if (wakeMs > 0L) {
                    delay(wakeMs)
                    nowMs += wakeMs
                    continue
                }
                val action = watchdogAction(
                    bufferingProgressing = true,
                    extensionsUsed = extensions,
                    retries = 0,
                    hasNextCap = true,
                    nextCapCached = true,
                    ladderSize = 2,
                )
                if (action != WatchdogAction.Wait) return@async action
                extensions++
                firstFrameDeadlineMs = nowMs + 8_000L
            }
        }
        advanceTimeBy(8_000L)
        runCurrent()
        assertFalse(watchdog.isCompleted)
        assertEquals(1, extensions)
        advanceTimeBy(24_000L)
        runCurrent()
        // Bounded waits end in a step-down instead of loading forever.
        assertTrue(watchdog.isCompleted)
        assertEquals(3, extensions)
        assertEquals(WatchdogAction.StepDownCached, watchdog.await())
    }
}
