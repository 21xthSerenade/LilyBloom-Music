package com.lilybloom.music.playback.audio.bitperfect

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Router fallback and handover between bit-perfect and normal output. */
@androidx.annotation.OptIn(UnstableApi::class)
class BitPerfectRoutingFallbackTest : BitPerfectAudioSinkTestBase() {

    /** Just enough of an AudioSink to see what the router hands it. */
    private class RecordingSink : AudioSink by NoOpSink() {
        var configured: Format? = null
        var buffers = 0
        var pending = false
        var resets = 0
        var played = false

        override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) { configured = audioSinkConfig.format }
        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            buffers++
            buffer.position(buffer.limit())
            return true
        }
        override fun hasPendingData() = pending
        override fun isEnded() = !pending
        override fun reset() { resets++ }
        override fun play() { played = true }
    }

    @Test
    fun routerForwardsEverythingWhileTheOutputIsUnavailable() {
        val outputs = FakeOutputs().apply { available = false }
        val normal = RecordingSink()
        val router = BitPerfectRoutingSink(normal, BitPerfectAudioSink(outputs))
        router.configure(config(format()))
        assertTrue(router.handleBuffer(pcm16(10), 0, 1))
        assertNotNull(normal.configured)
        assertEquals(1, normal.buffers)
        assertFalse(router.isBitPerfect)
        assertTrue(outputs.opened.isEmpty())
    }

    @Test
    fun routerFallsBackToNormalWhenTheOutputCannotOpen() {
        val outputs = FakeOutputs().apply { failOpen = true }
        val normal = RecordingSink()
        val router = BitPerfectRoutingSink(normal, BitPerfectAudioSink(outputs))
        router.play()
        val format = format()
        router.configure(config(format))
        assertTrue(router.isBitPerfect)
        assertTrue(router.handleBuffer(pcm16(10), 0, 1))
        assertFalse(router.isBitPerfect)
        assertSame(format, normal.configured)
        assertEquals(1, normal.buffers)
        assertTrue(normal.played)
    }

    @Test
    fun routerLetsTheOutgoingSinkFinishBeforeSwitching() {
        val outputs = FakeOutputs()
        val normal = RecordingSink()
        val router = BitPerfectRoutingSink(normal, BitPerfectAudioSink(outputs))
        router.play()
        router.configure(config(format(delay = 1105)))
        router.handleBuffer(pcm16(10), 0, 1)
        normal.pending = true
        router.configure(config(format()))
        assertFalse(router.handleBuffer(pcm16(10), 1_000, 1))
        assertTrue(outputs.opened.isEmpty())
        normal.pending = false
        assertTrue(router.handleBuffer(pcm16(10), 1_000, 1))
        assertEquals(1, normal.resets)
        assertEquals(1, outputs.opened.size)
    }

    /** A local 5.1 file (a Dolby track decoded to PCM, say) after a lossless stereo one. */
    @Test
    fun multichannelLocalTrackPlaysOnNormalOutputAfterBitPerfect() {
        val outputs = FakeOutputs()
        val normal = RecordingSink()
        val router = BitPerfectRoutingSink(normal, BitPerfectAudioSink(outputs))
        router.play()
        router.configure(config(format()))
        assertTrue(router.handleBuffer(pcm16(10), 0, 1))
        assertTrue(router.isBitPerfect)

        val surround = format().buildUpon().setChannelCount(6).build()
        router.configure(config(surround))
        assertFalse(router.isBitPerfect)
        val sixChannels = ByteBuffer.allocateDirect(12 * 4).order(ByteOrder.LITTLE_ENDIAN)
        assertFalse(router.handleBuffer(sixChannels, 1_000, 1))
        outputs.opened.single().advance(10)
        assertTrue(router.handleBuffer(sixChannels, 1_000, 1))
        assertSame(surround, normal.configured)
        assertTrue(outputs.opened.single().released)
    }

    @Test
    fun normalOutputWaitsWhileTheDacReturnsToAndroid() {
        val outputs = FakeOutputs().apply { available = false; pendingNormal = true }
        val normal = RecordingSink()
        val router = BitPerfectRoutingSink(normal, BitPerfectAudioSink(outputs))
        router.configure(config(format()))
        assertFalse(router.handleBuffer(pcm16(10), 0, 1))
        assertEquals(0, normal.buffers)
        outputs.pendingNormal = false
        assertTrue(router.handleBuffer(pcm16(10), 0, 1))
        assertEquals(1, normal.buffers)
    }
}

/** Every AudioSink method as a harmless default, for fakes to override selectively. */
@androidx.annotation.OptIn(UnstableApi::class)
private class NoOpSink : AudioSink {
    override fun setListener(listener: AudioSink.Listener) = Unit
    override fun supportsFormat(format: Format) = true
    override fun getFormatSupport(format: Format) = AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
    override fun getCurrentPositionUs(sourceEnded: Boolean) = AudioSink.CURRENT_POSITION_NOT_SET
    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) = Unit
    override fun play() = Unit
    override fun handleDiscontinuity() = Unit
    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int) = true
    override fun playToEndOfStream() = Unit
    override fun isEnded() = true
    override fun hasPendingData() = false
    override fun setPlaybackParameters(playbackParameters: androidx.media3.common.PlaybackParameters) = Unit
    override fun getPlaybackParameters() = androidx.media3.common.PlaybackParameters.DEFAULT
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) = Unit
    override fun getSkipSilenceEnabled() = false
    override fun setAudioAttributes(audioAttributes: androidx.media3.common.AudioAttributes) = Unit
    override fun getAudioAttributes() = androidx.media3.common.AudioAttributes.DEFAULT
    override fun setAudioSessionId(audioSessionId: Int) = Unit
    override fun setAuxEffectInfo(auxEffectInfo: androidx.media3.common.AuxEffectInfo) = Unit
    override fun getAudioTrackBufferSizeUs() = C.TIME_UNSET
    override fun enableTunnelingV21() = Unit
    override fun disableTunneling() = Unit
    override fun setVolume(volume: Float) = Unit
    override fun pause() = Unit
    override fun flush() = Unit
    override fun reset() = Unit
}
