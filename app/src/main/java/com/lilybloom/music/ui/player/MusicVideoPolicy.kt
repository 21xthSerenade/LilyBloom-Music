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
        append(" surfaces=").append(surfaces.map { it.priority }.toString())
        append(" frameOnSurface=").append(_frameOn.value != null)
        append("\nprofile=").append(loadedProfile)
        append(" mime=").append(loadedMime)
        append(" height=").append(loadedHeight)
        append(" decoder=").append(decoderName)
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
        if (raw == null && preparationForeground) {
            onAudioReversal()
        }
        val preparedForAudio = preparationCandidate?.videoId == loadedId &&
            preparationIdentity?.sourceVideoId == (raw?.videoId ?: preparationIdentity?.sourceVideoId)
        if (!preparedForAudio && (surfaces.isNotEmpty() || raw?.videoId != loadedId)) unload()
        return
    }
    if (song.videoId == loadedId) {
        val cap = capFor(song.videoId)
        val held = _quality.value.held
        val exactCap = held?.let { minOf(it, stepDown[song.videoId] ?: it) }
        when {
            exactCap != null && loadedCap < exactCap &&
                surfaces.any { it.priority > 0 } -> {
                preparationForeground = true
                load(song.videoId, requireExactCap = true)
            }
            cap == loadedCap -> startSync()
            preparationForeground && _quality.value.held != null && cap > loadedCap -> load(song.videoId, requireExactCap = true)
            preparationForeground && loadedCap in METERED_HEIGHT until cap &&
                sourceIsCurrent() -> {
                scheduleAdaptiveQualityUpgrade(song.videoId, loadGeneration)
                startSync()
            }
            else -> load(song.videoId)
        }
        return
    }
    load(song.videoId)
}

/**
 * The full player's height: the held one, else Auto for this connection,
 * never above a step-down ceiling. Pure, so the prefetch ask and the load
 * ask can be proven to agree.
 */
internal fun fullPlayerCap(
    held: Int?,
    stepDownCeiling: Int?,
    metered: Boolean,
    autoHeight: Int,
    meteredHeight: Int,
): Int {
    val wanted = held ?: if (metered) meteredHeight else autoHeight
    return if (stepDownCeiling != null) minOf(wanted, stepDownCeiling) else wanted
}

/**
 * Cap reuse without changing the Official MV identity. Exact always wins.
 * A higher cached rendition satisfies a lower Auto ask; a lower cached
 * rendition is used for a higher ask only on explicit foreground tap, where
 * first frame outranks waiting for another extraction. Held quality is exact.
 */
internal fun reusableStreamCap(
    cachedCaps: Collection<Int>,
    requestedCap: Int,
    heldCap: Int?,
    allowLowerForeground: Boolean,
): Int? {
    if (requestedCap in cachedCaps) return requestedCap
    if (heldCap != null) return null
    cachedCaps.filter { it > requestedCap }.minOrNull()?.let { return it }
    if (allowLowerForeground) {
        return cachedCaps.filter { it in 480 until requestedCap }.maxOrNull()
    }
    return null
}

/**
 * The height asked for. A lone mini surface asks small; [ignoreMiniSurface]
 * asks what the full player will ask, which is what a prefetch warms: a
 * 144p prefetch is discarded by the 720p load and the fetch runs twice.
 */
internal fun adaptiveInitialVideoCap(
    held: Int?,
    stepDownCeiling: Int?,
    metered: Boolean,
    measuredThroughputKbps: Long?,
): Int {
    val base = fullPlayerCap(held, stepDownCeiling, metered, MusicVideoEngine.AUTO_HEIGHT, MusicVideoEngine.METERED_HEIGHT)
    if (held != null || stepDownCeiling != null || metered) return base
    return if (measuredThroughputKbps != null && measuredThroughputKbps in 1L until 2_500L) {
        MusicVideoEngine.METERED_HEIGHT
    } else {
        base
    }
}

