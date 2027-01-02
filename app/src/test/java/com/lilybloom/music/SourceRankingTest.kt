package com.lilybloom.music

import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.sources.ModuleSource
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.data.sources.isBetter
import com.lilybloom.music.data.sources.preferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which rendition is worth swapping to, and which is worth prefetching. */
class SourceRankingTest : SourcesTestBase() {

    @Test
    fun `manual video audio switch accepts the official song despite a long visual intro`() {
        val target = TrackMatcher.Target(
            "Big Dawgs",
            "Hanumankind, Kalmi",
            durationSec = 391,
            isVideo = true,
        )
        val officialAudio = song("Big Dawgs", "Hanumankind, Kalmi", "3:11")
            .copy(videoId = "official-audio")
        val sameTitleCover = song("Big Dawgs", "Unrelated Cover Artist", "6:31")
            .copy(videoId = "cover")

        assertNull(TrackMatcher.best(listOf(officialAudio, sameTitleCover), target))
        assertEquals(
            officialAudio,
            TrackMatcher.bestOfficialAudioForVideo(listOf(sameTitleCover, officialAudio), target),
        )
    }

    /** A declared tier is a reason to prefer one copy of a recording over another. */
    @Test
    fun `refuses to let a lossless label outrank the right runtime`() {
        val target = TrackMatcher.Target("Sakhiyaan", "Maninder Buttar", durationSec = 180)
        val djEdit = song("Sakhiyaan", "Maninder Buttar", duration = "3:05")
            .copy(albumName = "Punjabi Dj Holi songs", sourceQuality = "LOSSLESS")
        val albumCut = song("Sakhiyaan", "Maninder Buttar", duration = "3:00")
            .copy(albumName = "Sakhiyaan")
        assertTrue(TrackMatcher.matches(djEdit, target.title, target.artist))
        assertEquals(albumCut, TrackMatcher.best(listOf(djEdit, albumCut), target))
        assertEquals(
            listOf(albumCut),
            SourceResolver.preferred(listOf(djEdit, albumCut), target, wantsLossless = true),
        )
    }

    /** With no runtime to separate them, the declared tier is the tiebreak again. */
    @Test
    fun `prefers the lossless copy when nothing separates the recordings`() {
        val target = TrackMatcher.Target("Sakhiyaan", "Maninder Buttar", durationSec = 180)
        val plain = song("Sakhiyaan", "Maninder Buttar", duration = "3:00")
        val lossless = song("Sakhiyaan", "Maninder Buttar", duration = "3:00")
            .copy(sourceQuality = "LOSSLESS")
        assertEquals(
            listOf(lossless, plain),
            SourceResolver.preferred(listOf(plain, lossless), target, wantsLossless = true),
        )
    }

    /** The case this whole path exists for, and the one it shipped wrong. */
    @Test
    fun `prefers the immersive row over a lossless one when Atmos is wanted`() {
        DeviceCodecs.forced = true
        AppSettings.dolbyAtmos.value = true
        try {
            val target = TrackMatcher.Target("Gehra Hua", "Shashwat Sachdev", durationSec = 362)
            val stereo = song("Gehra Hua", "Shashwat Sachdev", duration = "6:02")
                .copy(sourceQuality = ModuleSource.LOSSLESS)
            val atmos = song("Gehra Hua", "Shashwat Sachdev", duration = "6:02")
                .copy(sourceQuality = ModuleSource.DOLBY)

            assertEquals(
                listOf(atmos, stereo),
                SourceResolver.preferred(listOf(stereo, atmos), target, wantsLossless = true),
            )
        } finally {
            DeviceCodecs.forced = null
        }
    }

