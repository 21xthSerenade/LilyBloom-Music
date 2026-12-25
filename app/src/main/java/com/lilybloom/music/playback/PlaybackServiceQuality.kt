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

/** Ends [upgradeJob] because the queue has moved on. */
internal fun PlaybackService.cancelStaleUpgradeJob() {
    if (QualityUpgrade.isAuditioning(upgradeFor)) return
    upgradeJob?.cancel()
}

/** Whether [error] was the connection's fault rather than the bytes'. */
internal fun PlaybackService.isNetworkFault(error: PlaybackException): Boolean =
    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
        error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
        AudioCache.isOffline()

/** Puts a track that died mid-read back on its feet. */
internal fun PlaybackService.recoverFrom(error: PlaybackException, player: ExoPlayer) {
    val item = player.currentMediaItem ?: return
    val mediaId = item.mediaId
    val uri = item.localConfiguration?.uri
    val position = player.currentPosition.coerceAtLeast(0L)
    val attempts = recoveries.getOrDefault(mediaId, 0) + 1
    recoveries[mediaId] = attempts
    TrackLog.w(
        "LilyBloom Music",
        "playback failed for $mediaId at ${position}ms (${error.errorCodeName}), attempt $attempts",
        error,
        about = mediaId,
    )
    if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND &&
        restreamMissingLocalFile(player, item, uri, position)
    ) {
        return
    }
    if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
        replayAsManifest(player, item, uri, position)
    ) {
        return
    }
    if (fallbackFailedAlternativeToYouTube(item, uri, position, error)) return
    val verdict = permanentReason(error)
    val givingUp = verdict != null || attempts > MAX_RECOVERIES
    val neverStarted = audibleMediaId != mediaId
    if (verdict != null) {
        TrackLog.w("LilyBloom Music", "$mediaId cannot be played: $verdict", about = mediaId)
    } else if (givingUp) {
        TrackLog.w("LilyBloom Music", "$mediaId has failed $attempts times; leaving it alone", about = mediaId)
    }
    QualityUpgrade.forget(mediaId)
    val diedOnModuleStream = uri?.let(QualityUpgrade::cacheTag)
        ?.let { it == "hifi" || it.startsWith("hifi-") } == true
    if (diedOnModuleStream) {
        QualityUpgrade.refuseUpgrades(mediaId)
    }
    NerdStats.clearDeclared(mediaId)
    uri?.getQueryParameter("v")
        ?.takeIf { diedOnModuleStream || StreamChoice.isSubstitute(it) }
        ?.let { videoId ->
            StreamChoice.refuseSubstitutes(videoId)
            TrackLog.w(
                "LilyBloom Music",
                "$videoId broke on a substituted stream; YouTube serves it for now",
                about = mediaId,
            )
            QualityUpgrade.refuseUpgrades(videoId)
        }
    uri?.getQueryParameter("v")?.let(StreamChoice::forget)
    val networkFault = isNetworkFault(error)
    scope.launch(TrackLog.about(mediaId)) {
        delay(RECOVERY_DELAY_MS)
        uri?.let { withContext(Dispatchers.IO) { AudioCache.discard(it, keepComplete = networkFault) } }
        if (givingUp) {
            skipReason(verdict, error, neverStarted, attempts)?.let { reason ->
                withContext(Dispatchers.Main) { skipPastUnplayable(mediaId, reason) }
            }
            return@launch
        }
        withContext(Dispatchers.Main) {
            val player = this@recoverFrom.player ?: return@withContext
            if (player.currentMediaItem?.mediaId != mediaId) return@withContext
            TrackLog.d("LilyBloom Music", "retrying $mediaId from ${position}ms")
            retryingMediaId = mediaId
            player.seekTo(player.currentMediaItemIndex, position)
            player.prepare()
        }
    }
}

/** Replaces a failed addon/JioSaavn/quality-upgrade rendition with YouTube audio and never. */
internal fun PlaybackService.fallbackFailedAlternativeToYouTube(
    item: MediaItem,
    uri: Uri?,
    position: Long,
    error: PlaybackException,
): Boolean {
    val playbackUri = uri ?: return false
    if (playbackUri.authority == "source") return false
    val videoId = playbackUri.getQueryParameter("v")
    val substituted = videoId?.let(StreamChoice::isSubstitute) == true
    if (!PlaybackFallback.isAlternative(playbackUri.toString(), substituted)) return false
    return replaceWithYouTube(
        item = item,
        playbackUri = playbackUri,
        position = position,
        keepComplete = isNetworkFault(error),
        why = "failed on a higher-quality source",
    )
}

