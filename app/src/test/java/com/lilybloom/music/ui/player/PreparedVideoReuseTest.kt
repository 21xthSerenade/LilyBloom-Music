package com.lilybloom.music.ui.player

import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreparedVideoReuseTest {

    private fun canReuse(
        playbackState: Int = Player.STATE_READY,
        loadedCap: Int = 480,
        requestedCap: Int = 480,
    ) = canReusePreparedVideo(
        loadedId = "video",
        videoId = "video",
        hasLoadedStream = true,
        sameGeneration = true,
        playbackState = playbackState,
        loadedCap = loadedCap,
        requestedCap = requestedCap,
    )

    @Test
    fun `same video and cap reuses prepared stream`() {
        assertTrue(canReuse())
        assertTrue(canReuse(playbackState = Player.STATE_BUFFERING))
    }

    @Test
    fun `quality cap change does not reuse prepared stream`() {
        assertFalse(canReuse(loadedCap = 720, requestedCap = 480))
        assertFalse(canReuse(loadedCap = 480, requestedCap = 1080))
    }

    @Test
    fun `idle and ended players do not reuse prepared stream`() {
        assertFalse(canReuse(playbackState = Player.STATE_IDLE))
        assertFalse(canReuse(playbackState = Player.STATE_ENDED))
    }
}
