@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.ui.player.MusicVideoDiagnosticsUi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Whether [player]'s callbacks right now belong to the current source. */
internal fun MusicVideoEngine.sourceIsCurrent(): Boolean =
    loadedId != null && sourceGeneration == sourceEpoch

/** Bounds every remembered-video collection; eldest entries drop first. */
internal fun MusicVideoEngine.trimRemembered() {
    while (streams.size > VideoLifecyclePolicy.MAX_CACHED_STREAMS) {
        streams.remove(streams.keys.first())
    }
    val cap = VideoLifecyclePolicy.MAX_REMEMBERED_VIDEOS
    while (noPicture.size > cap) noPicture.remove(noPicture.first())
    while (ageGated.size > cap) ageGated.remove(ageGated.first())
    while (networkRetried.size > cap) networkRetried.remove(networkRetried.first())
    while (watchdogRetried.size > cap) watchdogRetried.remove(watchdogRetried.keys.first())
    while (refused.size > cap) refused.remove(refused.keys.first())
    while (stepDown.size > cap) stepDown.remove(stepDown.keys.first())
    while (runtimeRecovered.size > cap) runtimeRecovered.remove(runtimeRecovered.first())
}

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
        append("\nphase=").append(phase)
        append(" resolveTimeoutMs=").append(VideoLifecyclePolicy.RESOLVE_TIMEOUT_MS)
        append(" firstFrameTimeoutMs=").append(VideoLifecyclePolicy.FIRST_FRAME_TIMEOUT_MS)
        append(" bufferBytesCap=").append(playerBufferBytes)
        append(" surfaces=").append(surfaces.map { it.priority }.toString())
        append(" frameOnSurface=").append(_frameOn.value != null)
        append("\ndecoderState=").append(exo?.playbackState ?: -1)
        append(" playWhenReady=").append(exo?.playWhenReady)
        append(" bufferedMs=").append(exo?.bufferedPosition ?: -1L)
        append(" videoSize=").append(exo?.videoSize?.width).append("x")
        append(exo?.videoSize?.height)
        append("\nreplaceVideo=").append(AppSettings.preferMusicOnly.value)
        append(" disableArtistVideo=").append(AppSettings.disableArtistVideo.value)
    }
    val next = MusicVideoDiagnosticsUi(videoId, stage, text)
    if (_diagnostics.value != next) _diagnostics.value = next
    TrackLog.w(TAG, "video diag [$stage] $detail", about = videoId)
}

/** Frame proof for the current source epoch, from the player itself. */
internal fun MusicVideoEngine.onFrameProven() {
    if (!sourceIsCurrent() || surfaces.isEmpty()) return
    val view = top() ?: return
    val firstForEpoch = frameSourceEpoch != sourceEpoch
    frameSourceEpoch = sourceEpoch
    phase = VideoLifecyclePolicy.Phase.Shown
    if (_frameOn.value !== view) _frameOn.value = view
    if (_shownVideoId.value != loadedId) _shownVideoId.value = loadedId
    if (firstForEpoch) {
        loadedId?.let { diag(it, "first-frame", "frame rendered ${player?.videoSize?.width}x${player?.videoSize?.height}") }
        val shownHeight = VideoLifecyclePolicy.shownQualityHeight(
            true, player?.videoSize?.height?.takeIf { it > 0 } ?: pendingQualityHeight,
        )
        if (shownHeight != null) {
            _quality.value = _quality.value.copy(activeHeight = shownHeight)
        }
        playBudgetId = null
        playDeadlineMs = 0L
        loadedId?.let { watchdogRetried.remove(it) }
        // Surface priority may have changed while this stream resolved.
        scheduleCapReevaluation()
    }
    firstFrameWatchdogJob?.cancel()
    firstFrameWatchdogJob = null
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
    runtimeRecovered.remove(id)
    stepDown.remove(id)
    refused.remove(id)
    if (playBudgetId == id) {
        playBudgetId = null
        playDeadlineMs = 0L
    }
    if (id in _unavailable.value) _unavailable.value = _unavailable.value - id
}