/** Puts [item] back on YouTube's own audio at [position]. */
internal fun PlaybackService.replaceWithYouTube(
    item: MediaItem,
    playbackUri: Uri,
    position: Long,
    keepComplete: Boolean,
    why: String,
): Boolean {
    val videoId = playbackUri.getQueryParameter("v")
    val fallback = item.toYouTubeFallbackMediaItem() ?: return false
    val mediaId = item.mediaId

    QualityUpgrade.forget(mediaId)
    QualityUpgrade.refuseUpgrades(mediaId)
    videoId?.let {
        StreamChoice.refuseSubstitutes(it)
        StreamChoice.forget(it)
    }
    NerdStats.clearDeclared(mediaId)
    recoveries.remove(mediaId)
    TrackLog.w(
        "LilyBloom Music",
        "$mediaId $why; falling back to YouTube audio",
        about = mediaId,
    )

    scope.launch(TrackLog.about(mediaId)) {
        delay(RECOVERY_DELAY_MS)
        withContext(Dispatchers.IO) { AudioCache.discard(playbackUri, keepComplete = keepComplete) }
        withContext(Dispatchers.Main) {
            val live = this@replaceWithYouTube.player ?: return@withContext
            if (live.currentMediaItem?.mediaId != mediaId) return@withContext
            swappingMediaId = mediaId
            live.replaceMediaItem(live.currentMediaItemIndex, fallback)
            live.seekTo(live.currentMediaItemIndex, position)
            live.prepare()
        }
    }
    return true
}

/** Swaps a track whose downloaded file has gone missing back onto a stream. */
internal fun PlaybackService.restreamMissingLocalFile(
    player: ExoPlayer,
    item: MediaItem,
    uri: Uri?,
    position: Long,
): Boolean {
    val scheme = uri?.scheme
    if (scheme != "file" && scheme != "content") return false
    val mediaId = item.mediaId

    Downloads.forgetMissing(mediaId)
    val restreamed = item.toSong().copy(localUri = null, localPath = null).toMediaItem()
    if (restreamed.localConfiguration?.uri == uri) {
        TrackLog.w(
            "LilyBloom Music",
            "$mediaId is a local file that is gone and has no stream behind it",
            about = mediaId,
        )
        return false
    }

    TrackLog.w(
        "LilyBloom Music",
        "$mediaId was downloaded but $uri is gone; streaming it instead",
        about = mediaId,
    )
    recoveries.remove(mediaId)
    player.replaceMediaItem(player.currentMediaItemIndex, restreamed)
    player.seekTo(player.currentMediaItemIndex, position)
    player.prepare()
    return true
}

/** Reopens a track whose stream turned out to be a manifest. */
internal fun PlaybackService.replayAsManifest(
    player: ExoPlayer,
    item: MediaItem,
    uri: Uri?,
    position: Long,
): Boolean {
    val mediaId = item.mediaId
    if (item.localConfiguration?.mimeType != null) return false
    val mime = StreamContainer.manifestServing(mediaId) ?: return false
    val playbackUri = uri ?: return false
    val reopenedUri = StreamContainer.markedForManifestReopen(playbackUri.toString(), mime)
    if (reopenedUri == playbackUri.toString()) return false

    TrackLog.w(
        "LilyBloom Music",
        "$mediaId was served a manifest through a progressive source; reopening it as $mime",
        about = mediaId,
    )
    recoveries.remove(mediaId)
    val declared = item.buildUpon()
        .setUri(reopenedUri)
        .setMimeType(mime)
        .build()
    scope.launch(TrackLog.about(mediaId)) {
        withContext(Dispatchers.IO) { AudioCache.discard(playbackUri) }
        withContext(Dispatchers.Main) {
            val live = this@replayAsManifest.player ?: return@withContext
            if (live.currentMediaItem?.mediaId != mediaId) return@withContext
            live.replaceMediaItem(live.currentMediaItemIndex, declared)
            live.seekTo(live.currentMediaItemIndex, position)
            live.prepare()
        }
    }
    return true
}

