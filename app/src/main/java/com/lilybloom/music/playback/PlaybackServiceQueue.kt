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


internal data class QueueUndoFingerprint(
    val player: ExoPlayer,
    val items: List<MediaItem>,
    val currentIndex: Int,
    val repeatMode: Int,
    val playWhenReady: Boolean,
    val contextToken: String?,
    val contextRegistryToken: String?,
    val contextVersion: Long?,
    val window: QueueWindowSnapshot?,
    val edits: BoundedQueueEditState,
    val source: QueueSource?,
    val sourceConfigs: List<*>,
    val routeRevision: Long,
    val castActive: Boolean,
    val watchActive: Boolean,
    val outputId: Int?,
    val selectedOutputId: Int?,
    val partyCode: String?,
    val partyQueueSeq: Long,
    val partyPlaybackSeq: Long,
    val partyPlaybackQueueSeq: Long,
    val controlsLocked: Boolean,
)

internal data class QueueUndoEdit(
    val token: String,
    val before: QueueUndoFingerprint,
    val positionMs: Long,
    val removedCurrent: Boolean,
    val after: QueueUndoFingerprint,
    val expiresAt: Long,
)

/** Only a matching restoration event batch may bypass pruning/cursor advancement. */
internal data class QueueUndoRestoreBatch(val player: ExoPlayer, val items: List<MediaItem>, val index: Int) {
    var applying = true
    val settled = CompletableDeferred<Unit>()
    fun matches(active: ExoPlayer): Boolean = player === active &&
        active.currentMediaItemIndex == index && active.mediaItemCount == items.size &&
        items.indices.all { active.getMediaItemAt(it) === items[it] }
}

internal fun PlaybackService.queueUndoFingerprint(): QueueUndoFingerprint? {
    val raw = player ?: return null
    val party = ListenTogether.state.value
    val context = boundedContextRegistry.snapshot()
    return QueueUndoFingerprint(
        player = raw,
        items = (0 until raw.mediaItemCount).map(raw::getMediaItemAt),
        currentIndex = raw.currentMediaItemIndex,
        repeatMode = raw.repeatMode,
        playWhenReady = if (speakers.active) speakers.playWhenReady else raw.playWhenReady,
        contextToken = boundedContextToken,
        contextRegistryToken = context?.contextToken,
        contextVersion = context?.version,
        window = boundedContextWindow?.snapshot(),
        edits = boundedEditState,
        source = boundedContextSource,
        sourceConfigs = SourceRegistry.configs.value.toList(),
        routeRevision = queueUndoRouteRevision,
        castActive = castPlayback.active,
        watchActive = watchSpeaker.active,
        outputId = resolveActiveOutputDevice()?.id,
        selectedOutputId = AudioRouting.selectedId.value,
        partyCode = party.code,
        partyQueueSeq = party.queue.seq,
        partyPlaybackSeq = party.playback.seq,
        partyPlaybackQueueSeq = party.playback.queueSeq,
        controlsLocked = party.controlsLocked,
    )
}

internal fun PlaybackService.invalidateQueueUndo() {
    queueUndoInvalidationRevision++
    queueUndoEdit = null
    queueUndoExpiryJob?.cancel()
    queueUndoExpiryJob = null
    QueueScreenUndo.clear()
}

internal fun PlaybackService.checkQueueUndoValidity() {
    val edit = queueUndoEdit ?: return
    if (SystemClock.elapsedRealtime() >= edit.expiresAt ||
        crossfade?.isTransitioning() == true || versionSwapJob?.isActive == true ||
        queueUndoFingerprint() != edit.after
    ) invalidateQueueUndo()
}

internal fun PlaybackService.isQueueUndoRestoring(raw: ExoPlayer): Boolean = queueUndoRestoreBatch?.let {
    it.player === raw && (it.applying || it.matches(raw))
} == true

internal suspend fun PlaybackService.settleQueueUndoEdit(): Boolean = withTimeoutOrNull(5_000L) {
    versionSwapJob?.join()
    if (crossfade?.isTransitioning() == true) crossfade?.onSkipRequested()
    while (crossfade?.isTransitioning() == true || versionSwapJob?.isActive == true) delay(16L)
    true
} ?: false

internal fun PlaybackService.queueEntryIdentities(args: Bundle): List<QueueEntryIdentity>? {
    val mediaIds = args.getStringArrayList(EXTRA_QUEUE_BULK_MEDIA_IDS) ?: return null
    val entryIds = args.getStringArrayList(EXTRA_QUEUE_BULK_ENTRY_IDS) ?: return null
    val hasEntryIds = args.getBooleanArray(EXTRA_QUEUE_BULK_ENTRY_ID_PRESENT) ?: return null
    val occurrences = args.getIntArray(EXTRA_QUEUE_BULK_OCCURRENCES) ?: return null
    if (mediaIds.isEmpty() || mediaIds.size != entryIds.size ||
        mediaIds.size != hasEntryIds.size || mediaIds.size != occurrences.size
    ) return null
    if (mediaIds.indices.any {
            mediaIds[it].isBlank() || occurrences[it] < 0 ||
                (hasEntryIds[it] && entryIds[it].isEmpty()) ||
                (!hasEntryIds[it] && entryIds[it].isNotEmpty())
        }
    ) return null
    return mediaIds.indices.map { index ->
        QueueEntryIdentity(
            mediaIds[index],
            entryIds[index].takeIf { hasEntryIds[index] },
            occurrences[index],
        )
    }
}

