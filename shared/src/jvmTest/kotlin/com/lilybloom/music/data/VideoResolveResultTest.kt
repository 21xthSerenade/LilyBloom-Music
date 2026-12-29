package com.lilybloom.music.data

import com.lilybloom.music.data.model.Song
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VideoResolveResultTest {

    private val audio = Song(
        videoId = "audioWhatLove",
        title = "What is Love?",
        artist = "TWICE",
        thumbnailUrl = null,
        durationText = "3:29",
    )

    private val video = Song(
        videoId = "i0p1bmr0EmE",
        title = "What is Love?",
        artist = "TWICE",
        thumbnailUrl = "https://i.ytimg.com/vi/i0p1bmr0EmE/hqdefault.jpg",
        durationText = "3:44",
        isVideo = true,
        isOfficialMusicVideo = true,
        viewCount = 966_000_000,
    )

    @Test
    fun partialSearchFailureKeepsCandidateAndFailure() = runBlocking {
        var calls = 0
        var rememberedSelection = false
        var rememberedNotFound = false

        val result = resolveVideoLookup(
            song = audio,
            officialLookup = { OfficialVersion.NotPaired },
            searchVideos = {
                calls++
                if (calls == 1) {
                    Result.success(listOf(video))
                } else {
                    Result.failure(IOException("timeout"))
                }
            },
            rememberSelection = { rememberedSelection = true },
            rememberNotFound = { rememberedNotFound = true },
        )

        assertEquals(
            VideoResolveResult.PartialFound(video, VersionLookupMiss.TRANSIENT),
            result,
        )
        assertEquals(video, result.songOrNull)
        assertTrue(calls > 1)
        assertEquals(false, rememberedSelection)
        assertEquals(false, rememberedNotFound)
    }

    @Test
    fun completeSearchWithoutCandidateIsNotFound() = runBlocking {
        var rememberedMiss: VersionLookupMiss? = null

        val result = resolveVideoLookup(
            song = audio,
            officialLookup = { OfficialVersion.NotPaired },
            searchVideos = { Result.success(emptyList()) },
            rememberSelection = {},
            rememberNotFound = { rememberedMiss = it },
        )

        assertEquals(VideoResolveResult.NotFound, result)
        assertNull(result.songOrNull)
        assertEquals(VersionLookupMiss.NOT_FOUND, rememberedMiss)
    }

    @Test
    fun networkFailureWithoutCandidateIsFailedNotNotFound() = runBlocking {
        var rememberedNotFound = false

        val result = resolveVideoLookup(
            song = audio,
            officialLookup = { OfficialVersion.NotPaired },
            searchVideos = { Result.failure(IOException("network unavailable")) },
            rememberSelection = {},
            rememberNotFound = { rememberedNotFound = true },
        )

        assertEquals(
            VideoResolveResult.Failed(VersionLookupMiss.TRANSIENT),
            result,
        )
        assertNull(result.songOrNull)
        assertEquals(false, rememberedNotFound)
    }

    @Test
    fun unavailableOfficialPairingMakesSearchPickPartial() = runBlocking {
        val result = resolveVideoLookup(
            song = audio,
            officialLookup = {
                OfficialVersion.Unavailable(VersionLookupMiss.AUTH_UNAVAILABLE)
            },
            searchVideos = { Result.success(listOf(video)) },
            rememberSelection = {},
            rememberNotFound = {},
        )

        assertEquals(
            VideoResolveResult.PartialFound(
                video,
                VersionLookupMiss.AUTH_UNAVAILABLE,
            ),
            result,
        )
    }

    @Test
    fun cancellationIsNotConvertedToFailure() {
        assertFailsWith<CancellationException> {
            runBlocking {
                resolveVideoLookup(
                    song = audio,
                    officialLookup = { OfficialVersion.NotPaired },
                    searchVideos = { Result.failure(CancellationException("cancelled")) },
                    rememberSelection = {},
                    rememberNotFound = {},
                )
            }
        }
    }
}
