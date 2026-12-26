@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package com.lilybloom.music.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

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
    if (surfaces.isEmpty()) {
        exo.playWhenReady = false
        return
    }
    if (!sourceIsCurrent() || exo.playbackState == Player.STATE_IDLE) return
    val speed = audio.playbackParameters.speed
    val audioPos = audio.currentPosition
    val now = System.currentTimeMillis()
    if (exo.playbackState == Player.STATE_ENDED) {
        val decision = VideoLifecyclePolicy.endedRevive(
            audioPositionMs = audioPos,
            videoDurationMs = exo.duration,
            surfaceCount = surfaces.size,
            attempts = endedReviveAttempts,
            lastReviveAtMs = lastEndedReviveAt,
            nowMs = now,
        )
        if (decision == VideoLifecyclePolicy.EndedRevive.Revive) {
            endedReviveAttempts++
            lastEndedReviveAt = now
            exo.seekTo(
                VideoLifecyclePolicy.endedReviveTargetMs(audioPos, exo.duration),
            )
            exo.prepare()
            exo.playWhenReady = audio.isPlaying
        }
        return
    }
    if (!audio.isPlaying) {
        exo.playWhenReady = false
        setSpeed(exo, speed)
        val drift = exo.currentPosition - audioPos
        if (_shownVideoId.value == loadedId && abs(drift) > 40L &&
            seekGate.canSyncSeek(now, playing = false, driftMs = drift)
        ) syncSeek(exo, audioPos, now)
        return
    }
    exo.playWhenReady = true
    if (_shownVideoId.value != loadedId) return
    if (exo.playbackState == Player.STATE_BUFFERING) return
    val drift = exo.currentPosition - audioPos
    if (abs(drift) > SEEK_DRIFT_MS) {
        if (seekGate.canSyncSeek(now, playing = true, driftMs = drift)) {
            syncSeek(exo, audioPos + seekLeadMs, now)
        }
        return
    }
    val nudge = if (abs(drift) > IGNORE_DRIFT_MS) (-drift / 1000f).coerceIn(-0.1f, 0.1f) else 0f
    setSpeed(exo, speed * (1f + nudge))
}

internal fun MusicVideoEngine.syncSeek(exo: ExoPlayer, positionMs: Long, nowMs: Long) {
    seekGate.onSyncSeek(nowMs)
    exo.seekTo(positionMs.coerceAtLeast(0L))
}

internal fun MusicVideoEngine.setSpeed(exo: ExoPlayer, speed: Float) {
    if (abs(exo.playbackParameters.speed - speed) > 0.005f) {
        exo.playbackParameters = PlaybackParameters(speed)
    }
}
