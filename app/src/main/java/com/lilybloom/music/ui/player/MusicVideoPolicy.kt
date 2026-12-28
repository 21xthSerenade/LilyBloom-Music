@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import android.app.ActivityManager
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.ui.player.MusicVideoDiagnosticsUi

internal fun MusicVideoEngine.sourceIsCurrent(): Boolean =
    loadedId != null && sourceGeneration == loadGeneration

/** Full failure log for a screenshot/copy verdict: app version, video, stage, error. */
internal fun MusicVideoEngine.diag(videoId: String, stage: String, detail: String) {
    loadStage = stage
    if (triedForId != videoId) {
        triedForId = videoId
        triedFormats.clear()
    }
    val exo = player
    val title = currentAudioSong()?.title
    val text = buildString {
        append(detail)
        append("\napp=").append(BuildConfig.VERSION_NAME)
        append(" (").append(BuildConfig.VERSION_CODE).append(")")
        append(" time=").append(java.time.Instant.now().toString())
        append("\nvideoId=").append(videoId).append(" title=").append(title)
        append("\nstage=").append(stage)
        append(" cap=").append(loadedCap).append("p")
        append(" tried=").append(triedFormats.toString())
        append("\nwatchdogTimeoutMs=").append(FIRST_FRAME_TIMEOUT_MS)
        append(" surfaces=").append(surfaces.map { it.priority }.toString())
        append(" frameOnSurface=").append(_frameOn.value != null)
        append(" attachment=").append(topSurface()?.attachmentId)
        append(" firstFrameOnAttachment=").append(
            topSurface()?.let { firstFrameGate.isConfirmed(loadGeneration, it.attachmentId, it.view.surfaceTexture) },
        )
        append("\nprofile=").append(loadedProfile)
        append(" mime=").append(loadedMime)
        append(" height=").append(loadedHeight)
        append(" decoder=").append(decoderName)
        append(" decoderInitialized=").append(decoderInitializedGeneration == loadGeneration)
        append(" readyToRender=").append(readyToRenderGeneration == loadGeneration)
        append("\ndecoderState=").append(exo?.playbackState ?: -1)
        append(" playWhenReady=").append(exo?.playWhenReady)
        append(" bufferedMs=").append(exo?.bufferedPosition ?: -1L)
        append(" bufferedDurationMs=").append(exo?.totalBufferedDuration ?: -1L)
        append(" videoSize=").append(exo?.videoSize?.width).append("x")
        append(exo?.videoSize?.height)
        append("\nreplaceVideo=").append(AppSettings.preferMusicOnly.value)
        append(" disableArtistVideo=").append(AppSettings.disableArtistVideo.value)
    }
    val next = MusicVideoDiagnosticsUi(videoId, stage, text)
    if (_diagnostics.value != next) _diagnostics.value = next
    TrackLog.w(TAG, "video diag [$stage] $detail", about = videoId)
}

/** No picture for [id] on this play: remember it and tell the player to show artwork. */
internal fun MusicVideoEngine.rememberNoPicture(id: String) {
    noPicture += id
    _unavailable.value = _unavailable.value + id
}

/** [id] is owed a fresh ask: its fallback verdict and the retry budgets spent reaching it. */
internal fun MusicVideoEngine.forgetVerdict(id: String) {
    noPicture -= id
    watchdogRetried.remove(id)
    networkRetried.remove(id)
    recoveryAttempts.remove(id)
    stallRecoveries.remove(id)
    clearRetainedVisual(id)
    if (id in _unavailable.value) _unavailable.value = _unavailable.value - id
}

/** No picture for [id]: remember it and tell the player to show artwork. */
internal fun MusicVideoEngine.giveUp(id: String) {
    val prior = _diagnostics.value?.takeIf { it.videoId == id }
    diag(id, "give-up", "artwork fallback after [${prior?.stage}] ${prior?.detail}")
    rememberNoPicture(id)
    clearRetainedVisual(id)
    unload(clearPendingOwnership = true)
}

