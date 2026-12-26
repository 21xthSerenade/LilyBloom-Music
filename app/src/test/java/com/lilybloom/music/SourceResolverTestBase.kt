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

/** Shared fake sources for the resolver tests split out of SourceResolverTest. */
abstract class SourceResolverTestBase : SourcesTestBase() {

    /** What the raced fakes below all claim to hold, so the matcher accepts them. */
    internal val RACE_TITLE = "Paniyon Sa"
    internal val RACE_ARTIST = "Atif Aslam"

    /** A source that answers after [answerAfterMs] with a stream of [format]. */

    internal class FakeSource(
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

    internal fun raceTarget() = TrackMatcher.Target(RACE_TITLE, RACE_ARTIST, durationSec = 120)

    /** A source holding several rows, each streaming its own format. */

    internal class RowSource(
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

    internal fun takeOnMeRows() = RowSource(
        listOf(
            song("Take on Me", "a-ha", "3:45").copy(videoId = "album-cut", sourceQuality = "LOSSLESS") to
                StreamFormat("flac", sampleRateHz = 44_100, bitDepth = 16),
            song("Take on Me", "a-ha", "3:48").copy(videoId = "remaster", sourceQuality = "LOSSLESS") to
                StreamFormat("flac", sampleRateHz = 192_000, bitDepth = 24),
        ),
    )

    internal val takeOnMe = TrackMatcher.Target("Take on Me", "a-ha", durationSec = 225)

}
