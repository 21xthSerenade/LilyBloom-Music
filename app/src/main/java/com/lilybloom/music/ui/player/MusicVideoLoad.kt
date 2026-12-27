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
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.alignmentHoldMs
import com.lilybloom.music.playback.smart.VersionAudioAligner
import com.lilybloom.music.playback.toSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun MusicVideoEngine.load(
    videoId: String,
    requireExactCap: Boolean = false,
    exactCap: Int? = null,
) {
    if (!requireExactCap && activatePreparedVideo(videoId)) return
    oneTimeSongChanged(videoId)
    unload()
    val generation = loadGeneration
    if (videoId in _unavailable.value) _unavailable.value = _unavailable.value - videoId
    loadedId = videoId
    val cap = exactCap?.coerceAtLeast(BASE_VIDEO_HEIGHT) ?: capFor(videoId)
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
        if (stream == null || stream.aspect < MIN_VIDEO_ASPECT ||
            (cap >= BASE_VIDEO_HEIGHT && stream.height < BASE_VIDEO_HEIGHT)
        ) {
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
        prepareResolvedStream(
            videoId = videoId,
            stream = stream,
            cap = cap,
            generation = generation,
            foreground = true,
        )
    }
}


internal fun MusicVideoEngine.buildVideoMediaSource(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
): MediaSource {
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
    return when {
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
}

/**
 * The Audio master clock. The controller is authoritative; the service
 * deck is only a fallback while no controller is attached, and never
 * when it disagrees with the controller about which track is current:
 * after a version swap it can still point at the stopped outgoing deck.
 */
internal fun masterClockPositionMs(
    controllerPositionMs: Long?,
    playbackPositionMs: Long?,
    playbackMatchesController: Boolean,
): Long = when {
    controllerPositionMs != null -> controllerPositionMs
    playbackMatchesController -> playbackPositionMs ?: 0L
    else -> 0L
}.coerceAtLeast(0L)

private fun MusicVideoEngine.playbackDeckMatchesController(): Boolean {
    val deck = playbackPlayer ?: return false
    if (deck.mediaItemCount == 0 ||
        deck.playbackState == androidx.media3.common.Player.STATE_IDLE
    ) {
        return false
    }
    val controllerId = controller?.currentMediaItem?.mediaId ?: return true
    return deck.currentMediaItem?.mediaId == controllerId
}

internal fun MusicVideoEngine.masterPositionMs(): Long = masterClockPositionMs(
    controllerPositionMs = controller?.currentPosition,
    playbackPositionMs = playbackPlayer?.currentPosition,
    playbackMatchesController = playbackDeckMatchesController(),
)

/** Musical position of the master clock in the candidate cut; may be negative. */
internal fun musicalPositionMs(
    masterPositionMs: Long,
    officialMap: VersionTimeMap?,
    cachedOffsetMs: Long?,
): Long = when {
    officialMap != null -> officialMap.mapMusical(masterPositionMs)
    cachedOffsetMs != null -> masterPositionMs + cachedOffsetMs
    else -> masterPositionMs
}

/**
 * Where the picture belongs for the master clock: mapped through the
 * official time map or the measured offset while the source cut is
 * still playing, raw once the target cut itself is the master.
 */
internal fun MusicVideoEngine.musicalPositionMs(): Long {
    val master = masterPositionMs()
    val source = preparationSource ?: return master
    val candidate = preparationCandidate ?: return master
    if (source.videoId == candidate.videoId) return master
    val current = (controller ?: playbackPlayer?.takeIf { playbackDeckMatchesController() })
        ?.currentMediaItem?.toSong()
    if (current != null && current.videoId == candidate.videoId && current.isVideo) {
        return master
    }
    if (current != null && current.videoId != source.videoId) return master
    return musicalPositionMs(
        master,
        YtMusicRepository.versionTimeMap(source.videoId, candidate.videoId),
        VersionAudioAligner.getCachedOffsetMs(source.videoId, candidate.videoId),
    )
}

/** How long the picture must hold its frame before the target content begins. */
internal fun MusicVideoEngine.musicalHoldMs(): Long {
    val source = preparationSource ?: return 0L
    val candidate = preparationCandidate ?: return 0L
    if (source.videoId == candidate.videoId) return 0L
    val current = (controller ?: playbackPlayer?.takeIf { playbackDeckMatchesController() })
        ?.currentMediaItem?.toSong()
    if (current != null && current.videoId == candidate.videoId && current.isVideo) return 0L
    if (current != null && current.videoId != source.videoId) return 0L
    val master = masterPositionMs()
    val officialMap = YtMusicRepository.versionTimeMap(source.videoId, candidate.videoId)
    if (officialMap != null) return officialMap.holdMsAt(master)
    val cached = VersionAudioAligner.getCachedOffsetMs(source.videoId, candidate.videoId)
        ?: return 0L
    return alignmentHoldMs(master, cached)
}

internal fun MusicVideoEngine.audioPositionMs(): Long {
    val musical = musicalPositionMs()
    if (musical >= 0L) return musical
    // Before the target content begins, hold the segment's first frame
    // instead of locking the picture to a playing position 0.
    val source = preparationSource
    val candidate = preparationCandidate
    if (source != null && candidate != null) {
        YtMusicRepository.versionTimeMap(source.videoId, candidate.videoId)
            ?.let { return it.holdPositionMsAt(masterPositionMs()) }
    }
    return 0L
}

internal fun MusicVideoEngine.audioDurationMs(): Long =
    (controller?.duration
        ?: playbackPlayer?.takeIf { playbackDeckMatchesController() }?.duration
        ?: 0L).takeIf { it > 0L } ?: 0L

internal fun MusicVideoEngine.audioIsPlaying(): Boolean =
    controller?.isPlaying
        ?: (playbackDeckMatchesController() && playbackPlayer?.isPlaying == true)

internal fun MusicVideoEngine.audioBuffering(): Boolean =
    controller?.playbackState == androidx.media3.common.Player.STATE_BUFFERING ||
        (playbackDeckMatchesController() &&
            playbackPlayer?.playbackState == androidx.media3.common.Player.STATE_BUFFERING)

/** Sets the one ExoPlayer on [stream]; eager preparation stays paused. */
internal fun MusicVideoEngine.prepareResolvedStream(
    videoId: String,
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
    generation: Int,
    foreground: Boolean,
): Boolean {
    val context = appContext
    val exo = player ?: context?.let { ensurePlayer(it) } ?: return false
    recordPreparation(
        VideoReadiness.STREAM_RESOLVED,
        "stream-resolved",
        "height=${stream.height} mime=${stream.mimeType} profile=${stream.profileId}",
        officialVideoId = videoId,
        cap = cap,
    )
    loadedStream = stream
    loadedCap = if (stream.height > 0) minOf(cap, stream.height) else cap
    val progressive = isProgressiveVideoStream(stream)
    val source = buildVideoMediaSource(stream, cap)
    if (stream.aspect > 0f) _aspect.value = stream.aspect
    _quality.value = _quality.value.copy(heights = stream.heights, activeHeight = stream.height)
    loadedProfile = stream.profileId
    loadedMime = stream.mimeType
    loadedHeight = stream.height
    decoderName = null
    decoderInitializedGeneration = -1
    decoderInitializedAtMs = 0L
    readyToRenderGeneration = -1
    readyToRenderAtMs = 0L
    val start = audioPositionMs()
    triedFormats += "${stream.height}p ${stream.mimeType} profile=${stream.profileId}"
    diag(
        videoId, "decoding",
        "stream ${stream.height}p ${stream.mimeType} profile=${stream.profileId} " +
            "aspect=${stream.aspect} heights=${stream.heights} start=${start}ms eager=${!foreground}",
    )
    recordPreparation(
        VideoReadiness.PREPARING_MEDIA,
        "media-source-created",
        "progressive=$progressive startMs=$start eager=${!foreground}",
        officialVideoId = videoId,
        cap = cap,
    )
    sourceGeneration = generation
    exo.setMediaSource(source, start + if (foreground) seekLeadMs else 0L)
    exo.playWhenReady = foreground && audioIsPlaying()
    recordPreparation(
        VideoReadiness.PREPARING_MEDIA,
        "prepare-start",
        "startMs=$start surface=${top() != null} eager=${!foreground}",
        officialVideoId = videoId,
        cap = cap,
    )
    exo.prepare()
    if (foreground) {
        top()?.let { markFrameWhenReady(it, exo) }
        startWatchdog(videoId, generation)
        lastSeekAt = System.currentTimeMillis()
        seekStartedAt = lastSeekAt
        startSync()
    } else {
        warmPreparedRange(stream, cap, force = true)
        startPreparedRangeFollower(videoId, stream, cap, generation)
    }
    return true
}

/** Tap/surface activation reuses the prepared source instead of resolving again. */
internal fun MusicVideoEngine.activatePreparedVideo(videoId: String): Boolean {
    val exo = player ?: return false
    if (loadedId != videoId || loadedStream == null || sourceGeneration != loadGeneration) {
        return false
    }
    if (exo.playbackState == androidx.media3.common.Player.STATE_IDLE ||
        exo.playbackState == androidx.media3.common.Player.STATE_ENDED
    ) {
        return false
    }
    if (loadedCap < BASE_VIDEO_HEIGHT && surfaces.any { it.priority > 0 }) {
        return false
    }
    preparationForeground = true
    val start = audioPositionMs()
    recordPreparation(
        VideoReadiness.BUFFERING,
        "prepared-video-activate",
        "startMs=$start state=${exo.playbackState} bufferedMs=${exo.bufferedPosition}",
        officialVideoId = videoId,
        cap = loadedCap,
    )
    recordPreparation(
        VideoReadiness.BUFFERING,
        "initial-seek-start",
        "targetMs=${start + seekLeadMs}",
        officialVideoId = videoId,
        cap = loadedCap,
    )
    // One controlled initial alignment to the newest Audio position.
    if (_shownVideoId.value != videoId ||
        kotlin.math.abs(exo.currentPosition - start) > SEEK_DRIFT_MS
    ) {
        seek(exo, start + seekLeadMs)
    }
    exo.playWhenReady = audioIsPlaying()
    top()?.let { markFrameWhenReady(it, exo) }
    startWatchdog(videoId, loadGeneration)
    startSync()
    return true
}

internal fun shouldWarmVideoRange(
    lastCenterMs: Long?,
    currentMs: Long,
    thresholdMs: Long = 12_000L,
): Boolean = lastCenterMs == null || kotlin.math.abs(currentMs - lastCenterMs) >= thresholdMs

internal fun MusicVideoEngine.startPreparedRangeFollower(
    videoId: String,
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
    generation: Int,
) {
    preparationWarmJob?.cancel()
    preparationWarmJob = scope.launch {
        var lastCenter: Long? = audioPositionMs()
        while (true) {
            delay(5_000L)
            if (generation != loadGeneration || loadedId != videoId ||
                preparationCandidate?.videoId != videoId
            ) {
                return@launch
            }
            val mode = currentVideoQualityMode()
            if (mode != com.lilybloom.music.data.settings.VideoQualityMode.HIGH &&
                mode != com.lilybloom.music.data.settings.VideoQualityMode.MEDIUM
            ) return@launch
            if (!audioIsPlaying() || audioBuffering() || preparationForeground) continue
            val position = audioPositionMs()
            if (shouldWarmVideoRange(lastCenter, position)) {
                lastCenter = position
                warmPreparedRange(stream, cap, force = false)
                // Keep the paused prepared player near the Audio timeline
                // without holding a decoder/surface active.
                player?.seekTo(position)
            }
        }
    }
}

/**
 * First-frame watchdog for the current surface attachment. Buffer
 * progress, decoder initialization, readiness, and a rendered frame
 * are tracked separately: a progressing buffer earns another wait
 * only while no decoder/ready state has been reached, and once the
 * decoder is initialized or the player is ready to render, only the
 * render deadline applies. Buffer growth alone never extends it.
 */
internal fun MusicVideoEngine.startWatchdog(videoId: String, generation: Int) {
    val attachmentId = topSurface()?.attachmentId
    if (watchdogJob?.isActive == true && watchdogVideoId == videoId &&
        watchdogGeneration == generation && watchdogAttachmentId == attachmentId
    ) {
        return
    }
    watchdogJob?.cancel()
    watchdogVideoId = videoId
    watchdogGeneration = generation
    watchdogAttachmentId = attachmentId
    watchdogJob = scope.launch {
        var previousBuffered = player?.bufferedPosition ?: 0L
        var extensions = 0
        var nextDelayMs = FIRST_FRAME_TIMEOUT_MS
        while (true) {
            delay(nextDelayMs)
            if (generation != loadGeneration || loadedId != videoId) return@launch
            val surface = topSurface() ?: return@launch
            // A newer attachment starts its own watchdog via claim;
            // this one must not act for it.
            if (attachmentId != null && surface.attachmentId != attachmentId) {
                return@launch
            }
            if (firstFrameGate.isConfirmed(generation, surface.attachmentId)) {
                return@launch
            }
            val buffered = player?.bufferedPosition ?: 0L
            val bufferedDuration = player?.totalBufferedDuration ?: 0L
            val progressing = usableBufferProgress(previousBuffered, buffered, bufferedDuration)
            val decoderInitialized = decoderInitializedGeneration == generation
            val readyToRender = readyToRenderGeneration == generation
            val state = watchdogRenderState(
                bufferProgressing = progressing,
                decoderInitialized = decoderInitialized,
                readyToRender = readyToRender,
                firstFrameRendered = false,
            )
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val renderBaseMs = maxOf(
                if (decoderInitialized) decoderInitializedAtMs else 0L,
                if (readyToRender) readyToRenderAtMs else 0L,
                surface.attachedAtElapsedMs,
            )
            val renderElapsedMs = if (decoderInitialized || readyToRender) {
                (nowMs - renderBaseMs).coerceAtLeast(0L)
            } else {
                0L
            }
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
                decoderInitialized = decoderInitialized,
                readyToRender = readyToRender,
                renderTimeoutExpired = renderElapsedMs >= RENDER_FRAME_TIMEOUT_MS,
            )
            recordPreparation(
                watchdogReadiness(state),
                "watchdog-timeout",
                "action=$action state=$state bufferProgressing=$progressing " +
                    "decoderInitialized=$decoderInitialized decoder=$decoderName " +
                    "readyToRender=$readyToRender firstFrameRendered=false " +
                    "attachment=${surface.attachmentId} bufferedMs=$buffered " +
                    "previousMs=$previousBuffered bufferedDurationMs=$bufferedDuration " +
                    "extensions=$extensions renderElapsedMs=$renderElapsedMs " +
                    "renderTimeoutMs=$RENDER_FRAME_TIMEOUT_MS",
                officialVideoId = videoId,
            )
            diag(
                videoId, "watchdog-timeout",
                "no first frame on attachment=${surface.attachmentId}; action=$action " +
                    "state=$state bufferProgressing=$progressing " +
                    "decoderInitialized=$decoderInitialized readyToRender=$readyToRender " +
                    "buffered=$buffered previous=$previousBuffered " +
                    "exoState=${player?.playbackState} stage=$loadStage",
            )
            when (action) {
                WatchdogAction.Wait -> {
                    extensions++
                    previousBuffered = buffered
                    nextDelayMs = FIRST_FRAME_TIMEOUT_MS
                    TrackLog.d(
                        TAG,
                        "video: buffer progressing before decoder ready; waiting again",
                        about = videoId,
                    )
                }
                WatchdogAction.WaitForRenderFrame -> {
                    previousBuffered = buffered
                    nextDelayMs = (RENDER_FRAME_TIMEOUT_MS - renderElapsedMs)
                        .coerceIn(250L, RENDER_FRAME_TIMEOUT_MS)
                    TrackLog.d(
                        TAG,
                        "video: decoder/ready without a frame; render deadline applies",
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
    val fullPlayer = surfaces.isEmpty() || surfaces.any { it.priority > 0 }
    val freshCaps = streams.keys
        .filter { it.first == videoId }
        .map { it.second }
        .filter { cachedStream(videoId, it) != null }
    val reuseCap = reusableStreamCap(freshCaps, cap, fullPlayer) ?: return null
    val stream = cachedStream(videoId, reuseCap) ?: return null
    if (fullPlayer && stream.height < BASE_VIDEO_HEIGHT) {
        streams.remove(videoId to reuseCap)
        return null
    }
    if (reuseCap != cap) {
        recordPreparation(
            VideoReadiness.STREAM_RESOLVED,
            "stream-cache-reuse",
            "requestedCap=${cap}p reusedCap=${reuseCap}p",
            officialVideoId = videoId,
            cap = cap,
        )
    }
    return stream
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
    watchdogVideoId = null
    watchdogGeneration = -1
    watchdogAttachmentId = null
    decoderInitializedGeneration = -1
    decoderInitializedAtMs = 0L
    readyToRenderGeneration = -1
    readyToRenderAtMs = 0L
    frameConfirmationJob?.cancel()
    frameConfirmationJob = null
    loadJob?.cancel()
    loadJob = null
    preparationWarmJob?.cancel()
    preparationWarmJob = null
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