/** The track the picture should be of, before this play's verdict. */
internal fun MusicVideoEngine.rawWanted(): Song? {
    val song = currentAudioSong() ?: return null
    if (!song.isVideo) return null
    if (!MusicOnlyPlayback.showsPicture(song.videoId)) {
        diag(song.videoId, "blocked-toggle", "Replace videos with tracks is holding this video as audio")
        return null
    }
    return song
}

/** [raw], unless this play of it already settled on the artwork. */
internal fun MusicVideoEngine.wanted(raw: Song?): Song? {
    if (raw != null && raw.videoId in noPicture) {
        if (_diagnostics.value?.videoId != raw.videoId) {
            diag(raw.videoId, "blocked-cache", "no-picture verdict for this play of the video")
        }
        return null
    }
    return raw
}

internal fun MusicVideoEngine.refresh(newPlay: Boolean = false, explicitIntent: Boolean = false) {
    val raw = rawWanted()
    if (explicitIntent && raw != null) {
        lastWantedId = raw.videoId
        forgetVerdict(raw.videoId)
    } else if (newPlay || raw?.videoId != lastWantedId) {
        if (raw?.videoId != lastWantedId) oneTimeSongChanged(raw?.videoId)
        lastWantedId = raw?.videoId
        raw?.let { forgetVerdict(it.videoId) }
    }
    val song = if (surfaces.isEmpty()) null else wanted(raw)
    if (song == null) {
        if (raw == null && preparationForeground) {
            onAudioReversal()
        }
        val preparedForAudio = preparationCandidate?.videoId == loadedId &&
            preparationIdentity?.sourceVideoId == (raw?.videoId ?: preparationIdentity?.sourceVideoId)
        if (!preparedForAudio && (surfaces.isNotEmpty() || raw?.videoId != loadedId)) {
            unload(clearPendingOwnership = raw?.videoId in noPicture)
        }
        return
    }
    if (song.videoId == loadedId) {
        val state = player?.playbackState
        val dead = state == androidx.media3.common.Player.STATE_ENDED ||
            state == androidx.media3.common.Player.STATE_IDLE ||
            player?.playerError != null
        if (explicitIntent && _shownVideoId.value != song.videoId &&
            state == androidx.media3.common.Player.STATE_BUFFERING &&
            watchdogJob?.isActive != true
        ) {
            startWatchdog(song.videoId, loadGeneration)
            startSync()
        } else if (explicitIntent && explicitVideoReload(
                dead = dead,
                shownVideoId = _shownVideoId.value,
                songVideoId = song.videoId,
                frameOn = _frameOn.value != null,
                ready = state == androidx.media3.common.Player.STATE_READY,
                attachmentAgeMs = topSurface()?.let {
                    android.os.SystemClock.elapsedRealtime() - it.attachedAtElapsedMs
                } ?: Long.MAX_VALUE,
                watchdogActive = watchdogJob?.isActive == true &&
                    watchdogAttachmentId == topSurface()?.attachmentId,
            )
        ) {
            // Explicit tap on a dead source reloads at the Audio
            // position; startSync alone would bounce to artwork.
            load(
                song.videoId,
                recovery = VideoRecoveryRequest(
                    cap = loadedCap.coerceAtLeast(BASE_VIDEO_HEIGHT),
                    retainVisual = _shownVideoId.value == song.videoId,
                ),
            )
        } else if (surfaces.any { it.priority > 0 } && loadedCap < BASE_VIDEO_HEIGHT) {
            load(song.videoId)
        } else {
            startSync()
        }
        return
    }
    load(song.videoId)
}

/** Fixed automatic target for each mode; manual quality is separate. */
internal fun videoModeCeiling(mode: VideoQualityMode): Int = when (mode) {
    VideoQualityMode.OFF,
    VideoQualityMode.DATA_SAVER,
    VideoQualityMode.MEDIUM -> MusicVideoEngine.BASE_VIDEO_HEIGHT
    VideoQualityMode.HIGH -> MusicVideoEngine.AUTO_HEIGHT
}

