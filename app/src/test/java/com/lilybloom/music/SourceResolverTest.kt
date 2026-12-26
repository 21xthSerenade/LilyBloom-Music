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

/** Racing sources against each other for the best stream. */
class SourceResolverTest : SourcesTestBase() {

    private companion object {
        /** What the raced fakes below all claim to hold, so the matcher accepts them. */
        const val RACE_TITLE = "Paniyon Sa"
        const val RACE_ARTIST = "Atif Aslam"
    }

    /** A source that answers after [answerAfterMs] with a stream of [format]. */
    private class FakeSource(
        override val displayName: String,
        private val answerAfterMs: Long,
        private val format: StreamFormat?,
        override val kind: SourceKind = SourceKind.JIOSAAVN,
        private val candidates: List<Song>? = null,
    ) : MusicSource {
        override val configId = displayName
        var asked = false
            private set
        var cancelled = false
            private set

        override suspend fun health() = SourceHealth.Ok()

        override suspend fun search(
            query: String,
            limit: Int,
            waitForAll: Boolean,
            request: StreamRequest?,
            target: TrackMatcher.Target?,
        ): List<Song> {
            asked = true
            try {
                delay(answerAfterMs)
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            }
            if (format == null) return emptyList()
            return candidates ?: listOf(
                Song(
                    videoId = "$displayName-1",
                    title = RACE_TITLE,
                    artist = RACE_ARTIST,
                    thumbnailUrl = null,
                    durationText = "2:00",
                ),
            )
        }

        override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? =
            format?.let { SourceStream(url = "https://$displayName/$trackId", format = it) }
    }

    private fun raceTarget() = TrackMatcher.Target(RACE_TITLE, RACE_ARTIST, durationSec = 120)

    /** A source holding several rows, each streaming its own format. */
    private class RowSource(
        private val rows: List<Pair<Song, StreamFormat>>,
    ) : MusicSource {
        override val displayName = "Soundlink"
        override val configId = displayName
        override val kind = SourceKind.ADDON

        override suspend fun health() = SourceHealth.Ok()

        override suspend fun search(
            query: String,
            limit: Int,
            waitForAll: Boolean,
            request: StreamRequest?,
            target: TrackMatcher.Target?,
        ): List<Song> = rows.map { it.first }

        override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? =
            rows.firstOrNull { it.first.videoId == trackId }
                ?.let { (_, format) -> SourceStream(url = "https://soundlink/$trackId", format = format) }
    }

    /** The reported case, 'Take on Me' starting on YouTube's 3:45 and looking for a better. */
    private fun takeOnMeRows() = RowSource(
        listOf(
            song("Take on Me", "a-ha", "3:45").copy(videoId = "album-cut", sourceQuality = "LOSSLESS") to
                StreamFormat("flac", sampleRateHz = 44_100, bitDepth = 16),
            song("Take on Me", "a-ha", "3:48").copy(videoId = "remaster", sourceQuality = "LOSSLESS") to
                StreamFormat("flac", sampleRateHz = 192_000, bitDepth = 24),
        ),
    )

    private val takeOnMe = TrackMatcher.Target("Take on Me", "a-ha", durationSec = 225)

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
    @Test
    fun `takes the quick answer rather than waiting for a slow better one`() = runBlocking {
        val slow = FakeSource("Ricky's Addon", answerAfterMs = 2_000, format = StreamFormat("flac"))
        val quick = FakeSource("JioSaavn", answerAfterMs = 5, format = StreamFormat("mp4", kbps = 320))
        val elapsed = measureTimeMillis {
            val (source, stream) = SourceResolver.bestAcross(
                listOf(slow, quick), raceTarget(), StreamRequest.Lossless,
            )!!
            assertEquals("JioSaavn", source.displayName)
            assertEquals(320, stream.format.kbps)
        }
        assertTrue("took ${elapsed}ms, so it waited for the slow source", elapsed < 1_000)
        assertTrue(slow.asked)
    }

    /** A slow source is cancelled once an answer is in hand rather than left running. */
    @Test
    fun `abandons the sources still running once it has an answer`() = runBlocking {
        val slow = FakeSource("Ricky's Addon", answerAfterMs = 2_000, format = StreamFormat("flac"))
        val quick = FakeSource("JioSaavn", answerAfterMs = 5, format = StreamFormat("mp4", kbps = 320))
        SourceResolver.bestAcross(listOf(slow, quick), raceTarget(), StreamRequest.Lossless)
        assertTrue("the slow source was left running", slow.cancelled)
    }

    /** Answers that arrive together are still ranked. */
    @Test
    fun `prefers the better of two answers that arrive together`() = runBlocking {
        val worse = FakeSource("Ricky's Addon", answerAfterMs = 5, format = StreamFormat("mp3", kbps = 128))
        val better = FakeSource("JioSaavn", answerAfterMs = 5, format = StreamFormat("mp4", kbps = 320))
        val (source, stream) = SourceResolver.bestAcross(
            listOf(worse, better), raceTarget(), StreamRequest.Lossless,
        )!!
        assertEquals("JioSaavn", source.displayName)
        assertEquals(320, stream.format.kbps)
    }

    /** A source that simply doesn't have the track must not end the race. */
    @Test
    fun `keeps waiting when the first source to answer has nothing`() = runBlocking {
        val empty = FakeSource("Ricky's Addon", answerAfterMs = 5, format = null)
        val holder = FakeSource("JioSaavn", answerAfterMs = 200, format = StreamFormat("mp4", kbps = 320))
        val (source, _) = SourceResolver.bestAcross(
            listOf(empty, holder), raceTarget(), StreamRequest.Lossless,
        )!!
        assertEquals("JioSaavn", source.displayName)
    }

