package com.lilybloom.music

import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.sources.ModuleSource
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The parts of the source layer that can be wrong quietly. */
class SourcesTest : SourcesTestBase() {

    @Test
    fun `track key round-trips`() {
        val key = SourceRegistry.trackKey("cfg-1", "track-42")
        assertEquals("cfg-1" to "track-42", SourceRegistry.parseTrackKey(key))
    }

    /** A module's own track ids are opaque and some issue ones containing colons. */
    @Test
    fun `track key survives separators inside the track id`() {
        val key = SourceRegistry.trackKey("cfg-1", "al::bum::7")
        assertEquals("cfg-1" to "al::bum::7", SourceRegistry.parseTrackKey(key))
    }

    /** A bare YouTube video id must not be mistaken for a source-backed one. */
    @Test
    fun `plain video ids are not source keys`() {
        assertNull(SourceRegistry.parseTrackKey("videoId1234"))
        assertNull(SourceRegistry.parseTrackKey(""))
    }

    @Test
    fun `lossless is decided by codec, not bitrate`() {
        assertEquals(true, StreamFormat(codec = "flac", kbps = 900).isLossless)
        assertEquals(true, StreamFormat(codec = "alac").isLossless)
        assertEquals(false, StreamFormat(codec = "opus", sampleRateHz = 192_000).isLossless)
        assertNull(StreamFormat().isLossless)
    }

    @Test
    fun `summary states depth and rate and drops bitrate when lossless`() {
        val hiRes = StreamFormat(codec = "flac", kbps = 4608, sampleRateHz = 192_000, bitDepth = 24)
        assertEquals("FLAC · 24-bit · 192 kHz", hiRes.summary)

        val lossy = StreamFormat(codec = "mp3", kbps = 320, sampleRateHz = 44_100)
        assertEquals("MP3 · 44.1 kHz · 320 kbps", lossy.summary)

        assertEquals("Unknown format", StreamFormat().summary)
    }

    @Test
    fun `Dolby Atmos is a distinct premium codec`() {
        val atmos = StreamFormat(codec = "eac3-joc")
        assertTrue(atmos.isDolbyAtmos)
        assertEquals(false, atmos.isLossless)
        assertEquals("Dolby Atmos", atmos.summary)
        assertTrue(SourceResolver.worthSwapping(atmos, StreamFormat(codec = "aac", kbps = 332)))
    }

    /** ...and premium only where it is allowed to play. */
    @Test
    fun `an Atmos rendition is refused when it is not allowed to play`() {
        val atmos = StreamFormat(codec = "eac3-joc")
        assertTrue(ModuleSource.unplayable(atmos, atmosAllowed = false))
        assertFalse(ModuleSource.unplayable(atmos, atmosAllowed = true))

        val flac = StreamFormat(codec = "flac", bitDepth = 16, sampleRateHz = 44_100)
        assertFalse(ModuleSource.unplayable(flac, atmosAllowed = false))
        assertFalse(ModuleSource.unplayable(StreamFormat(), atmosAllowed = false))
    }

    /** The badge tiers. "Hi-Quality" exists to separate a module's 320kbps stream from. */
    @Test
    fun `names a high-bitrate lossy stream without calling it lossless`() {
        val aac320 = NerdStats.Snapshot(mimeType = "audio/mp4a-latm", bitrateKbps = 320, sampleRateHz = 44_100, channels = 2)
        assertFalse(aac320.isLossless)
        assertTrue(aac320.isHiQuality)

        val opus160 = NerdStats.Snapshot(mimeType = "audio/opus", bitrateKbps = 160, sampleRateHz = 48_000, channels = 2)
        assertFalse(opus160.isHiQuality)

        val flac = NerdStats.Snapshot(mimeType = "audio/flac", bitrateKbps = 1411, sampleRateHz = 44_100, channels = 2)
        assertTrue(flac.isLossless)
        assertFalse(flac.isHiQuality)
    }

    /** A tier is earned by the stream, never by the offer. */
    @Test
    fun `the declared format never earns a quality tier by itself`() {
        val claimedHiQuality = NerdStats.Snapshot(
            mimeType = "audio/mp4a-latm",
            bitrateKbps = null,
            sampleRateHz = 44_100,
            channels = 2,
            claimed = StreamFormat(codec = "aac", kbps = 320),
        )
        assertFalse(claimedHiQuality.isHiQuality)

        val claimedLossless = NerdStats.Snapshot(
            mimeType = "audio/opus",
            bitrateKbps = 128,
            sampleRateHz = 48_000,
            channels = 2,
            claimed = StreamFormat(codec = "flac", sampleRateHz = 96_000, bitDepth = 24),
        )
        assertFalse(claimedLossless.isLossless)
        assertFalse(claimedLossless.isHiRes)

        val silent = NerdStats.Snapshot(mimeType = "audio/mp4a-latm", bitrateKbps = null, sampleRateHz = null, channels = null)
        assertFalse(silent.isHiQuality)
    }

    /** Hi-Res is drawn off the measured depth and rate. */
    @Test
    fun `hi-res is decided on measured depth and rate`() {
        val cd = NerdStats.Snapshot(
            mimeType = "audio/flac",
            bitrateKbps = 1411,
            sampleRateHz = 44_100,
            channels = 2,
            bitDepth = 16,
        )
        assertTrue(cd.isLossless)
        assertFalse(cd.isHiRes)

        val hiRes = NerdStats.Snapshot(
            mimeType = "audio/flac",
            bitrateKbps = 4608,
            sampleRateHz = 96_000,
            channels = 2,
            bitDepth = 24,
        )
        assertTrue(hiRes.isHiRes)

        val unmeasured = NerdStats.Snapshot(
            mimeType = null,
            bitrateKbps = null,
            sampleRateHz = null,
            channels = null,
            claimed = StreamFormat(codec = "flac", sampleRateHz = 192_000, bitDepth = 24),
        )
        assertFalse(unmeasured.isLossless)
        assertFalse(unmeasured.isHiRes)
    }

