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

/** Hands the cache the queue ahead of the one playing. */
internal fun PlaybackService.prefetchAround(player: ExoPlayer) {
    prefetchNeighbourArtwork(player)
    if (DirectSourceGate.isActive()) {
        driveDirectWindow()
        if (preferredPrefetchRequest != null) cancelPrefetch()
        return
    }
    val nextIndex = player.nextMediaItemIndex
    val upcomingSongs = if (nextIndex != C.INDEX_UNSET) {
        val end = (nextIndex + AudioCache.QUEUE_DEPTH - 1).coerceAtMost(player.mediaItemCount - 1)
        (nextIndex..end).map(player::getMediaItemAt)
            .filterNot(MusicOnlyPlayback::wants)
            .map { it.toSong() }
    } else {
        emptyList()
    }
    AudioCache.noteSongs(upcomingSongs)
    val request = upcomingSongs.map { it.videoId }
    if (request == preferredPrefetchRequest) return
    preferredPrefetchRequest = request

    fun warm(songs: List<Song>) {
        AudioCache.prefetchQueue(
            songs.map { song ->
                AudioCache.Upcoming(
                    mediaId = song.videoId,
                    target = TrackMatcher.targetOf(song),
                )
            },
        )
    }

    warm(upcomingSongs)
}

/** Turns the playing row and the next one into their audio versions. */
internal fun PlaybackService.convertVideosAround(exoPlayer: ExoPlayer) {
    if (!MusicOnlyPlayback.isActive()) return
    if (crossfade?.isTransitioning() == true || versionSwapJob?.isActive == true) return
    val rows = listOf(exoPlayer.currentMediaItemIndex, exoPlayer.nextMediaItemIndex)
        .filter { it in 0 until exoPlayer.mediaItemCount }
        .distinct()
    MusicOnlyPlayback.forgetExcept(rows.map { exoPlayer.getMediaItemAt(it).mediaId }.toSet())
    for (index in rows) {
        val item = exoPlayer.getMediaItemAt(index)
        if (!MusicOnlyPlayback.wants(item)) continue
        val video = item.toSong()
        val audio = YtMusicRepository.cachedAudioVersion(video.videoId)
        when {
            audio == null -> lookUpMusicOnly(video)
            audio.videoId == video.videoId || audio.isVideo -> MusicOnlyPlayback.settle(video.videoId)
            else -> {
                applyMusicOnly(exoPlayer, index, item, video, audio)
                convertVideosAround(exoPlayer)
                return
            }
        }
    }
}

internal fun PlaybackService.lookUpMusicOnly(video: Song) {
    if (musicOnlyLookups[video.videoId]?.isActive == true) return
    musicOnlyLookups[video.videoId] = scope.launch {
        val audio = withTimeoutOrNull(MusicOnlyPlayback.ANSWER_TIMEOUT_MS) {
            resolveMusicOnly(video)
        }
        musicOnlyLookups.remove(video.videoId)
        if (audio == null || audio.videoId == video.videoId || audio.isVideo) {
            TrackLog.d("LilyBloom Music", "music-only: no audio version, playing the original video", about = video.videoId)
            MusicOnlyPlayback.settle(video.videoId)
        } else if (audio != YtMusicRepository.cachedAudioVersion(video.videoId)) {
            YtMusicRepository.rememberAudioVersion(video.videoId, audio)
        }
        val live = player ?: return@launch
        convertVideosAround(live)
        if (live.isPlaying) prefetchAround(live)
    }
}

