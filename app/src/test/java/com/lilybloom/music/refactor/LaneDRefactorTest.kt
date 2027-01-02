package com.lilybloom.music.refactor

import com.lilybloom.music.data.listentogether.ServerConnectionState
import com.lilybloom.music.data.listentogether.isFallback
import com.lilybloom.music.data.listentogether.latencyMs
import com.lilybloom.music.ui.lyricvideo.codeBlockPosition
import com.lilybloom.music.ui.lyricvideo.codeTiltDegrees
import com.lilybloom.music.ui.poster.isHardwareEncoderName
import com.lilybloom.music.ui.poster.posterFrameRateAttempts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane D split: declarations moved verbatim, so their behaviour must not drift. */
class LaneDRefactorTest {
    @Test
    fun `code block position wraps inside its function`() {
        assertEquals(0, codeBlockPosition(0))
        assertEquals(5, codeBlockPosition(5))
        assertEquals(0, codeBlockPosition(6))
        assertEquals(5, codeBlockPosition(-1))
    }

    @Test
    fun `code tilt clamps to its fullest lean`() {
        assertEquals(0f, codeTiltDegrees(0), 0f)
        assertEquals(16f, codeTiltDegrees(100), 0f)
        assertEquals(-16f, codeTiltDegrees(-250), 0f)
    }

    @Test
    fun `poster encoder names tell hardware from software`() {
        assertTrue(isHardwareEncoderName("OMX.qcom.video.encoder.avc"))
        assertFalse(isHardwareEncoderName("OMX.google.h264.encoder"))
        assertFalse(isHardwareEncoderName("c2.android.avc.encoder"))
        assertFalse(isHardwareEncoderName("vendor.software.avc"))
    }

    @Test
    fun `poster frame rate attempts lead with the request`() {
        val attempts = posterFrameRateAttempts(60)
        assertEquals(60, attempts.first())
        assertEquals(attempts.distinct(), attempts)
        assertTrue(attempts.drop(1).all { it < 60 })
    }

    @Test
    fun `server connection state keeps its readings`() {
        val online = ServerConnectionState.DefaultOnline(42L)
        assertEquals(42L, online.latencyMs)
        assertFalse(online.isFallback)
        assertNull(ServerConnectionState.Checking.latencyMs)
    }
}
