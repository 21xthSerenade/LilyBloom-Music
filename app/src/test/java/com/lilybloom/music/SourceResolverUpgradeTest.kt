package com.lilybloom.music

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.sources.MusicSource
import com.lilybloom.music.data.sources.SourceHealth
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.StreamRequest
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

/** Upgrading to a better copy, split out of SourceResolverTest. */
class SourceResolverUpgradeTest : SourceResolverTestBase() {

    /** Three seconds out, inside a tolerance of five: the remaster is eligible, and it wins. */
    @Test
    fun `upgrade takes the hi-res copy inside the listener's length tolerance`() = runBlocking {
        val (_, stream) = SourceResolver.bestAcross(
            listOf(takeOnMeRows()),
            takeOnMe,
            StreamRequest.Lossless,
            waitForAll = true,
            strictLength = true,
            requireSharedArtist = true,
            driftSec = 5,
        )!!
        assertEquals(24, stream.format.bitDepth)
        assertEquals(192_000, stream.format.sampleRateHz)
    }

    /** The old fixed bar of two seconds, which is what left it on 16-bit. */

    @Test
    fun `upgrade under a two second bar never sees the remaster`() = runBlocking {
        val (_, stream) = SourceResolver.bestAcross(
            listOf(takeOnMeRows()),
            takeOnMe,
            StreamRequest.Lossless,
            waitForAll = true,
            strictLength = true,
            requireSharedArtist = true,
            driftSec = 2,
        )!!
        assertEquals(16, stream.format.bitDepth)
    }

    /** Depth, then rate, between two lossless copies — bitrate says nothing there. */

    @Test
    fun `ranks hi-res lossless above CD quality`() {
        val hiRes = StreamFormat("flac", sampleRateHz = 192_000, bitDepth = 24)
        val cd = StreamFormat("flac", sampleRateHz = 44_100, bitDepth = 16)
        assertTrue(SourceResolver.isBetter(hiRes, cd))
        assertFalse(SourceResolver.isBetter(cd, hiRes))
        assertTrue(
            SourceResolver.isBetter(
                StreamFormat("flac", sampleRateHz = 192_000, bitDepth = 24),
                StreamFormat("flac", sampleRateHz = 96_000, bitDepth = 24),
            ),
        )
    }

    /** A row that says it is hi-res is opened ahead of one that only says lossless. */

    @Test
    fun `prefers the hi-res row among lossless ones`() {
        val target = TrackMatcher.Target("Take on Me", "a-ha", durationSec = 225)
        val cd = song("Take on Me", "a-ha", "3:45").copy(sourceQuality = "LOSSLESS")
        val hiRes = song("Take on Me", "a-ha", "3:45").copy(sourceQuality = "LOSSLESS", sourceHiRes = true)
        assertEquals(listOf(hiRes, cd), SourceResolver.preferred(listOf(cd, hiRes), target, wantsLossless = true))
    }

    @Test
    fun `JioSaavn substitution refuses conflicting albums without a target album`() = runBlocking {
        val source = FakeSource(
            displayName = "JioSaavn",
            answerAfterMs = 0,
            format = StreamFormat("mp4", kbps = 320),
            candidates = listOf(
                song("Brown Rang", "Yo Yo Honey Singh", "2:59")
                    .copy(videoId = "international-villager", albumName = "International Villager"),
                song("Brown Rang", "Yo Yo Honey Singh", "2:54")
                    .copy(videoId = "chaar-ikke", albumName = "Chaar Ikke"),
            ),
        )
        val target = TrackMatcher.Target("Brown Rang", "Yo Yo Honey Singh", durationSec = 175)

        assertNull(SourceResolver.bestAcross(listOf(source), target, StreamRequest.Best))
    }

    /** The '9:45' case itself, as a race rather than a queue. */

    /** The background upgrade is deliberately patient. */
    @Test
    fun `patient upgrade chooses the better later answer`() = runBlocking {
        val playing = StreamFormat(codec = "opus", kbps = 141)
        val slowLossless = FakeSource("Ricky's Addon", answerAfterMs = 200, format = StreamFormat("flac"))
        val quickLossy = FakeSource("JioSaavn", answerAfterMs = 5, format = StreamFormat("mp4", kbps = 320))
        val (source, stream) = SourceResolver.bestAcross(
            listOf(slowLossless, quickLossy),
            raceTarget(),
            StreamRequest.Lossless,
            waitForAll = true,
            strictLength = true,
        ) { _, candidate -> SourceResolver.worthSwapping(candidate.format, playing) }!!
        assertEquals("Ricky's Addon", source.displayName)
        assertEquals("flac", stream.format.codec)
        assertFalse("the patient lookup cancelled the later source", slowLossless.cancelled)
    }

    @Test
    fun `upgrade refuses same title and runtime from a different artist`() = runBlocking {
        val wrongMexico = FakeSource(
            displayName = "Ricky's Addon",
            answerAfterMs = 0,
            format = StreamFormat("flac"),
            candidates = listOf(song("Mexico", "CAKE", "3:26")),
        )
        val target = TrackMatcher.Target("Mexico", "Karan Aujla", durationSec = 207)

        assertNull(
            SourceResolver.bestAcross(
                listOf(wrongMexico),
                target,
                StreamRequest.Lossless,
                waitForAll = true,
                strictLength = true,
                requireSharedArtist = true,
            ),
        )
    }

    /** A refused answer is not an answer. */

    @Test
    fun `keeps waiting when the quick answer is refused`() = runBlocking {
        val playing = StreamFormat(codec = "opus", kbps = 141)
        val quickRefused = FakeSource("Ricky's Addon", answerAfterMs = 5, format = StreamFormat("mp3", kbps = 128))
        val slowTaken = FakeSource("JioSaavn", answerAfterMs = 200, format = StreamFormat("mp4", kbps = 320))
        val (source, _) = SourceResolver.bestAcross(
            listOf(quickRefused, slowTaken),
            raceTarget(),
            StreamRequest.Lossless,
        ) { _, candidate -> SourceResolver.worthSwapping(candidate.format, playing) }!!
        assertEquals("JioSaavn", source.displayName)
    }

}
