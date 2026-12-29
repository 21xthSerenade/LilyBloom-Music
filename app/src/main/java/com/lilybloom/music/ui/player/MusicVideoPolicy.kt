@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.playback.toSong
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
    val title = controller?.currentMediaItem?.mediaMetadata?.title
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
        append(" surfaces=").append(surfaces.map { "${it.priority}@${it.generation}" }.toString())
        append(" frameOnSurface=").append(_frameOn.value != null)
        append(" frameOnTop=").append(_frameOn.value === top())
        append(" loadGeneration=").append(loadGeneration)
        append(" sourceGeneration=").append(sourceGeneration)
        append("\nprofile=").append(loadedProfile)
        append(" mime=").append(loadedMime)
        append(" height=").append(loadedHeight)
        append(" decoder=").append(decoderName)
        append("\nplayerState=").append(exo?.playbackState ?: -1)
        append(" positionMs=").append(exo?.currentPosition ?: -1L)
        append(" audioPositionMs=").append(audioPositionMs())
        append(" audioPlaying=").append(audioIsPlaying())
        append(" musicalHoldMs=").append(musicalHoldMs())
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
    if (id in _unavailable.value) _unavailable.value = _unavailable.value - id
}

/** No picture for [id]: remember it and tell the player to show artwork. */
internal fun MusicVideoEngine.giveUp(id: String) {
    val prior = _diagnostics.value?.takeIf { it.videoId == id }
    diag(id, "give-up", "artwork fallback after [${prior?.stage}] ${prior?.detail}")
    rememberNoPicture(id)
    unload()
}

/** The track the picture should be of, before this play's verdict: the controller's. */
internal fun MusicVideoEngine.rawWanted(): Song? {
    val song = controller?.currentMediaItem?.toSong() ?: return null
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
        val preparedForAudio = preparationCandidate?.videoId == loadedId &&
            preparationIdentity?.sourceVideoId == (raw?.videoId ?: preparationIdentity?.sourceVideoId)
        if (!preparedForAudio && (surfaces.isNotEmpty() || raw?.videoId != loadedId)) unload()
        return
    }
    if (song.videoId == loadedId) {
        if (shouldReloadSameVideo(
                playbackState = player?.playbackState,
                capMatches = capFor(song.videoId) == loadedCap,
            )
        ) {
            load(song.videoId, forceReload = true)
        } else {
            startSync()
        }
        return
    }
    load(song.videoId)
}

internal fun shouldReloadSameVideo(playbackState: Int?, capMatches: Boolean): Boolean =
    playbackState == null ||
        !capMatches ||
        playbackState == androidx.media3.common.Player.STATE_IDLE ||
        playbackState == androidx.media3.common.Player.STATE_ENDED

/**
 * Settings label ceiling: locked 480p in every mode. The mode no
 * longer gates preparation or height; the settings UI stays as is.
 */
internal fun videoModeCeiling(mode: VideoQualityMode): Int =
    MusicVideoEngine.BASE_VIDEO_HEIGHT

/**
 * The full player's height: the explicit held height, else locked 480p
 * in every mode, never above a step-down ceiling. Pure, so the warm ask
 * and the load ask can be proven to agree. No automatic upgrade exists.
 */
internal fun fullPlayerCap(
    held: Int?,
    stepDownCeiling: Int?,
): Int {
    val wanted = held?.coerceAtLeast(MusicVideoEngine.BASE_VIDEO_HEIGHT)
        ?: MusicVideoEngine.BASE_VIDEO_HEIGHT
    val ceiling = stepDownCeiling?.coerceAtLeast(MusicVideoEngine.BASE_VIDEO_HEIGHT)
    return if (ceiling != null) minOf(wanted, ceiling) else wanted
}

/**
 * Full/artwork reuse is exact-cap only, so a stale higher cache (for
 * example a 720p stream warmed before the lock) never shows
 * automatically at the 480p ask, and a lower cache never stands in for
 * an explicit held height. A lone mini surface may reuse a higher
 * cached rendition instead of resolving again.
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

/**
 * The height asked for. A lone mini surface asks 144p; [ignoreMiniSurface]
 * asks what the full player will ask, which is what preparation warms:
 * locked 480p, or the exact held height.
 */
