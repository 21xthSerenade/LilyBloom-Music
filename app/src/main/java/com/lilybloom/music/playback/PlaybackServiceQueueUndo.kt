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

/** Whether reinsertion alone can recover the snapshot without touching the decoder/clock. */
internal fun PlaybackService.isQueueUndoSubsequence(held: List<MediaItem>, original: List<MediaItem>): Boolean {
    var next = 0
    original.forEach { if (next < held.size && held[next] === it) next++ }
    return next == held.size
}

internal suspend fun PlaybackService.undoQueueEdit(args: Bundle): Boolean {
    checkQueueUndoValidity()
    val edit = queueUndoEdit ?: return false
    if (args.getString(EXTRA_QUEUE_UNDO_TOKEN) != edit.token) return false
    if (!settleQueueUndoEdit()) return false
    checkQueueUndoValidity()
    if (queueUndoEdit !== edit) return false
    val raw = player ?: return false
    val before = edit.before
    val restoredWindow = before.window?.let { QueueWindow.restore(it) }
    val reinsertOnly = !edit.removedCurrent &&
        isQueueUndoSubsequence(edit.after.items, before.items)
    val position = if (edit.removedCurrent) edit.positionMs else
        (if (speakers.active) speakers.positionMs else raw.currentPosition).coerceAtLeast(0L)
    invalidateQueueUndo()
    boundedTopUpJob?.cancel()
    boundedTopUpJob = null
    boundedContextWindow = restoredWindow
    boundedEditState = before.edits
    val batch = QueueUndoRestoreBatch(raw, before.items, before.currentIndex)
    queueUndoRestoreBatch = batch
    try {
        if (reinsertOnly) {
            var index = 0
            while (index < before.items.size) {
                if (index < raw.mediaItemCount && raw.getMediaItemAt(index) === before.items[index]) {
                    index++
                } else {
                    val start = index
                    val nextHeld = if (index < raw.mediaItemCount) raw.getMediaItemAt(index) else null
                    while (index < before.items.size && before.items[index] !== nextHeld) index++
                    raw.addMediaItems(start, before.items.subList(start, index))
                }
            }
        } else {
            raw.setMediaItems(before.items, before.currentIndex, position)
            raw.prepare()
            raw.playWhenReady = !speakers.active && before.playWhenReady
            if (speakers.active &&
                !speakers.restoreQueueCurrent(raw.currentMediaItem, position, before.playWhenReady)
            ) return false
        }
        batch.applying = false
        val settled = withTimeoutOrNull(1_000L) { batch.settled.await(); true } ?: false
        if (!settled) return false
        if (!batch.matches(raw) || player !== raw) return false
        saveQueueSnapshotImmediately(raw)
        partySync?.onLocalIntent()
        return true
    } finally {
        if (queueUndoRestoreBatch === batch) queueUndoRestoreBatch = null
    }
}

/** A queue-screen tap on a history row. */
internal suspend fun PlaybackService.replayFromHistory(args: Bundle): Boolean {
    if (ListenTogether.state.value.controlsLocked || ListenTogether.state.value.inParty) return false
    val before = mediaSession?.player ?: return false
    val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
    val entryId = args.getString(EXTRA_QUEUE_MOVE_ENTRY)
    val mediaId = args.getString(EXTRA_QUEUE_MOVE_MEDIA)
    val candidates = (0 until before.mediaItemCount).filter { index ->
        val candidate = before.getMediaItemAt(index)
        candidate.mediaId == mediaId && candidate.queueEntryId == entryId
    }
    val originalIndex = if (entryId != null) {
        candidates.singleOrNull() ?: candidates.firstOrNull { it == requestedIndex }
    } else candidates.firstOrNull { it == requestedIndex }
    if (originalIndex == null || originalIndex >= before.currentMediaItemIndex) return false
    val original = before.getMediaItemAt(originalIndex)
    if (boundedContextWindow != null && original.queueTier == QueueTier.CONTEXT) return false
    val contextGeneration = boundedEditState.contextGeneration
    if (!settleQueueUndoEdit() || ListenTogether.state.value.controlsLocked ||
        ListenTogether.state.value.inParty || boundedEditState.contextGeneration != contextGeneration
    ) return false
    val activePlayer = activeSessionPlayer ?: return false
    val from = (0 until activePlayer.mediaItemCount)
        .filter { activePlayer.getMediaItemAt(it) === original }.singleOrNull() ?: return false
    if (!activePlayer.replayFromHistory(from)) return false
    player?.let({ saveQueueSnapshotImmediately(it) })
    return true
}

