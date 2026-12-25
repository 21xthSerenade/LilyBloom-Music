package com.lilybloom.music.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.widget.Toast
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import com.lilybloom.music.data.TelemetryProvenance
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.core.net.toUri
import androidx.core.app.NotificationManagerCompat
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.guava.future
import com.lilybloom.music.playback.audio.DspChain
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.playback.cast.CastPlayback
import com.lilybloom.music.playback.cast.CastSink
import com.lilybloom.music.playback.cast.RemoteSpeaker
import com.lilybloom.music.playback.cast.Speakers
import com.lilybloom.music.playback.cast.CastStream
import com.lilybloom.music.playback.audio.PrecisionAudioSink
import com.lilybloom.music.playback.dsd.DsdExtractorsFactory
import com.lilybloom.music.playback.audio.DirectAudioProbe
import com.lilybloom.music.playback.audio.OutputNegotiator
import com.lilybloom.music.playback.audio.PcmEncoding
import com.lilybloom.music.playback.audio.SourceDescriptor
import com.lilybloom.music.playback.audio.bitperfect.AndroidIdleReleaseScheduler
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectAudioSink
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectRoutingSink
import com.lilybloom.music.playback.audio.bitperfect.DacVolume
import com.lilybloom.music.playback.audio.bitperfect.usb.UsbDirectDevices
import com.lilybloom.music.playback.audio.bluetooth.BluetoothAudioTracker
import com.lilybloom.music.playback.audio.bluetooth.BluetoothTelemetry
import com.lilybloom.music.MainActivity
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.partyQueueIndexOf
import com.lilybloom.music.data.listentogether.partyUpcomingAfter
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.model.NOTIFICATION_ART_PX
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.BrowseItem
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.model.youTubeThumbnailFallback
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.download.Downloads
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong
import com.lilybloom.music.data.Http
import com.lilybloom.music.auth.SignedIn
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.discord.DiscordRPC
import com.lilybloom.music.data.discord.discordAudioQualityLine
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.stats.ListeningRecorder
import com.lilybloom.music.data.innertube.PlayerClient
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import com.lilybloom.music.data.remote.RemoteArtworkStore
import com.lilybloom.music.data.scrobbling.LastFM
import com.lilybloom.music.data.scrobbling.ListenBrainzManager
import com.lilybloom.music.data.scrobbling.ResonanceManager
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.scrobbling.ScrobbleManager
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.data.settings.permits
import com.lilybloom.music.data.settings.EqualizerMode
import com.lilybloom.music.data.settings.OutputPcmMode
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import com.lilybloom.music.playback.smart.VersionAudioAligner
import com.lilybloom.music.ui.player.KaraokeStatus
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.hapticsFor
import com.lilybloom.music.ui.player.discardBlockedAutoMixAmbient
import com.lilybloom.music.ui.player.prefetchAutoMixArtwork
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.widget.MediaWidget
import com.lilybloom.music.widget.MediaWidgetSnapshot
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import com.lilybloom.music.playback.karaoke.KaraokeMasks
import com.lilybloom.music.playback.karaoke.TrackMasks
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.util.Locale
import java.util.UUID


internal data class ScrobblingSnapshot(
    val lastfmEnabled: Boolean,
    val scrobbleEnabled: Boolean,
    val nowPlaying: Boolean,
    val primaryArtistOnly: Boolean,
    val sessionKey: String,
    val apiKey: String,
    val secret: String,
    val endpoint: String,
    val minDuration: Int,
    val delayPercent: Float,
    val delaySeconds: Int,
)

internal fun PlaybackService.observeScrobbling() {
    scope.launch {
        combine<Any, ScrobblingSnapshot>(
            AppSettings.lastfmEnabled,
            AppSettings.lastfmScrobbleEnabled,
            AppSettings.lastfmNowPlaying,
            AppSettings.lastfmPrimaryArtistOnly,
            AppSettings.lastfmSessionKey,
            AppSettings.lastfmApiKey,
            AppSettings.lastfmSecret,
            AppSettings.lastfmEndpoint,
            AppSettings.scrobbleMinDuration,
            AppSettings.scrobbleDelayPercent,
            AppSettings.scrobbleDelaySeconds,
        ) { values ->
            ScrobblingSnapshot(
                lastfmEnabled = values[0] as Boolean,
                scrobbleEnabled = values[1] as Boolean,
                nowPlaying = values[2] as Boolean,
                primaryArtistOnly = values[3] as Boolean,
                sessionKey = values[4] as String,
                apiKey = values[5] as String,
                secret = values[6] as String,
                endpoint = values[7] as String,
                minDuration = values[8] as Int,
                delayPercent = values[9] as Float,
                delaySeconds = values[10] as Int,
            )
        }.collectLatest { snapshot ->
            val shouldEnable = AppSettings.scrobblingAvailable &&
                snapshot.lastfmEnabled &&
                snapshot.scrobbleEnabled &&
                snapshot.sessionKey.isNotBlank() &&
                snapshot.apiKey.isNotBlank() &&
                snapshot.secret.isNotBlank()

            if (!shouldEnable) {
                scrobbleManager?.destroy()
                scrobbleManager = null
                return@collectLatest
            }

            LastFM.configure(
                endpoint = snapshot.endpoint.ifBlank { LastFM.DEFAULT_API_ENDPOINT },
                apiKey = snapshot.apiKey,
                secret = snapshot.secret,
                sessionKey = snapshot.sessionKey,
            )
            val manager = scrobbleManager ?: ScrobbleManager(scope).also {
                scrobbleManager = it
            }
            manager.minSongDuration = snapshot.minDuration
            manager.scrobbleDelayPercent = snapshot.delayPercent
            manager.scrobbleDelaySeconds = snapshot.delaySeconds
            manager.useNowPlaying = snapshot.nowPlaying
            manager.usePrimaryArtistOnly = snapshot.primaryArtistOnly

            player?.let { exoPlayer ->
                if (exoPlayer.isPlaying) {
                    manager.onPlayerStateChanged(
                        isPlaying = true,
                        song = exoPlayer.currentMediaItem?.toSong(),
                        durationMs = exoPlayer.duration.takeIf { it > 0 },
                    )
                }
            }
        }
    }
}