/** One bounded recovery: HD fresh profile first, then one step down. */
internal fun MusicVideoEngine.recoverVideo(id: String, reason: String): Boolean {
    val attempt = watchdogRetried[id] ?: 0
    val nextCap = VideoLifecyclePolicy.recoveryCap(loadedCap, attempt)
    val remaining = VideoLifecyclePolicy.remainingBudgetMs(
        playDeadlineMs, System.currentTimeMillis(),
    )
    if (nextCap == null || remaining < 2_500L || surfaces.isEmpty()) return false
    watchdogRetried[id] = attempt + 1
    loadedProfile?.let { refused.getOrPut(id) { LinkedHashSet() } += it }
    if (nextCap < loadedCap) stepDown[id] = nextCap
    streams.remove(id)
    TrackLog.w(
        TAG,
        "video: $reason; recovery ${attempt + 1} at ${nextCap}p, ${remaining}ms left",
        about = id,
    )
    load(id)
    return true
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
    // A null with no current item is a transient unknown (swap, attach
    // race), not a verdict: it must not erase the held intent.
    val itemKnown = controller?.currentMediaItem != null
    if (explicitIntent && raw != null) {
        // The listener or session asked again: a settled no-picture
        // verdict for this play no longer stands.
        lastWantedId = raw.videoId
        forgetVerdict(raw.videoId)
    } else if ((newPlay || raw?.videoId != lastWantedId) &&
        (raw != null || itemKnown)
    ) {
        lastWantedId = raw?.videoId
        raw?.let { forgetVerdict(it.videoId) }
    }
    val song = if (surfaces.isEmpty()) null else wanted(raw)
    if (song == null) {
        retainLoaded()
        return
    }
    releaseJob?.cancel()
    releaseJob = null
    if (song.videoId == loadedId) {
        when {
            loadJob?.isActive == true && inFlightId == song.videoId -> Unit
            needsReload || deferredLoadId == song.videoId -> {
                deferredLoadId = null
                load(song.videoId)
            }
            // Intent survived but its source did not (cancelled resolve,
            // released player): reload instead of resuming nothing.
            !sourceIsCurrent() ||
                player?.playbackState == Player.STATE_IDLE -> load(song.videoId)
            capFor(song.videoId) != loadedCap && sourceIsCurrent() ->
                scheduleCapReevaluation()
            else -> resumeInPlace()
        }
        return
    }
    if (loadJob?.isActive == true && inFlightId == song.videoId) return
    deferredLoadId = null
    load(song.videoId)
}

/** Reattach with a prepared source: resume once, no duplicate prepare. */
internal fun MusicVideoEngine.resumeInPlace() {
    if (surfaces.isEmpty() || !sourceIsCurrent()) return
    val exo = player ?: return
    if (exo.playbackState != Player.STATE_IDLE && exo.playbackState != Player.STATE_ENDED) {
        exo.playWhenReady = controller?.isPlaying == true
    }
    if (frameSourceEpoch != sourceEpoch) {
        phase = VideoLifecyclePolicy.Phase.Prepared
        armFirstFrameWatchdog()
    } else {
        phase = VideoLifecyclePolicy.Phase.Shown
    }
    startSync()
    sync()
}

/** Debounced upgrade, hysteresis-delayed downgrade; rechecked on fire. */
internal fun MusicVideoEngine.scheduleCapReevaluation() {
    val id = loadedId ?: return
    if (surfaces.isEmpty() || !sourceIsCurrent()) return
    val suppressedUntil = if (capFallbackId == id && capFallbackCap == capFor(id)) {
        capFallbackUntilMs
    } else {
        0L
    }
    val delayMs = VideoLifecyclePolicy.capChangeDelayMs(
        loadedCap, capFor(id), suppressedUntil, System.currentTimeMillis(), phase,
    ) ?: return
    capChangeJob?.cancel()
    capChangeJob = scope.launch {
        delay(delayMs)
        if (surfaces.isEmpty() || loadedId != id || !sourceIsCurrent()) return@launch
        if (rawWanted()?.videoId != id) return@launch
        if (loadJob?.isActive == true) return@launch
        val desired = capFor(id)
        val until = if (capFallbackId == id && capFallbackCap == desired) {
            capFallbackUntilMs
        } else {
            0L
        }
        if (VideoLifecyclePolicy.capChangeDelayMs(
                loadedCap, desired, until, System.currentTimeMillis(), phase,
            ) == null
        ) return@launch
        load(id)
    }
}

/** The height asked for: the held one, else what Auto opens at for this connection. */
internal fun MusicVideoEngine.capFor(videoId: String): Int {
    if (surfaces.isNotEmpty() && surfaces.all { it.priority == 0 }) {
        // A shown HD stream stays HD in mini; collapsing must not reload.
        return if (loadedId == videoId && phase == VideoLifecyclePolicy.Phase.Shown &&
            loadedCap > MINI_HEIGHT
        ) {
            loadedCap
        } else {
            MINI_HEIGHT
        }
    }
    val metered = AppSettings.meteredConnection.value == true
    val auto = if (metered) METERED_HEIGHT else AUTO_HEIGHT
    val ceiling = stepDown[videoId]
    val held = _quality.value.held ?: return if (ceiling != null) minOf(auto, ceiling) else auto
    return if (ceiling != null) minOf(held, ceiling) else held
}

/** A refusal from googlevideo itself, as opposed to a decoder or network failure. */
internal fun MusicVideoEngine.isRefusal(error: PlaybackException): Boolean =
    generateSequence<Throwable>(error) { it.cause }
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .any { it.responseCode in REFUSAL_CODES }
