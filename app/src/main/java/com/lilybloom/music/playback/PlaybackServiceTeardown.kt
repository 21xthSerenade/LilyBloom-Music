package com.lilybloom.music.playback

import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.stats.ListeningRecorder
import com.lilybloom.music.data.scrobbling.ResonanceManager
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal fun PlaybackService.destroyService() {
    runCatching { unregisterReceiver(carConnectionReceiver) }
    runCatching { unregisterReceiver(ambientScreenReceiver) }
    AmbientFullScreen.cancel(this)
    crossfade?.cancelAutoMixVisual()
    invalidateQueueUndo()
    queueUndoRestoreBatch = null
    queueUndoMutationSettled = null
    WearBridge.attachStreams(null)
    WearBridge.releaseSpeaker()
    CastController.detach(castPlayback)
    castPlayback.release()
    closeAudioEffectSession()
    bluetoothTracker.stop()
    audioManager?.unregisterAudioDeviceCallback(outputDeviceCallback)
    partySync?.stop()
    partySync = null
    player?.let {
        saveQueueSnapshot(it)
        savePlaybackState(it)
    }
    publishWidgetState(playing = false)
    lyricsTickerJob?.cancel()
    lyricsTickerJob = null
    serviceLyricsJob?.cancel()
    serviceLyricsJob = null
    serviceLyrics = null
    cancelPrefetch()
    trackAnalyzer.release()
    loudnessRetryJob?.cancel()
    PlaybackTracker.onPlaybackFinished(
        player?.currentPosition?.div(1000) ?: lastPositionSeconds,
    )
    val lastSong = listenBrainzSong
    if (lastSong != null && listenBrainzStartMs > 0L) {
        val lbEnabled =
            AppSettings.scrobblingAvailable && AppSettings.listenBrainzEnabled.value
        val lbToken = AppSettings.listenBrainzToken.value
        if (lbEnabled && lbToken.isNotBlank()) {
            val lastStart = listenBrainzStartMs
            val lastDuration = player?.duration?.takeIf { it > 0 }
            CoroutineScope(Dispatchers.IO).launch {
                ScrobbleRetry.submitListenBrainz(
                    song = lastSong,
                    startMs = lastStart,
                    endMs = System.currentTimeMillis(),
                    durationMs = lastDuration,
                    primaryArtistOnly = AppSettings.listenBrainzPrimaryArtistOnly.value,
                )
            }
        }
        if (AppSettings.scrobblingAvailable && AppSettings.resonanceEnabled.value &&
            ResonanceManager.isConfigured(
                AppSettings.resonanceServer.value,
                AppSettings.resonanceUsername.value,
                AppSettings.resonanceApiKey.value,
            ) &&
            !resonanceAlreadyCounted(listenBrainzStartMs) &&
            (player?.currentPosition ?: 0L) >= ResonanceManager.thresholdMs(
                player?.duration?.takeIf { it > 0 } ?: 0L,
                AppSettings.resonanceThresholdPercent.value,
            )
        ) {
            val lastStart = listenBrainzStartMs
            val lastDuration = player?.duration?.takeIf { it > 0 }
            CoroutineScope(Dispatchers.IO).launch {
                ScrobbleRetry.submitResonance(
                    song = lastSong,
                    startMs = lastStart,
                    endMs = System.currentTimeMillis(),
                    durationMs = lastDuration,
                    primaryArtistOnly = AppSettings.resonancePrimaryArtistOnly.value,
                )
            }
        }
    }
    scrobbleManager?.destroy()
    scrobbleManager = null
    resonanceThresholdJob?.cancel()
    resonanceThresholdJob = null
    ListeningRecorder.onStopped()
    discordRpc?.let { rpc ->
        discordRpc = null
        val wasUp = discordPresenceUp
        discordPresenceUp = false
        CoroutineScope(Dispatchers.IO).launch {
            withTimeoutOrNull(DISCORD_TEARDOWN_TIMEOUT_MS) {
                if (wasUp) runCatching { rpc.close() }
            }
            runCatching { rpc.closeRPC() }
        }
    }
    scope.cancel()
    QueueShuffle.isCrossfadeTransitioning = null
    crossfade?.release()
    crossfade = null
    mediaSession?.release()
    mediaSession = null
    if (StableSessionPlayer.running === sessionFacade) StableSessionPlayer.running = null
    player?.removeListener(playbackListener)
    player?.removeAnalyticsListener(formatListener)
    player?.release()
    player = null
    spare?.release()
    spare = null
    AudioOutputStatus.reset()
    NerdStats.forgetLastSession()
    localBitrateCache.clear()
    measuredBitrateCache.clear()
}
