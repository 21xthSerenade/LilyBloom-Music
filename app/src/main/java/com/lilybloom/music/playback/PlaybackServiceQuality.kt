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

internal fun PlaybackService.toggleFavoriteFromNotification(videoId: String) {
    favoriteActionJob?.cancel()
    val previous = LikeState.overrides.value[videoId] ?: LikeStatus.INDIFFERENT
    val target = if (previous == LikeStatus.LIKE) {
        LikeStatus.INDIFFERENT
    } else {
        LikeStatus.LIKE
    }

    LikeState.set(videoId, target)
    refreshCustomLayouts()
    favoriteActionJob = scope.launch {
        YtMusicRepository.rate(videoId, target)
            .onFailure {
                LikeState.set(videoId, previous)
                refreshCustomLayouts()
                TrackLog.w("LilyBloom Music", "notification favorite failed: ${it.message}", about = videoId)
            }
    }
}

/** Both players, built identically. */
internal fun PlaybackService.buildPlayer(
    spatial: SpatialAudioProcessor,
    equalizer: EqualizerProcessor,
    filter: TransitionFilterProcessor,
    loudness: LoudnessProcessor,
    karaoke: KaraokeProcessor,
    ownsSession: Boolean,
): ExoPlayer = ExoPlayer.Builder(this)
    .experimentalSetDynamicSchedulingEnabled(false)
    .setRenderersFactory(silenceSkippingRenderers(spatial, equalizer, filter, loudness, karaoke))
    .setMediaSourceFactory(requireNotNull(mediaSourceFactory))
    .setLoadControl(farBufferingLoadControl())
    .setAudioAttributes(AUDIO_ATTRIBUTES, ownsSession)
    .setHandleAudioBecomingNoisy(ownsSession)
    .setWakeMode(C.WAKE_MODE_LOCAL)
    .setMaxSeekToPreviousPositionMs(BACK_RESTARTS_AFTER_MS)
    .build()

/** Moves the session onto the player the crossfade has just started the incoming track on. */
internal fun PlaybackService.adoptPlayer(outgoing: ExoPlayer, incoming: ExoPlayer) {
    setSessionOwner(outgoing, owns = false)
    setSessionOwner(incoming, owns = true)

    outgoing.removeListener(playbackListener)
    outgoing.removeAnalyticsListener(formatListener)
    player = incoming
    spare = outgoing
    val heldFilter = activeFilter
    activeFilter = spareFilter
    spareFilter = heldFilter
    incoming.addListener(playbackListener)
    incoming.addAnalyticsListener(formatListener)
    adoptFormatOf(incoming)

    switchSessionPlayer(incoming, requireNotNull(crossfade))

    onTrackBecameCurrent(
        incoming.currentMediaItem,
        previousEnded = true,
        reason = Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
        alreadyAudible = true,
    )
    QueueCoordinator.consumePlayedUserQueue(incoming)

    autoplayLoadJob?.cancel()
    autoplayLoadJob = null
    autoplaySeed = null
    loadAutoplayForCurrentTrack()
}

/** Only one player may handle audio focus at a time. */
internal fun PlaybackService.setSessionOwner(target: ExoPlayer, owns: Boolean) {
    target.setAudioAttributes(AUDIO_ATTRIBUTES, owns)
    target.setHandleAudioBecomingNoisy(owns)
}

/** Publishes the standard music-session lifecycle used by system and third-party audio. */
internal fun PlaybackService.updateAudioEffectSession(activePlayer: ExoPlayer) {
    val sessionId = activePlayer.audioSessionId
    val shouldAdvertise = activePlayer.playWhenReady &&
        (activePlayer.playbackState == Player.STATE_BUFFERING ||
            activePlayer.playbackState == Player.STATE_READY) &&
        sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0

    if (!shouldAdvertise) {
        closeAudioEffectSession()
        return
    }
    if (advertisedAudioEffectSessionId == sessionId) return

    closeAudioEffectSession()
    advertisedAudioEffectSessionId = sessionId
    sendBroadcast(
        Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        },
    )
}

internal fun PlaybackService.closeAudioEffectSession() {
    val sessionId = advertisedAudioEffectSessionId
    if (sessionId == C.AUDIO_SESSION_ID_UNSET) return

    advertisedAudioEffectSessionId = C.AUDIO_SESSION_ID_UNSET
    sendBroadcast(
        Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        },
    )
}