/** Keeps the gateway connection in step with the settings that decide whether there should. */
internal fun PlaybackService.observeDiscord() {
    scope.launch {
        combine(
            AppSettings.discordToken,
            AppSettings.discordRpcEnabled,
        ) { token, enabled -> token.takeIf { enabled && it.isNotBlank() } }
            .distinctUntilChanged()
            .collectLatest { token ->
                discordUpdateJob?.cancel()
                discordRpc?.let { rpc ->
                    val wasUp = discordPresenceUp
                    discordPresenceUp = false
                    withContext(Dispatchers.IO + NonCancellable) {
                        withTimeoutOrNull(DISCORD_TEARDOWN_TIMEOUT_MS) {
                            if (wasUp) runCatching { rpc.close() }
                        }
                        runCatching { rpc.closeRPC() }
                    }
                }
                discordRpc = null

                if (token == null) return@collectLatest
                discordRpc = DiscordRPC(this@observeDiscord, token)
                player?.takeIf { it.isPlaying }?.let({ pushDiscordPresence(it) })
            }
    }

    scope.launch {
        combine<Any, List<Any>>(
            AppSettings.discordUseDetails,
            AppSettings.discordStatus,
            AppSettings.discordActivityType,
            AppSettings.discordActivityName,
            AppSettings.discordButton1Text,
            AppSettings.discordButton1Visible,
            AppSettings.discordButton2Text,
            AppSettings.discordButton2Visible,
            AppSettings.playbackSpeed,
        ) { it.toList() }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                player?.takeIf { p -> p.isPlaying }?.let({ pushDiscordPresence(it) })
            }
    }

    scope.launch {
        combine(
            NerdStats.current,
            AppSettings.discordShowAudioQuality,
        ) { stats, enabled ->
            discordAudioQualityLine(stats).takeIf { enabled }
        }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                player?.takeIf { p -> p.isPlaying }?.let({ pushDiscordPresence(it) })
            }
    }

    scope.launch {
        AppSettings.meteredConnection
            .drop(1)
            .collect { metered ->
                if (metered == null) return@collect
                val rpc = discordRpc ?: return@collect
                withContext(Dispatchers.IO) { runCatching { rpc.wakeUp() } }
                if (discordPresenceUp) {
                    player?.takeIf { p -> p.isPlaying }?.let({ pushDiscordPresence(it) })
                }
            }
    }
}

/** Publishes the track [exoPlayer] is on as the user's Discord presence. */
internal fun PlaybackService.pushDiscordPresence(exoPlayer: ExoPlayer) {
    val rpc = discordRpc ?: return
    val song = exoPlayer.currentMediaItem?.toSong() ?: return
    val positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
    val durationMs = exoPlayer.duration.takeIf { it > 0 } ?: 0L
    val speed = AppSettings.playbackSpeed.value
    val audioQuality = discordAudioQualityLine(NerdStats.current.value)
        .takeIf { AppSettings.discordShowAudioQuality.value }

    discordUpdateJob?.cancel()
    discordPresenceUp = true
    discordUpdateJob = scope.launch(Dispatchers.IO) {
        rpc.updateSong(
            song = song,
            currentPlaybackTimeMillis = positionMs,
            durationMillis = durationMs,
            playbackSpeed = speed,
            useDetails = AppSettings.discordUseDetails.value,
            status = AppSettings.discordStatus.value,
            button1Text = AppSettings.discordButton1Text.value,
            button1Visible = AppSettings.discordButton1Visible.value,
            button2Text = AppSettings.discordButton2Text.value,
            button2Visible = AppSettings.discordButton2Visible.value,
            activityType = AppSettings.discordActivityType.value,
            activityName = AppSettings.discordActivityName.value,
            audioQuality = audioQuality,
        ).onFailure {
            TrackLog.d("LilyBloom Music", "Discord presence failed: ${it.message}", about = song.videoId)
        }
    }
}

