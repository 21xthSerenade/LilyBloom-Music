@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import androidx.media3.common.MediaItem
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.metrolist.innertubex.extraction.StreamResolveException
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.toSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun MusicVideoEngine.load(videoId: String) {
    oneTimeSongChanged(videoId)
    unload()
    val generation = loadGeneration
    if (videoId in _unavailable.value) _unavailable.value = _unavailable.value - videoId
    loadedId = videoId
    val cap = capFor(videoId)
    loadedCap = cap
    controller?.currentMediaItem?.toSong()?.let { current ->
        AudioCache.noteVideo(
            current.copy(videoId = videoId, isVideo = true, isOfficialMusicVideo = true),
        )
    }
    triedFormats += "cap=${cap}p"
    recordPreparation(
        VideoReadiness.RESOLVING_STREAM,
        "stream-resolve-start",
        "cap=${cap}p cached=${cachedStream(videoId, cap) != null}",
        officialVideoId = videoId,
        cap = cap,
    )
    diag(videoId, "resolving", "asking InnerTubeX for a video stream")
    loadJob = scope.launch {
        val stream = try {
            reusableCachedStream(videoId, cap)
                ?: resolveSingleFlight(videoId, cap).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamResolveException) {
            if (generation != loadGeneration) return@launch
            TrackLog.w(TAG, "video: no picture (${e.reason}): ${e.message}", about = videoId)
            val attempts = e.diagnostics?.attempts.orEmpty()
            attempts.forEach { a ->
                TrackLog.w(TAG, "video: ${a.profileId} (${a.clientName}): ${a.outcome}", about = videoId)
            }
            recordPreparation(
                VideoReadiness.FAILED,
                "stream-resolve-failed",
                "${e.reason}",
                officialVideoId = videoId,
                cap = cap,
            )
            diag(
                videoId, "resolve-failed",
                "${e.reason}: ${e.message}" +
                    if (attempts.isEmpty()) "\nno client attempts recorded"
                    else attempts.joinToString("") { "\n${it.profileId} (${it.clientName}): ${it.outcome}" },
            )
            loadedId = null
            if (e.reason != StreamResolveException.Reason.NETWORK) {
                rememberNoPicture(videoId)
            } else if (networkRetried.add(videoId)) {
                TrackLog.w(TAG, "video: resolve hit the network; retrying once", about = videoId)
                delay(1_500L)
                if (generation == loadGeneration && loadedId == null &&
                    surfaces.isNotEmpty() && rawWanted()?.videoId == videoId
                ) {
                    load(videoId)
                }
            } else {
                _unavailable.value = _unavailable.value + videoId
            }
            return@launch
        } catch (e: Exception) {
            if (generation != loadGeneration) return@launch
            TrackLog.w(TAG, "video: couldn't resolve the picture: ${e.message}", about = videoId)
            recordPreparation(
                VideoReadiness.FAILED,
                "stream-resolve-failed",
                e.javaClass.simpleName,
                officialVideoId = videoId,
                cap = cap,
            )
            diag(videoId, "resolve-error", "${e.javaClass.simpleName}: ${e.message}")
            loadedId = null
            _unavailable.value = _unavailable.value + videoId
            return@launch
        }
        if (generation != loadGeneration) return@launch
        if (stream == null || stream.aspect < MIN_VIDEO_ASPECT) {
            recordPreparation(
                VideoReadiness.FAILED,
                "stream-resolved-unusable",
                "stream=${stream != null} aspect=${stream?.aspect} height=${stream?.height}",
                officialVideoId = videoId,
                cap = cap,
            )
            diag(videoId, "no-format", "stream=${stream != null} aspect=${stream?.aspect} height=${stream?.height}")
            rememberNoPicture(videoId)
            loadedId = null
            return@launch
        }
        val exo = player ?: return@launch
        recordPreparation(
            VideoReadiness.STREAM_RESOLVED,
            "stream-resolved",
            "height=${stream.height} mime=${stream.mimeType} profile=${stream.profileId}",
            officialVideoId = videoId,
            cap = cap,
        )
        loadedStream = stream
        val upstream = OkHttpDataSource.Factory(Http.client)
            .setDefaultRequestProperties(stream.headers)
        val progressive = isProgressiveVideoStream(stream)
        val oneTimeDecision = if (progressive) beginOneTime(stream, cap) else null
        val mediaItem = MediaItem.Builder().setUri(stream.url)
            .apply {
                if (stream.mimeType.isNotBlank()) setMimeType(stream.mimeType)
                oneTimeDecision?.let { setCustomCacheKey(it.entry.key) }
            }
            .build()
        val source: MediaSource = when {
            stream.mimeType.contains("mpegurl", ignoreCase = true) ||
                stream.url.contains(".m3u8") ->
                HlsMediaSource.Factory(upstream).createMediaSource(mediaItem)
            stream.mimeType.contains("dash", ignoreCase = true) ||
                stream.url.contains(".mpd") ->
                DashMediaSource.Factory(upstream).createMediaSource(mediaItem)
            else -> ProgressiveMediaSource.Factory(
                oneTimeDataSourceFactory(upstream),
            ).createMediaSource(mediaItem)
        }
        if (stream.aspect > 0f) _aspect.value = stream.aspect
        _quality.value = _quality.value.copy(heights = stream.heights, activeHeight = stream.height)
        loadedProfile = stream.profileId
        loadedMime = stream.mimeType
        loadedHeight = stream.height
        decoderName = null
        val start = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
        triedFormats += "${stream.height}p ${stream.mimeType} profile=${stream.profileId}"
        diag(
            videoId, "decoding",
            "stream ${stream.height}p ${stream.mimeType} profile=${stream.profileId} " +
                "aspect=${stream.aspect} heights=${stream.heights} start=${start}ms",
        )
        recordPreparation(
            VideoReadiness.PREPARING_MEDIA,
            "media-source-created",
            "progressive=$progressive startMs=$start",
            officialVideoId = videoId,
            cap = cap,
        )
        sourceGeneration = generation
        exo.setMediaSource(source, start + seekLeadMs)
        exo.playWhenReady = controller?.isPlaying == true
        recordPreparation(
            VideoReadiness.PREPARING_MEDIA,
            "prepare-start",
            "startMs=$start surface=${top() != null}",
            officialVideoId = videoId,
            cap = cap,
        )
        exo.prepare()
        // Confirm the frame from the load itself, not only from a surface
        // claim: the surface may already be claimed, and a decoder that
        // never re-fires onRenderedFirstFrame would otherwise sit under
        // the watchdog until it tears a working picture down.
        top()?.let { markFrameWhenReady(it, exo) }
        startWatchdog(videoId, generation)
        lastSeekAt = System.currentTimeMillis()
        seekStartedAt = lastSeekAt
        startSync()
    }
}