internal fun MusicVideoEngine.capFor(videoId: String, ignoreMiniSurface: Boolean = false): Int {
    if (!ignoreMiniSurface && surfaces.isNotEmpty() && surfaces.all { it.priority == 0 }) {
        return MINI_HEIGHT
    }
    return fullPlayerCap(
        held = _quality.value.held,
        stepDownCeiling = stepDown[videoId],
    )
}

/** A refusal from googlevideo itself, as opposed to a decoder or network failure. */
internal fun MusicVideoEngine.isRefusal(error: PlaybackException): Boolean =
    generateSequence<Throwable>(error) { it.cause }
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .any { it.responseCode in REFUSAL_CODES }

internal enum class VideoLiveness {
    PausedOrHold,
    SurfaceUnavailable,
    BufferingProgress,
    BufferingStalled,
    ReadyNoDecoder,
    DecoderNoFrame,
    PositionAdvancingNoPresentation,
    IdleEndedOrError,
}

internal fun classifyVideoLiveness(
    playbackState: Int?,
    audioPlaying: Boolean,
    musicalHoldMs: Long,
    surfaceAvailable: Boolean,
    bufferingProgressing: Boolean,
    decoderInitialized: Boolean,
    positionAdvancedMs: Long,
    firstFrameConfirmed: Boolean,
): VideoLiveness = when {
    !audioPlaying || musicalHoldMs > 0L -> VideoLiveness.PausedOrHold
    !surfaceAvailable -> VideoLiveness.SurfaceUnavailable
    playbackState == null ||
        playbackState == androidx.media3.common.Player.STATE_IDLE ||
        playbackState == androidx.media3.common.Player.STATE_ENDED ->
        VideoLiveness.IdleEndedOrError
    playbackState == androidx.media3.common.Player.STATE_BUFFERING ->
        if (bufferingProgressing) VideoLiveness.BufferingProgress
        else VideoLiveness.BufferingStalled
    !decoderInitialized -> VideoLiveness.ReadyNoDecoder
    !firstFrameConfirmed && positionAdvancedMs >= 1_000L ->
        VideoLiveness.PositionAdvancingNoPresentation
    else -> VideoLiveness.DecoderNoFrame
}

/** What the first-frame watchdog does when its wait expires. */
internal enum class WatchdogAction {
    /** Pause or musical hold: observe again without spending recovery. */
    Defer,
    /** Buffering is progressing: keep the valid stream, wait again. */
    Wait,

    /** Step down to a cap whose stream is already cached: no re-resolve. */
    StepDownCached,

    /** Step down and resolve that cap fresh. */
    StepDownResolve,

    /** No lower cap: one fresh resolve at the same cap. */
    RetryFresh,

    GiveUp,
}

/** Extensions a progressing buffer may earn before the watchdog acts. */
internal const val WATCHDOG_MAX_EXTENSIONS = 3

/** Buffered growth that counts as progress between watchdog checks. */
internal const val WATCHDOG_PROGRESS_MS = 250L

internal fun usableBufferProgress(
    previousBufferedMs: Long,
    bufferedMs: Long,
    bufferedDurationMs: Long,
): Boolean {
    val growth = bufferedMs - previousBufferedMs
    return growth >= 1_000L && bufferedDurationMs >= 2_000L
}

internal fun watchdogAction(
    deferred: Boolean = false,
    bufferingProgressing: Boolean,
    extensionsUsed: Int,
    retries: Int,
    hasNextCap: Boolean,
    nextCapCached: Boolean,
    ladderSize: Int,
): WatchdogAction = when {
    deferred -> WatchdogAction.Defer
    bufferingProgressing && extensionsUsed < WATCHDOG_MAX_EXTENSIONS ->
        WatchdogAction.Wait
    retries < ladderSize && hasNextCap ->
        if (nextCapCached) WatchdogAction.StepDownCached
        else WatchdogAction.StepDownResolve
    retries == 0 -> WatchdogAction.RetryFresh
    else -> WatchdogAction.GiveUp
}