    /** Nobody has it: the race ends when the last source has said so. */
    @Test
    fun `has nothing when no source holds the track`() = runBlocking {
        val a = FakeSource("Ricky's Addon", answerAfterMs = 5, format = null)
        val b = FakeSource("JioSaavn", answerAfterMs = 10, format = null)
        assertNull(SourceResolver.bestAcross(listOf(a, b), raceTarget(), StreamRequest.Lossless))
    }

    /** A music video can carry minutes of visuals the catalogue track does not. */
    @Test
    fun `addon audio lookup accepts a video's longer runtime`() = runBlocking {
        val target = TrackMatcher.Target(
            title = "Echolalia",
            artist = "Yves Tumor",
            durationSec = 420,
            isVideo = true,
        )
        val audio = song("Echolalia", "Yves Tumor", "4:00").copy(videoId = "addon-track")
        val source = FakeSource(
            displayName = "Ricky's Addon",
            answerAfterMs = 0,
            format = StreamFormat("flac"),
            kind = SourceKind.ADDON,
            candidates = listOf(audio),
        )

        assertEquals(audio, SourceResolver.audioTrackAcross(listOf(source), target))
    }

    /** An addon answering with nothing must not end the lookup. */
    @Test
    fun `addon audio lookup keeps waiting when the first addon has nothing`() = runBlocking {
        val empty = FakeSource(
            displayName = "Empty",
            answerAfterMs = 0,
            format = null,
            kind = SourceKind.ADDON,
        )
        val audio = song(RACE_TITLE, RACE_ARTIST, "2:00").copy(videoId = "holder")
        val holder = FakeSource(
            displayName = "Holder",
            answerAfterMs = 25,
            format = StreamFormat("flac"),
            kind = SourceKind.ADDON,
            candidates = listOf(audio),
        )

        assertEquals(audio, SourceResolver.audioTrackAcross(listOf(empty, holder), raceTarget()))
    }

    @Test
    fun `addon audio lookup has nothing when no addon holds the recording`() = runBlocking {
        val a = FakeSource("Addon A", 0, null, kind = SourceKind.ADDON)
        val b = FakeSource("Addon B", 25, null, kind = SourceKind.ADDON)

        assertNull(SourceResolver.audioTrackAcross(listOf(a, b), raceTarget()))
    }

    /** A source's video row is not the audio replacement this path is looking for. */
    @Test
    fun `addon audio lookup ignores video rows`() = runBlocking {
        val video = song(RACE_TITLE, RACE_ARTIST, "2:00")
            .copy(videoId = "addon-video", isVideo = true)
        val source = FakeSource(
            displayName = "Ricky's Addon",
            answerAfterMs = 0,
            format = StreamFormat("flac"),
            kind = SourceKind.ADDON,
            candidates = listOf(video),
        )

        assertNull(SourceResolver.audioTrackAcross(listOf(source), raceTarget()))
    }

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

    /** A tie goes to the source ranked first, however late it answers. */
    @Test
    fun `a tie goes to the higher-ranked source rather than the quicker one`() = runBlocking {
        val addon = FakeSource("Ricky's Addon", answerAfterMs = 150, format = StreamFormat("aac", kbps = 320))
        val jioSaavn = FakeSource("JioSaavn", answerAfterMs = 5, format = StreamFormat("mp4", kbps = 320))
        val (source, _) = SourceResolver.bestAcross(
            listOf(addon, jioSaavn),
            raceTarget(),
            StreamRequest.Best,
            waitForAll = true,
        )!!
        assertEquals("Ricky's Addon", source.displayName)
    }

    /** Running out of time decides on what has answered rather than losing it. */
    @Test
    fun `a race that runs out of time keeps the answers already in hand`() = runBlocking {
        val slow = FakeSource("Ricky's Addon", answerAfterMs = 5_000, format = StreamFormat("flac"))
        val quick = FakeSource("JioSaavn", answerAfterMs = 5, format = StreamFormat("mp4", kbps = 320))
        val elapsed = measureTimeMillis {
            val (source, _) = SourceResolver.bestAcross(
                listOf(slow, quick),
                raceTarget(),
                StreamRequest.Lossless,
                waitForAll = true,
                timeoutMs = 300,
            )!!
            assertEquals("JioSaavn", source.displayName)
        }
        assertTrue("took ${elapsed}ms, so it waited out the slow source", elapsed < 2_000)
        assertTrue("the slow source was left running", slow.cancelled)
    }

    /** A candidate the caller can't keep never wins, so it can't push out one it can. */
    @Test
    fun `a refined-away candidate leaves the race to the next one`() = runBlocking {
        val unkeepable = FakeSource("Ricky's Addon", answerAfterMs = 5, format = StreamFormat("flac"))
        val keepable = FakeSource("JioSaavn", answerAfterMs = 50, format = StreamFormat("mp4", kbps = 320))
        val (source, _) = SourceResolver.bestAcross(
            listOf(unkeepable, keepable),
            raceTarget(),
            StreamRequest.Lossless,
            waitForAll = true,
            refine = { candidate, stream -> stream.takeIf { candidate !== unkeepable } },
        )!!
        assertEquals("JioSaavn", source.displayName)
    }
}