/**
 * First-frame watchdog. A picture whose buffer is still progressing keeps
 * its valid stream and earns another wait; only a stalled buffer steps
 * down, to a cached cap when one is held instead of resolving again.
 */
internal fun MusicVideoEngine.startWatchdog(videoId: String, generation: Int) {
    watchdogJob?.cancel()
    watchdogJob = scope.launch {
        var previousBuffered = player?.bufferedPosition ?: 0L
        var extensions = 0
        while (true) {
            delay(FIRST_FRAME_TIMEOUT_MS)
            if (generation != loadGeneration || loadedId != videoId ||
                _shownVideoId.value == videoId
            ) {
                return@launch
            }
            if (surfaces.isEmpty()) return@launch
            val buffered = player?.bufferedPosition ?: 0L
            val progressing = buffered > previousBuffered + WATCHDOG_PROGRESS_MS
            val retries = watchdogRetried[videoId] ?: 0
            val nextCap = LADDER.firstOrNull { it < loadedCap }
            val action = watchdogAction(
                bufferingProgressing = progressing,
                extensionsUsed = extensions,
                retries = retries,
                hasNextCap = nextCap != null,
                nextCapCached = nextCap != null &&
                    cachedStream(videoId, nextCap) != null,
                ladderSize = LADDER.size,
            )
            recordPreparation(
                VideoReadiness.BUFFERING,
                "watchdog-timeout",
                "action=$action bufferedMs=$buffered previousMs=$previousBuffered extensions=$extensions",
                officialVideoId = videoId,
            )
            diag(
                videoId, "watchdog-timeout",
                "no first frame in ${FIRST_FRAME_TIMEOUT_MS}ms; action=$action " +
                    "buffered=$buffered previous=$previousBuffered " +
                    "exoState=${player?.playbackState} stage=$loadStage",
            )
            when (action) {
                WatchdogAction.Wait -> {
                    extensions++
                    previousBuffered = buffered
                    TrackLog.d(
                        TAG,
                        "video: buffering progressing; keeping stream, waiting again",
                        about = videoId,
                    )
                }
                WatchdogAction.StepDownCached, WatchdogAction.StepDownResolve -> {
                    val cap = nextCap ?: return@launch
                    watchdogRetried[videoId] = retries + 1
                    stepDown[videoId] = cap
                    if (action == WatchdogAction.StepDownResolve) {
                        loadedProfile?.let {
                            refused.getOrPut(videoId) { HashSet() } += it
                        }
                    }
                    TrackLog.w(
                        TAG,
                        "video: no first frame; stepping down to ${cap}p" +
                            if (action == WatchdogAction.StepDownCached) {
                                " from cache"
                            } else {
                                " with a fresh stream"
                            },
                        about = videoId,
                    )
                    // Cached heights stay: the step-down load joins the
                    // held stream instead of resolving again.
                    load(videoId)
                    return@launch
                }
                WatchdogAction.RetryFresh -> {
                    watchdogRetried[videoId] = 1
                    TrackLog.w(
                        TAG,
                        "video: no first frame; retrying with a fresh stream",
                        about = videoId,
                    )
                    streams.remove(videoId to loadedCap)
                    load(videoId)
                    return@launch
                }
                WatchdogAction.GiveUp -> {
                    TrackLog.w(
                        TAG,
                        "video: no first frame after retry; showing artwork",
                        about = videoId,
                    )
                    giveUp(videoId)
                    return@launch
                }
            }
        }
    }
}

