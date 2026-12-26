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

/** Make the newly installed radio queue the durable cold-start boundary. */
internal fun PlaybackService.saveQueueSnapshotImmediately(player: ExoPlayer) {
    if (ListenTogether.state.value.inParty) return
    if (player.mediaItemCount == 0) {
        persistedQueueStart = 0
        LastPlayed.clearImmediately()
        BoundedContextPersistence.clearImmediately()
        return
    }
    val range = LastPlayed.window(player.mediaItemCount, player.currentMediaItemIndex)
    persistedQueueStart = range.first
    LastPlayed.saveQueueImmediately(
        songs = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() },
        index = player.currentMediaItemIndex,
        positionMs = player.currentPosition,
    )
    saveBoundedContextSnapshot(player, immediately = true)
}

/** Capture logical state and only the materialized bounded projection. */
internal fun PlaybackService.saveBoundedContextSnapshot(player: ExoPlayer, immediately: Boolean = false) {
    if (ListenTogether.state.value.inParty) return
    val window = boundedContextWindow ?: return
    val context = boundedContextRegistry.snapshot() ?: return
    val source = boundedContextSource ?: return
    if (context.contextToken != boundedContextToken || context.songs.isEmpty()) return
    val currentIndex = safeCurrentIndex(player.currentMediaItemIndex, player.mediaItemCount)
    val range = LastPlayed.window(player.mediaItemCount, currentIndex)
    if (range.isEmpty()) return
    val entries = range.map { index ->
        val item = player.getMediaItemAt(index)
        BoundedContextPersistence.Entry(
            song = item.toSong(),
            canonicalIndex = if (item.queueTier == QueueTier.CONTEXT) item.canonicalIndex else null,
            cycleId = if (item.queueTier == QueueTier.CONTEXT) item.contextCycleId else null,
        )
    }
    val state = BoundedContextPersistence.State(
        context = context,
        source = source,
        window = window.snapshot(),
        entries = entries,
        currentIndex = currentIndex - range.first,
        positionMs = player.currentPosition,
    )
    if (immediately) BoundedContextPersistence.saveImmediately(state) else BoundedContextPersistence.save(state)
}

/** Drop every service-side reference that could resurrect the former queue. */
internal fun PlaybackService.beginRadioQueue() {
    crossfade?.onSkipRequested()
    clearBoundedContext()
    autoplayLoadJob?.cancel()
    autoplayLoadJob = null
    autoplaySeed = null
    repeatAllStash = emptyList()
    repeatAllStashSeed = null
    sessionSongHistory.clear()
    persistedQueueStart = 0
    LastPlayed.clearImmediately()
}

/** Persist index and position without touching or serializing queue contents. */
internal fun PlaybackService.savePlaybackState(player: ExoPlayer) {
    if (player.mediaItemCount == 0) return
    if (boundedContextWindow != null && !ListenTogether.state.value.inParty) {
        BoundedContextPersistence.savePlaybackState(
            currentEntryId = player.currentMediaItem?.queueEntryId,
            positionMs = player.currentPosition,
        )
    }
    LastPlayed.savePlaybackState(
        index = player.currentMediaItemIndex - persistedQueueStart,
        positionMs = player.currentPosition,
    )
}

/** Restore the bounded queue without preparing or resolving a stream. */
internal fun PlaybackService.restoreLastQueue(player: ExoPlayer): Boolean {
    val last = LastPlayed.load() ?: return false
    persistedQueueStart = 0
    player.setMediaItems(last.songs.map { it.toMediaItem() }, last.index, last.positionMs)
    return true
}

/** Restore the logical bounded context first. */
internal fun PlaybackService.restoreBoundedQueueOrLast(player: ExoPlayer): Boolean {
    val persisted = BoundedContextPersistence.load()
    if (persisted != null && restoreBoundedQueue(player, persisted)) return true
    if (persisted != null) BoundedContextPersistence.clearImmediately()
    return restoreLastQueue(player)
}

internal fun PlaybackService.restoreBoundedQueue(
    exoPlayer: ExoPlayer,
    persisted: BoundedContextPersistence.State,
): Boolean {
    val projected = BoundedContextPersistence.restoreProjection(
        persisted,
        repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
    ) ?: return false
    val restoredWindow = runCatching { QueueWindow.restore(projected.window) }.getOrNull()
        ?: return false
    if (restoredWindow.canonicalSize != projected.context.songs.size) return false
    val restoredCurrent = restoredWindow.currentCanonicalIndex ?: return false
    if (projected.currentIndex !in projected.entries.indices) return false

    val restoredContext = runCatching {
        boundedContextRegistry.restore(projected.context)
    }.getOrNull() ?: return false
    if (restoredContext.songs.isEmpty()) return false

    val contextToken = restoredContext.contextToken
    val canonicalMediaItems = restoredContext.songs.mapIndexed { index, song ->
        val canonical = song.copy(queueEntryId = "context:$contextToken:$index")
        QueueShuffle.withQueueMetadata(
            canonical.toMediaItem(),
            newEntryId = canonical.queueEntryId,
            newCanonicalIndex = index,
            newTier = QueueTier.CONTEXT,
        )
    }
    QueueShuffle.setCanonicalContext(canonicalMediaItems)

    val items = projected.entries.map { entry ->
        val canonicalIndex = entry.canonicalIndex
        if (canonicalIndex == null) {
            entry.song.toMediaItem()
        } else {
            boundedMediaItem(
                entry.song.copy(queueTier = QueueTier.CONTEXT),
                canonicalIndex,
                entry.cycleId ?: restoredWindow.cycleId,
            )
        }
    }
    if (items.size != projected.entries.size) return false

    boundedContextWindow = restoredWindow
    boundedContextToken = contextToken
    boundedContextSource = persisted.source
    boundedContextRequest = BoundedContextRequests.restore(
        BoundedContextRequests.Request(
            songs = restoredContext.songs,
            startIndex = restoredCurrent,
            source = persisted.source,
            continuationToken = restoredContext.continuationToken,
            shuffle = restoredWindow.isShuffleEnabled,
        ),
    )
    boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
    persistedQueueStart = 0
    exoPlayer.setMediaItems(items, projected.currentIndex, projected.positionMs)
    startBoundedContinuationLoading(contextToken)
    return true
}

