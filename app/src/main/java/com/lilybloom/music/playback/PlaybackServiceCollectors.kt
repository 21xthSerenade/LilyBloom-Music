package com.lilybloom.music.playback

import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.playback.dsd.DsdExtractorsFactory
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.R
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.Http
import com.lilybloom.music.auth.SignedIn
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.permits
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import com.lilybloom.music.ui.player.KaraokeStatus
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.widget.MediaWidget
import com.lilybloom.music.widget.MediaWidgetSnapshot
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException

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
                if (onWatch) WATCH_SESSION_FOREGROUND_MS else DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS,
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
        SignedIn.state(this)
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

