package com.lilybloom.music

import androidx.media3.common.PlaybackException
import com.lilybloom.music.ui.player.VideoErrorClass
import com.lilybloom.music.ui.player.VideoRecoveryAction
import com.lilybloom.music.ui.player.VideoRecoveryVisual
import com.lilybloom.music.ui.player.classifyVideoError
import com.lilybloom.music.ui.player.videoRecoveryPlan
import com.lilybloom.music.ui.player.videoRecoveryShowsSpinner
import com.lilybloom.music.ui.player.videoRecoveryVisual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VID-03: error recovery keeps the last frame until the replacement
 * frame, retries only at the same cap or a controlled step-down,
 * distinguishes recoverable from terminal, and settles failed
 * recovery on stable artwork without an endless spinner.
 */
class VideoRecoveryTest {

    private val ladder = listOf(720, 480)

    private fun plan(
        errorClass: VideoErrorClass,
        cap: Int,
        attempts: Int = 0,
        hadFrame: Boolean = true,
        refusalProfilesRemaining: Boolean = false,
    ) = videoRecoveryPlan(
        errorClass = errorClass,
        loadedCap = cap,
        ladder = ladder,
        recoveryAttempts = attempts,
        hadRenderedFrame = hadFrame,
        refusalProfilesRemaining = refusalProfilesRemaining,
    )