/** Metered choice, with Wi-Fi high and weak or low-RAM high reduced to medium. */
internal fun effectiveVideoQualityMode(
    metered: Boolean?,
    selected: VideoQualityMode,
    lowRam: Boolean = false,
    measuredThroughputKbps: Long? = null,
): VideoQualityMode {
    val weak = measuredThroughputKbps != null && measuredThroughputKbps in 1L until 2_500L
    return when (metered) {
        false -> if (lowRam || weak) VideoQualityMode.MEDIUM else VideoQualityMode.HIGH
        true -> if (selected == VideoQualityMode.HIGH && (lowRam || weak)) {
            VideoQualityMode.MEDIUM
        } else {
            selected
        }
        null -> VideoQualityMode.DATA_SAVER
    }
}

/** Height prepared before a tap; medium and data saver never exceed 480p. */
internal fun videoPreparationCap(
    mode: VideoQualityMode,
    held: Int?,
    stepDownCeiling: Int?,
    measuredThroughputKbps: Long?,
): Int = when (mode) {
    VideoQualityMode.HIGH -> adaptiveInitialVideoCap(
        held = held,
        stepDownCeiling = stepDownCeiling,
        metered = false,
        measuredThroughputKbps = measuredThroughputKbps,
    )
    VideoQualityMode.MEDIUM, VideoQualityMode.DATA_SAVER ->
        minOf(MusicVideoEngine.METERED_HEIGHT, stepDownCeiling ?: MusicVideoEngine.METERED_HEIGHT)
}

internal fun MusicVideoEngine.isLowRamDevice(): Boolean =
    appContext?.getSystemService(ActivityManager::class.java)?.isLowRamDevice ?: true

internal fun MusicVideoEngine.currentVideoQualityMode(
    lowRam: Boolean? = null,
): VideoQualityMode = effectiveVideoQualityMode(
    metered = AppSettings.meteredConnection.value,
    selected = AppSettings.videoQualityCellular.value,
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

internal fun MusicVideoEngine.capFor(videoId: String, ignoreMiniSurface: Boolean = false): Int {
    if (!ignoreMiniSurface && surfaces.isNotEmpty() && surfaces.all { it.priority == 0 }) {
        return MINI_HEIGHT
    }
    val mode = currentVideoQualityMode()
    val foregroundCap = if (preparationForeground) {
        adaptiveInitialVideoCap(
            held = _quality.value.held,
            stepDownCeiling = stepDown[videoId],
            metered = false,
            measuredThroughputKbps = freshWarmThroughputKbps(
                lastWarmThroughputKbps,
                lastWarmThroughputAtMs,
                android.os.SystemClock.elapsedRealtime(),
            ),
        )
    } else {
        preparationCapFor(videoId, mode)
    }
    val cap = if (preparationForeground && _quality.value.held == null && isLowRamDevice()) {
        minOf(foregroundCap, METERED_HEIGHT)
    } else {
        foregroundCap
    }
    if (cap != AUTO_HEIGHT && _quality.value.held == null) {
        recordPreparation(
            _preparation.value.readiness,
            "quality-decision",
            "cap=${cap}p mode=$mode throughputKbps=$lastWarmThroughputKbps metered=${AppSettings.meteredConnection.value}",
            officialVideoId = videoId,
            cap = cap,
        )
    }
    return cap
}

/** A refusal from googlevideo itself, as opposed to a decoder or network failure. */
internal fun MusicVideoEngine.isRefusal(error: PlaybackException): Boolean =
    generateSequence<Throwable>(error) { it.cause }
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .any { it.responseCode in REFUSAL_CODES }

/** What the first-frame watchdog does when its wait expires. */
internal enum class WatchdogAction {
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
    bufferingProgressing: Boolean,
    extensionsUsed: Int,
    retries: Int,
    hasNextCap: Boolean,
    nextCapCached: Boolean,
    ladderSize: Int,
): WatchdogAction = when {
    bufferingProgressing && extensionsUsed < WATCHDOG_MAX_EXTENSIONS ->
        WatchdogAction.Wait
    retries < ladderSize && hasNextCap ->
        if (nextCapCached) WatchdogAction.StepDownCached
        else WatchdogAction.StepDownResolve
    retries == 0 -> WatchdogAction.RetryFresh
    else -> WatchdogAction.GiveUp
}
