@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

internal const val VIDEO_SYNC_SETTLING_MS = 250L

internal fun shouldSettleVideoSync(
    firstFrameAtMs: Long,
    nowMs: Long,
    settledGeneration: Int,
    generation: Int,
): Boolean = firstFrameAtMs > 0L && settledGeneration != generation &&
    nowMs - firstFrameAtMs >= VIDEO_SYNC_SETTLING_MS

internal fun inVideoSyncSettling(firstFrameAtMs: Long, nowMs: Long): Boolean =
    firstFrameAtMs > 0L && nowMs - firstFrameAtMs < VIDEO_SYNC_SETTLING_MS

internal fun MusicVideoEngine.startSync() {
    if (syncJob?.isActive == true) return
    syncJob = scope.launch {
        while (isActive) {
            sync()
            delay(SYNC_EVERY_MS)
        }
    }
}

/** Holds the picture to the audio: same play state, same rate, the same moment. */
internal fun MusicVideoEngine.sync() {
    val audio = controller ?: return
    val exo = player ?: return
    if (!sourceIsCurrent() || exo.playbackState == Player.STATE_IDLE || exo.playbackState == Player.STATE_ENDED) return
    val speed = audio.playbackParameters.speed
    // Musical position in the picture's cut, not the raw source clock:
    // an instrumental intro must not start the picture early.
    val audioPos = audioPositionMs()
    val now = System.currentTimeMillis()
    if (!audio.isPlaying) {
        exo.playWhenReady = false
        setSpeed(exo, speed)
        if (_shownVideoId.value == loadedId &&
            abs(exo.currentPosition - audioPos) > 40L && now - lastSeekAt > 120L
        ) seek(exo, audioPos)
        return
    }
    if (musicalHoldMs() > 0L) {
        // Target content has not begun: hold its first frame paused
        // while the Audio master clock crosses the intro/gap.
        exo.playWhenReady = false
        setSpeed(exo, speed)
        if (abs(exo.currentPosition - audioPos) > 40L && now - lastSeekAt > 120L) {
            seek(exo, audioPos)
        }
        return
    }
    exo.playWhenReady = true
    if (_shownVideoId.value != loadedId) return
    if (exo.playbackState == Player.STATE_BUFFERING) return
    val settlingNow = android.os.SystemClock.elapsedRealtime()
    if (shouldSettleVideoSync(firstFrameAtMs, settlingNow, syncSettledGeneration, loadGeneration)) {
        syncSettledGeneration = loadGeneration
        recordPreparation(
            VideoReadiness.FIRST_FRAME_RENDERED,
            "sync-settled",
            "driftMs=${exo.currentPosition - audioPos}",
            officialVideoId = loadedId,
        )
    }
    val drift = exo.currentPosition - audioPos
    if (inVideoSyncSettling(firstFrameAtMs, settlingNow) && abs(drift) <= SEEK_DRIFT_MS) {
        setSpeed(exo, speed)
        return
    }
    if (abs(drift) > SEEK_DRIFT_MS) {
        if (now - lastSeekAt > SEEK_COOLDOWN_MS) seek(exo, audioPos + seekLeadMs)
        return
    }
    val nudge = if (abs(drift) > IGNORE_DRIFT_MS) (-drift / 1000f).coerceIn(-0.25f, 0.25f) else 0f
    setSpeed(exo, speed * (1f + nudge))
}

internal fun MusicVideoEngine.seek(exo: ExoPlayer, positionMs: Long) {
    lastSeekAt = System.currentTimeMillis()
    seekStartedAt = lastSeekAt
    exo.seekTo(positionMs.coerceAtLeast(0L))
}

internal fun MusicVideoEngine.setSpeed(exo: ExoPlayer, speed: Float) {
    if (abs(exo.playbackParameters.speed - speed) > 0.005f) {
        exo.playbackParameters = PlaybackParameters(speed)
    }
}