internal fun MusicVideoEngine.cachedStream(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
    val (stream, at) = streams[videoId to cap] ?: return null
    if (System.currentTimeMillis() - at > STREAM_TTL_MS) {
        streams.remove(videoId to cap)
        return null
    }
    return stream
}

internal fun MusicVideoEngine.reusableCachedStream(
    videoId: String,
    cap: Int,
): InnerTubeXResolver.VideoStream? {
    val freshCaps = streams.keys
        .filter { it.first == videoId }
        .map { it.second }
        .filter { cachedStream(videoId, it) != null }
    val reuseCap = reusableStreamCap(
        freshCaps,
        cap,
        _quality.value.held,
        preparationForeground,
    ) ?: return null
    if (reuseCap != cap) {
        recordPreparation(
            VideoReadiness.STREAM_RESOLVED,
            "stream-cache-reuse",
            "requestedCap=${cap}p reusedCap=${reuseCap}p",
            officialVideoId = videoId,
            cap = cap,
        )
    }
    return cachedStream(videoId, reuseCap)
}

/** Every height cached for [videoId] goes: the next ask is a fresh stream. */
internal fun MusicVideoEngine.removeStreams(videoId: String) {
    streams.keys.removeAll { it.first == videoId }
}

internal fun MusicVideoEngine.unload() {
    loadGeneration++
    sourceGeneration = -1
    watchdogJob?.cancel()
    watchdogJob = null
    frameConfirmationJob?.cancel()
    frameConfirmationJob = null
    loadJob?.cancel()
    loadJob = null
    syncJob?.cancel()
    syncJob = null
    loadedId = null
    loadedStream = null
    loadedProfile = null
    loadedCap = 0
    _shownVideoId.value = null
    _frameOn.value = null
    _aspect.value = 16f / 9f
    _quality.value = _quality.value.copy(heights = emptyList(), activeHeight = null)
    player?.let {
        it.stop()
        it.clearMediaItems()
    }
    oneTimeUnload()
    while (streams.size > 8) streams.remove(streams.keys.first())
}
