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
import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.playback.AudioCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException

internal fun MusicVideoEngine.load(
    videoId: String,
    requireExactCap: Boolean = false,
    exactCap: Int? = null,
    recovery: VideoRecoveryRequest? = null,
) {
    // A recovery load replaces a failed source; it must never
    // activate the prepared source that just errored.
    if (!requireExactCap && recovery == null && activatePreparedVideo(videoId)) return
    if (recovery?.retainVisual == true) captureRetainedVisual(videoId, recovery.cap)
    oneTimeSongChanged(videoId)
    val cap = recovery?.cap
        ?: exactCap?.coerceAtLeast(BASE_VIDEO_HEIGHT)
        ?: capFor(videoId)
    // A writer for another video or cap is superseded by this load;
    // the same video at the same cap keeps completing its file and
    // this load plays from its cache spans.
    val runningPrefetch = videoPrefetch.session
    if (runningPrefetch.isRunning &&
        shouldCancelVideoPrefetch(
            runningPrefetch.videoId,
            runningPrefetch.cap,
            videoId,
            cap,
            VideoPrefetchKind.FULL_FILE,
        )
    ) {
        cancelVideoPrefetch("load supersedes prefetch", pruneSpeculative = true)
    }
    // Foreground ownership is claimed before unload, so a preparation
    // continuation that runs first after the shared fetch yields
    // instead of unloading this generation or installing paused.
    val claim = sourceOwnership.beginForegroundLoad(
        VideoSourceClaimKey(
            sessionGeneration = preparationGeneration.takeIf {
                preparationCandidate?.videoId == videoId ||
                    preparationIdentity?.sourceVideoId == videoId
            },
            sourceVideoId = preparationSource?.videoId,
            videoId = videoId,
            cap = cap,
        ),
    )
    loadSourceClaim = claim
    unload(preserveOwnership = claim, retainVisual = recovery?.retainVisual == true)
    val generation = loadGeneration
    if (videoId in _unavailable.value) _unavailable.value = _unavailable.value - videoId
    loadedId = videoId
    loadedCap = cap
    currentAudioSong()?.let { current ->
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
            if (recovery != null) {
                // Recovery holding a retained visual is bounded: a
                // resolve that never lands settles on artwork below
                // instead of freezing the last frame forever.
                withTimeout(VIDEO_RECOVERY_RESOLVE_TIMEOUT_MS) {
                    reusableCachedStream(videoId, cap)
                        ?: resolveSingleFlight(videoId, cap).await()
                }
            } else {
                reusableCachedStream(videoId, cap)
                    ?: resolveSingleFlight(videoId, cap).await()
            }
        } catch (e: TimeoutCancellationException) {
            if (generation != loadGeneration || !sourceOwnership.isCurrent(claim)) {
                return@launch
            }
            TrackLog.w(TAG, "video: recovery resolve timed out; showing artwork", about = videoId)
            diag(videoId, "recovery-timeout", "resolve exceeded ${VIDEO_RECOVERY_RESOLVE_TIMEOUT_MS}ms")
            loadedId = null
            giveUp(videoId)
            return@launch
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamResolveException) {
            if (generation != loadGeneration || !sourceOwnership.isCurrent(claim)) {
                return@launch
            }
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
                sourceOwnership.invalidatePending(videoId)
                clearRetainedVisual(videoId)
                rememberNoPicture(videoId)
            } else if (networkRetried.add(videoId)) {
                TrackLog.w(TAG, "video: resolve hit the network; retrying once", about = videoId)
                delay(1_500L)
                if (generation == loadGeneration && sourceOwnership.isCurrent(claim) &&
                    loadedId == null && surfaces.isNotEmpty() &&
                    rawWanted()?.videoId == videoId
                ) {
                    load(videoId, recovery = recovery)
                }
            } else {
                sourceOwnership.invalidatePending(videoId)
                clearRetainedVisual(videoId)
                _unavailable.value = _unavailable.value + videoId
            }
            return@launch
        } catch (e: Exception) {
            if (generation != loadGeneration || !sourceOwnership.isCurrent(claim)) {
                return@launch
            }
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
            sourceOwnership.invalidatePending(videoId)
            clearRetainedVisual(videoId)
            _unavailable.value = _unavailable.value + videoId
            return@launch
        }
        if (!sourceOwnership.foregroundMayInstall(claim, generation, loadGeneration)) {
            return@launch
        }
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
            sourceOwnership.invalidatePending(videoId)
            clearRetainedVisual(videoId)
            rememberNoPicture(videoId)
            loadedId = null
            return@launch
        }
        val installed = prepareResolvedStream(
            videoId = videoId,
            stream = stream,
            cap = cap,
            generation = generation,
            foreground = true,
        )
        if (installed) {
            sourceOwnership.markInstalled(claim, generation)
        } else {
            sourceOwnership.release(claim)
            // A recovery that cannot even prepare settles on stable
            // artwork instead of holding the retained frame forever.
            if (recovery != null) giveUp(videoId)
        }
    }
}


