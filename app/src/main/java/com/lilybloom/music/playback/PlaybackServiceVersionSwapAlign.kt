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

internal fun PlaybackService.measureVersionAlignmentAsync(sourceSong: Song, targetSong: Song): Deferred<Long?> {
    val sourceId = sourceSong.videoId
    val targetId = targetSong.videoId
    val key = sourceId to targetId
    VersionAudioAligner.getCachedOffsetMs(sourceId, targetId)?.let { return CompletableDeferred(it) }
    versionAlignmentMeasurements[key]?.let { return it }
    val deferred = scope.async(Dispatchers.Main) {
        try {
            val sourceUri = Uri.parse(sourceSong.localUri ?: AutomixAnalysisSource.opusUri(sourceId))
            val targetUri = Uri.parse(targetSong.localUri ?: AutomixAnalysisSource.opusUri(targetId))
            withContext(Dispatchers.IO) {
                val sourceHead = async {
                    sourceSong.localUri != null ||
                        AudioCache.awaitAnalysisHead(sourceUri, ALIGNMENT_HEAD_TIMEOUT_MS)
                }
                val targetHead = async {
                    targetSong.localUri != null ||
                        AudioCache.awaitAnalysisHead(targetUri, ALIGNMENT_HEAD_TIMEOUT_MS)
                }
                val sourceReady = sourceHead.await()
                val targetReady = targetHead.await()
                if (!sourceReady || !targetReady) {
                    TrackLog.w(
                        "LilyBloom Music",
                        "version alignment head short on disk (source=$sourceReady, " +
                            "target=$targetReady) for '${sourceSong.title}'",
                        sourceId,
                    )
                }
            }
            withTimeoutOrNull(ALIGNMENT_MEASURE_TIMEOUT_MS) {
                VersionAudioAligner.findOffsetMs(
                    context = this@measureVersionAlignmentAsync,
                    sourceSong = sourceSong,
                    targetSong = targetSong,
                )
            }
        } finally {
            versionAlignmentMeasurements.remove(key)
        }
    }
    versionAlignmentMeasurements[key] = deferred
    return deferred
}

internal suspend fun PlaybackService.prepareVersionAlignment(
    sourceSong: Song,
    targetSong: Song,
    currentPosMs: Long,
): Long {
    val sourceId = sourceSong.videoId
    val targetId = targetSong.videoId

    VersionAudioAligner.getCachedOffsetMs(sourceId, targetId)?.let { cached ->
        val cachedToken = VersionAudioAligner.beginAttempt(sourceId, targetId)
        VersionAudioAligner.publishPhase(
            cachedToken,
            VersionAudioAligner.CutPhase.ALIGNED,
            cached,
            fromCache = true,
        )
        return cached
    }

    val token = VersionAudioAligner.beginAttempt(sourceId, targetId)
    try {
        VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.FETCHING)
        val deferred = measureVersionAlignmentAsync(sourceSong, targetSong)
        VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.MEASURING)
        val measured = deferred.await()
        if (measured == null) {
            TrackLog.w(
                "LilyBloom Music",
                "version alignment found nothing to measure for '${sourceSong.title}'; switching with no shift",
                sourceId,
            )
            VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.FAILED)
            return 0L
        }
        VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.ALIGNED, measured)
        return measured
    } catch (e: CancellationException) {
        VersionAudioAligner.publishPhase(token, VersionAudioAligner.CutPhase.FAILED)
        throw e
    }
}

/** Credits [incoming]'s configured audio format to its own current track. */
internal fun PlaybackService.adoptFormatOf(incoming: ExoPlayer) {
    if (incoming.audioFormat == null) return
    audioFormatFor = incoming.currentMediaItem?.mediaId
}

internal fun PlaybackService.adoptPlayerForVersionSwap(outgoing: ExoPlayer, incoming: ExoPlayer) {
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
    crossfade?.listenTo(incoming)

    incoming.volume = 1f
    outgoing.stop()
    outgoing.clearMediaItems()
    outgoing.volume = 1f

    swappingMediaId = null
    refreshCustomLayouts()

    onTrackBecameCurrent(
        incoming.currentMediaItem,
        previousEnded = false,
        reason = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
        alreadyAudible = true,
    )
}

/** Reopens the current song through YouTube and remembers that choice. */
internal fun PlaybackService.revertCurrentToOriginal() {
    val activePlayer = player ?: return
    val index = activePlayer.currentMediaItemIndex
    if (index !in 0 until activePlayer.mediaItemCount) return
    val song = activePlayer.currentMediaItem?.toSong() ?: return
    if (!song.hasYouTubeOriginal() ||
        song.localUri != null ||
        OriginalVersion.isPinned(song.videoId)
    ) {
        return
    }

    OriginalVersion.pin(song.videoId)
    val position = activePlayer.currentPosition
    val wasPlaying = activePlayer.isPlaying
    swappingMediaId = song.videoId
    activePlayer.replaceMediaItem(index, song.toDirectYouTubeMediaItem())
    activePlayer.seekTo(index, position)
    if (wasPlaying) activePlayer.play()
    refreshCustomLayouts()
}

/** Swaps the current track to an alternate version (video/audio). */
internal fun PlaybackService.swapCurrentToVersion(args: Bundle) {
    val activePlayer = player ?: return
    val index = activePlayer.currentMediaItemIndex
    if (index !in 0 until activePlayer.mediaItemCount) return
    val song = activePlayer.currentMediaItem?.toSong() ?: return

    val targetVideoId = args.getString("targetVideoId")
    val targetIsVideo = args.getBoolean("targetIsVideo", false)

    if (targetVideoId == null || targetVideoId == song.videoId) return

    val position = activePlayer.currentPosition
    val wasPlaying = activePlayer.isPlaying
    if (ListenTogether.state.value.inParty ||
        crossfade?.isTransitioning() == true ||
        shouldDeferVersionSwap(remoteSpeakerActive = speakers.active)
    ) {
        publishSwapRejection(targetVideoId, versionSwapGeneration, "refused")
        return
    }
    swappingMediaId = targetVideoId
    PlaybackTracker.onVersionSwapped(song.videoId, targetVideoId)

    val targetSong = song.copy(
        videoId = targetVideoId,
        isVideo = targetIsVideo,
        isVideoOrigin = if (targetIsVideo) false else song.isVideoOrigin,
    )
    val currentItem = activePlayer.getMediaItemAt(index)
    val stamped = QueueShuffle.withQueueMetadata(
        targetSong.toMediaItem(),
        newEntryId = currentItem.queueEntryId,
        newCanonicalIndex = currentItem.canonicalIndex,
        newTier = currentItem.queueTier,
        newContextCycleId = currentItem.contextCycleId,
        newSetVideoId = song.setVideoId,
        newFeedbackToken = song.feedbackToken,
    )

    activePlayer.replaceMediaItem(index, stamped)
    transferServiceLyrics(song.videoId, targetVideoId)
    activePlayer.seekTo(index, position)
    if (wasPlaying) activePlayer.play()
    refreshCustomLayouts()
}