/** Why a track that has run out of attempts should be left behind. */
internal fun PlaybackService.skipReason(
    verdict: String?,
    error: PlaybackException,
    neverStarted: Boolean,
    attempts: Int,
): String? {
    if (verdict != null) return verdict
    if (!neverStarted) return null
    if (consecutiveErrorSkips >= MAX_CONSECUTIVE_SKIPS) {
        TrackLog.w(
            "LilyBloom Music",
            "$MAX_CONSECUTIVE_SKIPS tracks in a row failed to start; " +
                "this is the queue or the connection, not the track — stopping here",
        )
        return null
    }
    consecutiveErrorSkips++
    return "failed to start after $attempts attempts (${error.errorCodeName})"
}

/** Leave a track the resolver has ruled out and carry on down the queue. */
internal fun PlaybackService.skipPastUnplayable(mediaId: String, reason: String) {
    val exoPlayer = player ?: return
    if (exoPlayer.currentMediaItem?.mediaId != mediaId) return
    if (!exoPlayer.hasNextMediaItem()) {
        TrackLog.w("LilyBloom Music", "$reason — and nothing after it in the queue", about = mediaId)
        return
    }
    TrackLog.w("LilyBloom Music", "$reason — skipping to the next track", about = mediaId)
    exoPlayer.seekToNextMediaItem()
    exoPlayer.prepare()
}

/** Why [error] means "never", or null if it only means "not just now". */
internal fun PlaybackService.permanentReason(error: Throwable?): String? {
    var cause = error
    var depth = 0
    while (cause != null && depth++ < PERMANENT_CAUSE_DEPTH) {
        if (cause is StreamResolver.PermanentlyUnplayableException) {
            return cause.message ?: "This track cannot be played"
        }
        cause = cause.cause?.takeIf { it !== cause }
    }
    return null
}

/** Starts the second look for the playing track. */
internal fun PlaybackService.lookForBetterCopy(player: ExoPlayer) {
    val item = player.currentMediaItem ?: return
    val mediaId = item.mediaId
    val uri = item.localConfiguration?.uri
    val alreadyPending = QualityUpgrade.isPending(mediaId)
    val shelved = QualityUpgrade.shelvedFor(mediaId)
    if (shelved == null && !alreadyPending && !QualityUpgrade.couldStillUpgrade(mediaId, uri)) return
    if (upgradeJob?.isActive == true) {
        if (upgradeFor == mediaId) return
        cancelStaleUpgradeJob()
    }
    upgradeFor = mediaId
    if (alreadyPending) {
        TrackLog.d("LilyBloom Music", "looking again for a better copy of $mediaId", about = mediaId)
    }
    upgradeJob = scope.launch(TrackLog.about(mediaId)) {
        if (shelved != null) {
            TrackLog.d("LilyBloom Music", "re-offering the upgrade already proved for $mediaId")
            NerdStats.onLosslessRaceStart(mediaId)
            try {
                swapIn(mediaId, shelved)
            } finally {
                NerdStats.onLosslessRaceEnd(mediaId)
            }
            return@launch
        }
        val playingSeconds = withTimeoutOrNull(DURATION_SETTLE_MS) {
            while (true) {
                val ms = withContext(Dispatchers.Main) {
                    this@lookForBetterCopy.player
                        ?.takeIf { it.currentMediaItem?.mediaId == mediaId }
                        ?.duration
                        ?: 0L
                }
                if (ms > 0) return@withTimeoutOrNull ((ms + 500) / 1000).toInt()
                delay(UPGRADE_PROVE_STEP_MS)
            }
            @Suppress("UNREACHABLE_CODE") null
        }
        if (!QualityUpgrade.isPending(mediaId) &&
            (uri == null || !adoptCachedTrack(mediaId, uri, playingSeconds))
        ) {
            return@launch
        }
        val better = withContext(Dispatchers.IO) {
            QualityUpgrade.lookAgain(mediaId, playingSeconds)
        } ?: return@launch
        try {
            swapIn(mediaId, better)
        } finally {
            NerdStats.onLosslessRaceEnd(mediaId)
        }
    }
}