/** Takes the presence down but leaves the socket up. */
internal fun PlaybackService.clearDiscordPresence() {
    val rpc = discordRpc ?: return
    if (!discordPresenceUp) return
    discordPresenceUp = false
    discordUpdateJob?.cancel()
    discordUpdateJob = scope.launch(Dispatchers.IO) {
        runCatching { rpc.close() }
    }
}

/** Submits a finished ListenBrainz listen, but only if the service is actually scrobbling. */
internal fun PlaybackService.submitListenBrainzFinished(song: Song, startMs: Long, durationMs: Long?) {
    val lbEnabled = AppSettings.scrobblingAvailable && AppSettings.listenBrainzEnabled.value
    val lbToken = AppSettings.listenBrainzToken.value
    if (!lbEnabled || lbToken.isBlank()) return
    val endMs = System.currentTimeMillis()
    scope.launch {
        ScrobbleRetry.submitListenBrainz(
            song = song,
            startMs = startMs,
            endMs = endMs,
            durationMs = durationMs,
            primaryArtistOnly = AppSettings.listenBrainzPrimaryArtistOnly.value,
        )
    }
}

/** Sends a ListenBrainz "now playing" update for the current track. */
internal fun PlaybackService.submitListenBrainzPlayingNow(song: Song, positionMs: Long, durationMs: Long?) {
    val lbEnabled = AppSettings.scrobblingAvailable && AppSettings.listenBrainzEnabled.value
    val lbToken = AppSettings.listenBrainzToken.value
    if (!lbEnabled || lbToken.isBlank()) return
    scope.launch {
        ListenBrainzManager.submitPlayingNow(lbToken, song, positionMs, durationMs, AppSettings.listenBrainzPrimaryArtistOnly.value)
    }
}

/** Queues a finished Resonance listen, but only if the service is actually scrobbling to a. */
internal fun PlaybackService.submitResonanceFinished(song: Song, startMs: Long, durationMs: Long?) {
    if (!isResonanceScrobbling()) return
    val endMs = System.currentTimeMillis()
    scope.launch {
        ScrobbleRetry.submitResonance(
            song = song,
            startMs = startMs,
            endMs = endMs,
            durationMs = durationMs,
            primaryArtistOnly = AppSettings.resonancePrimaryArtistOnly.value,
        )
    }
}

/** Sends a Resonance "now playing" update for the current track. */
internal fun PlaybackService.submitResonancePlayingNow(song: Song, positionMs: Long, durationMs: Long?) {
    if (!isResonanceScrobbling()) return
    val server = AppSettings.resonanceServer.value
    val username = AppSettings.resonanceUsername.value
    val apiKey = AppSettings.resonanceApiKey.value
    scope.launch {
        ResonanceManager.submitPlayingNow(
            server,
            username,
            apiKey,
            song,
            positionMs,
            durationMs,
            AppSettings.resonancePrimaryArtistOnly.value,
        )
    }
    scheduleResonanceThreshold(song, positionMs, durationMs)
}

/** Arms the percentage-threshold scrobble: once [AppSettings.resonanceThresholdPercent] of. */
internal fun PlaybackService.scheduleResonanceThreshold(song: Song, positionMs: Long, durationMs: Long?) {
    if (!isResonanceScrobbling()) return
    if (resonanceAlreadyCounted(listenBrainzStartMs)) return
    resonanceThresholdJob?.cancel()
    val thresholdMs =
        ResonanceManager.thresholdMs(
            durationMs ?: 0L,
            AppSettings.resonanceThresholdPercent.value,
        )
    if (thresholdMs < 0) {
        resonanceThresholdJob =
            scope.launch {
                delay(RESONANCE_THRESHOLD_RETRY_MS)
                val current = player?.currentMediaItem?.toSong() ?: return@launch
                if (current.videoId != song.videoId) return@launch
                scheduleResonanceThreshold(
                    current,
                    player?.currentPosition ?: 0L,
                    player?.duration?.takeIf { it > 0 },
                )
            }
        return
    }
    val remaining = thresholdMs - positionMs.coerceAtLeast(0L)
    if (remaining <= 0) {
        fireResonanceThreshold(song)
        return
    }
    resonanceThresholdJob =
        scope.launch {
            delay(remaining)
            val current = player?.currentMediaItem?.toSong()
            val pos = player?.currentPosition ?: 0L
            if (current?.videoId == song.videoId && pos >= thresholdMs) {
                fireResonanceThreshold(song)
            } else if (current?.videoId == song.videoId) {
                scheduleResonanceThreshold(song, pos, player?.duration?.takeIf { it > 0 })
            }
        }
}

internal fun PlaybackService.fireResonanceThreshold(song: Song) {
    val startMs = listenBrainzStartMs
    if (startMs <= 0L || resonanceAlreadyCounted(startMs)) return
    resonanceCountedStartMs = startMs
    submitResonanceFinished(song, startMs, listenBrainzDurationMs)
}

internal fun PlaybackService.isResonanceScrobbling(): Boolean =
    AppSettings.scrobblingAvailable &&
        AppSettings.resonanceEnabled.value &&
        ResonanceManager.isConfigured(
            AppSettings.resonanceServer.value,
            AppSettings.resonanceUsername.value,
            AppSettings.resonanceApiKey.value,
        )
