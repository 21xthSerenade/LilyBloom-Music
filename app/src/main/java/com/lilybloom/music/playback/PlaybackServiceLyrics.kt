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

internal fun PlaybackService.clearServiceLyrics() {
    serviceLyricsJob?.cancel()
    serviceLyricsJob = null
    serviceLyricsJobFor = null
    serviceLyrics = null
    serviceLyricsFor = null
    serviceLyricsPairFrom = null
    serviceLyricsKey = null
    serviceLyricsRetryJob?.cancel()
    serviceLyricsRetryJob = null
    serviceLyricsAttempts = 0
    serviceLyricsAttemptFor = null
    serviceLyricsCheckedAtMs = 0L
}

internal fun PlaybackService.loadLyricsForCurrentTrack() {
    val currentSong = player?.currentMediaItem?.toSong() ?: run {
        clearServiceLyrics()
        stopLyricsTicker()
        return
    }

    if (!AppSettings.syncedLyrics.value) {
        clearServiceLyrics()
        stopLyricsTicker()
        return
    }

    val settingsKey = "${AppSettings.lyricsSources.value}|" +
        "${AppSettings.lyricsSourceOrder.value}|" +
        "${AppSettings.prioritizeSyllableSync.value}"
    if (serviceLyricsFor == currentSong.videoId && serviceLyrics != null &&
        serviceLyricsKey == settingsKey
    ) {
        startLyricsTicker()
        updateLyricSubtitle()
        return
    }
    // A fetch for this cut, or for its paired cut, still owns the answer.
    if (serviceLyricsKey == settingsKey && serviceLyricsJob?.isActive == true &&
        (serviceLyricsJobFor == currentSong.videoId ||
            (serviceLyricsFor == currentSong.videoId &&
                serviceLyricsPairFrom != null &&
                serviceLyricsPairFrom == serviceLyricsJobFor))
    ) {
        startLyricsTicker()
        return
    }
    // Already checked and nothing was found: stay quiet while a retry
    // is scheduled, ask again once the empty verdict is old. A null
    // can be a network miss, so it never sticks for the whole song.
    if (serviceLyricsFor == currentSong.videoId && serviceLyrics == null &&
        serviceLyricsKey == settingsKey && serviceLyricsPairFrom == null &&
        !serviceLyricsRecheckDue(
            serviceLyricsCheckedAtMs, System.currentTimeMillis(),
        )
    ) {
        return
    }
    val trackDurationMs = (player?.duration ?: 0L).takeIf { it > 0 }
        ?: currentSong.durationMillis()
    if (trackDurationMs <= 0L && currentSong.localUri == null) {
        // No duration to match against yet: drop the previous track's
        // lines and retry when the player reports READY, rather than
        // fetching a wrong-duration match that then sticks.
        if (serviceLyricsFor != currentSong.videoId) {
            serviceLyricsJob?.cancel()
            serviceLyricsJob = null
            serviceLyricsJobFor = null
            serviceLyrics = null
            serviceLyricsFor = null
            serviceLyricsPairFrom = null
            serviceLyricsKey = null
            updateLyricSubtitle()
        }
        return
    }

    // Stale lines from another track or other settings never show.
    serviceLyrics = null
    serviceLyricsPairFrom = null
    serviceLyricsFor = currentSong.videoId
    serviceLyricsKey = settingsKey
    serviceLyricsJobFor = currentSong.videoId
    val attemptKey = "${currentSong.videoId}|$settingsKey"
    if (serviceLyricsAttemptFor != attemptKey) {
        serviceLyricsAttemptFor = attemptKey
        serviceLyricsAttempts = 0
    }
    serviceLyricsAttempts++
    serviceLyricsRetryJob?.cancel()
    serviceLyricsRetryJob = null
    serviceLyricsJob?.cancel()
    serviceLyricsJob = scope.launch(Dispatchers.IO) {
        val localUri = currentSong.localUri
        val embedded = localUri?.let { EmbeddedLyrics.forUri(this@loadLyricsForCurrentTrack, it) }
        var lines: List<LyricLine>? = embedded?.takeIf(EmbeddedLyrics::isSynced)
        if (lines == null && trackDurationMs > 0L) {
            val found = LyricsRepository.lyrics(
                videoId = currentSong.videoId,
                title = currentSong.title,
                artist = currentSong.artist,
                durationMs = trackDurationMs,
                album = currentSong.albumName,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
                prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
            )
            lines = found?.lines?.takeIf(EmbeddedLyrics::isSynced) ?: embedded ?: found?.lines
        } else if (lines == null) {
            lines = embedded
        }
        withContext(Dispatchers.Main) {
            if (serviceLyricsJobFor == currentSong.videoId) {
                serviceLyricsJobFor = null
            }
            val currentId = player?.currentMediaItem?.mediaId
            val pairTransfer = currentId != null &&
                serviceLyricsFor == currentId &&
                serviceLyricsPairFrom == currentSong.videoId
            if (currentId != currentSong.videoId && !pairTransfer) {
                return@withContext
            }
            serviceLyrics = lines
            serviceLyricsFor = currentId
            serviceLyricsKey = settingsKey
            if (currentId == currentSong.videoId) serviceLyricsPairFrom = null
            if (lines == null) {
                serviceLyricsCheckedAtMs = System.currentTimeMillis()
                val retryDelay = serviceLyricsRetryDelayMs(serviceLyricsAttempts)
                if (retryDelay != null) {
                    serviceLyricsRetryJob?.cancel()
                    serviceLyricsRetryJob = scope.launch(Dispatchers.Main) {
                        delay(retryDelay)
                        // Re-ask only if this empty verdict still stands.
                        if (serviceLyrics == null &&
                            serviceLyricsFor == player?.currentMediaItem?.mediaId &&
                            serviceLyricsKey == settingsKey
                        ) {
                            serviceLyricsKey = null
                            loadLyricsForCurrentTrack()
                        }
                    }
                }
            } else {
                serviceLyricsAttempts = 0
                serviceLyricsCheckedAtMs = 0L
            }
            updateLyricSubtitle()
        }
    }
}