/**
 * Full/artwork reuse is exact-cap only, so a below-480p cache or a higher
 * rendition never replaces the 480p base. A lone mini surface may reuse
 * a higher cached rendition instead of resolving again.
 */
internal fun reusableStreamCap(
    cachedCaps: Collection<Int>,
    requestedCap: Int,
    fullPlayer: Boolean,
): Int? {
    if (fullPlayer) {
        if (requestedCap < MusicVideoEngine.BASE_VIDEO_HEIGHT) return null
        return requestedCap.takeIf { it in cachedCaps }
    }
    if (requestedCap in cachedCaps) return requestedCap
    return cachedCaps.filter { it > requestedCap }.minOrNull()
}

/** Selected fixed mode for the connection; network metrics never change it. */
internal fun effectiveVideoQualityMode(
    metered: Boolean?,
    selected: VideoQualityMode,
    wifiSelected: VideoQualityMode = VideoQualityMode.HIGH,
    lowRam: Boolean = false,
    measuredThroughputKbps: Long? = null,
): VideoQualityMode = when (metered) {
    false -> wifiSelected
    true -> selected
    null -> if (selected == VideoQualityMode.OFF) {
        VideoQualityMode.OFF
    } else {
        VideoQualityMode.DATA_SAVER
    }
}

/** Preparation uses the fixed target, or an explicit manual height. */
internal fun videoPreparationCap(
    mode: VideoQualityMode,
    held: Int?,
    stepDownCeiling: Int?,
    measuredThroughputKbps: Long?,
): Int {
    val fixed = videoModeCeiling(mode)
    val desired = held?.coerceAtLeast(MusicVideoEngine.BASE_VIDEO_HEIGHT) ?: fixed
    val ceiling = stepDownCeiling?.coerceAtLeast(MusicVideoEngine.BASE_VIDEO_HEIGHT)
    return if (ceiling == null) desired else minOf(desired, ceiling)
}

internal fun MusicVideoEngine.isLowRamDevice(): Boolean =
    appContext?.getSystemService(ActivityManager::class.java)?.isLowRamDevice ?: true

internal fun MusicVideoEngine.currentVideoQualityMode(
    lowRam: Boolean? = null,
): VideoQualityMode = effectiveVideoQualityMode(
    metered = AppSettings.meteredConnection.value,
    selected = AppSettings.videoQualityCellular.value,
    wifiSelected = AppSettings.videoQualityWifi.value,
    lowRam = lowRam ?: isLowRamDevice(),
    measuredThroughputKbps = freshWarmThroughputKbps(
        lastWarmThroughputKbps,
        lastWarmThroughputAtMs,
        android.os.SystemClock.elapsedRealtime(),
    ),
)

internal fun MusicVideoEngine.preparationCapFor(
    videoId: String,
    mode: VideoQualityMode,
): Int = videoPreparationCap(
    mode = mode,
    held = _quality.value.held,
    stepDownCeiling = stepDown[videoId],
    measuredThroughputKbps = freshWarmThroughputKbps(
        lastWarmThroughputKbps,
        lastWarmThroughputAtMs,
        android.os.SystemClock.elapsedRealtime(),
    ),
)

/** Initial load cap: fixed mode target, explicit manual height, or lone mini. */
internal fun MusicVideoEngine.capFor(videoId: String, ignoreMiniSurface: Boolean = false): Int {
    if (!ignoreMiniSurface && surfaces.isNotEmpty() && surfaces.all { it.priority == 0 }) {
        return MINI_HEIGHT
    }
    return preparationCapFor(videoId, currentVideoQualityMode())
}

/** A refusal from googlevideo itself, as opposed to a decoder or network failure. */
internal fun MusicVideoEngine.isRefusal(error: PlaybackException): Boolean =
    generateSequence<Throwable>(error) { it.cause }
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .any { it.responseCode in REFUSAL_CODES }

/** What the first-frame watchdog does when its wait expires. */
internal enum class WatchdogAction {
    /** Buffering is progressing and no decoder/ready state yet: wait again. */
    Wait,

    /** Decoder/ready state reached; wait only for the render deadline. */
    WaitForRenderFrame,