internal fun MusicVideoEngine.buildVideoMediaSource(
    stream: InnerTubeXResolver.VideoStream,
    cap: Int,
    frameMediaId: String,
): MediaSource {
    val upstream = OkHttpDataSource.Factory(Http.client)
        .setDefaultRequestProperties(stream.headers)
    val progressive = isProgressiveVideoStream(stream)
    val oneTimeDecision = if (progressive) beginOneTime(stream, cap) else null
    val mediaItem = MediaItem.Builder().setUri(stream.url)
        .setMediaId(frameMediaId)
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
 * The Audio master clock position, from the unified selection in
 * MusicVideoSync: identity-matching controller or deck, with a
 * matching deck beating a stale controller, else 0 with no clock.
 * Audio stays master; no lyric refetch.
 */
internal fun MusicVideoEngine.masterPositionMs(): Long =
    audioMasterClock().positionMs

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
 * Where the picture belongs for the master clock, from the locked
 * alignment snapshot only: official map, cached/measured offset, or
 * the raw locked fallback while measuring. The sync loop never
 * re-reads the offset cache, so a late result cannot move the
 * target silently; it enters as one controlled correction.
 */
internal fun MusicVideoEngine.musicalPositionMs(clock: AudioMasterClock): Long {
    val master = clock.positionMs
    val source = preparationSource ?: return master
    val candidate = preparationCandidate ?: return master
    if (source.videoId == candidate.videoId) return master
    if (clock.mediaId == candidate.videoId && clock.isVideo) return master
    if (clock.mediaId != null && clock.mediaId != source.videoId) return master
    return currentAlignmentSnapshot()?.musicalPositionMs(master) ?: master
}

internal fun MusicVideoEngine.musicalPositionMs(): Long =
    musicalPositionMs(audioMasterClock())

/** How long the picture must hold its frame before the target content begins. */
internal fun MusicVideoEngine.musicalHoldMs(clock: AudioMasterClock): Long {
    val source = preparationSource ?: return 0L
    val candidate = preparationCandidate ?: return 0L
    if (source.videoId == candidate.videoId) return 0L
    if (clock.mediaId == candidate.videoId && clock.isVideo) return 0L
    if (clock.mediaId != null && clock.mediaId != source.videoId) return 0L
    return currentAlignmentSnapshot()?.holdMs(clock.positionMs) ?: 0L
}

internal fun MusicVideoEngine.musicalHoldMs(): Long =
    musicalHoldMs(audioMasterClock())

internal fun MusicVideoEngine.audioPositionMs(clock: AudioMasterClock): Long {
    val musical = musicalPositionMs(clock)
    if (musical >= 0L) return musical
    // Before the target content begins, hold the segment's first frame
    // instead of locking the picture to a playing position 0.
    return currentAlignmentSnapshot()?.holdPositionMs(clock.positionMs) ?: 0L
}

internal fun MusicVideoEngine.audioPositionMs(): Long =
    audioPositionMs(audioMasterClock())

internal fun MusicVideoEngine.audioDurationMs(): Long =
    audioMasterClock().durationMs

internal fun MusicVideoEngine.audioIsPlaying(): Boolean =
    audioMasterClock().isPlaying

internal fun MusicVideoEngine.audioBuffering(): Boolean =
    audioMasterClock().playbackState ==
        androidx.media3.common.Player.STATE_BUFFERING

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
    val source = buildVideoMediaSource(stream, cap, frameMediaId(videoId, generation))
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
    // Foreground initial seek locks the alignment mapping for this
    // load generation; background preparation only reads it, and
    // activation locks it then.
    if (foreground) lockAlignmentForActivation()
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
    beginFrameEpochForLoad(videoId, generation)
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
    recordPreparation(
        VideoReadiness.PLAYER_PREPARED,
        "player-prepared",
        "startMs=$start surface=${top() != null} eager=${!foreground} " +
            "prefetchState=${videoPrefetch.session.state} " +
            "prefetchState=${videoPrefetch.session.state} fullFileCached=${videoPrefetch.session.isFullFileCached} " +
            "alignmentState=${videoAlignment.snapshot?.state} " +
            "alignmentLockedGeneration=" +
            "${videoAlignment.snapshot?.lockedLoadGeneration}",
        officialVideoId = videoId,
        cap = cap,
    )
    if (foreground) {
        // Medium/High keep completing the whole file after the tap;
        // Low/Off fetch nothing beyond playback itself. Joining a
        // running writer of this generation is a no-op.
        if (progressive) warmPreparedRange(stream, cap, force = false)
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
    val prefetchedEntry = oneTime.active?.takeIf { it.videoId == videoId }
    val verifiedCache = prefetchedEntry
        ?.takeIf { it.fullFileCached }
        ?.let { verifiedFullFileCache(it) }
    if (verifiedCache != null) {
        recordPreparation(
            VideoReadiness.FULL_FILE_CACHED,
            "full-file-cache-hit",
            "cap=${loadedCap}p cachedBytes=${verifiedCache.first} " +
                "contentLength=${verifiedCache.second} spansVerified=true playback from cache",
            officialVideoId = videoId,
            cap = loadedCap,
        )
    } else if (videoPrefetch.session.isRunning &&
        videoPrefetch.session.videoId == videoId
    ) {
        // Tap during prefetch: playback proceeds, diagnostics keep
        // saying the writer is still running, not full-file ready.
        recordPreparation(
            if (videoPrefetch.session.kind == VideoPrefetchKind.FULL_FILE) {
                VideoReadiness.FULL_FILE_PREFETCHING
            } else {
                VideoReadiness.PARTIAL_PREFETCHING
            },
            "tap-while-prefetching",
            "state=${videoPrefetch.session.state} kind=${videoPrefetch.session.kind} " +
                "cachedBytes=${videoPrefetch.session.cachedBytes} " +
                "contentLength=${videoPrefetch.session.contentLength}",
            officialVideoId = videoId,
            cap = loadedCap,
        )
    }
    // The installed prepared source becomes the foreground owner; a
    // later background continuation cannot unload it.
    sourceOwnership.promoteInstalled(
        videoId = videoId,
        cap = loadedCap,
        generation = loadGeneration,
        sessionGeneration = preparationGeneration.takeIf {
            preparationCandidate?.videoId == videoId
        },
        sourceVideoId = preparationSource?.videoId,
    )
    // Activation locks the same mapping the initial seek, first
    // frame, and sync loop will all read for this load generation.
    lockAlignmentForActivation()
    ensureFrameEpoch()
    val start = audioPositionMs()
    recordPreparation(
        VideoReadiness.BUFFERING,
        "prepared-video-activate",
        "startMs=$start state=${exo.playbackState} bufferedMs=${exo.bufferedPosition} " +
            "alignmentState=${videoAlignment.snapshot?.state} " +
            "alignmentOffsetMs=${videoAlignment.snapshot?.offsetMs} " +
            "alignmentLockedGeneration=" +
            "${videoAlignment.snapshot?.lockedLoadGeneration}",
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
    } else {
        // Already shown and aligned, but this attachment may hold
        // no confirmed frame yet: one redraw seek arms its epoch.
        // A claim that just bound this surface already spent it.
        redrawReattachedSurface(exo, "prepared-video-activate-redraw")
    }
    exo.playWhenReady = audioIsPlaying()
    loadedStream?.let { warmPreparedRange(it, loadedCap, force = false) }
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
 * are tracked separately. A progressing buffer earns bounded waits
 * until ready evidence exists; ready-to-render gets its own render
 * deadline and buffer growth does not extend that deadline.
 */
internal fun MusicVideoEngine.startWatchdog(videoId: String, generation: Int) {
    // No attachment, no frame owed; claim starts its own watchdog.
    val attachmentId = topSurface()?.attachmentId ?: return
    if (watchdogJob?.isActive == true && watchdogVideoId == videoId &&
        watchdogGeneration == generation && watchdogAttachmentId == attachmentId
    ) {
        return
    }
    watchdogJob?.cancel()
    watchdogVideoId = videoId
    watchdogGeneration = generation
    watchdogAttachmentId = attachmentId
    val reattachment = _shownVideoId.value == videoId && _frameOn.value == null
    watchdogJob = scope.launch {
        var previousBuffered = player?.bufferedPosition ?: 0L
        var extensions = 0
        var firstFrameDeadlineMs = if (reattachment) {
            (topSurface()?.attachedAtElapsedMs ?: android.os.SystemClock.elapsedRealtime()) +
                RENDER_FRAME_TIMEOUT_MS
        } else {
            android.os.SystemClock.elapsedRealtime() + FIRST_FRAME_TIMEOUT_MS
        }
        while (true) {
            if (generation != loadGeneration || loadedId != videoId) return@launch
            val surface = topSurface() ?: return@launch
            // A newer attachment starts its own watchdog via claim;
            // this one must not act for it.
            if (attachmentId != null && surface.attachmentId != attachmentId) {
                return@launch
            }
            if (firstFrameGate.isConfirmed(generation, surface.attachmentId, surface.view.surfaceTexture)) {
                return@launch
            }
            // Poll only until decoder/ready evidence exists, then wake
            // exactly at the render deadline. Sleeping the whole
            // first-frame timeout first would execute it late.
            val wakeDelayMs = watchdogWakeDelayMs(
                nowMs = android.os.SystemClock.elapsedRealtime(),
                firstFrameDeadlineMs = firstFrameDeadlineMs,
                attachedAtMs = surface.attachedAtElapsedMs,
                decoderInitializedAtMs = decoderInitializedAtMs.takeIf {
                    decoderInitializedGeneration == generation
                },
                readyToRenderAtMs = readyToRenderAtMs.takeIf {
                    readyToRenderGeneration == generation
                },
                extensionsUsed = extensions,
                reattachDeadlineMs = firstFrameDeadlineMs.takeIf { reattachment },
            )
            if (wakeDelayMs > 0L) {
                delay(wakeDelayMs)
                continue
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
            val renderDeadlineMs = renderFrameDeadlineMs(
                attachedAtMs = surface.attachedAtElapsedMs,
                decoderInitializedAtMs = decoderInitializedAtMs.takeIf {
                    decoderInitialized
                },
                readyToRenderAtMs = readyToRenderAtMs.takeIf { readyToRender },
                extensionsUsed = extensions,
            )
            val renderElapsedMs = renderDeadlineMs?.let {
                (nowMs - (it - RENDER_FRAME_TIMEOUT_MS)).coerceAtLeast(0L)
            } ?: 0L
            val renderTimeoutExpired = renderDeadlineMs?.let { nowMs >= it } ?: true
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
                renderTimeoutExpired = renderTimeoutExpired,
                currentlyBuffering = player?.playbackState ==
                    androidx.media3.common.Player.STATE_BUFFERING,
                reattachment = reattachment,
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
                    firstFrameDeadlineMs = nowMs + FIRST_FRAME_TIMEOUT_MS
                    TrackLog.d(
                        TAG,
                        "video: buffer progressing before a frame; waiting again",
                        about = videoId,
                    )
                }
                WatchdogAction.WaitForRenderFrame -> {
                    // Evidence raced the wake calculation; the loop
                    // recomputes the exact remaining deadline.
                    previousBuffered = buffered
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
                    oneTimeFailed()
                    // Cached heights stay: the step-down load joins the
                    // held stream instead of resolving again. A frame
                    // that already rendered stays up as retained
                    // visual until the replacement frame lands.
                    load(
                        videoId,
                        recovery = VideoRecoveryRequest(
                            cap = cap,
                            retainVisual = _shownVideoId.value == videoId ||
                                _retainedVisual.value?.videoId == videoId,
                        ),
                    )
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
                    load(
                        videoId,
                        recovery = VideoRecoveryRequest(
                            cap = loadedCap.coerceAtLeast(1),
                            retainVisual = _shownVideoId.value == videoId ||
                                _retainedVisual.value?.videoId == videoId,
                        ),
                    )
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

/**
 * Holds the last rendered frame over the surface while recovery
 * resolves and prepares its replacement. Capture happens before the
 * recovery unload; an existing retained frame is never recaptured
 * from a surface that may already be black. A null bitmap retains
 * artwork as the visual instead.
 */
internal fun MusicVideoEngine.captureRetainedVisual(videoId: String, cap: Int) {
    val existing = _retainedVisual.value
    if (existing?.videoId == videoId &&
        (existing.bitmap != null || _shownVideoId.value != videoId)
    ) {
        return
    }
    // Only the surface that confirmed a frame can supply the last
    // frame; a fresh surface may still be black, and artwork is the
    // retained visual then.
    val view = _frameOn.value?.takeIf { _shownVideoId.value == videoId }
    val bitmap = view?.takeIf { it.isAvailable && it.width > 0 && it.height > 0 }
        ?.let { texture ->
            val scale = minOf(1f, 720f / maxOf(texture.width, texture.height))
            try {
                texture.getBitmap(
                    (texture.width * scale).toInt().coerceAtLeast(1),
                    (texture.height * scale).toInt().coerceAtLeast(1),
                )
            } catch (failure: Exception) {
                TrackLog.w(TAG, "video: retained frame capture failed", about = videoId)
                null
            }
        }
    _retainedVisual.value = RetainedVideoVisual(
        videoId = videoId,
        bitmap = bitmap,
        aspect = _aspect.value,
        cap = cap,
    )
    recordPreparation(
        VideoReadiness.BUFFERING,
        "recovery-visual-retained",
        "bitmap=${bitmap != null} cap=${cap}p",
        officialVideoId = videoId,
        cap = cap,
    )
}

/** Terminal verdict or replacement frame: the retained visual ends. */
internal fun MusicVideoEngine.clearRetainedVisual(videoId: String? = null) {
    val retained = _retainedVisual.value ?: return
    if (videoId == null || retained.videoId == videoId) {
        _retainedVisual.value = null
    }
}

internal fun MusicVideoEngine.unload(
    preserveOwnership: VideoSourceClaim? = null,
    clearPendingOwnership: Boolean = false,
    retainVisual: Boolean = false,
) {
    if (!retainVisual) clearRetainedVisual()
    sourceOwnership.clearCurrent(
        preserve = preserveOwnership,
        clearPending = clearPendingOwnership,
    )
    loadGeneration++
    sourceGeneration = -1
    invalidateFrameEpochs()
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
    stopSync()
    loadedId = null
    loadedStream = null
    loadedProfile = null
    loadedCap = 0
    _shownVideoId.value = null
    _frameOn.value = null
    if (!retainVisual) {
        _aspect.value = 16f / 9f
        _quality.value = _quality.value.copy(heights = emptyList(), activeHeight = null)
    }
    player?.let {
        it.stop()
        it.clearMediaItems()
    }
    oneTimeUnload()
    while (streams.size > 8) streams.remove(streams.keys.first())
}