/** Direct Source Stream's resolve: the addons first and alone. */
internal suspend fun PlaybackService.resolveDirect(videoId: String, target: TrackMatcher.Target): Resolved {
    val direct = runCatching { DirectSourceGate.lookup(videoId, target) }
        .onFailure { if (it is CancellationException) throw it }
        .getOrNull()
    if (direct != null) return Resolved.Module(direct)
    val running = DirectSourceGate.stillLooking(videoId)
    TrackLog.d(
        "LilyBloom Music",
        if (running != null) {
            "no addon answered for '${target.title}' within " +
                "${DirectSourceGate.LOOKUP_TIMEOUT_MS / 1000}s; starting it on YouTube and still looking"
        } else {
            "no addon served '${target.title}' directly; playing it from YouTube"
        },
        about = videoId,
    )
    val url = try {
        StreamResolver.resolve(videoId)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        return Resolved.Module(running?.await() ?: throw e)
    }
    DirectSourceGate.startedOnYouTube(videoId, target)
    return Resolved.YouTube(url)
}

/** What the renderer was handed, with the gaps its container left filled in from the. */
internal fun Format.measure(): Measured {
    val streamInfo = flacStreamInfo()
    val rendererDepth = if (pcmEncoding == C.ENCODING_PCM_FLOAT) null else bitDepthOf(pcmEncoding)
    return Measured(
        sampleRateHz = sampleRate.takeIf { it > 0 } ?: streamInfo?.sampleRateHz,
        channels = channelCount.takeIf { it > 0 } ?: streamInfo?.channels,
        bitDepth = rendererDepth ?: streamInfo?.bitDepth,
    )
}

/** The STREAMINFO block carried in this format's initialization data. */
internal fun Format.flacStreamInfo(): FlacStreamInfo? {
    if (sampleMimeType != MimeTypes.AUDIO_FLAC) return null
    val data = initializationData.firstOrNull() ?: return null
    fun byteAt(i: Int) = data[i].toInt() and 0xFF
    fun headerAt(i: Int) = data.size > i + 3 &&
        (byteAt(i) and 0x7F) == 0 &&
        byteAt(i + 1) == 0 && byteAt(i + 2) == 0 && byteAt(i + 3) == STREAM_INFO_BYTES
    val body = when {
        data.size >= 4 && String(data, 0, 4, Charsets.US_ASCII) == "fLaC" ->
            if (headerAt(4)) 8 else 4
        headerAt(0) -> 4
        else -> 0
    }
    if (data.size < body + STREAM_INFO_BYTES) return null
    fun at(i: Int) = byteAt(body + i)
    val sampleRate = (at(10) shl 12) or (at(11) shl 4) or (at(12) shr 4)
    val channels = ((at(12) shr 1) and 0x07) + 1
    val bitDepth = (((at(12) and 0x01) shl 4) or (at(13) shr 4)) + 1
    return FlacStreamInfo(sampleRate, channels, bitDepth).takeIf { sampleRate > 0 }
}

/** Publishes what the decoder is really being fed. */
internal fun PlaybackService.isLocalPlayback(mediaId: String, mediaItem: MediaItem?): Boolean {
    if (mediaId.startsWith("content://") || mediaId.startsWith("file://") || mediaId.startsWith("/")) {
        return true
    }
    val uri = mediaItem?.localConfiguration?.uri
    if (uri != null && (uri.scheme == "file" || uri.scheme == "content")) {
        return true
    }
    val requestUri = mediaItem?.requestMetadata?.mediaUri
    if (requestUri != null && (requestUri.scheme == "file" || requestUri.scheme == "content")) {
        return true
    }
    val extras = mediaItem?.mediaMetadata?.extras
    val localUri = extras?.getString(EXTRA_LOCAL_URI)
    if (!localUri.isNullOrBlank() && (localUri.startsWith("content://") || localUri.startsWith("file://"))) {
        return true
    }
    val localPath = extras?.getString(EXTRA_LOCAL_PATH)
    if (!localPath.isNullOrBlank()) {
        return true
    }
    if (Downloads.verifiedSavedUri(mediaId) != null) {
        return true
    }
    return false
}