/** Tell the home-screen widgets what is playing. */
internal fun PlaybackService.publishWidgetState(playing: Boolean? = null) {
    val exoPlayer = player
    val song = exoPlayer?.currentMediaItem?.toSong()
    if (song == null) {
        MediaWidgetSnapshot.save(this, MediaWidgetSnapshot.EMPTY)
        MediaWidget.refresh(this)
        return
    }
    val liked = (if (song.localUri != null) OfflinePlaylists.isLiked(song) else null)
        ?: LikeState.overrides.value[song.videoId]?.let { it == LikeStatus.LIKE }
        ?: MediaWidgetSnapshot.load(this).takeIf { it.mediaId == song.videoId }?.isLiked
        ?: false
    val reported: Player = mediaSession?.player ?: exoPlayer
    val snapshot = MediaWidgetSnapshot(
        mediaId = song.videoId,
        title = song.title,
        artist = song.artist,
        artworkUrl = song.thumbnailUrl,
        isPlaying = playing ?: reported.playWhenReady,
        hasPrevious = exoPlayer.hasPreviousMediaItem(),
        hasNext = exoPlayer.hasNextMediaItem(),
        isLiked = liked,
        canLike = canLike(exoPlayer.currentMediaItem),
        shuffleEnabled = QueueShuffle.enabled.value,
        lyricLine = if (widgetLyricFor == song.videoId) widgetLyricLine else "",
        positionMs = reported.currentPosition.coerceAtLeast(0L),
        positionAtElapsedMs = SystemClock.elapsedRealtime(),
        durationMs = reported.duration.takeIf { it > 0L } ?: 0L,
        albumName = song.albumName,
        localUri = song.localUri,
        catalogueDurationMs = song.durationMillis(),
    )
    MediaWidgetSnapshot.save(this, snapshot)
    MediaWidget.refresh(this)
    WearBridge.publish(this, snapshot, reported, playing)
}

/** Lets go of what an addon or module served that cannot be kept. */
internal fun PlaybackService.scheduleForeignCachePurge() {
    foreignCachePurgeJob?.cancel()
    foreignCachePurgeJob = scope.launch {
        delay(FOREIGN_CACHE_PURGE_DELAY_MS)
        val exoPlayer = player ?: return@launch
        val keep = buildSet {
            exoPlayer.currentMediaItem?.mediaId?.let(::add)
            val current = exoPlayer.currentMediaItemIndex
            if (current != C.INDEX_UNSET) {
                val window = (current - 1)..(current + FOREIGN_CACHE_KEEP_AHEAD)
                for (index in window) {
                    if (index in 0 until exoPlayer.mediaItemCount) add(exoPlayer.getMediaItemAt(index).mediaId)
                }
            }
            spare?.currentMediaItem?.mediaId?.let(::add)
        }
        AudioCache.dropForeignEntries(keep)
    }
}

/** The quality ceiling just stopped paying for [lost]. */
internal fun PlaybackService.onCeilingLowered(ceiling: AudioQuality, lost: List<SourceKind>) {
    val exoPlayer = player ?: return
    val keep = buildSet {
        exoPlayer.currentMediaItem?.mediaId?.let(::add)
        spare?.currentMediaItem?.mediaId?.let(::add)
        val duration = exoPlayer.duration
        val next = exoPlayer.nextMediaItemIndex
        if (duration != C.TIME_UNSET && next != C.INDEX_UNSET &&
            exoPlayer.totalBufferedDuration >= duration - exoPlayer.currentPosition
        ) {
            add(exoPlayer.getMediaItemAt(next).mediaId)
        }
    }
    TrackLog.d(
        "LilyBloom Music",
        "quality ceiling now ${ceiling.name}; letting go of ${lost.joinToString { it.label }} " +
            "except for ${keep.joinToString()}",
    )
    val permitted = { stream: SourceStream -> SourceRegistry.permitsForPlayback(stream.sourceConfigId) }
    cancelStaleUpgradeJob()
    cancelPrefetch()
    StreamChoice.forgetWhere(keep) { !permitted(it) }
    QualityUpgrade.onCeilingLowered(keep, permitted)
    AudioCache.dropForeignEntries(keep, keepAnalysis = true)
    prefetchAround(exoPlayer)
    lookForBetterCopy(exoPlayer)
}