internal suspend fun PlaybackService.moveQueueEntryToUser(args: Bundle): Boolean {
    if (ListenTogether.state.value.controlsLocked) return false
    val before = mediaSession?.player ?: return false
    val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
    val entryId = args.getString(EXTRA_QUEUE_MOVE_ENTRY)
    val mediaId = args.getString(EXTRA_QUEUE_MOVE_MEDIA)
    val candidates = (0 until before.mediaItemCount).filter { index ->
        val candidate = before.getMediaItemAt(index)
        candidate.mediaId == mediaId && candidate.queueEntryId == entryId
    }
    val originalIndex = if (entryId != null) {
        candidates.singleOrNull() ?: candidates.firstOrNull { it == requestedIndex }
    } else candidates.firstOrNull { it == requestedIndex }
    if (originalIndex == null || originalIndex == before.currentMediaItemIndex) return false
    val original = before.getMediaItemAt(originalIndex)
    val wasHistory = originalIndex < before.currentMediaItemIndex
    val contextGeneration = boundedEditState.contextGeneration
    val partyCode = ListenTogether.state.value.code
    if (!settleQueueUndoEdit() || ListenTogether.state.value.controlsLocked ||
        ListenTogether.state.value.code != partyCode || boundedEditState.contextGeneration != contextGeneration
    ) return false
    val activePlayer = mediaSession?.player ?: return false
    val from = (0 until activePlayer.mediaItemCount)
        .filter { activePlayer.getMediaItemAt(it) === original }.singleOrNull() ?: return false
    if (from == activePlayer.currentMediaItemIndex ||
        (from < activePlayer.currentMediaItemIndex) != wasHistory
    ) return false
    val item = activePlayer.getMediaItemAt(from)
    val timeline = (0 until activePlayer.mediaItemCount).map { activePlayer.getMediaItemAt(it).toSong() }
    val insertion = QueueCoordinator.findUserQueueInsertionIndex(
        timeline = timeline,
        currentIndex = activePlayer.currentMediaItemIndex,
        isNext = AppSettings.swipeToPlayNext.value,
    )
    val target = if (from < insertion) insertion - 1 else insertion
    if (item.queueTier == QueueTier.USER_QUEUE && from == target) return false
    val window = boundedContextWindow
    if (!wasHistory && item.queueTier == QueueTier.CONTEXT && window != null &&
        !ListenTogether.state.value.inParty
    ) {
        if (boundedContextToken == null ||
            boundedContextRegistry.snapshot()?.contextToken != boundedContextToken
        ) return false
        val canonicalIndex = item.canonicalIndex ?: return false
        val cycleId = item.contextCycleId ?: return false
        val excluded = window.snapshot().excludedEntries
        val lastPlannedOccurrence = cycleId > window.cycleId &&
            (0 until window.canonicalSize).none { index ->
                index != canonicalIndex && QueueWindowEntry(index, cycleId) !in excluded
            }
        if (!lastPlannedOccurrence &&
            !window.exclude(QueueWindowEntry(canonicalIndex, cycleId))
        ) return false
    }
    activePlayer.replaceMediaItem(from, QueueShuffle.withQueueMetadata(item, newTier = QueueTier.USER_QUEUE))
    if (from != target) activePlayer.moveMediaItem(from, target)
    if (from == target) {
        val entryId = item.queueEntryId
        if (entryId != null) {
            mediaSession?.let { session ->
                val extras = Bundle(session.sessionExtras)
                val revision = extras.getLong(EXTRA_QUEUE_REFRESH_REVISION, 0L) + 1L
                extras.putLong(EXTRA_QUEUE_REFRESH_REVISION, revision)
                extras.putString(EXTRA_QUEUE_REFRESH_ENTRY_ID, entryId)
                extras.putString(EXTRA_QUEUE_REFRESH_MEDIA_ID, item.mediaId)
                extras.putString(EXTRA_QUEUE_REFRESH_TIER, QueueTier.USER_QUEUE.name)
                session.setSessionExtras(extras)
            }
        }
    }
    partySync?.onLocalIntent()
    player?.let({ saveQueueSnapshotImmediately(it) })
    return true
}