/** Where a tap on the session lands. */
internal fun PlaybackService.sessionActivity(): PendingIntent = PendingIntent.getActivity(
    this,
    0,
    Intent(this, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

internal fun PlaybackService.registerCurrentPlay() {
    player?.currentMediaItem?.mediaId?.let(PlaybackTracker::onPlaying)
}

/** Everything that has to happen when a different song becomes the one playing: history. */
internal fun PlaybackService.onTrackBecameCurrent(
    mediaItem: MediaItem?,
    previousEnded: Boolean,
    reason: Int,
    alreadyAudible: Boolean = false,
) {
    val exoPlayer = player ?: return
    if (AppSettings.karaokeEnabled.value && karaokeSongId != null && mediaItem?.mediaId != karaokeSongId) {
        AppSettings.karaokeEnabled.value = false
    }
    syncKaraoke()
    syncBoundedContextCursor(exoPlayer, mediaItem)
    if (boundedContextWindow != null && !ListenTogether.state.value.inParty) {
        saveBoundedContextSnapshot(exoPlayer)
    }
    currentAudioInputFormat = null
    NerdStats.onTrackTransition(mediaItem?.mediaId)
    measuredBitrateCache.clear()
    AudioOutputStatus.onTrackTransition()
    mediaItem?.let { AudioCache.notePlayed(it.toSong(), it.localConfiguration?.uri) }
    scheduleForeignCachePurge()
    mediaItem?.mediaId?.let { id ->
        resolveLocalBitrate(id, mediaItem)
    }

    activeTrackIsDolbyAtmos = NerdStats.declaredFormat(mediaItem?.mediaId)?.isDolbyAtmos == true
    applySpatialAudioEnabled()

    setupLoudness(mediaItem?.mediaId)
    scheduleLoudnessRetry(mediaItem?.mediaId)

    val expiredHistory = queueHistoryTrimCount(exoPlayer.currentMediaItemIndex)
    if (expiredHistory > 0 && !isQueueUndoRestoring(exoPlayer)) {
        if (boundedContextWindow != null) {
            exoPlayer.removeMediaItems(0, expiredHistory)
        } else if (exoPlayer.repeatMode == Player.REPEAT_MODE_ALL) {
            exoPlayer.rotateExpiredHistory(expiredHistory)
        } else {
            exoPlayer.removeMediaItems(0, expiredHistory)
        }
    }
    scheduleBoundedContextTopUp()
    val becameCurrent = mediaItem?.mediaId
    if (becameCurrent == null || becameCurrent != retryingMediaId) {
        recoveries.clear()
    }
    retryingMediaId = null

    trackSelectedAt = if (alreadyAudible) null else SystemClock.elapsedRealtime()
    if (alreadyAudible) {
        TrackLog.d(
            "LilyBloom Music",
            "TIMING first audio: 0ms, the crossfade covered it",
            about = mediaItem?.mediaId,
        )
        audibleMediaId = mediaItem?.mediaId
        consecutiveErrorSkips = 0
    }
    mediaItem?.mediaId?.let(TrackLog::onTrackStarted)
    mediaItem?.mediaId?.let {
        QualityUpgrade.onPlaybackStarted(
            it,
            mediaItem.localConfiguration?.uri?.let(QualityUpgrade::cacheTag),
        )
    }
    TrackLog.d(
        "LilyBloom Music",
        "TIMING track selected: ${mediaItem?.mediaId} (reason=$reason)",
        about = mediaItem?.mediaId,
    )

    PlaybackTracker.onTrackChanged(lastPositionSeconds)
    lastPositionSeconds = 0

    // Scrobbling: stop old song, start new song
    scrobbleManager?.onSongStop()
    ListeningRecorder.onStopped()
    val newSong = mediaItem?.toSong()
    val durationMs = exoPlayer.duration.takeIf { it > 0 }
    if (exoPlayer.isPlaying) {
        scrobbleManager?.onSongStart(newSong, durationMs)
    }

    val ended = previousEnded
    val prevSong = listenBrainzSong
    val prevStart = listenBrainzStartMs
    if (prevSong != null && ended && prevStart > 0L) {
        submitListenBrainzFinished(prevSong, prevStart, listenBrainzDurationMs)
        if (!resonanceAlreadyCounted(prevStart)) {
            submitResonanceFinished(prevSong, prevStart, listenBrainzDurationMs)
        }
    }
    listenBrainzSong = newSong
    listenBrainzStartMs = if (exoPlayer.isPlaying) System.currentTimeMillis() else 0L
    listenBrainzDurationMs = durationMs
    resonanceThresholdJob?.cancel()
    if (newSong != null && exoPlayer.isPlaying) {
        submitListenBrainzPlayingNow(newSong, 0L, durationMs)
        submitResonancePlayingNow(newSong, 0L, durationMs)
    }

    NerdStats.current.value = null

    if (exoPlayer.isPlaying) pushDiscordPresence(exoPlayer)

    if (ended && SleepTimer.afterTrack.value) {
        pauseActiveForSleep()
        SleepTimer.cancel()
    }
    if (exoPlayer.isPlaying) registerCurrentPlay()
    savePlaybackState(exoPlayer)
    convertVideosAround(exoPlayer)
    prefetchAround(exoPlayer)
    cancelStaleUpgradeJob()
    lookForBetterCopy(exoPlayer)
    publishWidgetState()
    loadLyricsForCurrentTrack()
    if (exoPlayer.isPlaying) startLyricsTicker()
}