    /** Step down to a cap whose stream is already cached: no re-resolve. */
    StepDownCached,

    /** Step down and resolve that cap fresh. */
    StepDownResolve,

    /** No lower cap: one fresh resolve at the same cap. */
    RetryFresh,

    GiveUp,
}

/**
 * Where a load without a confirmed frame on the current surface is
 * actually stuck. Buffer growth, decoder initialization, readiness,
 * and a rendered frame are different states and are never conflated:
 * only FIRST_FRAME_RENDERED means a frame reached the surface.
 */
internal enum class WatchdogRenderState {
    BUFFERING,
    BUFFER_PROGRESSING,
    DECODER_INITIALIZED,
    READY_TO_RENDER,
    FIRST_FRAME_RENDERED,
}

internal fun watchdogRenderState(
    bufferProgressing: Boolean,
    decoderInitialized: Boolean,
    readyToRender: Boolean,
    firstFrameRendered: Boolean,
): WatchdogRenderState = when {
    firstFrameRendered -> WatchdogRenderState.FIRST_FRAME_RENDERED
    readyToRender -> WatchdogRenderState.READY_TO_RENDER
    decoderInitialized -> WatchdogRenderState.DECODER_INITIALIZED
    bufferProgressing -> WatchdogRenderState.BUFFER_PROGRESSING
    else -> WatchdogRenderState.BUFFERING
}

internal fun watchdogReadiness(state: WatchdogRenderState): VideoReadiness = when (state) {
    WatchdogRenderState.BUFFERING -> VideoReadiness.BUFFERING
    WatchdogRenderState.BUFFER_PROGRESSING -> VideoReadiness.BUFFER_PROGRESSING
    WatchdogRenderState.DECODER_INITIALIZED -> VideoReadiness.DECODER_INITIALIZED
    WatchdogRenderState.READY_TO_RENDER -> VideoReadiness.READY_TO_RENDER
    WatchdogRenderState.FIRST_FRAME_RENDERED -> VideoReadiness.FIRST_FRAME_RENDERED
}

/** Extensions a progressing buffer may earn before the watchdog acts. */
internal const val WATCHDOG_MAX_EXTENSIONS = 3

/** Buffered growth that counts as progress between watchdog checks. */
internal const val WATCHDOG_PROGRESS_MS = 250L

/**
 * How long decoder-initialized or ready-to-render may go without a
 * first frame on the current surface. Ready evidence starts its own
 * clock at the later of attachment and readiness. A decoder-only
 * load whose buffer is still progressing may earn bounded
 * extensions below.
 */
internal const val RENDER_FRAME_TIMEOUT_MS = 4_000L

/** How often a watchdog without decoder/ready evidence rechecks it. */
internal const val WATCHDOG_POLL_MS = 250L

internal fun renderFrameDeadlineMs(
    attachedAtMs: Long,
    decoderInitializedAtMs: Long?,
    readyToRenderAtMs: Long?,
    extensionsUsed: Int = 0,
): Long? {
    if (readyToRenderAtMs != null) {
        return maxOf(attachedAtMs, readyToRenderAtMs) + RENDER_FRAME_TIMEOUT_MS
    }
    val decoderAtMs = decoderInitializedAtMs ?: return null
    val extensions = extensionsUsed.coerceIn(0, WATCHDOG_MAX_EXTENSIONS)
    return maxOf(attachedAtMs, decoderAtMs) +
        RENDER_FRAME_TIMEOUT_MS * (extensions + 1)
}

/**
 * Sleep until the next watchdog decision. Without decoder/ready
 * evidence this polls briefly so evidence arriving during the
 * first-frame wait starts its render deadline promptly; with
 * evidence it sleeps exactly to that deadline. Zero means act now.
 */
