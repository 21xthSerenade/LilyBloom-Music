package com.lilybloom.music

import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.NerdStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The audiophile labels are information, never a gate, and they must be
 * earned by the measured stream: Opus is never lossless or Hi-Res at any
 * bitrate, plain E-AC-3 is not Dolby Atmos, and a local file name can
 * state a lossless container but never a Hi-Res tier.
 */
class AudiophileHonestyTest {

    private fun snapshot(
        mime: String,
        kbps: Int? = null,
        rate: Int? = 48_000,
        depth: Int? = null,
    ) = NerdStats.Snapshot(
        mimeType = mime,
        bitrateKbps = kbps,
        sampleRateHz = rate,
        channels = 2,
        bitDepth = depth,
    )

    @Test
    fun opusIsNeverLosslessOrHiRes() {
        val opus = snapshot("audio/opus", kbps = 320, rate = 192_000, depth = 24)
        assertFalse(opus.isLossless)
        assertFalse(opus.isHiRes)
        assertFalse(opus.isDolbyAtmos)
        assertEquals("Opus", NerdStats.codecLabel(opus.mimeType))
    }

    @Test
    fun plainEac3AndAc4AreNotDolbyAtmos() {
        assertFalse(snapshot("audio/eac3", kbps = 768).isDolbyAtmos)
        assertFalse(snapshot("audio/ac4", kbps = 768).isDolbyAtmos)
        assertTrue(snapshot("audio/eac3-joc", kbps = 768).isDolbyAtmos)
        assertEquals("E-AC-3", NerdStats.codecLabel("audio/eac3"))
        assertEquals("E-AC-3 JOC", NerdStats.codecLabel("audio/eac3-joc"))
    }

    @Test
    fun cdQualityFlacIsLosslessButNotHiRes() {
        val cd = snapshot("audio/flac", rate = 44_100, depth = 16)
        assertTrue(cd.isLossless)
        assertFalse(cd.isHiRes)
    }

    @Test
    fun hiResNeedsLosslessPastCdDepthOrRate() {
        assertTrue(snapshot("audio/flac", rate = 96_000, depth = 24).isHiRes)
        assertTrue(snapshot("audio/alac", rate = 48_000, depth = 24).isHiRes)
        assertTrue(snapshot("audio/raw", rate = 88_200, depth = 16).isHiRes)
        assertFalse(snapshot("audio/alac", rate = 44_100, depth = 16).isHiRes)
    }

    @Test
    fun wavAndPcmCodecLabels() {
        assertEquals("WAV", NerdStats.codecLabel("audio/x-wav"))
        assertEquals("WAV", NerdStats.codecLabel("audio/vnd.wave"))
        assertEquals("PCM", NerdStats.codecLabel("audio/raw"))
        assertEquals("ALAC", NerdStats.codecLabel("audio/alac"))
    }

    @Test
    fun localFileNameStatesLosslessContainerOnly() {
        assertEquals("FLAC", LocalMediaRepository.localSourceQuality("Song.FLAC"))
        assertEquals("WAV", LocalMediaRepository.localSourceQuality("Song.wav"))
        // An .m4a may hold AAC or ALAC; the name alone proves neither.
        assertNull(LocalMediaRepository.localSourceQuality("Song.m4a"))
        assertNull(LocalMediaRepository.localSourceQuality("Song.opus"))
        assertNull(LocalMediaRepository.localSourceQuality("Song"))
    }

    @Test
    fun localWavIsEligibleMusic() {
        assertTrue(
            LocalMediaRepository.isEligibleLocalMusic(180_000, "Song.wav", "/storage/emulated/0/Music/Song.wav"),
        )
    }
}
