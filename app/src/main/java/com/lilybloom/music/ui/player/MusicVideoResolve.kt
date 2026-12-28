@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import com.metrolist.innertubex.extraction.StreamResolveException
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.innertube.newPipeVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * One in-flight fetch per key, joined by every later asker for the same
 * key instead of fetched again in series. The entry leaves when the fetch
 * settles, success or failure, so a later ask retries honestly; [clear]
 * drops the join table without cancelling fetches already running, and a
 * cleared fetch settling later never evicts its replacement.
 *
 */
internal class SingleFlight<K, V>(private val scope: CoroutineScope) {
    private val inFlight = HashMap<K, Deferred<V>>()

    fun join(key: K, fetch: suspend () -> V): Deferred<V> = synchronized(inFlight) {
        inFlight[key]?.let { return@synchronized it }
        val deferred = scope.async { fetch() }
        inFlight[key] = deferred
        deferred.invokeOnCompletion {
            synchronized(inFlight) {
                if (inFlight[key] === deferred) inFlight.remove(key)
            }
        }
        deferred
    }

    fun clear() = synchronized(inFlight) { inFlight.clear() }

    fun find(predicate: (K) -> Boolean): Deferred<V>? = synchronized(inFlight) {
        inFlight.entries.firstOrNull { predicate(it.key) }?.value
    }
}

private val videoResolverGate = Semaphore(2)

/**
 * [videoId]'s picture at [cap], fetched once however many askers arrive
 * while it is in flight: a prefetch started before the Video tap and the
 * load the tap triggers are the same fetch, not two in series. The answer
 * is cached under its exact height, so the load that joins late, or the
 * next play, reuses the HD stream the prefetch warmed. A fetch from
 * before a resolver-session turnover neither joins nor re-caches.
 */
internal fun MusicVideoEngine.resolveSingleFlight(
    videoId: String,
    cap: Int,
): Deferred<InnerTubeXResolver.VideoStream?> {
    reusableCachedStream(videoId, cap)?.let { stream ->
        return scope.async { stream }
    }
    resolveInFlight.find { (id, inFlightCap) ->
        id == videoId && reusableStreamCap(
            listOf(inFlightCap),
            cap,
            fullPlayer = cap >= BASE_VIDEO_HEIGHT,
        ) != null
    }?.let { return it }
    val epoch = resolveEpoch
    return resolveInFlight.join(videoId to cap) {
        videoResolverGate.withPermit {
            resolve(videoId, cap)
        }?.also { stream ->
            if (epoch == resolveEpoch) {
                val cacheCap = cacheCapForStream(stream.height, stream.heights, cap)
                streams[videoId to cacheCap] = stream to System.currentTimeMillis()
            }
        }
    }
}

/**
 * [videoId]'s picture, asked plainly and then — when that found nothing —
 * as age-restricted, which InnerTubeX needs told: see
 * [InnerTubeXResolver.extractVideo]. A video that needed it is asked that
 * way from the start next time.
 */