    @Test
    fun `error classes separate recoverable from terminal`() {
        assertEquals(
            VideoErrorClass.REFUSAL,
            classifyVideoError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, refusal = true),
        )
        assertEquals(
            VideoErrorClass.NETWORK,
            classifyVideoError(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                refusal = false,
            ),
        )
        assertEquals(
            VideoErrorClass.NETWORK,
            classifyVideoError(PlaybackException.ERROR_CODE_TIMEOUT, refusal = false),
        )
        assertEquals(
            VideoErrorClass.SOURCE,
            classifyVideoError(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, refusal = false),
        )
        assertEquals(
            VideoErrorClass.DECODER,
            classifyVideoError(PlaybackException.ERROR_CODE_DECODING_FAILED, refusal = false),
        )
        assertEquals(
            VideoErrorClass.DECODER_CAPABILITY,
            classifyVideoError(
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                refusal = false,
            ),
        )
        assertEquals(
            VideoErrorClass.TERMINAL,
            classifyVideoError(
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                refusal = false,
            ),
        )
        assertEquals(
            VideoErrorClass.TERMINAL,
            classifyVideoError(
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                refusal = false,
            ),
        )
        assertEquals(
            VideoErrorClass.TERMINAL,
            classifyVideoError(PlaybackException.ERROR_CODE_IO_NO_PERMISSION, refusal = false),
        )
    }

    @Test
    fun `network recovery retries same cap then steps down then gives up`() {
        // Fixed Medium 480p: one same-cap retry, then stable artwork.
        val first = plan(VideoErrorClass.NETWORK, cap = 480, attempts = 0)
        assertEquals(VideoRecoveryAction.RETRY_SAME_CAP, first.action)
        assertEquals(480, first.cap)
        assertTrue(first.retainVisual)
        val second = plan(VideoErrorClass.NETWORK, cap = 480, attempts = 1)
        assertEquals(VideoRecoveryAction.GIVE_UP, second.action)
        assertFalse(second.retainVisual)

        // Fixed High 720p: same cap first, controlled step-down next.
        assertEquals(720, plan(VideoErrorClass.NETWORK, 720, attempts = 0).cap)
        val stepped = plan(VideoErrorClass.NETWORK, 720, attempts = 1)
        assertEquals(VideoRecoveryAction.STEP_DOWN, stepped.action)
        assertEquals(480, stepped.cap)
        assertTrue(stepped.retainVisual)
        assertEquals(
            VideoRecoveryAction.GIVE_UP,
            plan(VideoErrorClass.NETWORK, 480, attempts = 2).action,
        )
    }

    @Test
    fun `recovery cap never upgrades across a failure sequence`() {
        // Manual 1080p failing repeatedly walks down only.
        var cap = 1080
        var attempts = 0
        val caps = mutableListOf<Int>()
        while (true) {
            val step = plan(VideoErrorClass.NETWORK, cap, attempts)
            caps += step.cap
            assertTrue(step.cap <= cap)
            if (step.action == VideoRecoveryAction.GIVE_UP) break
            cap = step.cap
            attempts++
            assertTrue(attempts < 10)
        }
        assertEquals(listOf(1080, 720, 480, 480), caps)

        // Mini 144p retries at 144p, never at a full-player cap.
        val mini = plan(VideoErrorClass.NETWORK, cap = 144, attempts = 0)
        assertEquals(VideoRecoveryAction.RETRY_SAME_CAP, mini.action)
        assertEquals(144, mini.cap)
        assertEquals(
            VideoRecoveryAction.GIVE_UP,
            plan(VideoErrorClass.NETWORK, cap = 144, attempts = 1).action,
        )
    }

    @Test
    fun `decoder steps down and capability never retries same cap`() {
        val stepped = plan(VideoErrorClass.DECODER, cap = 720)
        assertEquals(VideoRecoveryAction.STEP_DOWN, stepped.action)
        assertEquals(480, stepped.cap)
        assertTrue(stepped.retainVisual)
        // At the base cap one fresh stream may decode; then artwork.
        assertEquals(
            VideoRecoveryAction.RETRY_SAME_CAP,
            plan(VideoErrorClass.DECODER, cap = 480, attempts = 0).action,
        )
        assertEquals(
            VideoRecoveryAction.GIVE_UP,
            plan(VideoErrorClass.DECODER, cap = 480, attempts = 1).action,
        )
        assertEquals(
            VideoRecoveryAction.STEP_DOWN,
            plan(VideoErrorClass.DECODER_CAPABILITY, cap = 720).action,
        )
        assertEquals(
            VideoRecoveryAction.GIVE_UP,
            plan(VideoErrorClass.DECODER_CAPABILITY, cap = 480).action,
        )
    }

    @Test
    fun `refusal retries another profile at same cap before step down`() {
        val retry = plan(
            VideoErrorClass.REFUSAL,
            cap = 720,
            refusalProfilesRemaining = true,
        )
        assertEquals(VideoRecoveryAction.RETRY_SAME_CAP, retry.action)
        assertEquals(720, retry.cap)
        assertTrue(retry.retainVisual)
        val exhausted = plan(
            VideoErrorClass.REFUSAL,
            cap = 720,
            refusalProfilesRemaining = false,
        )
        assertEquals(VideoRecoveryAction.STEP_DOWN, exhausted.action)
        assertEquals(480, exhausted.cap)
        assertEquals(
            VideoRecoveryAction.GIVE_UP,
            plan(VideoErrorClass.REFUSAL, cap = 480, refusalProfilesRemaining = false).action,
        )
    }

    @Test
    fun `terminal error settles on artwork without retaining or spinning`() {
        val terminal = plan(VideoErrorClass.TERMINAL, cap = 720, hadFrame = true)
        assertEquals(VideoRecoveryAction.GIVE_UP, terminal.action)
        assertFalse(terminal.retainVisual)
        val visual = videoRecoveryVisual(
            hadRenderedFrame = true,
            action = terminal.action,
            replacementFrameReady = false,
            recoveryFailed = true,
        )
        assertEquals(VideoRecoveryVisual.ARTWORK_ERROR, visual)
        assertFalse(videoRecoveryShowsSpinner(visual))
    }

    @Test
    fun `retained frame holds until replacement frame ready`() {
        val retry = plan(VideoErrorClass.NETWORK, cap = 480, hadFrame = true)
        assertTrue(retry.retainVisual)
        // During re-resolve/prepare: retained frame, no spinner.
        val during = videoRecoveryVisual(
            hadRenderedFrame = true,
            action = retry.action,
            replacementFrameReady = false,
            recoveryFailed = false,
        )
        assertEquals(VideoRecoveryVisual.RETAINED_FRAME, during)
        assertFalse(videoRecoveryShowsSpinner(during))
        // Replacement first frame replaces it.
        val landed = videoRecoveryVisual(
            hadRenderedFrame = true,
            action = retry.action,
            replacementFrameReady = true,
            recoveryFailed = false,
        )
        assertEquals(VideoRecoveryVisual.LIVE_FRAME, landed)
        assertFalse(videoRecoveryShowsSpinner(landed))
        // Failed recovery: stable artwork/error, no endless spinner.
        val failed = videoRecoveryVisual(
            hadRenderedFrame = true,
            action = VideoRecoveryAction.GIVE_UP,
            replacementFrameReady = false,
            recoveryFailed = true,
        )
        assertEquals(VideoRecoveryVisual.ARTWORK_ERROR, failed)
        assertFalse(videoRecoveryShowsSpinner(failed))
    }

    @Test
    fun `error before first frame retains artwork not a frame`() {
        val retry = plan(VideoErrorClass.NETWORK, cap = 480, hadFrame = false)
        assertEquals(VideoRecoveryAction.RETRY_SAME_CAP, retry.action)
        assertFalse(retry.retainVisual)
        val visual = videoRecoveryVisual(
            hadRenderedFrame = false,
            action = retry.action,
            replacementFrameReady = false,
            recoveryFailed = false,
        )
        assertEquals(VideoRecoveryVisual.ARTWORK, visual)
        // Bounded first-frame wait may spin; terminal failure may not.
        assertTrue(videoRecoveryShowsSpinner(visual))
        assertFalse(
            videoRecoveryShowsSpinner(
                videoRecoveryVisual(
                    hadRenderedFrame = false,
                    action = VideoRecoveryAction.GIVE_UP,
                    replacementFrameReady = false,
                    recoveryFailed = true,
                ),
            ),
        )
    }
}