internal fun PlaybackService.resolveQueueEntryIndices(
    before: QueueUndoFingerprint,
    identities: List<QueueEntryIdentity>,
    window: QueueWindow?,
): List<Int> {
    val candidates = HashMap<Pair<String, String?>, MutableList<Int>>()
    before.items.forEachIndexed { index, item ->
        candidates.getOrPut(item.mediaId to item.queueEntryId) { mutableListOf() } += index
    }
    val requested = HashSet<QueueEntryIdentity>()
    val indices = mutableListOf<Int>()
    identities.forEach { identity ->
        if (!requested.add(identity)) return@forEach
        val index = candidates[identity.mediaId to identity.queueEntryId]
            ?.getOrNull(identity.occurrence) ?: return@forEach
        val item = before.items[index]
        if (index > before.currentIndex && item.queueTier == QueueTier.CONTEXT) {
            val canonicalIndex = item.canonicalIndex
            val cycleId = item.contextCycleId
            if (window == null || canonicalIndex == null || cycleId == null ||
                !window.exclude(QueueWindowEntry(canonicalIndex, cycleId))
            ) return@forEach
        }
        indices += index
    }
    return indices.sorted()
}

internal fun PlaybackService.sameQueueUndoRoute(
    before: QueueUndoFingerprint,
    current: QueueUndoFingerprint,
): Boolean = before.player === current.player &&
    before.contextToken == current.contextToken &&
    before.contextRegistryToken == current.contextRegistryToken &&
    before.source == current.source &&
    before.sourceConfigs == current.sourceConfigs &&
    before.routeRevision == current.routeRevision &&
    before.castActive == current.castActive &&
    before.watchActive == current.watchActive &&
    before.outputId == current.outputId &&
    before.selectedOutputId == current.selectedOutputId &&
    before.partyCode == current.partyCode &&
    before.controlsLocked == current.controlsLocked