    /** Switched off, the immersive row is just a row and lossless decides again. */
    @Test
    fun `ignores the immersive row when the Atmos setting is off`() {
        DeviceCodecs.forced = true
        AppSettings.dolbyAtmos.value = false
        try {
            val target = TrackMatcher.Target("Gehra Hua", "Shashwat Sachdev", durationSec = 362)
            val stereo = song("Gehra Hua", "Shashwat Sachdev", duration = "6:02")
                .copy(sourceQuality = ModuleSource.LOSSLESS)
            val atmos = song("Gehra Hua", "Shashwat Sachdev", duration = "6:02")
                .copy(sourceQuality = ModuleSource.DOLBY)

            assertEquals(
                listOf(stereo, atmos),
                SourceResolver.preferred(listOf(stereo, atmos), target, wantsLossless = true),
            )
        } finally {
            DeviceCodecs.forced = null
            AppSettings.dolbyAtmos.value = true
        }
    }

    /** Lossless is always worth it — it is what was asked for. */
    @Test
    fun `always swaps to lossless`() {
        val youtube = StreamFormat(codec = "opus", kbps = 160)
        assertTrue(SourceResolver.worthSwapping(StreamFormat(codec = "flac"), youtube))
        assertTrue(
            SourceResolver.worthSwapping(StreamFormat(codec = "flac"), StreamFormat(codec = "aac", kbps = 320)),
        )
    }

    /** The Shaayraana case: no catalogue had a lossless copy, one had a 320kbps AAC. */
    @Test
    fun `swaps to a lossy stream that is clearly better than what is playing`() {
        val youtube = StreamFormat(codec = "opus", kbps = 160)
        assertTrue(SourceResolver.worthSwapping(StreamFormat(codec = "aac", kbps = 320), youtube))
    }

    /** A margin too narrow to hear does not earn a break in the audio. */
    @Test
    fun `refuses a lossy swap that gains little`() {
        assertFalse(
            SourceResolver.worthSwapping(
                StreamFormat(codec = "mp3", kbps = 192),
                StreamFormat(codec = "aac", kbps = 128),
            ),
        )
        assertFalse(
            SourceResolver.worthSwapping(
                StreamFormat(codec = "mp3", kbps = 128),
                StreamFormat(codec = "opus", kbps = 160),
            ),
        )
    }

    /** An unstated bitrate on either side is not evidence of an improvement. */
    @Test
    fun `refuses a lossy swap it cannot measure`() {
        val playing = StreamFormat(codec = "opus", kbps = 160)
        assertFalse(SourceResolver.worthSwapping(StreamFormat(codec = "aac"), playing))
        assertFalse(SourceResolver.worthSwapping(StreamFormat(codec = "aac", kbps = 320), null))
        assertFalse(
            SourceResolver.worthSwapping(StreamFormat(codec = "aac", kbps = 320), StreamFormat(codec = "opus")),
        )
    }

    /** The '9:45' case, reduced to the comparison at the heart of it. */
    @Test
    fun `ranks a higher-bitrate lossy stream above a lower one`() {
        assertTrue(
            SourceResolver.isBetter(
                StreamFormat(codec = "mp4", kbps = 320),
                StreamFormat(codec = "mp3", kbps = 128),
            ),
        )
        assertFalse(
            SourceResolver.isBetter(
                StreamFormat(codec = "mp3", kbps = 128),
                StreamFormat(codec = "mp4", kbps = 320),
            ),
        )
    }

    /** Codec decides before bitrate: no lossy rendition outranks a lossless one. */
    @Test
    fun `ranks lossless above any lossy bitrate`() {
        assertTrue(
            SourceResolver.isBetter(
                StreamFormat(codec = "flac"),
                StreamFormat(codec = "mp4", kbps = 320),
            ),
        )
        assertFalse(
            SourceResolver.isBetter(
                StreamFormat(codec = "mp4", kbps = 320),
                StreamFormat(codec = "flac"),
            ),
        )
    }