internal suspend fun MusicVideoEngine.resolve(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
    val refusedHere = refused[videoId].orEmpty()
    recordPreparation(
        VideoReadiness.RESOLVING_STREAM,
        "resolver-attempt-start",
        "path=innertubex cap=${cap}p",
        officialVideoId = videoId,
        cap = cap,
    )
    return try {
        val found = withVisionOsFallback(
            videoId, cap, refusedHere - StreamResolver.NEWPIPE_VIDEO_PROFILE,
        )
        if (found != null) {
            recordPreparation(
                VideoReadiness.STREAM_RESOLVED,
                "resolver-attempt-end",
                "path=innertubex result=found height=${found.height}",
                officialVideoId = videoId,
                cap = cap,
            )
            if (streamHeightFitsCap(found.height, found.heights, cap)) return found
            // A stream far below the cap while its rendition list
            // offers a fitting height is not the format asked for:
            // ask NewPipe before settling for the low stream.
            if (StreamResolver.NEWPIPE_VIDEO_PROFILE in refusedHere) return found
            TrackLog.w(
                TAG,
                "video: InnerTubeX height ${found.height}p below ${cap}p ask; asking NewPipe",
                about = videoId,
            )
            val fallback = try {
                StreamResolver.newPipeVideo(videoId, cap)
            } catch (c: CancellationException) {
                throw c
            } catch (n: Exception) {
                TrackLog.w(TAG, "video: NewPipe found none either: ${n.javaClass.simpleName}: ${n.message}", about = videoId)
                null
            }
            return when {
                fallback == null -> found
                streamHeightFitsCap(fallback.height, fallback.heights, cap) -> fallback
                fallback.height > found.height -> fallback
                else -> found
            }
        }
        if (StreamResolver.NEWPIPE_VIDEO_PROFILE in refusedHere) return null
        recordPreparation(
            VideoReadiness.RESOLVING_STREAM,
            "resolver-attempt-start",
            "path=newpipe cap=${cap}p",
            officialVideoId = videoId,
            cap = cap,
        )
        TrackLog.w(TAG, "video: InnerTubeX returned no picture; asking NewPipe", about = videoId)
        try {
            StreamResolver.newPipeVideo(videoId, cap)
        } catch (c: CancellationException) {
            throw c
        } catch (n: Exception) {
            TrackLog.w(TAG, "video: NewPipe found none either: ${n.javaClass.simpleName}: ${n.message}", about = videoId)
            null
        }
    } catch (e: StreamResolveException) {
        // Every client InnerTubeX may take a picture from was turned away.
        // NewPipe asks with clients of its own; a video with no picture at
        // all (NO_MUSIC_VIDEO), or one NewPipe's link was already refused
        // for, keeps InnerTubeX's answer.
        if (e.reason !in NEWPIPE_REASONS || StreamResolver.NEWPIPE_VIDEO_PROFILE in refusedHere) throw e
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

/**
 * InnerTubeX's usual ask for the picture, with the visionOS client
 * ([InnerTubeXResolver.VISIONOS_CLIENT]) as its fallback.
 *
 * A fallback that waits for the usual ask to give up starts late: when
 * every video client is refused, InnerTubeX tries them signed in, then
 * signed out, then embedded, and that took 16 seconds in a listener's log.
 * So visionOS starts once the usual ask is [VISIONOS_DELAY_MS] in without a
 * picture, or as soon as it fails, and the first picture either finds is
 * shown. An answer that the video has no picture (a catalogue track's still
 * cover) stands, and visionOS isn't asked again once its link was refused.
 */
internal suspend fun MusicVideoEngine.withVisionOsFallback(
    videoId: String,
    cap: Int,
    skip: Set<String>,
): InnerTubeXResolver.VideoStream? = coroutineScope {
    val usual = async { attempt { innerTubeXPicture(videoId, cap, skip) } }
    if (skip.any { it.startsWith(InnerTubeXResolver.VISIONOS_CLIENT) }) {
        return@coroutineScope usual.await().getOrThrow()
    }
    val early = withTimeoutOrNull(VISIONOS_DELAY_MS) { usual.await() }
    // A null result is not a picture: visionOS still gets its turn.
    if (early?.isSuccess == true && early.getOrNull() != null) {
        return@coroutineScope early.getOrThrow()
    }

    recordPreparation(
        VideoReadiness.RESOLVING_STREAM,
        "resolver-attempt-start",
        "path=visionos cap=${cap}p delayMs=$VISIONOS_DELAY_MS",
        officialVideoId = videoId,
        cap = cap,
    )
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
        if (result.isSuccess && result.getOrNull() != null) {
            vision.cancel()
            return@coroutineScope result.getOrThrow()
        }
    }
    // The usual ask failed, or visionOS answered first.
    val found = vision.await().getOrNull()
    if (found != null) {
        usual.cancel()
        TrackLog.d(TAG, "video: visionOS found the picture", about = videoId)
        return@coroutineScope found
    }
    // visionOS had nothing: the usual ask's answer is the one to act on.
    usual.await().getOrThrow()
}

/** [block]'s outcome, with cancellation still cancelling. */
private suspend inline fun <T> attempt(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (c: CancellationException) {
        throw c
    } catch (e: Exception) {
        Result.failure(e)
    }

internal suspend fun MusicVideoEngine.innerTubeXPicture(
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

/**
 * Warm the paired picture stream before the listener asks for Video, at
 * the height the full player will ask for (exact held height, else
 * locked 480p), never the mini surface's: a 144p warm-up is discarded by the
 * full player's load. Nobody awaits it here; a load arriving while it is
 * in flight joins the same fetch and takes its answer or its failure,
 * and a failure nobody joined is simply not cached, so the explicit
 * Video tap asks again and reports honestly.
 */
fun MusicVideoEngine.prefetch(videoId: String): kotlinx.coroutines.Job {
    if (currentPreparationAllowance() == MeteredPreparationAllowance.STOPPED) {
        return scope.launch { }
    }
    val cap = if (preparationForeground) {
        capFor(videoId, ignoreMiniSurface = true)
    } else {
        minOf(capFor(videoId, ignoreMiniSurface = true), BASE_VIDEO_HEIGHT)
    }
    recordPreparation(
        VideoReadiness.CANDIDATE_FOUND,
        "video-candidate-found",
        "cap=${cap}p",
        officialVideoId = videoId,
        cap = cap,
    )
    cachedStream(videoId, cap)?.let { stream ->
        if (stream.aspect >= MIN_VIDEO_ASPECT) prefetchWarmHead(stream, cap)
        return scope.launch { }
    }
    val flight = resolveSingleFlight(videoId, cap)
    return scope.launch {
        val stream = try {
            flight.await()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Unjoined failure is not cached; the explicit tap retries.
            TrackLog.d(TAG, "video prefetch failed: ${failure.message}", about = videoId)
            null
        }
        if (stream != null && stream.aspect >= MIN_VIDEO_ASPECT) {
            prefetchWarmHead(stream, cap)
        }
    }
}