internal suspend fun PlaybackService.finishQueueUndoRemoval(
    before: QueueUndoFingerprint,
    raw: ExoPlayer,
    oldPosition: Long,
    removedCurrent: Boolean,
    mutationSettled: CompletableDeferred<Unit>,
    removedCount: Int,
    messageForCount: (Int) -> String,
): Boolean {
    partySync?.onLocalIntent()
    saveQueueSnapshotImmediately(raw)
    val synchronousAfter = queueUndoFingerprint() ?: return true
    val settlingRevision = queueUndoInvalidationRevision
    boundedTopUpJob?.join()
    val settled = withTimeoutOrNull(1_000L) { mutationSettled.await(); true } ?: false
    if (queueUndoMutationSettled === mutationSettled) queueUndoMutationSettled = null
    if (!settled) return true
    delay(1L)
    val after = queueUndoFingerprint() ?: return true
    if (queueUndoInvalidationRevision != settlingRevision ||
        after != synchronousAfter.copy(items = after.items, window = after.window, edits = after.edits) ||
        after.edits.contextGeneration != synchronousAfter.edits.contextGeneration ||
        !isQueueUndoSubsequence(synchronousAfter.items, after.items)
    ) return true
    val token = UUID.randomUUID().toString()
    val edit = QueueUndoEdit(
        token, before, oldPosition, removedCurrent, after,
        SystemClock.elapsedRealtime() + 4_500L,
    )
    queueUndoEdit = edit
    QueueScreenUndo.publish(QueueUndoNotice(token, messageForCount(removedCount)))
    queueUndoExpiryJob = scope.launch {
        while (queueUndoEdit === edit) {
            delay(minOf(100L, (edit.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(1L)))
            checkQueueUndoValidity()
        }
    }
    return true
}

internal suspend fun PlaybackService.removeQueueEntriesWithUndo(args: Bundle): Boolean {
    if (ListenTogether.state.value.controlsLocked) return false
    val requested = queueUndoFingerprint() ?: return false
    val identities = queueEntryIdentities(args) ?: return false
    if (!settleQueueUndoEdit()) return false
    val before = queueUndoFingerprint() ?: return false
    if (!sameQueueUndoRoute(requested, before) || ListenTogether.state.value.controlsLocked) return false
    if (before.window != null &&
        (before.contextToken != before.contextRegistryToken || boundedContextWindow == null)
    ) return false

    val contextWindow = before.window?.let { QueueWindow.restore(it) }
    val indices = resolveQueueEntryIndices(before, identities, contextWindow)
    if (indices.isEmpty()) return false
    val raw = before.player
    val oldPosition = (if (speakers.active) speakers.positionMs else raw.currentPosition).coerceAtLeast(0L)
    val removedCurrent = before.currentIndex in indices
    invalidateQueueUndo()
    boundedContextWindow = contextWindow
    val mutationSettled = CompletableDeferred<Unit>()
    queueUndoMutationSettled = mutationSettled
    try {
        var end = indices.size
        while (end > 0) {
            var start = end - 1
            while (start > 0 && indices[start - 1] == indices[start] - 1) start--
            raw.removeMediaItems(indices[start], indices[end - 1] + 1)
            end = start
        }
    } catch (error: Exception) {
        queueUndoMutationSettled = null
        boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
        throw error
    }
    val removedCount = before.items.size - raw.mediaItemCount
    if (removedCount <= 0) {
        queueUndoMutationSettled = null
        boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
        return false
    }
    return finishQueueUndoRemoval(
        before = before,
        raw = raw,
        oldPosition = oldPosition,
        removedCurrent = removedCurrent,
        mutationSettled = mutationSettled,
        removedCount = removedCount,
        messageForCount = { count ->
            resources.getQuantityString(R.plurals.queue_removed_count, count, count)
        },
    )
}

/** Same native remove/clear semantics as before; only this command records an inverse. */
internal suspend fun PlaybackService.removeQueueWithUndo(args: Bundle, clear: Boolean): Boolean {
    if (ListenTogether.state.value.controlsLocked) return false
    val requested = queueUndoFingerprint() ?: return false
    val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
    if (!clear) {
        val item = requested.items.getOrNull(requestedIndex) ?: return false
        if (item.mediaId != args.getString(EXTRA_QUEUE_MOVE_MEDIA) ||
            item.queueEntryId != args.getString(EXTRA_QUEUE_MOVE_ENTRY)
        ) return false
    }
    if (!settleQueueUndoEdit() || queueUndoFingerprint() != requested) return false
    val before = queueUndoFingerprint() ?: return false
    if (before.window != null && before.contextToken != before.contextRegistryToken) return false
    val raw = before.player
    val indices = if (clear) {
        (before.currentIndex + 1 until before.items.size).filter {
            before.items[it].queueTier == QueueTier.USER_QUEUE
        }
    } else listOf(requestedIndex)
    if (indices.isEmpty()) return false
    val oldPosition = (if (speakers.active) speakers.positionMs else raw.currentPosition).coerceAtLeast(0L)
    val removedCurrent = before.currentIndex in indices
    invalidateQueueUndo()
    val mutationSettled = CompletableDeferred<Unit>()
    queueUndoMutationSettled = mutationSettled
    try {
        if (clear) QueueCoordinator.clearUserQueue(raw) else raw.removeMediaItem(requestedIndex)
    } catch (error: Exception) {
        queueUndoMutationSettled = null
        throw error
    }
    if (raw.mediaItemCount == before.items.size) {
        queueUndoMutationSettled = null
        boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
        return false
    }
    val removedCount = before.items.size - raw.mediaItemCount
    return finishQueueUndoRemoval(
        before = before,
        raw = raw,
        oldPosition = oldPosition,
        removedCurrent = removedCurrent,
        mutationSettled = mutationSettled,
        removedCount = removedCount,
        messageForCount = {
            if (clear) getString(R.string.queue_cleared)
            else getString(
                R.string.queue_removed_song,
                before.items[requestedIndex].mediaMetadata.title?.toString().orEmpty(),
            )
        },
    )
}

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

internal fun PlaybackService.toggleShuffleFromSession() {
    if (ListenTogether.state.value.controlsLocked) {
        reportPartyLocked()
        return
    }
    crossfade?.cancelAutoMixVisual()
    val window = boundedContextWindow
    if (window != null && !ListenTogether.state.value.inParty) {
        val target = !(boundedEditState.desiredShuffle ?: window.isShuffleEnabled)
        boundedEditState = BoundedQueueEdits.requestShuffle(
            boundedEditState,
            desiredShuffle = target,
        )
        if (crossfade?.isTransitioning() != true) applyDeferredBoundedQueueEdit()
        return
    }
    if (ListenTogether.state.value.inParty) QueueShuffle.clearCanonicalContext()
    player?.let(QueueShuffle::toggle)
    refreshCustomLayouts()
}

/** Latest desired shuffle state wins. */
internal fun PlaybackService.applyDeferredBoundedQueueEdit() {
    val exoPlayer = player ?: return
    val window = boundedContextWindow ?: return
    if (ListenTogether.state.value.inParty || crossfade?.isTransitioning() == true) return
    val settlement = BoundedQueueEdits.settle(
        state = boundedEditState,
        settledGeneration = boundedEditState.contextGeneration,
    )
    val edit = settlement.edit ?: return
    boundedEditState = settlement.state
    boundedContextAnchor(exoPlayer)?.let { anchor ->
        if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
    }
    if (edit.desiredShuffle != null) {
        window.setShuffle(edit.desiredShuffle, shuffleSeed = Random.nextLong())
        QueueShuffle.setEnabled(edit.desiredShuffle)
        AppSettings.setShuffleEnabled(edit.desiredShuffle)
        replaceBoundedUpcoming(exoPlayer, window)
    }
    if (edit.refresh) replaceBoundedUpcoming(exoPlayer, window)
    if (edit.topUp) {
        applyBoundedContextTopUp()
    }
    refreshCustomLayouts()
}

/** Replace only the bounded upcoming tail, retaining current/history and tiers. */
internal fun PlaybackService.replaceBoundedUpcoming(exoPlayer: ExoPlayer, window: QueueWindow) {
    val snapshot = boundedContextRegistry.snapshot() ?: return
    if (snapshot.contextToken != boundedContextToken) return
    window.extendTo(snapshot.songs.size)
    val from = exoPlayer.currentMediaItemIndex + 1
    if (from < 0) return
    val existing = (from until exoPlayer.mediaItemCount).map(exoPlayer::getMediaItemAt)
    val users = existing.filter { it.queueTier == QueueTier.USER_QUEUE }
    val autoplay = existing.filter { it.queueTier == QueueTier.AUTOPLAY }
    val existingContext = existing.filter { it.queueTier == QueueTier.CONTEXT }
        .associateBy { QueueWindowEntry(it.canonicalIndex ?: -1, it.contextCycleId ?: window.cycleId) }
    val context = BoundedQueuePlanner.physicalUpcoming(
        window = window,
        repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL &&
            BoundedQueuePlanner.canRepeat(snapshot.continuationState),
    ).map { entry ->
        existingContext[entry] ?: boundedMediaItem(
            snapshot.songs[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId,
        )
    }
    QueueShuffle.replaceChanged(exoPlayer, from, exoPlayer.mediaItemCount, users + context + autoplay)
}

/** Installs the first bounded window for an album/playlist request. */
internal fun PlaybackService.startBoundedContext(args: Bundle) {
    val requestToken = args.getString(EXTRA_BOUNDED_CONTEXT_SONGS) ?: return
    val request = BoundedContextRequests.take(requestToken) ?: return
    val result = prepareBoundedContext(request) ?: return
    val exoPlayer = player ?: return
    crossfade?.cancelAutoMixVisual()
    exoPlayer.setMediaItems(result.mediaItems, result.startIndex, result.startPositionMs)
    saveBoundedContextSnapshot(exoPlayer)
    exoPlayer.prepare()
    exoPlayer.play()
}

internal fun PlaybackService.prepareBoundedContext(
    request: BoundedContextRequests.Request,
): MediaSession.MediaItemsWithStartPosition? {
    val exoPlayer = player ?: return null
    if (CastController.state.value.casting || castPlayback.active) {
        request.handoffToken?.let(BoundedContextRequests::discard)
        return null
    }
    BoundedContextPersistence.clearImmediately()
    boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)

    val source = request.source
    val requestedSongs = request.songs
        .filterNot { it.isUnresolvedSpotify }
        .map { it.copy(
            queueTier = QueueTier.CONTEXT,
            playbackSource = source.title,
            playbackSourceType = source.type,
            playbackSourceId = source.id,
        ) }
    if (requestedSongs.isEmpty()) return null

    val requestedIndex = request.songs.take(request.startIndex.coerceAtLeast(0))
        .count { !it.isUnresolvedSpotify }
        .coerceIn(requestedSongs.indices)
    val selectedKey = requestedSongs[requestedIndex].contextEntryKey()
    val contextToken = "${source.type.name}:${source.id.orEmpty()}:${UUID.randomUUID()}"
    val registered = boundedContextRegistry.register(
        contextToken = contextToken,
        sourceKey = "${source.type.name}:${source.id.orEmpty()}",
        browseId = source.id,
        songs = requestedSongs,
        continuationToken = request.continuationToken,
    )
    val selectedIndex = registered.songs.indexOfFirst { it.contextEntryKey() == selectedKey }
        .takeIf { it >= 0 } ?: 0
    val shuffle = request.shuffle
    val window = QueueWindow(registered.songs.size, shuffleSeed = Random.nextLong())
        .startAt(selectedIndex, shuffle)

    boundedContinuationJob?.cancel()
    boundedContextWindow = window
    boundedContextToken = contextToken
    boundedContextSource = source
    boundedContextRequest = request
    BoundedContextRequests.publish(request, registered)

    val currentIndex = exoPlayer.currentMediaItemIndex
    val upcoming = if (currentIndex in 0 until exoPlayer.mediaItemCount) {
        (currentIndex + 1 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }
    } else {
        emptyList()
    }
    val userQueue = upcoming.filter { it.queueTier == QueueTier.USER_QUEUE }.map(MediaItem::toSong)
    repeatAllStash = emptyList()
    repeatAllStashSeed = null
    val repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL
    val plan = BoundedQueuePlanner.buildInitialPlan(
        contextSnapshot = registered,
        selectedIndex = selectedIndex,
        queueWindow = window,
        preservedUserQueue = userQueue,
        repeatAll = repeatAll,
    )

    boundedCanonicalJob?.cancel()
    QueueShuffle.clearCanonicalContext()
    boundedCanonicalJob = scope.launch(Dispatchers.Default) {
        val canonicalItems = registered.songs.mapIndexed { index, song ->
            val canonical = song.copy(queueEntryId = "context:$contextToken:$index")
            QueueShuffle.withQueueMetadata(
                canonical.toMediaItem(),
                newEntryId = canonical.queueEntryId,
                newCanonicalIndex = index,
                newTier = QueueTier.CONTEXT,
            )
        }
        if (isActive) QueueShuffle.setCanonicalContext(canonicalItems)
    }

    val items = boundedMediaItems(plan, window)
    val start = plan.history.size
    startBoundedContinuationLoading(contextToken)
    return MediaSession.MediaItemsWithStartPosition(
        ImmutableList.copyOf(items), start.coerceIn(items.indices), 0L,
    )
}

/** Clears local bounded state before a non-context queue replaces the player. */
internal fun PlaybackService.clearBoundedContext() {
    boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
    boundedContextRequest?.handoffToken?.let(BoundedContextRequests::discard)
    boundedCanonicalJob?.cancel()
    boundedCanonicalJob = null
    boundedContinuationJob?.cancel()
    boundedContinuationJob = null
    boundedTopUpJob?.cancel()
    boundedTopUpJob = null
    boundedContextRegistry.register(
        contextToken = "cleared:${UUID.randomUUID()}",
        sourceKey = "cleared",
        browseId = null,
        songs = emptyList(),
        continuationToken = null,
    )
    BoundedContextPersistence.clearImmediately()
    boundedContextWindow = null
    boundedContextToken = null
    boundedContextSource = null
    boundedContextRequest = null
    QueueShuffle.clearCanonicalContext()
}

/** Follows the continuation independently of the detail-page lifecycle. */
internal fun PlaybackService.startBoundedContinuationLoading(contextToken: String) {
    boundedContinuationJob?.cancel()
    boundedContinuationJob = scope.launch {
        var failures = 0
        while (isActive && boundedContextToken == contextToken) {
            val request = boundedContextRegistry.claimContinuation(contextToken) ?: return@launch
            val page = withContext(Dispatchers.IO) {
                YtMusicRepository.moreSongs(request.continuationToken).getOrNull()
            }
            if (page == null) {
                boundedContextRegistry.fail(request)
                if (++failures > BOUNDED_CONTINUATION_RETRIES_MS.size) {
                    boundedContextRequest?.handoffToken?.let(BoundedContextRequests::release)
                    return@launch
                }
                delay(BOUNDED_CONTINUATION_RETRIES_MS[failures - 1])
                continue
            }
            failures = 0
            val source = boundedContextSource
            val songs = page.songs.map { song ->
                if (source == null) song else song.copy(
                    queueTier = QueueTier.CONTEXT,
                    playbackSource = source.title,
                    playbackSourceType = source.type,
                    playbackSourceId = source.id,
                )
            }
            val result = boundedContextRegistry.complete(
                request,
                ContinuationPage(songs = songs, continuationToken = page.continuation),
            )
            if (result.status != ContinuationResultStatus.COMPLETED) return@launch
        }
    }
}

internal fun PlaybackService.scheduleBoundedContextTopUp() {
    if (player?.let({ isQueueUndoRestoring(it) }) == true) return
    if (boundedContextWindow == null || boundedContextToken == null) return
    boundedEditState = BoundedQueueEdits.requestTopUp(boundedEditState)
    if (boundedTopUpJob?.isActive == true) return
    boundedTopUpJob = scope.launch {
        if (ListenTogether.state.value.inParty) return@launch
        if (crossfade?.isTransitioning() == true) {
            return@launch
        }
        applyBoundedContextTopUp()
        boundedEditState = boundedEditState.copy(topUpPending = false)
    }
}

internal fun PlaybackService.applyBoundedContextTopUp() {
    val exoPlayer = player ?: return
    val window = boundedContextWindow ?: return
    val snapshot = boundedContextRegistry.snapshot() ?: return
    if (snapshot.contextToken != boundedContextToken) return
    window.extendTo(snapshot.songs.size)
    val currentIndex = boundedContextAnchor(exoPlayer) ?: window.currentCanonicalIndex ?: return
    if (window.currentCanonicalIndex != currentIndex) {
        window.jumpTo(currentIndex)
    }
    val now = exoPlayer.currentMediaItemIndex
    val afterCurrent = if (now in 0 until exoPlayer.mediaItemCount) {
        (now + 1 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }
    } else emptyList()
    val existingEntries = afterCurrent
        .filter { it.queueTier == QueueTier.CONTEXT }
        .mapNotNull { item ->
            val canonicalIndex = QueueShuffle.getCanonicalIndex(item) ?: return@mapNotNull null
            QueueWindowEntry(canonicalIndex, item.contextCycleId ?: window.cycleId)
        }
    val repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL &&
        BoundedQueuePlanner.canRepeat(snapshot.continuationState)
    val additions = BoundedQueuePlanner.topUpEntries(
        window = window,
        materialized = existingEntries,
        repeatAll = repeatAll,
    )
    if (additions.isEmpty()) return
    val autoplayIndex = (now + 1 until exoPlayer.mediaItemCount)
        .firstOrNull { exoPlayer.getMediaItemAt(it).queueTier == QueueTier.AUTOPLAY }
        ?: exoPlayer.mediaItemCount
    val items = additions.map { entry ->
        boundedMediaItem(snapshot.songs[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId)
    }
    exoPlayer.addMediaItems(autoplayIndex, items)
}

internal fun PlaybackService.boundedContextAnchor(exoPlayer: ExoPlayer): Int? {
    val current = exoPlayer.currentMediaItem
    if (current?.queueTier == QueueTier.CONTEXT) {
        QueueShuffle.getCanonicalIndex(current)?.let { return it }
    }
    val currentIndex = exoPlayer.currentMediaItemIndex
    for (index in currentIndex - 1 downTo 0) {
        val item = exoPlayer.getMediaItemAt(index)
        if (item.queueTier == QueueTier.CONTEXT) {
            QueueShuffle.getCanonicalIndex(item)?.let { return it }
        }
    }
    return null
}

internal fun PlaybackService.syncBoundedContextCursor(exoPlayer: ExoPlayer, mediaItem: MediaItem?) {
    if (isQueueUndoRestoring(exoPlayer)) return
    val window = boundedContextWindow ?: return
    if (ListenTogether.state.value.inParty) return
    if (mediaItem?.queueTier != QueueTier.CONTEXT) return
    val canonicalIndex = QueueShuffle.getCanonicalIndex(mediaItem) ?: return
    val cycle = mediaItem.contextCycleId
    if (cycle != null) {
        window.commit(QueueWindowEntry(canonicalIndex, cycle))
    } else if (window.currentCanonicalIndex != canonicalIndex) {
        window.jumpTo(canonicalIndex)
    }
}

/** Re-establishes the local bounded projection after PartySync gives up ownership. */
internal fun PlaybackService.rebuildBoundedContextAfterParty() {
    val exoPlayer = player ?: return
    val window = boundedContextWindow ?: return
    val snapshot = boundedContextRegistry.snapshot() ?: return
    if (snapshot.contextToken != boundedContextToken) return
    val anchor = boundedContextAnchor(exoPlayer)
    if (anchor == null || anchor !in snapshot.songs.indices) {
        clearBoundedContext()
        return
    }
    if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
    QueueShuffle.setCanonicalContext(
        snapshot.songs.mapIndexed { index, song ->
            val canonical = song.copy(queueEntryId = "context:${snapshot.contextToken}:$index")
            QueueShuffle.withQueueMetadata(
                canonical.toMediaItem(),
                newEntryId = canonical.queueEntryId,
                newCanonicalIndex = index,
                newTier = QueueTier.CONTEXT,
            )
        },
    )
    boundedEditState = BoundedQueueEdits.requestRefresh(boundedEditState)
    if (crossfade?.isTransitioning() != true) applyDeferredBoundedQueueEdit()
}

internal fun PlaybackService.boundedMediaItems(plan: BoundedContextPlan, window: QueueWindow): List<MediaItem> {
    val canonical = plan.canonicalContext
    val history = plan.history.map { song ->
        boundedMediaItem(song, canonical.indexOfFirst { it.contextEntryKey() == song.contextEntryKey() }, window.cycleId)
    }
    val current = boundedMediaItem(plan.current, plan.currentCanonicalIndex, window.cycleId)
    val user = plan.userQueue.map { it.copy(queueEntryId = it.queueEntryId ?: UUID.randomUUID().toString()).toMediaItem() }
    val context = plan.contextUpcoming.map { entry ->
        boundedMediaItem(canonical[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId)
    }
    val autoplay = plan.autoplay.map { it.copy(queueEntryId = it.queueEntryId ?: UUID.randomUUID().toString()).toMediaItem() }
    return history + listOf(current) + user + context + autoplay
}

internal fun PlaybackService.boundedMediaItem(song: Song, canonicalIndex: Int, cycleId: Long): MediaItem {
    val entry = song.copy(
        queueTier = QueueTier.CONTEXT,
        queueEntryId = "window:${UUID.randomUUID()}",
    )
    return QueueShuffle.withQueueMetadata(
        entry.toMediaItem(),
        newEntryId = entry.queueEntryId,
        newCanonicalIndex = canonicalIndex,
        newTier = QueueTier.CONTEXT,
        newContextCycleId = cycleId,
    )
}

internal fun PlaybackService.toggleAutoplayFromNotification() {
    val party = ListenTogether.state.value
    if (party.controlsLocked) {
        reportPartyLocked()
        return
    }
    val enabled = if (party.inParty) !party.playback.autoplayEnabled else !AppSettings.autoplay.value
    AppSettings.setAutoplay(enabled)
    if (party.inParty) {
        ListenTogether.setAutoplay(enabled)
        refreshCustomLayouts()
        return
    }
    if (enabled) {
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        loadAutoplayForCurrentTrack()
    } else {
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        dropAutoplayTracksFromQueue()
        repeatAllStash = emptyList()
        repeatAllStashSeed = null
    }
    refreshCustomLayouts()
}

/** Tops the queue back up to [MAX_QUEUED_AUTOPLAY] AutoPlay-suggested tracks ahead of. */
internal fun PlaybackService.loadAutoplayForCurrentTrack() {
    val exoPlayer = player ?: return
    if (isQueueUndoRestoring(exoPlayer)) return
    val party = ListenTogether.state.value
    if (!autoplayEnabled(party) ||
        exoPlayer.repeatMode == Player.REPEAT_MODE_ALL ||
        (party.inParty && autoplaySupplierId(party) != party.you?.memberId)
    ) {
        return
    }
    if (boundedContextWindow != null && !boundedAutoplayEligible(exoPlayer)) {
        return
    }
    val current = exoPlayer.currentMediaItem?.toSong() ?: return
    if (AppSettings.dontRepeatSuggestions.value) sessionSongHistory += current
    val queuedAutoplay = partyAutoplayWaiting(party, current.videoId)
        ?: (exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount)
            .count { exoPlayer.getMediaItemAt(it).fromAutoplay }
    val needed = MAX_QUEUED_AUTOPLAY - queuedAutoplay
    if (needed <= 0) return
    if (autoplaySeed == current.videoId) return
    autoplaySeed = current.videoId
    autoplayLoadJob = scope.launch {
        var remaining = needed
        var emptyRefreshesRemaining = MAX_AUTOPLAY_EMPTY_REFRESHES
        var seedBack = 0
        while (isActive) {
            val activePlayer = player ?: return@launch
            val activeParty = ListenTogether.state.value
            if (!autoplayEnabled(activeParty) ||
                activePlayer.repeatMode == Player.REPEAT_MODE_ALL ||
                activePlayer.currentMediaItem?.mediaId != current.videoId ||
                (activeParty.inParty && autoplaySupplierId(activeParty) != activeParty.you?.memberId)
            ) {
                return@launch
            }
            val queueSongs = (0 until activePlayer.mediaItemCount)
                .map { activePlayer.getMediaItemAt(it).toSong() } +
                activeParty.queue.items.takeIf { activeParty.inParty }.orEmpty().map { it.toSong() }
            val existing = if (AppSettings.dontRepeatSuggestions.value) {
                queueSongs + sessionSongHistory
            } else {
                queueSongs
            }
            val seedSong = if (seedBack == 0) {
                current
            } else {
                val at = activePlayer.currentMediaItemIndex - seedBack
                if (at >= 0) activePlayer.getMediaItemAt(at).toSong() else current
            }
            val result = loadAutoplayTracks(existing, seedSong, remaining)
            val resolved = result.getOrElse {
                TrackLog.w(
                    "LilyBloom Music",
                    "notification autoplay failed: ${it.message}",
                    about = current.videoId,
                )
                emptyList()
            }
            val latestPlayer = player ?: return@launch
            val latestParty = ListenTogether.state.value
            if (!autoplayEnabled(latestParty) ||
                latestPlayer.repeatMode == Player.REPEAT_MODE_ALL ||
                latestPlayer.currentMediaItem?.mediaId != current.videoId ||
                (latestParty.inParty && autoplaySupplierId(latestParty) != latestParty.you?.memberId)
            ) {
                return@launch
            }
            if (resolved.isNotEmpty()) {
                if (latestParty.inParty) {
                    val landed = topUpPartyAutoplay(current.videoId, resolved)
                    if (!landed) {
                        TrackLog.w(
                            "LilyBloom Music",
                            "party did not take AutoPlay's tracks; releasing the seed to retry",
                            about = current.videoId,
                        )
                        autoplaySeed = null
                        return@launch
                    }
                } else {
                    val queuedNow = (0 until latestPlayer.mediaItemCount)
                        .map { latestPlayer.getMediaItemAt(it).toSong() }
                    val room = MAX_QUEUED_AUTOPLAY -
                        (latestPlayer.currentMediaItemIndex + 1 until latestPlayer.mediaItemCount)
                            .count { latestPlayer.getMediaItemAt(it).fromAutoplay }
                    val fresh = resolved
                        .filterNot { song -> queuedNow.any { QueueBuilder.isSameRecording(it, song) } }
                        .take(room.coerceAtLeast(0))
                    if (fresh.isNotEmpty()) latestPlayer.addMediaItems(fresh.map { it.toMediaItem() })
                }
                if (AppSettings.dontRepeatSuggestions.value) sessionSongHistory += resolved
                return@launch
            }

            // Empty and failed responses used to leave [autoplaySeed] latched to this track,
            // suppressing every later callback and leaving AutoPlay visibly on with no queue.
            // While the current item is genuinely the end of the queue, make a delayed fresh
            val at = latestPlayer.currentMediaItemIndex
            if (at < 0 || at != latestPlayer.mediaItemCount - 1) return@launch
            if (emptyRefreshesRemaining-- > 0) {
                delay(AUTOPLAY_EMPTY_REFRESH_DELAY_MS)
            } else {
                delay(AUTOPLAY_WATCHDOG_MS)
                while (isActive && player?.playWhenReady == false) delay(AUTOPLAY_WATCHDOG_MS)
                seedBack = if (at - (seedBack + 1) >= 0) seedBack + 1 else 0
            }
            remaining = MAX_QUEUED_AUTOPLAY
        }
    }
}

/** How many AutoPlay tracks the party already has waiting after [videoId]. */
internal fun PlaybackService.partyAutoplayWaiting(party: ListenTogether.State, videoId: String): Int? {
    if (!party.inParty) return null
    if (partyQueueIndexOf(party.queue, party.playback, videoId) < 0) return null
    return partyUpcomingAfter(party.queue, party.playback, videoId).count { it.fromAutoplay }
}

/** Sends [suggestions] to the party and waits for them to come back. */
internal suspend fun PlaybackService.topUpPartyAutoplay(currentId: String, suggestions: List<Song>): Boolean =
    partyAutoplayLock.withLock {
        withContext(NonCancellable) {
            val party = ListenTogether.state.value
            val waiting = partyUpcomingAfter(party.queue, party.playback, currentId)
            val waitingIds = waiting.mapTo(HashSet()) { it.videoId }
            val room = MAX_QUEUED_AUTOPLAY - waiting.count { it.fromAutoplay }
            val fresh = suggestions.filterNot { it.videoId in waitingIds }.take(room.coerceAtLeast(0))
            if (fresh.isEmpty()) return@withContext true
            ListenTogether.queueAdd(fresh.map { it.toPartyTrack(0L) })
            val added = fresh.first().videoId
            withTimeoutOrNull(PARTY_QUEUE_ECHO_TIMEOUT_MS) {
                ListenTogether.state.first { state -> state.queue.items.any { it.videoId == added } }
            } != null
        }
    }

/** Re-arms AutoPlay when an external queue edit empties or shrinks its tail. */
internal fun PlaybackService.refreshAutoplayIfQueueEmpty() {
    val exoPlayer = player ?: return
    if (isQueueUndoRestoring(exoPlayer)) return
    val aheadNow = (exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount)
        .count { exoPlayer.getMediaItemAt(it).fromAutoplay }
    val tailShrank = aheadNow < autoplayAheadSeen
    autoplayAheadSeen = aheadNow
    if (!autoplayQueueNeedsRefresh(
            enabled = autoplayEnabled(ListenTogether.state.value),
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
            currentIndex = exoPlayer.currentMediaItemIndex,
            itemCount = exoPlayer.mediaItemCount,
            loadInProgress = autoplayLoadJob?.isActive == true,
        ) && !(tailShrank && aheadNow < MAX_QUEUED_AUTOPLAY &&
            autoplayEnabled(ListenTogether.state.value) &&
            exoPlayer.repeatMode != Player.REPEAT_MODE_ALL &&
            autoplayLoadJob?.isActive != true)
    ) {
        return
    }
    autoplayLoadJob = null
    autoplaySeed = null
    loadAutoplayForCurrentTrack()
}

internal fun PlaybackService.boundedAutoplayEligible(exoPlayer: ExoPlayer): Boolean {
    val window = boundedContextWindow ?: return true
    val snapshot = boundedContextRegistry.snapshot() ?: return false
    if (snapshot.contextToken != boundedContextToken) return false
    boundedContextAnchor(exoPlayer)?.let { anchor ->
        if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
    }
    return BoundedQueuePlanner.autoplayEligible(
        window = window,
        continuationState = snapshot.continuationState,
        repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
    )
}

/** @see autoplayEnabledFor — shared with the player, which draws the toggle. */
internal fun PlaybackService.autoplayEnabled(party: ListenTogether.State): Boolean =
    autoplayEnabledFor(party, AppSettings.autoplay.value)

/** Takes back what AutoPlay queued and hasn't played yet. */
internal fun PlaybackService.dropAutoplayTracksFromQueue(): List<MediaItem> {
    val exoPlayer = player ?: return emptyList()
    val dropped = mutableListOf<MediaItem>()
    for (index in exoPlayer.mediaItemCount - 1 downTo exoPlayer.currentMediaItemIndex + 1) {
        val item = exoPlayer.getMediaItemAt(index)
        if (!item.fromAutoplay) continue
        dropped += item
        exoPlayer.removeMediaItem(index)
    }
    return dropped.reversed()
}

/** Clears the queue's AutoPlay tail for the duration of repeat-all, keeping it to put back. */
internal fun PlaybackService.stashAutoplayTracks() {
    val exoPlayer = player ?: return
    if (repeatAllStash.isNotEmpty()) return
    val dropped = dropAutoplayTracksFromQueue()
    if (dropped.isEmpty()) return
    repeatAllStash = dropped
    repeatAllStashSeed = exoPlayer.currentMediaItem?.mediaId
}

/** Puts the stashed AutoPlay tracks back when repeat-all ends. */
internal fun PlaybackService.restoreAutoplayTracks() {
    val exoPlayer = player ?: return
    val stashed = repeatAllStash
    val seed = repeatAllStashSeed
    repeatAllStash = emptyList()
    repeatAllStashSeed = null
    autoplayLoadJob?.cancel()
    autoplayLoadJob = null
    autoplaySeed = null
    if (stashed.isEmpty() || !autoplayEnabled(ListenTogether.state.value)) return
    if (exoPlayer.currentMediaItem?.mediaId != seed) return
    val present = (0 until exoPlayer.mediaItemCount)
        .mapTo(mutableSetOf()) { exoPlayer.getMediaItemAt(it).mediaId }
    val restored = stashed.filter { it.mediaId !in present }
    if (restored.isEmpty()) return
    exoPlayer.addMediaItems(restored)
}
