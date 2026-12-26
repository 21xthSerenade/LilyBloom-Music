@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.metrolist.innertubex.extraction.StreamResolveException
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.InnerTubeXResolver
import com.lilybloom.music.playback.ChunkedDataSource
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.playback.toSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun MusicVideoEngine.load(videoId: String) {
    if (surfaces.isEmpty()) {
        // Hold intent only; never resolve into a player nobody can see.
        deferredLoadId = videoId
        needsReload = true
        phase = VideoLifecyclePolicy.Phase.Deferred
        player?.playWhenReady = false
        syncJob?.cancel()
        syncJob = null
        scheduleGraceRelease()
        return
    }
    val cap = capFor(videoId)
    val keepCurrent = VideoLifecyclePolicy.keepCurrentWhileResolving(
        sameVideo = videoId == loadedId,
        frameShown = _shownVideoId.value == videoId && frameSourceEpoch == sourceEpoch,
        sourceCurrent = sourceIsCurrent(),
    )
    if (!keepCurrent && (playBudgetId != videoId || playDeadlineMs == 0L)) {
        playBudgetId = videoId
        playDeadlineMs = System.currentTimeMillis() + VideoLifecyclePolicy.PLAY_BUDGET_MS
    }
    needsReload = false
    deferredLoadId = null
    capChangeJob?.cancel()
    capChangeJob = null
    frameProofJob?.cancel()
    frameProofJob = null
    firstFrameEpoch = -1
    firstFrameDeadlineMs = 0L
    pendingQualityHeight = null
    loadJob?.cancel()
    loadJob = null
    if (!keepCurrent) unload()
    // Invalidate any older resolve; a kept source stays current by epoch.
    loadGeneration++
    val generation = loadGeneration
    inFlightId = videoId
    inFlightCap = cap
    phase = VideoLifecyclePolicy.Phase.Resolving
    if (videoId in _unavailable.value) _unavailable.value = _unavailable.value - videoId
    loadedId = videoId
    if (!keepCurrent) loadedCap = cap
    controller?.currentMediaItem?.toSong()?.let { current ->
        AudioCache.noteVideo(
            current.copy(videoId = videoId, isVideo = true, isOfficialMusicVideo = true),
        )
    }
    triedFormats += "cap=${cap}p"
    diag(
        videoId, "resolving",
        "asking InnerTubeX for a video stream" +
            if (keepCurrent) " while ${loadedCap}p keeps playing" else "",
    )
    startResolveWatchdog(videoId, generation, cap, keepCurrent)
    loadJob = scope.launch {
        val stream = try {
            cachedStream(videoId, cap)
                ?: resolve(videoId, cap)?.also {
                    streams[videoId] = Triple(it, cap, System.currentTimeMillis())
                    trimRemembered()
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamResolveException) {
            if (generation != loadGeneration) return@launch
            inFlightId = null
            resolveWatchdogJob?.cancel()
            TrackLog.w(TAG, "video: no picture (${e.reason}): ${e.message}", about = videoId)
            val attempts = e.diagnostics?.attempts.orEmpty()
            attempts.forEach { a ->
                TrackLog.w(TAG, "video: ${a.profileId} (${a.clientName}): ${a.outcome}", about = videoId)
            }
            diag(
                videoId, "resolve-failed",
                "${e.reason}: ${e.message}" +
                    if (attempts.isEmpty()) "\nno client attempts recorded"
                    else attempts.joinToString("") { "\n${it.profileId} (${it.clientName}): ${it.outcome}" },
            )
            if (keepCurrent) {
                onCapReplacementFailed(videoId, cap)
                return@launch
            }
            loadedId = null
            phase = VideoLifecyclePolicy.Phase.Idle
            if (e.reason != StreamResolveException.Reason.NETWORK) {
                rememberNoPicture(videoId)
            } else if (networkRetried.add(videoId) &&
                VideoLifecyclePolicy.remainingBudgetMs(
                    playDeadlineMs, System.currentTimeMillis(),
                ) >= 5_000L
            ) {
                TrackLog.w(TAG, "video: resolve hit the network; retrying once", about = videoId)
                delay(300L)
                if (generation == loadGeneration && loadedId == null &&
                    surfaces.isNotEmpty() && rawWanted()?.videoId == videoId
                ) {
                    load(videoId)
                } else if (generation == loadGeneration && loadedId == null &&
                    (surfaces.isEmpty() || controller?.currentMediaItem == null)
                ) {
                    // Retry owed, just nowhere to show it yet.
                    loadedId = videoId
                    deferLoad(videoId)
                }
            } else {
                _unavailable.value = _unavailable.value + videoId
            }
            return@launch
        } catch (e: Exception) {
            if (generation != loadGeneration) return@launch
            inFlightId = null
            resolveWatchdogJob?.cancel()
            TrackLog.w(TAG, "video: couldn't resolve the picture: ${e.message}", about = videoId)
            diag(videoId, "resolve-error", "${e.javaClass.simpleName}: ${e.message}")
            if (keepCurrent) {
                onCapReplacementFailed(videoId, cap)
                return@launch
            }
            loadedId = null
            phase = VideoLifecyclePolicy.Phase.Idle
            _unavailable.value = _unavailable.value + videoId
            return@launch
        }
        resolveWatchdogJob?.cancel()
        resolveWatchdogJob = null
        if (generation != loadGeneration) return@launch
        inFlightId = null
        if (stream == null || !VideoLifecyclePolicy.acceptsAspect(stream.aspect) ||
            !VideoLifecyclePolicy.streamFitsCap(stream.height, cap)
        ) {
            diag(videoId, "no-format", "stream=${stream != null} aspect=${stream?.aspect} height=${stream?.height}")
            if (keepCurrent) {
                onCapReplacementFailed(videoId, cap)
                return@launch
            }
            rememberNoPicture(videoId)
            loadedId = null
            phase = VideoLifecyclePolicy.Phase.Idle
            return@launch
        }
        val exo = ensurePlayerForLoad()
        if (exo == null) {
            failLoadBeforePrepare(videoId, cap, keepCurrent)
            return@launch
        }
        // Final guard: generation, surface, session, and wanted track.
        val mayPrepare = VideoLifecyclePolicy.canPrepare(
            generation = generation,
            currentGeneration = loadGeneration,
            surfaceCount = surfaces.size,
            playerAlive = player === exo,
            controllerValid = controller != null,
            wantedId = rawWanted()?.videoId,
            videoId = videoId,
        )
        if (!mayPrepare) {
            if (generation == loadGeneration &&
                (surfaces.isEmpty() || controller?.currentMediaItem == null)
            ) {
                deferLoad(videoId)
            } else if (generation == loadGeneration) {
                failLoadBeforePrepare(videoId, cap, keepCurrent)
            }
            return@launch
        }
        val upstream = OkHttpDataSource.Factory(Http.client)
            .setDefaultRequestProperties(stream.headers)
        val mediaItem = MediaItem.Builder().setUri(stream.url)
            .apply { if (stream.mimeType.isNotBlank()) setMimeType(stream.mimeType) }
            .build()
        val source: MediaSource = when {
            stream.mimeType.contains("mpegurl", ignoreCase = true) ||
                stream.url.contains(".m3u8") ->
                HlsMediaSource.Factory(upstream).createMediaSource(mediaItem)
            stream.mimeType.contains("dash", ignoreCase = true) ||
                stream.url.contains(".mpd") ->
                DashMediaSource.Factory(upstream).createMediaSource(mediaItem)
            else -> ProgressiveMediaSource.Factory(
                ChunkedDataSource.Factory(upstream, CHUNK_BYTES),
            ).createMediaSource(mediaItem)
        }
        if (stream.aspect > 0f) _aspect.value = stream.aspect
        pendingQualityHeight = stream.height
        _quality.value = _quality.value.copy(heights = stream.heights)
        loadedProfile = stream.profileId
        loadedStreamUrl = stream.url
        loadedCap = cap
        capFallbackId = null
        capFallbackUntilMs = 0L
        val start = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
        triedFormats += "${stream.height}p ${stream.mimeType} profile=${stream.profileId}"
        diag(
            videoId, "decoding",
            "stream ${stream.height}p ${stream.mimeType} profile=${stream.profileId} " +
                "aspect=${stream.aspect} heights=${stream.heights} start=${start}ms",
        )
        // Swap point: only now does the old stream stop.
        sourceEpoch++
        sourceGeneration = sourceEpoch
        frameSourceEpoch = -1
        endedReviveAttempts = 0
        phase = VideoLifecyclePolicy.Phase.Prepared
        exo.setMediaSource(source, start + seekLeadMs)
        exo.playWhenReady = controller?.isPlaying == true
        exo.prepare()
        seekGate.onCacheRestore(System.currentTimeMillis())
        armFirstFrameWatchdog()
        top()?.let { markFrameWhenReady(it, exo) }
        startSync()
    }
}

/** Guard stopped a prepare; never leave a half-loaded session behind. */
internal fun MusicVideoEngine.failLoadBeforePrepare(videoId: String, cap: Int, keepCurrent: Boolean) {
    if (keepCurrent) {
        onCapReplacementFailed(videoId, cap)
    } else {
        loadedId = null
        loadedCap = 0
        phase = VideoLifecyclePolicy.Phase.Idle
    }
}

/** Replacement resolve failed: the shown stream stays, retry is suppressed. */
internal fun MusicVideoEngine.onCapReplacementFailed(videoId: String, cap: Int) {
    capFallbackId = videoId
    capFallbackCap = cap
    capFallbackUntilMs = System.currentTimeMillis() +
        VideoLifecyclePolicy.CAP_FALLBACK_SUPPRESS_MS
    phase = VideoLifecyclePolicy.Phase.Shown
    diag(videoId, "cap-fallback", "keeping ${loadedCap}p; ${cap}p replacement unavailable")
    startSync()
    sync()
}

/** Player may have been released on grace while a surface stayed claimed. */
internal fun MusicVideoEngine.ensurePlayerForLoad(): ExoPlayer? {
    player?.let { return it }
    val context = appContext ?: return null
    if (surfaces.isEmpty()) return null
    val exo = ensurePlayer(context)
    top()?.takeIf { it.isAvailable }?.let { exo.setVideoTextureView(it) }
    return exo
}

/** Resolve-phase deadline, apart from first-frame rendering. */
internal fun MusicVideoEngine.startResolveWatchdog(videoId: String, generation: Int, cap: Int, keepCurrent: Boolean) {
    resolveWatchdogJob?.cancel()
    resolveWatchdogJob = scope.launch {
        delay(
            VideoLifecyclePolicy.attemptTimeoutMs(
                playDeadlineMs,
                System.currentTimeMillis(),
                VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS,
            ),
        )
        if (generation != loadGeneration || loadedId != videoId) return@launch
        if (!VideoLifecyclePolicy.resolveWatchdogArmed(phase)) return@launch
        diag(
            videoId, "resolve-timeout",
            "no stream in ${VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS}ms; stage=$loadStage",
        )
        loadGeneration++
        loadJob?.cancel()
        loadJob = null
        inFlightId = null
        if (keepCurrent) {
            onCapReplacementFailed(videoId, cap)
        } else if (surfaces.isEmpty() || controller?.currentMediaItem == null) {
            deferLoad(videoId)
        } else {
            loadedId = null
            phase = VideoLifecyclePolicy.Phase.Idle
            _unavailable.value = _unavailable.value + videoId
        }
    }
}

/** First-frame deadline, armed only for a prepared source with a surface. */
internal fun MusicVideoEngine.armFirstFrameWatchdog() {
    val videoId = loadedId ?: return
    if (!VideoLifecyclePolicy.firstFrameWatchdogArmed(phase, surfaces.size)) return
    val epoch = sourceEpoch
    if (firstFrameEpoch != epoch) {
        firstFrameEpoch = epoch
        firstFrameDeadlineMs = System.currentTimeMillis() +
            VideoLifecyclePolicy.attemptTimeoutMs(
                playDeadlineMs,
                System.currentTimeMillis(),
                VideoLifecyclePolicy.FIRST_FRAME_TIMEOUT_MS,
            )
    }
    firstFrameWatchdogJob?.cancel()
    firstFrameWatchdogJob = scope.launch {
        delay(
            VideoLifecyclePolicy.remainingBudgetMs(
                firstFrameDeadlineMs, System.currentTimeMillis(),
            ),
        )
        if (epoch != sourceEpoch || loadedId != videoId) return@launch
        if (frameSourceEpoch == epoch || surfaces.isEmpty()) return@launch
        diag(
            videoId, "watchdog-timeout",
            "no first frame in ${VideoLifecyclePolicy.FIRST_FRAME_TIMEOUT_MS}ms; " +
                "hung at stage=$loadStage exoState=${player?.playbackState} " +
                "buffered=${player?.bufferedPosition}",
        )
        if (!recoverVideo(videoId, "no first frame")) {
            TrackLog.w(TAG, "video: no first frame after recovery; showing artwork", about = videoId)
            giveUp(videoId)
        }
    }
}

internal fun MusicVideoEngine.cachedStream(videoId: String, cap: Int): InnerTubeXResolver.VideoStream? {
    val (stream, askedFor, at) = streams[videoId] ?: return null
    if (askedFor != cap || System.currentTimeMillis() - at > STREAM_TTL_MS) {
        streams.remove(videoId)
        return null
    }
    return stream
}

/** Holds [videoId] as owed intent until a surface and a wanted track return. */
internal fun MusicVideoEngine.deferLoad(videoId: String) {
    deferredLoadId = videoId
    needsReload = true
    phase = VideoLifecyclePolicy.Phase.Deferred
}

internal fun MusicVideoEngine.retainLoaded() {
    // Transient unknown (no current item): keep the resolve and the
    // intent; only a definite other track cancels it.
    if (controller?.currentMediaItem == null) {
        val owed = inFlightId ?: deferredLoadId
            ?: loadedId?.takeIf { !sourceIsCurrent() }
        if (owed != null && loadJob?.isActive != true) deferLoad(owed)
        player?.playWhenReady = false
        syncJob?.cancel()
        syncJob = null
        scheduleGraceRelease()
        return
    }
    // A resolve for a track nobody wants must not prepare later.
    if (loadJob?.isActive == true && inFlightId != rawWanted()?.videoId) {
        loadGeneration++
        loadJob?.cancel()
        loadJob = null
        inFlightId = null
        resolveWatchdogJob?.cancel()
        resolveWatchdogJob = null
        if (phase == VideoLifecyclePolicy.Phase.Resolving) {
            phase = VideoLifecyclePolicy.Phase.Idle
        }
    }
    if (loadedId == null) return
    player?.playWhenReady = false
    syncJob?.cancel()
    syncJob = null
    scheduleGraceRelease()
}

internal fun MusicVideoEngine.unload(releasePlayer: Boolean = false) {
    releaseJob?.cancel()
    releaseJob = null
    loadGeneration++
    sourceEpoch++
    sourceGeneration = -1
    frameSourceEpoch = -1
    phase = VideoLifecyclePolicy.Phase.Idle
    deferredLoadId = null
    inFlightId = null
    resolveWatchdogJob?.cancel()
    resolveWatchdogJob = null
    firstFrameWatchdogJob?.cancel()
    firstFrameWatchdogJob = null
    capChangeJob?.cancel()
    capChangeJob = null
    frameProofJob?.cancel()
    frameProofJob = null
    firstFrameEpoch = -1
    firstFrameDeadlineMs = 0L
    pendingQualityHeight = null
    loadJob?.cancel()
    loadJob = null
    syncJob?.cancel()
    syncJob = null
    needsReload = false
    seekGate.reset()
    endedReviveAttempts = 0
    lastEndedReviveAt = 0L
    loadedId = null
    loadedProfile = null
    loadedStreamUrl = null
    loadedCap = 0
    _shownVideoId.value = null
    _frameOn.value = null
    _aspect.value = 16f / 9f
    _quality.value = _quality.value.copy(heights = emptyList(), activeHeight = null)
    player?.let {
        it.stop()
        it.clearMediaItems()
        if (releasePlayer) {
            it.removeListener(playerListener)
            it.release()
            player = null
            playerBufferBytes = 0
        }
    }
    trimRemembered()
}