/** The audio row for [video] under "Replace music videos with tracks". */
internal suspend fun PlaybackService.resolveMusicOnly(video: Song): Song? {
    val hasAddons = SourceRegistry.activeForPlayback().any { it.kind == SourceKind.ADDON }
    if (!hasAddons) {
        return runCatching { YtMusicRepository.resolveAudio(video) }.getOrNull()
    }
    return coroutineScope {
        val target = TrackMatcher.targetOf(video)
        val addon = async(Dispatchers.IO + TrackLog.about(video.videoId)) {
            runCatching { SourceResolver.addonAudioFor(target) }.getOrNull()
        }
        val youtube = async(Dispatchers.IO + TrackLog.about(video.videoId)) {
            runCatching { YtMusicRepository.resolveAudio(video) }.getOrNull()
        }
        val addonFirst = select<Boolean> {
            addon.onAwait { true }
            youtube.onAwait { false }
        }
        if (addonFirst) {
            val found = addon.await()
            if (found != null) {
                youtube.cancel()
                TrackLog.d(
                    "LilyBloom Music",
                    "music-only: addon track '${found.title}' (${found.videoId})",
                    about = video.videoId,
                )
                return@coroutineScope found
            }
            return@coroutineScope youtube.await()
        }
        val fromYouTube = youtube.await()
        if (fromYouTube == null || fromYouTube.videoId == video.videoId || fromYouTube.isVideo) {
            return@coroutineScope addon.await()
        }
        val nearby = withTimeoutOrNull(MusicOnlyPlayback.ADDON_PREFERENCE_WINDOW_MS) { addon.await() }
        addon.cancel()
        nearby
            ?.also {
                TrackLog.d(
                    "LilyBloom Music",
                    "music-only: addon track '${it.title}' (${it.videoId})",
                    about = video.videoId,
                )
            }
            ?: fromYouTube
    }
}

internal fun PlaybackService.applyMusicOnly(exoPlayer: ExoPlayer, index: Int, item: MediaItem, video: Song, audio: Song) {
    TrackLog.d("LilyBloom Music", "music-only: playing '${audio.title}' (${audio.videoId})", about = video.videoId)
    YtMusicRepository.rememberVideoVersion(audio.videoId, video)
    val replacement = QueueShuffle.withQueueMetadata(
        audio.asMusicOnlyOf(video).toMediaItem(),
        newEntryId = item.queueEntryId,
        newCanonicalIndex = item.canonicalIndex,
        newTier = item.queueTier,
        newContextCycleId = item.contextCycleId,
        newSetVideoId = video.setVideoId,
        newFeedbackToken = video.feedbackToken,
    )
    val isCurrent = index == exoPlayer.currentMediaItemIndex
    if (isCurrent && exoPlayer.isPlaying) {
        smoothSwapCurrentTrackVersion(replacement)
        return
    }
    val position = if (isCurrent) exoPlayer.currentPosition else 0L
    exoPlayer.replaceMediaItem(index, replacement)
    if (position > 0L) {
        val mapped = YtMusicRepository.versionTimeMap(video.videoId, audio.videoId)?.map(position) ?: position
        exoPlayer.seekTo(exoPlayer.currentMediaItemIndex, mapped.coerceAtLeast(0L))
    }
}

/** Puts a YouTube-queued track back on YouTube when the addon copy it started on decodes. */
internal fun PlaybackService.checkSubstituteLength(exoPlayer: ExoPlayer) {
    val item = exoPlayer.currentMediaItem ?: return
    val uri = item.localConfiguration?.uri ?: return
    if (uri.scheme != "lilybloom" || uri.authority == "source") return
    if (QualityUpgrade.cacheTag(uri) != null) return
    val key = uri.toString()
    if (key == lengthCheckedUri) return
    if (exoPlayer.playbackState != Player.STATE_READY) return
    val decodedMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
    lengthCheckedUri = key
    val videoId = uri.getQueryParameter("v") ?: return
    val expectedSec = SourceResolver.targetIn(uri).durationSec
        ?: DirectSourceGate.knownLength(videoId)
        ?: return
    val expectedMs = expectedSec * 1_000L
    val substituted = StreamChoice.isSubstitute(videoId)
    val unattributed = StreamChoice.of(videoId) == null && SourceResolver.canSubstituteForYouTube()
    val wrong = when {
        substituted -> abs(decodedMs - expectedMs) > upgradeLengthSlackMs + 1_000L
        unattributed -> decodedMs < expectedMs / 2
        else -> false
    }
    if (!wrong) return
    TrackLog.w(
        "LilyBloom Music",
        "'${item.mediaMetadata.title}' decodes to ${decodedMs}ms against ${expectedSec}s listed " +
            "(tolerance ±${AppSettings.upgradeLengthSlackSeconds.value}s) on " +
            if (substituted) "an addon copy" else "a cached copy of unknown origin",
        about = item.mediaId,
    )
    replaceWithYouTube(
        item = item,
        playbackUri = uri,
        position = 0L,
        keepComplete = false,
        why = "is the wrong length on the copy it started on",
    )
}

