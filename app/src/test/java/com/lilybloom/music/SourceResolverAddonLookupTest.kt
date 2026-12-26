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

/** Addon audio lookup, split out of SourceResolverTest. */
class SourceResolverAddonLookupTest : SourceResolverTestBase() {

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

}