    /** The check standing between a listener and having their audio cut for a different. */
    @Test
    fun `only swaps in a copy of demonstrably the same length`() {
        val playing = TrackMatcher.Target("Jo Tere Sang", "Jeet Gannguli", durationSec = 306)
        assertTrue(TrackMatcher.withinSeconds(song("Jo Tere Sang", "x", "5:06"), playing, 2))
        assertTrue(TrackMatcher.withinSeconds(song("Jo Tere Sang", "x", "5:04"), playing, 2))
        assertFalse(TrackMatcher.withinSeconds(song("Jo Tere Sang", "x", "5:12"), playing, 2))
        assertFalse(TrackMatcher.withinSeconds(song("Jo Tere Sang", "x"), playing, 2))
        assertFalse(
            TrackMatcher.withinSeconds(
                song("Jo Tere Sang", "x", "5:06"),
                TrackMatcher.Target("Jo Tere Sang", "Jeet Gannguli"),
                2,
            ),
        )
    }

    /** The August 2026 Tidal fault: the module pasted its own origin into the path of the URL. */
    @Test
    fun `rejects a stream URL carrying a second copy of its own origin`() {
        val blob = "eyJhbGciOiJIUzI1NiJ9"
        assertTrue(
            ModuleSource.malformed(
                "https://sp-ad-fa.audio.tidal.com/mediatracks/$blob/" +
                    "https://sp-ad-fa.audio.tidal.com/mediatracks/$blob/0.mp4?token=1756000000~c2ln",
            ),
        )
        assertFalse(
            ModuleSource.malformed(
                "https://sp-ad-fa.audio.tidal.com/mediatracks/$blob/0.mp4?token=1756000000~c2ln",
            ),
        )
    }

    /** Two schemes in a URL is not the fault — handing a proxy its target is a legitimate. */
    @Test
    fun `accepts a URL that passes another URL along to a proxy`() {
        assertFalse(ModuleSource.malformed("https://cdn.example.com/get?url=https://real.host/f.flac"))
        assertFalse(ModuleSource.malformed("https://cdn.example.com/https://real.host/f.flac"))
    }

    /** The Xiaomi report, which failed a step earlier than the doubled URL. */
    @Test
    fun `rejects a stream URL the player's own parser would refuse`() {
        assertTrue(ModuleSource.malformed("/mediatracks/blob/0.mp4"))
        assertTrue(ModuleSource.malformed("sp-ad-fa.audio.tidal.com/mediatracks/blob/0.mp4"))
        assertTrue(ModuleSource.malformed("lilybloom://watch?v=rpemDBaFK0c"))
        assertTrue(ModuleSource.malformed(""))
        assertTrue(ModuleSource.malformed("undefined"))
        assertTrue(ModuleSource.malformed("null"))
    }

    /** A module gets to name a server, not a file on this device. */
    @Test
    fun `refuses to let a module point the player at anything but http`() {
        assertTrue(ModuleSource.malformed("file:///data/data/com.lilybloom.music/files/x.flac"))
        assertTrue(ModuleSource.malformed("content://media/external/audio/media/42"))
        assertTrue(ModuleSource.malformed("ftp://cdn.example.com/f.mp3"))
    }

    @Test
    fun `accepts an origin with no path of its own`() {
        assertFalse(ModuleSource.malformed("https://sp-ad-fa.audio.tidal.com"))
    }

    /** Every module spells its quality differently. */
    @Test
    fun `reads a tier out of whatever a module calls it`() {
        assertEquals("LOSSLESS", ModuleSource.qualityTier("LOSSLESS"))
        assertEquals("LOSSLESS", ModuleSource.qualityTier("FLAC 16-bit / 44.1kHz"))
        assertEquals("LOSSLESS", ModuleSource.qualityTier("hires-96"))
        assertEquals("HIGH", ModuleSource.qualityTier("HIGH"))
        assertEquals("HIGH", ModuleSource.qualityTier("320kbps"))
        assertEquals("LOW", ModuleSource.qualityTier("128kbps"))
        assertEquals("LOW", ModuleSource.qualityTier("LOW"))
        assertNull(ModuleSource.qualityTier(""))
        assertNull(ModuleSource.qualityTier("Deadbeat"))
    }

    /** The codec wins the tie: a bit depth alongside FLAC is still FLAC. */
    @Test
    fun `does not mistake a bit depth for a bitrate tier`() {
        assertEquals("LOSSLESS", ModuleSource.qualityTier("24-bit / 192 kHz"))
        assertEquals("LOSSLESS", ModuleSource.qualityTier("FLAC 128"))
    }

    @Test
    fun `orders tiers worst to best`() {
        assertEquals(listOf("LOW", "HIGH", "LOSSLESS"), ModuleSource.TIERS)
    }

    @Test
    fun `reads a runtime off a queue row`() {
        assertEquals(225, TrackMatcher.secondsOf("3:45"))
        assertEquals(3723, TrackMatcher.secondsOf("1:02:03"))
        assertNull(TrackMatcher.secondsOf(null))
        assertNull(TrackMatcher.secondsOf("live"))
        assertNull(TrackMatcher.secondsOf("0:00"))
    }
}