/** Ticks [driveDirectWindow] for as long as the service runs. */
internal fun PlaybackService.watchDirectWindow() {
    scope.launch {
        while (isActive) {
            driveDirectWindow()
            delay(DIRECT_WINDOW_STEP_MS)
        }
    }
}

/** Direct Source Stream's read-ahead, and the only one it has. */
internal fun PlaybackService.driveDirectWindow() {
    val exoPlayer = player ?: return
    checkSubstituteLength(exoPlayer)
    val audible = buildSet {
        exoPlayer.currentMediaItem?.mediaId?.let(::add)
        if (crossfade?.isTransitioning() == true) spare?.currentMediaItem?.mediaId?.let(::add)
    }
    if (DirectSourceGate.onPlaying(audible)) AudioCache.cancelDirect()
    if (!DirectSourceGate.isActive() || !exoPlayer.isPlaying) return
    if (SystemClock.elapsedRealtime() - lastSeekAt < SEEK_SETTLE_MS) return
    val current = exoPlayer.currentMediaItem ?: return
    val nextIndex = exoPlayer.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return
    val next = exoPlayer.getMediaItemAt(nextIndex)
    if (MusicOnlyPlayback.wants(next)) return
    val duration = exoPlayer.duration
    if (duration == C.TIME_UNSET || duration <= 0L) return
    val boundary = crossfade?.plannedTransitionFor(current.mediaId) ?: duration
    val speed = exoPlayer.playbackParameters.speed.coerceAtLeast(MIN_WINDOW_SPEED)
    val remaining = ((boundary - exoPlayer.currentPosition) / speed).toLong()
    if (remaining > DirectSourceGate.WINDOW_MS) return
    if (!DirectSourceGate.openNext(next.mediaId)) return
    TrackLog.d(
        "LilyBloom Music",
        "direct window open: ${next.mediaId} with ${remaining}ms to the transition",
        about = next.mediaId,
    )
    val song = next.toSong()
    AudioCache.noteSongs(listOf(song))
    AudioCache.prefetchDirect(AudioCache.Upcoming(song.videoId, TrackMatcher.targetOf(song)))
}

/** Stops both rendition selection and byte read-ahead, and makes resume retry. */
internal fun PlaybackService.cancelPrefetch() {
    preferredPrefetchRequest = null
    artworkPrefetchJob?.cancel()
    artworkPrefetchJob = null
    artworkPrefetchKey = null
    AudioCache.cancel()
}

/** The next and previous covers, warmed at the player's rung while this track plays. */
internal fun PlaybackService.prefetchNeighbourArtwork(player: ExoPlayer) {
    val neighbours = listOf(player.nextMediaItemIndex, player.previousMediaItemIndex)
        .filter { it in 0 until player.mediaItemCount }
        .distinct()
        .map { player.getMediaItemAt(it).toSong() }
    val key = neighbours.joinToString("|") { it.videoId }
    if (key == artworkPrefetchKey) return
    artworkPrefetchKey = key
    artworkPrefetchJob?.cancel()
    lyricsPrefetchJob?.cancel()
    if (neighbours.isEmpty()) return
    artworkPrefetchJob = ArtworkPrefetch.enqueue(
        this,
        neighbours.map { it.artworkAt(PLAYER_ART_PX) },
        PLAYER_ART_PX,
    )
    if (AppSettings.syncedLyrics.value) {
        lyricsPrefetchJob = scope.launch(Dispatchers.IO) {
            for (song in neighbours) {
                if (song.localUri != null) continue
                val durationMs = song.durationMillis()
                if (durationMs <= 0L) continue
                runCatching {
                    LyricsRepository.lyrics(
                        videoId = song.videoId,
                        title = song.title,
                        artist = song.artist,
                        durationMs = durationMs,
                        album = song.albumName,
                        sources = AppSettings.lyricsSources.value,
                        order = AppSettings.lyricsSourceOrder.value,
                        prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                    )
                }
            }
        }
    }
}

