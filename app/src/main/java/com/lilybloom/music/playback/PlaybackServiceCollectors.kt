package com.lilybloom.music.playback

import androidx.media3.session.MediaSessionService
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.auth.SignedIn
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.permits
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.ui.player.KaraokeStatus
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal fun PlaybackService.launchServiceCollectors() {
    scope.launch {
        QueueShuffle.enabled
            .collectLatest { enabled ->
                refreshCustomLayouts()
                publishWidgetState()
                activeSessionPlayer?.onShuffleChanged(enabled)
            }
    }
    scope.launch {
        WearBridge.watchSession.collect { onWatch ->
            setForegroundServiceTimeoutMs(
                if (onWatch) WATCH_SESSION_FOREGROUND_MS else MediaSessionService.DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS,
            )
        }
    }
    scope.launch {
        combine(AppSettings.karaokeEnabled, AppSettings.karaokeMix) { _, _ -> }.collectLatest {
            syncKaraoke()
            while (AppSettings.karaokeEnabled.value) {
                publishKaraoke()
                delay(KARAOKE_TICK_MS)
            }
            AppSettings.karaokeStatus.value = KaraokeStatus.Off
        }
    }
    scope.launch {
        SignedIn.state(this@launchServiceCollectors)
            .drop(1)
            .collectLatest {
                refreshCustomLayouts()
                publishWidgetState()
            }
    }
    scope.launch {
        LikeState.overrides
            .map { it[player?.currentMediaItem?.mediaId] }
            .distinctUntilChanged()
            .collectLatest {
                refreshCustomLayouts()
                publishWidgetState()
            }
    }
    scope.launch {
        OfflinePlaylists.liked
            .map { liked -> player?.currentMediaItem?.toSong()?.localUri?.let { it in liked } }
            .distinctUntilChanged()
            .collectLatest {
                refreshCustomLayouts()
                publishWidgetState()
            }
    }

    bluetoothTracker.start()
    scope.launch {
        bluetoothTracker.telemetry
            .map { it.copy(lastUpdatedMs = 0L, selectableCodecs = emptyList()) }
            .distinctUntilChanged()
            .collect { requestOutputReconfiguration() }
    }
    scope.launch {
        var previous = AppSettings.effectiveAudioQuality
        combine(
            AppSettings.audioQualityWifi,
            AppSettings.audioQualityCellular,
            AppSettings.meteredConnection,
            AppSettings.streamCeilingOverride,
        ) { _, _, _, _ -> AppSettings.effectiveAudioQuality }
            .distinctUntilChanged()
            .collect { ceiling ->
                val lost = SourceKind.entries.filter { previous.permits(it) && !ceiling.permits(it) }
                previous = ceiling
                if (lost.isNotEmpty()) onCeilingLowered(ceiling, lost)
            }
    }
}

