package com.lilybloom.music.playback

import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueRestorePrepareTest {

    @Test
    fun `restored queue prepares once play is requested from idle`() {
        assertTrue(shouldPrepareRestoredQueue(Player.STATE_IDLE, mediaItemCount = 3))
    }

    @Test
    fun `empty idle player does not prepare`() {
        assertFalse(shouldPrepareRestoredQueue(Player.STATE_IDLE, mediaItemCount = 0))
    }

    @Test
    fun `prepared states are not prepared again`() {
        assertFalse(shouldPrepareRestoredQueue(Player.STATE_BUFFERING, mediaItemCount = 3))
        assertFalse(shouldPrepareRestoredQueue(Player.STATE_READY, mediaItemCount = 3))
        assertFalse(shouldPrepareRestoredQueue(Player.STATE_ENDED, mediaItemCount = 3))
    }
}