internal fun PlaybackService.currentSourceName(mediaId: String?, mediaItem: MediaItem?): String? {
    val id = mediaId ?: return null
    if (isLocalPlayback(id, mediaItem)) {
        return "Local Storage"
    }

    // 1. Forced upgrade stream on active playback URI
    val uri = mediaItem?.localConfiguration?.uri
    if (uri != null) {
        QualityUpgrade.forcedStream(uri)?.let { upgraded ->
            val name = upgraded.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
            if (!name.isNullOrBlank()) return name
        }
    }

    // 2. Exact recorded source for this media item
    val exactRecorded = NerdStats.exactSourceFor(id)
    if (!exactRecorded.isNullOrBlank()) return exactRecorded

    val sourceTrack = SourceRegistry.parseTrackKey(id)
    if (sourceTrack != null) {
        val config = SourceRegistry.config(sourceTrack.first)
        if (config != null) return config.displayName
        return "Unknown"
    }

    StreamChoice.of(id)?.let { serving ->
        val name = serving.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
            ?: if (StreamChoice.isSubstitute(id)) "Module" else null
        if (!name.isNullOrBlank()) return name
    }

    // 5. Virtual lilybloom://source?s=... playback URI
    if (uri?.authority == "source") {
        val configId = uri.getQueryParameter("s")
        val name = configId?.let { SourceRegistry.config(it)?.displayName }
        if (!name.isNullOrBlank()) return name
        return "Unknown"
    }

    val recorded = NerdStats.sourceFor(id)
    if (!recorded.isNullOrBlank()) return recorded

    // 7. YouTube video ID
    if (id.length == 11 || uri?.getQueryParameter("v") != null) {
        return "YouTube"
    }

    return "Unknown"
}

internal fun PlaybackService.resolveLocalUri(mediaId: String, mediaItem: MediaItem?): Uri? {
    val directUriStr = when {
        mediaId.startsWith("content://") || mediaId.startsWith("file://") -> mediaId
        mediaId.startsWith("/") -> "file://$mediaId"
        else -> null
    }
    if (directUriStr != null) return Uri.parse(directUriStr)

    val localConfigUri = mediaItem?.localConfiguration?.uri
    if (localConfigUri != null && (localConfigUri.scheme == "file" || localConfigUri.scheme == "content")) {
        return localConfigUri
    }

    val requestUri = mediaItem?.requestMetadata?.mediaUri
    if (requestUri != null && (requestUri.scheme == "file" || requestUri.scheme == "content")) {
        return requestUri
    }

    val extras = mediaItem?.mediaMetadata?.extras
    val localUriStr = extras?.getString(EXTRA_LOCAL_URI)
    if (!localUriStr.isNullOrBlank()) {
        return Uri.parse(localUriStr)
    }

    val localPath = extras?.getString(EXTRA_LOCAL_PATH)
    if (!localPath.isNullOrBlank()) {
        return Uri.fromFile(java.io.File(localPath))
    }

    val downloadedUri = Downloads.verifiedSavedUri(mediaId)
    if (downloadedUri != null) {
        return Uri.parse(downloadedUri)
    }

    return null
}

internal fun PlaybackService.resolveLocalBitrate(mediaId: String, mediaItem: MediaItem?) {
    if (!isLocalPlayback(mediaId, mediaItem)) return
    if (localBitrateCache.containsKey(mediaId)) return

    val uri = resolveLocalUri(mediaId, mediaItem) ?: return
    scope.launch(Dispatchers.IO) {
        val kbps = runCatching {
            val retriever = MediaMetadataRetriever()
            var bps: Long? = null
            var durMs: Long? = null
            try {
                retriever.setDataSource(this@resolveLocalBitrate, uri)
                bps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } finally {
                retriever.release()
            }

            if (bps != null && bps > 0) {
                ((bps + 500L) / 1000L).toInt()
            } else if (durMs != null && durMs > 0) {
                val sizeBytes = when (uri.scheme) {
                    "file" -> uri.path?.let { java.io.File(it).length() }
                    "content" -> contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                    else -> null
                }
                if (sizeBytes != null && sizeBytes > 0) {
                    ((sizeBytes * 8000L) / durMs / 1000L).toInt().takeIf { it > 0 }
                } else null
            } else null
        }.getOrNull()

        if (kbps != null && kbps > 0) {
            localBitrateCache[mediaId] = kbps
            withContext(Dispatchers.Main) {
                if (player?.currentMediaItem?.mediaId == mediaId) {
                    publishNerdStats()
                }
            }
        }
    }
}