internal fun PlaybackService.startLyricsTicker() {
    if (lyricsTickerJob?.isActive == true) return
    lyricsTickerJob = scope.launch(Dispatchers.Main) {
        while (isActive) {
            updateLyricSubtitle()
            delay(nextLyricBoundaryDelayMs())
        }
    }
}

internal fun PlaybackService.stopLyricsTicker() {
    lyricsTickerJob?.cancel()
    lyricsTickerJob = null
    updateLyricSubtitle()
}

/** Delay until the next lyric line activates, capped so state stays fresh. */
internal fun PlaybackService.nextLyricBoundaryDelayMs(): Long {
    val exoPlayer = player ?: return 500L
    if (!exoPlayer.isPlaying) return 500L
    val lines = serviceLyrics?.takeIf {
        it.isNotEmpty() && serviceLyricsFor == exoPlayer.currentMediaItem?.mediaId
    } ?: return 500L
    val pos = lyricWordPositionMs(
        exoPlayer.currentPosition.coerceAtLeast(0L), AppSettings.lyricsOffsetMs.value,
    )
    val nextIndex = lines.indexOfFirst { it.timeMs > pos }
    if (nextIndex < 0) return 500L
    val activation = lyricLineActivationMs(
        lines.getOrNull(nextIndex - 1)?.timeMs, lines[nextIndex].timeMs,
    )
    return (activation - pos).coerceIn(16L, 500L)
}

internal fun PlaybackService.updateLyricSubtitle() {
    val exoPlayer = player ?: return
    val currentSong = exoPlayer.currentMediaItem?.toSong() ?: return
    val lines = serviceLyrics?.takeIf { serviceLyricsFor == currentSong.videoId }
    val rawPos = crossfade?.loopPositionMs() ?: exoPlayer.currentPosition
    val pairFrom = serviceLyricsPairFrom
    val mapping = when {
        pairFrom == null || pairFrom == currentSong.videoId ->
            LyricTimelineMapping.Identity
        else -> YtMusicRepository.versionTimeMap(currentSong.videoId, pairFrom)
            ?.let { LyricTimelineMapping.Segments(it) }
            ?: VersionAudioAligner.getCachedOffsetMs(currentSong.videoId, pairFrom)
                ?.let { LyricTimelineMapping.Offset(it) }
            ?: LyricTimelineMapping.Unknown
    }
    val pos = lyricWordPositionMs(
        lyricTimelinePositionMs(rawPos, mapping), AppSettings.lyricsOffsetMs.value,
    )
    val lyricLine = if (!inCar && lines != null && lines.isNotEmpty() && AppSettings.syncedLyrics.value) {
        val idx = lyricActiveLineIndex(lines, pos, { it.timeMs })
        val currentLine = lines.getOrNull(idx)
        if (currentLine != null && !currentLine.isGap && currentLine.text.isNotBlank()) {
            currentLine.text
        } else {
            ""
        }
    } else {
        ""
    }
    val subtitleText = if (lyricLine.isNotBlank()) "♪ $lyricLine" else currentSong.artist
    if (lyricLine != widgetLyricLine || widgetLyricFor != currentSong.videoId) {
        widgetLyricLine = lyricLine
        widgetLyricFor = currentSong.videoId
        publishWidgetState()
    }

    val wanted = MediaMetadata.Builder()
        .setTitle(currentSong.playbackSource)
        .setSubtitle(subtitleText)
        .build()
    if (subtitleText != lastPublishedSubtitle || exoPlayer.playlistMetadata != wanted) {
        lastPublishedSubtitle = subtitleText
        exoPlayer.playlistMetadata = wanted
    }
}
