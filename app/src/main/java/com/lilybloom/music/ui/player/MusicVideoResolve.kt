@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import com.metrolist.innertubex.extraction.StreamResolveException
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.innertube.newPipeVideo
import com.lilybloom.music.data.innertube.probeVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/** Picture resolve races usual, visionOS, and NewPipe inside one budget. */
internal suspend fun MusicVideoEngine.resolve(
    videoId: String,
    cap: Int,
): InnerTubeXResolver.VideoStream? {
    val refusedHere = refused[videoId].orEmpty().toSet()
    val timeoutMs = VideoLifecyclePolicy.attemptTimeoutMs(
        playDeadlineMs,
        System.currentTimeMillis(),
        VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS,
    )
    if (timeoutMs <= 0L) return null
    return withTimeoutOrNull(timeoutMs) {
        racePicture(videoId, cap, refusedHere)
    }
}

private suspend fun MusicVideoEngine.racePicture(
    videoId: String,
    cap: Int,
    refusedHere: Set<String>,
): InnerTubeXResolver.VideoStream? = coroutineScope {
    val skip = refusedHere - StreamResolver.NEWPIPE_VIDEO_PROFILE
    val pending = LinkedHashMap<String, Deferred<Result<InnerTubeXResolver.VideoStream?>>>()
    pending["usual"] = async {
        attempt { checked(innerTubeXPicture(videoId, cap, skip), cap) }
    }
    if (skip.none { it.startsWith(InnerTubeXResolver.VISIONOS_CLIENT) }) {
        pending["visionOS"] = async {
            delay(VISIONOS_DELAY_MS)
            attempt {
                checked(
                    withContext(Dispatchers.IO) {
                        InnerTubeXResolver.extractVideo(
                            videoId, cap, skip, client = InnerTubeXResolver.VISIONOS_CLIENT,
                        )
                    },
                    cap,
                )
            }
        }
    }
    if (StreamResolver.NEWPIPE_VIDEO_PROFILE !in refusedHere) {
        pending["NewPipe"] = async {
            delay(NEWPIPE_DELAY_MS)
            attempt { checked(StreamResolver.newPipeVideo(videoId, cap), cap) }
        }
    }
    var failure: Throwable? = null
    while (pending.isNotEmpty()) {
        val (name, result) = select {
            pending.forEach { (key, deferred) ->
                deferred.onAwait { key to it }
            }
        }
        pending.remove(name)
        val stream = result.getOrNull()
        if (stream != null) {
            pending.values.forEach { it.cancel() }
            TrackLog.d(
                TAG,
                "video: $name found ${stream.height}p ${stream.codec} via ${stream.profileId}",
                about = videoId,
            )
            return@coroutineScope stream
        }
        result.exceptionOrNull()?.let { failure = it }
        TrackLog.d(TAG, "video: $name found no picture", about = videoId)
    }
    failure?.let { throw it }
    null
}

private suspend fun checked(
    stream: InnerTubeXResolver.VideoStream?,
    cap: Int,
): InnerTubeXResolver.VideoStream? {
    if (stream == null) return null
    check(VideoLifecyclePolicy.streamFitsCap(stream.height, cap)) {
        "stream ${stream.height}p exceeds ${cap}p cap"
    }
    check(!stream.codec.startsWith("av01", ignoreCase = true)) {
        "AV1 picture is not the instant HD path"
    }
    check(withContext(Dispatchers.IO) { StreamResolver.probeVideo(stream) }) {
        "picture stream refused probe via ${stream.profileId}"
    }
    return stream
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