    /** Immersive outranks bit-exact, and the order of the two tests inside. */
    @Test
    fun `ranks an immersive mix above a lossless copy`() {
        assertTrue(
            SourceResolver.isBetter(
                StreamFormat(codec = "eac3-joc", sampleRateHz = 48000),
                StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 96000),
            ),
        )
        assertFalse(
            SourceResolver.isBetter(
                StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 96000),
                StreamFormat(codec = "eac3-joc", sampleRateHz = 48000),
            ),
        )
    }

    /** And the same answer mid-playback: a FLAC arriving over a playing Atmos stream is a. */
    @Test
    fun `never swaps away from an immersive mix that is already playing`() {
        assertFalse(
            SourceResolver.worthSwapping(
                StreamFormat(codec = "flac", bitDepth = 24),
                StreamFormat(codec = "eac3-joc"),
            ),
        )
        assertTrue(
            SourceResolver.worthSwapping(
                StreamFormat(codec = "eac3-joc"),
                StreamFormat(codec = "flac", bitDepth = 24),
            ),
        )
    }

    /** Nothing to compare against is beaten by anything. */
    @Test
    fun `anything beats no stream at all`() {
        assertTrue(SourceResolver.isBetter(StreamFormat(codec = "mp3", kbps = 128), null))
    }

    /** An equal stream does not displace the one already held. */
    @Test
    fun `an equal stream does not displace the one already held`() {
        assertFalse(
            SourceResolver.isBetter(
                StreamFormat(codec = "mp4", kbps = 320),
                StreamFormat(codec = "aac", kbps = 320),
            ),
        )
        assertFalse(
            SourceResolver.isBetter(StreamFormat(codec = "flac"), StreamFormat(codec = "alac")),
        )
    }

    /** An unstated bitrate ranks as nothing rather than as a win. */
    @Test
    fun `an undescribed lossy stream does not outrank a stated one`() {
        assertFalse(
            SourceResolver.isBetter(StreamFormat(codec = "aac"), StreamFormat(codec = "mp4", kbps = 320)),
        )
        assertTrue(
            SourceResolver.isBetter(StreamFormat(codec = "mp4", kbps = 320), StreamFormat(codec = "aac")),
        )
    }

    @Test
    fun `has nothing to offer when no candidate is the recording`() {
        val target = TrackMatcher.Target("Paniyon Sa", "Atif Aslam")
        assertNull(TrackMatcher.best(listOf(song("Paniyon Sa", "Some Cover Band")), target))
        assertNull(TrackMatcher.best(emptyList(), target))
    }

    /** The case the floor exists for: JioSaavn's top rendition is better than anything. */
    @Test
    fun `a 320 from a source is worth keeping over youtube's aac`() {
        assertTrue(SourceResolver.beatsYouTubeAac(StreamFormat(codec = "mp4", kbps = 320)))
    }

    /** Below the top of YouTube's own ladder, a source's copy is trading one lossy file for. */
    @Test
    fun `a thinner rendition loses to youtube's aac`() {
        assertFalse(SourceResolver.beatsYouTubeAac(StreamFormat(codec = "mp3", kbps = 128)))
        assertFalse(SourceResolver.beatsYouTubeAac(StreamFormat(codec = "mp4", kbps = 160)))
        assertFalse(SourceResolver.beatsYouTubeAac(StreamFormat(codec = "aac", kbps = 256)))
    }

    /** A download has to name the file before the first byte lands. */
    @Test
    fun `an unstated rendition is not worth keeping`() {
        assertFalse(SourceResolver.beatsYouTubeAac(StreamFormat()))
        assertFalse(SourceResolver.beatsYouTubeAac(StreamFormat(codec = "mp4")))
    }

    /** Read-ahead resolves the track *after* the one playing. */
    @Test
    fun `only the quick source is worth resolving ahead of playback`() {
        assertTrue(SourceKind.JIOSAAVN.worthPrefetching)
        assertFalse(SourceKind.MODULE.worthPrefetching)
        assertFalse(SourceKind.CUSTOM_MODULE.worthPrefetching)
    }

    /** YouTube is warmed ahead of time too, but through its own read-ahead. */
    @Test
    fun `youtube is not prefetched as a substitute for itself`() {
        assertFalse(SourceKind.YOUTUBE.worthPrefetching)
    }
}