internal fun watchdogWakeDelayMs(
    nowMs: Long,
    firstFrameDeadlineMs: Long,
    attachedAtMs: Long,
    decoderInitializedAtMs: Long?,
    readyToRenderAtMs: Long?,
    extensionsUsed: Int = 0,
    reattachDeadlineMs: Long? = null,
): Long {
    if (reattachDeadlineMs != null) return (reattachDeadlineMs - nowMs).coerceAtLeast(0L)
    val renderDeadlineMs = renderFrameDeadlineMs(
        attachedAtMs,
        decoderInitializedAtMs,
        readyToRenderAtMs,
        extensionsUsed,
    )
    return if (renderDeadlineMs != null) {
        // Decoder init from the container head must not cut the
        // first-frame wait short on a slow link: act at the later
        // of the two deadlines.
        (maxOf(renderDeadlineMs, firstFrameDeadlineMs) - nowMs).coerceAtLeast(0L)
    } else {
        minOf(WATCHDOG_POLL_MS, (firstFrameDeadlineMs - nowMs).coerceAtLeast(0L))
    }
}

internal fun usableBufferProgress(
    previousBufferedMs: Long,
    bufferedMs: Long,
    bufferedDurationMs: Long,
): Boolean {
    val growth = bufferedMs - previousBufferedMs
    return growth >= WATCHDOG_PROGRESS_MS && bufferedDurationMs >= 500L
}

/** Explicit tap reloads a dead source or an attachment without a valid frame. */
internal fun explicitVideoReload(
    dead: Boolean,
    shownVideoId: String?,
    songVideoId: String,
    frameOn: Boolean,
    ready: Boolean,
    attachmentAgeMs: Long = Long.MAX_VALUE,
    watchdogActive: Boolean = false,
): Boolean = dead ||
    (shownVideoId == songVideoId && !frameOn &&
        (!watchdogActive || attachmentAgeMs >= RENDER_FRAME_TIMEOUT_MS)) ||
    (shownVideoId != songVideoId && ready)

internal fun watchdogAction(
    bufferingProgressing: Boolean,
    extensionsUsed: Int,
    retries: Int,
    hasNextCap: Boolean,
    nextCapCached: Boolean,
    ladderSize: Int,
    decoderInitialized: Boolean = false,
    readyToRender: Boolean = false,
    renderTimeoutExpired: Boolean = true,
    currentlyBuffering: Boolean = false,
    reattachment: Boolean = false,
): WatchdogAction = when {
    // Ready-to-render is no longer waiting on the network. Decoder
    // initialization alone can happen from the container head while
    // the seek range is still arriving, so progressing buffer earns
    // bounded extensions until ready evidence exists.
    (decoderInitialized || readyToRender) && !renderTimeoutExpired ->
        WatchdogAction.WaitForRenderFrame
    // A growing buffer earns bounded waits, then the ladder steps
    // down instead of leaving loading stuck on a trickle.
    !reattachment && bufferingProgressing &&
        extensionsUsed < (if (hasNextCap) WATCHDOG_MAX_EXTENSIONS else 6) &&
        (!readyToRender || currentlyBuffering) ->
        WatchdogAction.Wait
    retries < ladderSize && hasNextCap ->
        if (nextCapCached) WatchdogAction.StepDownCached
        else WatchdogAction.StepDownResolve
    retries == 0 -> WatchdogAction.RetryFresh
    else -> WatchdogAction.GiveUp
}


/** No texture update for this long while Audio plays is a frozen picture. */
internal const val VIDEO_STALL_RECOVERY_MS = 6_000L

/** Suppress drift seeks once updates stop, before stall recovery fires. */
internal const val VIDEO_STALL_SEEK_SUPPRESS_MS = 3_000L

internal const val VIDEO_STALL_MAX_RECOVERIES = 2

internal fun shouldRecoverStalledFrame(
    shown: Boolean,
    audioPlaying: Boolean,
    heartbeatAgeMs: Long,
    buffering: Boolean,
    positionFrozen: Boolean,
    recoveriesUsed: Int,
): Boolean = shown && audioPlaying &&
    heartbeatAgeMs >= VIDEO_STALL_RECOVERY_MS &&
    (positionFrozen && !buffering) &&
    recoveriesUsed < VIDEO_STALL_MAX_RECOVERIES
