package com.lilybloom.music.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicVideoFullscreenTest {
    @Test
    fun `Classic landscape alone keeps video in artwork`() {
        assertFalse(
            videoFullscreenActive(
                videoMode = true,
                fullscreenInPlace = false,
                inPlaceFullscreen = false,
                fullscreenRequested = false,
                sideways = true,
            ),
        )
    }

    @Test
    fun `Classic corner button request enters fullscreen`() {
        assertTrue(
            videoFullscreenActive(
                videoMode = true,
                fullscreenInPlace = false,
                inPlaceFullscreen = false,
                fullscreenRequested = true,
                sideways = true,
            ),
        )
    }

    @Test
    fun `Portrait request waits for landscape`() {
        assertFalse(
            videoFullscreenActive(
                videoMode = true,
                fullscreenInPlace = false,
                inPlaceFullscreen = false,
                fullscreenRequested = true,
                sideways = false,
            ),
        )
    }

    @Test
    fun `audio never enters video fullscreen`() {
        assertFalse(
            videoFullscreenActive(
                videoMode = false,
                fullscreenInPlace = false,
                inPlaceFullscreen = false,
                fullscreenRequested = true,
                sideways = true,
            ),
        )
    }

    @Test
    fun `tablet in-place fullscreen stays explicit`() {
        assertFalse(
            videoFullscreenActive(
                videoMode = true,
                fullscreenInPlace = true,
                inPlaceFullscreen = false,
                fullscreenRequested = true,
                sideways = true,
            ),
        )
        assertTrue(
            videoFullscreenActive(
                videoMode = true,
                fullscreenInPlace = true,
                inPlaceFullscreen = true,
                fullscreenRequested = false,
                sideways = false,
            ),
        )
    }

    @Test
    fun `request from another size class is stale after resize`() {
        val phoneRequest = VideoFullscreenRequest(fullscreenInPlace = false)
        assertTrue(phoneRequest.isCurrent(fullscreenInPlace = false))
        assertSame(phoneRequest, phoneRequest.keptAfterResize(fullscreenInPlace = false))
        // Unfolding to the in-place class retires the phone request, and
        // folding back cannot revive it because it is gone, not parked.
        assertFalse(phoneRequest.isCurrent(fullscreenInPlace = true))
        assertNull(phoneRequest.keptAfterResize(fullscreenInPlace = true))
        val tabletRequest = VideoFullscreenRequest(fullscreenInPlace = true)
        assertNull(tabletRequest.keptAfterResize(fullscreenInPlace = false))
        assertNull((null as VideoFullscreenRequest?).keptAfterResize(fullscreenInPlace = false))
    }
}