internal fun PlaybackService.publishNerdStats() {
    val player = player ?: return
    val format = player.audioFormat
    val mediaId = player.currentMediaItem?.mediaId
    val generation = NerdStats.currentGeneration
    val measured = format?.measure()
    val dsd = format?.codecs?.takeIf { it.startsWith("dsd") }
    val dsdRateHz = dsd?.removePrefix("dsd")?.toIntOrNull()?.times(44_100)
    val isLossless = dsd != null || NerdStats.isLosslessMime(format?.sampleMimeType)
    val isRawPcm = NerdStats.isRawPcm(format?.sampleMimeType)
    val pcmDataRate = measured?.pcmBitrateKbps

    val (bitrate, provenance) = when {
        format?.averageBitrate != null && format.averageBitrate > 0 ->
            Pair((format.averageBitrate + 500) / 1000, TelemetryProvenance.AUTHORITATIVE)
        format?.bitrate != null && format.bitrate > 0 ->
            Pair((format.bitrate + 500) / 1000, TelemetryProvenance.AUTHORITATIVE)
        mediaId != null && localBitrateCache.containsKey(mediaId) ->
            Pair(localBitrateCache[mediaId], TelemetryProvenance.AUTHORITATIVE)
        dsd == null && isRawPcm && pcmDataRate != null ->
            Pair(pcmDataRate, TelemetryProvenance.DERIVED)
        else ->
            NerdStats.sourceBitrate(mediaId) { measuredStreamKbps(player) }
                ?: Pair(null, TelemetryProvenance.UNKNOWN)
    }

    NerdStats.publish(NerdStats.Snapshot(
        mimeType = dsd?.let { "audio/$it" } ?: format?.sampleMimeType,
        bitrateKbps = bitrate,
        bitrateProvenance = provenance,
        pcmDataRateKbps = if (isLossless) pcmDataRate else null,
        sampleRateHz = dsdRateHz ?: measured?.sampleRateHz,
        channels = measured?.channels,
        bitDepth = if (dsd != null) 1 else if (isLossless) measured?.bitDepth else null,
        claimed = NerdStats.declaredFormat(mediaId),
        sourceName = currentSourceName(mediaId, player.currentMediaItem),
        container = when (format?.containerMimeType) {
            "audio/x-dsf" -> "DSF"
            "audio/x-dff" -> "DFF"
            "audio/x-wav", "audio/vnd.wave", "audio/wav" -> "WAV"
            else -> null
        },
        mediaId = mediaId,
    ), expectedGeneration = generation)
}

/** The playing stream's real bitrate: its full size over its length. */
internal fun PlaybackService.measuredStreamKbps(player: Player): Int? {
    val uri = player.currentMediaItem?.localConfiguration?.uri ?: return null
    val key = uri.toString()
    measuredBitrateCache[key]?.let { return it }
    val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return null
    if (measuringBitrate.add(key)) {
        scope.launch(Dispatchers.IO) {
            try {
                val bytes = AudioCache.contentLengthOf(uri)
                if (bytes > 0) {
                    val kbps = (bytes * 8 / durationMs).toInt()
                    if (kbps > 0) measuredBitrateCache[key] = kbps
                }
            } finally {
                measuringBitrate.remove(key)
            }
        }
    }
    return null
}

/** Serialize only the bounded window needed for a future cold-start resume. */
internal fun PlaybackService.saveQueueSnapshot(player: ExoPlayer) {
    if (ListenTogether.state.value.inParty) return
    if (player.mediaItemCount == 0) {
        persistedQueueStart = 0
        LastPlayed.clear()
        BoundedContextPersistence.clear()
        return
    }
    val range = LastPlayed.window(player.mediaItemCount, player.currentMediaItemIndex)
    if (range.isEmpty()) return
    persistedQueueStart = range.first
    LastPlayed.saveQueue(
        songs = range.map { player.getMediaItemAt(it).toSong() },
        index = player.currentMediaItemIndex - range.first,
    )
    saveBoundedContextSnapshot(player)
    savePlaybackState(player)
}

/** PCM sample depth the renderer settled on, in bits. */
internal fun bitDepthOf(pcmEncoding: Int): Int? = when (pcmEncoding) {
    C.ENCODING_PCM_8BIT -> 8
    C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
    C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> 32
    C.ENCODING_PCM_FLOAT -> 32
    else -> null
}