/** Feeds played-seconds to [PlaybackTracker]. */
internal fun PlaybackService.reportProgress() {
    scope.launch {
        var remoteSampling = false
        while (isActive) {
            val player = this@reportProgress.player
            if (player != null && player.isPlaying) {
                lastPositionSeconds = player.currentPosition / 1000
                player.currentMediaItem?.mediaId?.let {
                    PlaybackTracker.onProgress(it, lastPositionSeconds)
                }
                player.currentMediaItem?.toSong()?.let {
                    ListeningRecorder.onSample(it, player.duration)
                }
                savePlaybackState(player)
                publishNerdStats()
                lookForBetterCopy(player)
            } else if (speakers.active) {
                val playingRemotely = speakers.isPlaying
                if (playingRemotely) {
                    player?.currentMediaItem?.toSong()?.let {
                        val length = speakers.durationMs.takeIf { d -> d != C.TIME_UNSET && d > 0 }
                            ?: (player?.duration ?: 0L)
                        ListeningRecorder.onSample(it, length)
                    }
                } else if (remoteSampling) {
                    ListeningRecorder.onStopped()
                }
                remoteSampling = playingRemotely
            } else if (remoteSampling) {
                remoteSampling = false
                ListeningRecorder.onStopped()
            }
            delay(PROGRESS_SAMPLE_MS)
        }
    }
}

/** Pause when the sleep timer runs out. `collectLatest` is what makes re-setting the timer. */
/** Pauses through the session wrapper, so a sleep timer stops whichever destination is. */
internal fun PlaybackService.pauseActiveForSleep() {
    sleepPauseTarget(mediaSession?.player, player)?.pause()
}

internal fun PlaybackService.watchSleepTimer() {
    scope.launch {
        SleepTimer.deadline.collectLatest { deadline ->
            if (deadline == null) return@collectLatest
            var faded: ExoPlayer? = null
            try {
                val fadeDurationMs = if (AppSettings.sleepTimerFadeOut.value) SleepTimer.FADE_OUT_DURATION_MS else 0L
                val totalRemaining = deadline - SystemClock.elapsedRealtime()
                val waitBeforeFade = (totalRemaining - fadeDurationMs).coerceAtLeast(0L)
                if (waitBeforeFade > 0) delay(waitBeforeFade)

                val remainingBeforeFade = deadline - SystemClock.elapsedRealtime()
                if (fadeDurationMs > 0 && remainingBeforeFade > 0) {
                    val fadeStart = SystemClock.elapsedRealtime()
                    val actualDuration = remainingBeforeFade.coerceAtMost(fadeDurationMs)
                    while (true) {
                        val elapsed = SystemClock.elapsedRealtime() - fadeStart
                        val remaining = (actualDuration - elapsed).coerceAtLeast(0L)
                        player?.let {
                            it.volume = SleepTimer.calculateFadeVolume(remaining, actualDuration, true)
                            faded = it
                        }
                        if (elapsed >= actualDuration) break
                        delay(100L)
                    }
                }

                pauseActiveForSleep()
                SleepTimer.cancel()
            } finally {
                faded?.volume = 1f
            }
        }
    }
}

/** Buffers as far ahead as a whole track rather than a rolling window. */
internal fun PlaybackService.farBufferingLoadControl() = DefaultLoadControl.Builder()
    .setBufferDurationsMs(
        DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
        FAR_BUFFER_MS,
        START_PLAYBACK_MS,
        RESUME_PLAYBACK_MS,
    )
    .setTargetBufferBytes(FAR_BUFFER_BYTES)
    .setBackBuffer( BACK_BUFFER_MS, true)
    .build()
