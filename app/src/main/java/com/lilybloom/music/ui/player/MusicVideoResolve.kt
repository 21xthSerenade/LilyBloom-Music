@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import com.metrolist.innertubex.extraction.StreamResolveException
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.innertube.newPipeVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/** Picture resolve: usual InnerTubeX, visionOS hedge, then NewPipe. */
internal suspend fun MusicVideoEngine.resolve(
    videoId: String,
    cap: Int,
): InnerTubeXResolver.VideoStream? {
    val refusedHere = refused[videoId].orEmpty().toSet()
    return try {
        withVisionOsFallback(videoId, cap, refusedHere - StreamResolver.NEWPIPE_VIDEO_PROFILE)
    } catch (e: StreamResolveException) {
        if (e.reason !in NEWPIPE_REASONS ||
            StreamResolver.NEWPIPE_VIDEO_PROFILE in refusedHere
        ) throw e
        TrackLog.w(TAG, "video: InnerTubeX found no picture (${e.reason}); asking NewPipe", about = videoId)
        val fallback = try {
            StreamResolver.newPipeVideo(videoId, cap)
        } catch (c: CancellationException) {
            throw c
        } catch (n: Exception) {
            TrackLog.w(TAG, "video: NewPipe found none either: ${n.javaClass.simpleName}: ${n.message}", about = videoId)
            null
        }
        fallback ?: throw e
    }
}

private suspend fun MusicVideoEngine.withVisionOsFallback(
    videoId: String,
    cap: Int,
    skip: Set<String>,
): InnerTubeXResolver.VideoStream? = coroutineScope {
    val usual = async { attempt { innerTubeXPicture(videoId, cap, skip) } }
    if (skip.any { it.startsWith(InnerTubeXResolver.VISIONOS_CLIENT) }) {
        return@coroutineScope usual.await().getOrThrow()
    }
    val early = withTimeoutOrNull(VISIONOS_DELAY_MS) { usual.await() }
    if (early?.isSuccess == true) return@coroutineScope early.getOrThrow()
    TrackLog.d(
        TAG,
        if (early == null) "video: nothing after ${VISIONOS_DELAY_MS}ms; asking visionOS alongside"
        else "video: usual clients failed; asking visionOS",
        about = videoId,
    )
    val vision = async {
        attempt {
            withContext(Dispatchers.IO) {
                InnerTubeXResolver.extractVideo(
                    videoId, cap, skip, client = InnerTubeXResolver.VISIONOS_CLIENT,
                )
            }
        }
    }
    val usualFirst = early == null && select {
        usual.onAwait { true }
        vision.onAwait { false }
    }
    if (usualFirst) {
        val result = usual.await()
        if (result.isSuccess) {
            vision.cancel()
            return@coroutineScope result.getOrThrow()
        }
    }
    val found = vision.await().getOrNull()
    if (found != null) {
        usual.cancel()
        TrackLog.d(TAG, "video: visionOS found the picture", about = videoId)
        return@coroutineScope found
    }
    usual.await().getOrThrow()
}

private suspend inline fun <T> attempt(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        Result.failure(e)
    }

private suspend fun MusicVideoEngine.innerTubeXPicture(
    videoId: String,
    cap: Int,
    skip: Set<String>,
): InnerTubeXResolver.VideoStream? {
    if (videoId !in ageGated) {
        val plain = try {
            withContext(Dispatchers.IO) { InnerTubeXResolver.extractVideo(videoId, cap, skip) }
        } catch (e: StreamResolveException) {
            if (e.reason !in ESCALATED_REASONS) throw e
            null
        }
        if (plain != null) return plain
        TrackLog.d(TAG, "video: nothing asked plainly; asking as age-restricted", about = videoId)
    }
    return withContext(Dispatchers.IO) {
        InnerTubeXResolver.extractVideo(videoId, cap, skip, ageRestricted = true)
    }?.also { ageGated += videoId }
}

