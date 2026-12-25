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


/** Where the playing track stands, read off the player in one hop. */
internal class SwapPoint(
    val item: MediaItem,
    val uri: String,
    val position: Long,
    val duration: Long,
)

/** How an audition in progress is coming along — see [auditionUpgrade]. */
internal sealed interface Audition {
    data object Waiting : Audition

    /** Good, and buffered through this position in the track. */
    class Ready(val bufferedTo: Long) : Audition

    class Rejected(val why: String) : Audition
}

/** What [resolveWithModulePriority] settled on. */
internal sealed interface Resolved {
    data class Module(val stream: SourceStream) : Resolved
    data class YouTube(val url: String) : Resolved
}

/** Depth, rate and channel count for one stream, taken from the stream. */
internal class Measured(
    val sampleRateHz: Int?,
    val channels: Int?,
    val bitDepth: Int?,
) {
    /** What the samples cost per second once decoded. */
    val pcmBitrateKbps: Int?
        get() {
            val depth = bitDepth ?: return null
            val rate = sampleRateHz ?: return null
            val ch = channels ?: return null
            return (depth.toLong() * rate * ch / 1000).toInt().takeIf { it > 0 }
        }
}

/** Sample rate, channel count and bit depth as a FLAC STREAMINFO block states them. */
internal class FlacStreamInfo(val sampleRateHz: Int, val channels: Int, val bitDepth: Int)

/** The live queue as a swap fingerprint; see [QueueFingerprint]. */
internal fun PlaybackService.queueFingerprintOf(deck: Player): QueueFingerprint = QueueFingerprint(
    entries = (0 until deck.mediaItemCount).map { index ->
        val item = deck.getMediaItemAt(index)
        QueueFingerprintEntry(
            mediaId = item.mediaId,
            queueEntryId = item.queueEntryId,
            tier = item.queueTier,
            canonicalIndex = item.canonicalIndex,
            contextCycleId = item.contextCycleId,
        )
    },
    currentIndex = deck.currentMediaItemIndex,
    repeatMode = deck.repeatMode,
)

internal fun PlaybackService.publishSwapRejection(targetId: String, generation: Int, reason: String) {
    if (!shouldPublishSwapRejection(generation, versionSwapGeneration)) return
    AppSettings.versionSwapRejection.value =
        VersionSwapRejection(targetId, generation, reason)
    AppSettings.versionSwapRejected.value = targetId
}

/** Moves service lyric ownership across a committed version swap. */
internal fun PlaybackService.transferServiceLyrics(sourceId: String, targetId: String) {
    when {
        serviceLyricsFor == sourceId -> {
            // The document origin stays put across repeated swaps;
            // swapping back home makes the lines native again.
            serviceLyricsPairFrom = when (serviceLyricsPairFrom) {
                targetId -> null
                null -> sourceId
                else -> serviceLyricsPairFrom
            }
            serviceLyricsFor = targetId
        }
        // Fetch still in flight for the source cut: ownership crosses
        // now, and the completion lands on the target, not a refetch.
        serviceLyricsJobFor == sourceId &&
            serviceLyricsJob?.isActive == true -> {
            serviceLyricsPairFrom = sourceId
            serviceLyricsFor = targetId
        }
        else -> Unit
    }
}

/** Seamlessly transitions between two versions/sources of the same track (e.g. switching. */
internal fun PlaybackService.smoothSwapCurrentTrackVersion(
    targetMediaItem: MediaItem,
    onSwapCommitted: (() -> Unit)? = null,
): Boolean {
    val activePlayer = player ?: return false
    val currentIndex = activePlayer.currentMediaItemIndex
    if (currentIndex !in 0 until activePlayer.mediaItemCount) return false
    val currentItem = activePlayer.currentMediaItem ?: return false
    if (ListenTogether.state.value.inParty) {
        TrackLog.d("LilyBloom Music", "version swap ignored: in a Listen Together party", about = currentItem.mediaId)
        return false
    }
    if (crossfade?.isTransitioning() == true) {
        TrackLog.d("LilyBloom Music", "version swap deferred: Automix is mid-transition", about = currentItem.mediaId)
        return false
    }
    if (shouldDeferVersionSwap(remoteSpeakerActive = speakers.active)) {
        TrackLog.d("LilyBloom Music", "version swap deferred: remote speaker is active", about = currentItem.mediaId)
        return false
    }

    val sourceSong = currentItem.toSong()
    // Same logical track: queue identity and playlist-slot identity move
    // as one transaction; the target row's own values never leak in.
    val stampedTarget = QueueShuffle.withQueueMetadata(
        targetMediaItem,
        newEntryId = currentItem.queueEntryId,
        newCanonicalIndex = currentItem.canonicalIndex,
        newTier = currentItem.queueTier,
        newContextCycleId = currentItem.contextCycleId,
        newSetVideoId = sourceSong.setVideoId,
        newFeedbackToken = sourceSong.feedbackToken,
    )
    val targetSong = stampedTarget.toSong()
    val fingerprint = queueFingerprintOf(activePlayer)
    val sourceGainMb = loudnessGainMb(sourceSong.videoId)
    val targetGainMb = loudnessGainMb(targetSong.videoId)
    // Never retune the deck that is already audible.
    if (sourceGainMb != null && targetGainMb == null) {
        if (versionPairGainMb.size >= 256) versionPairGainMb.clear()
        versionPairGainMb[targetSong.videoId] = sourceGainMb
    }
    val officialMap = YtMusicRepository.versionTimeMap(sourceSong.videoId, targetSong.videoId)
    val measureAlignment = officialMap == null && AppSettings.smartVersionAlignment.value
    val holdsSwitchBar = measureAlignment || officialMap != null

    versionSwapJob?.cancel()
    val generation = ++versionSwapGeneration
    versionSwapJob = scope.launch(Dispatchers.Main) {
        val mediaId = stampedTarget.mediaId
        swappingMediaId = mediaId
        if (holdsSwitchBar) {
            AppSettings.versionAlignmentInProgress.value = true
        }
        var standbyPlayer: ExoPlayer? = null
        var adopted = false
        var committed = false
        var abortReason: String? = null
        var activeVolumeBeforeFade = activePlayer.volume
        var standbyVolumeBeforeFade = 1f
        var standbyTouched = false
        var fadeStarted = false

        fun queueStillMatches(): Boolean =
            player === activePlayer &&
                fingerprint.matches(queueFingerprintOf(activePlayer))

        // Poll loops check the O(1) anchor; commit points keep the
        // full O(queue) fingerprint, so no edit slips through.
        fun queueAnchorMatches(): Boolean {
            if (player !== activePlayer) return false
            val index = activePlayer.currentMediaItemIndex
            val current = activePlayer.currentMediaItem?.let { item ->
                QueueFingerprintEntry(
                    mediaId = item.mediaId,
                    queueEntryId = item.queueEntryId,
                    tier = item.queueTier,
                    canonicalIndex = item.canonicalIndex,
                    contextCycleId = item.contextCycleId,
                )
            }
            return fingerprint.matchesAnchor(
                mediaItemCount = activePlayer.mediaItemCount,
                currentIndex = index,
                repeatMode = activePlayer.repeatMode,
                current = current,
            )
        }

        try {
            val startPosition = activePlayer.currentPosition
            val alignmentOffsetMs = if (measureAlignment) {
                prepareVersionAlignment(sourceSong, targetSong, startPosition)
            } else {
                0L
            }
            val alignedPosition: (Long) -> Long = if (officialMap != null) {
                { pos -> officialMap.map(pos).coerceAtLeast(0L) }
            } else {
                { pos -> (pos + alignmentOffsetMs).coerceAtLeast(0L) }
            }
            if (officialMap != null) {
                val mapped = alignedPosition(startPosition)
                VersionAudioAligner.publishPhase(
                    VersionAudioAligner.beginAttempt(sourceSong.videoId, targetSong.videoId),
                    VersionAudioAligner.CutPhase.ALIGNED,
                    mapped - startPosition,
                )
                TrackLog.d(
                    "LilyBloom Music",
                    "version swap using YouTube's time map: ${startPosition}ms -> ${mapped}ms",
                    about = sourceSong.videoId,
                )
            }

            if (!isActive || !queueStillMatches()) {
                abortReason = "queue changed before prepare"
                return@launch
            }

            standbyPlayer = spare
            val canCrossfade = standbyPlayer != null &&
                (activePlayer.isPlaying || activePlayer.playbackState == Player.STATE_READY)

            if (!canCrossfade || standbyPlayer == null) {
                val pos = alignedPosition(activePlayer.currentPosition)
                val wasPlaying = activePlayer.playWhenReady
                activePlayer.replaceMediaItem(currentIndex, stampedTarget)
                activePlayer.seekTo(currentIndex, pos)
                if (wasPlaying) activePlayer.play()
                transferServiceLyrics(sourceSong.videoId, targetSong.videoId)
                committed = true
                onSwapCommitted?.invoke()
                refreshCustomLayouts()
                return@launch
            }
            val standby = standbyPlayer

            // Build replacement playlist for standby player
            val newItems = (0 until activePlayer.mediaItemCount).map { i ->
                if (i == currentIndex) stampedTarget else activePlayer.getMediaItemAt(i)
            }
            val wasPlaying = activePlayer.playWhenReady
            val alignedStartPos = alignedPosition(activePlayer.currentPosition)

            standbyVolumeBeforeFade = standby.volume
            standbyTouched = true
            standby.stop()
            standby.clearMediaItems()
            standby.skipSilenceEnabled = activePlayer.skipSilenceEnabled
            standby.repeatMode = activePlayer.repeatMode
            standby.shuffleModeEnabled = false
            standby.setToneAwareSpeed(AppSettings.playbackSpeed.value)
            standby.volume = 0f
            standby.setMediaItems(newItems, currentIndex, alignedStartPos)
            spareLoudness().track(mediaId, nextMediaIdOf(standby))
            standby.playWhenReady = false
            standby.prepare()

            val timeoutAt = SystemClock.elapsedRealtime() + 7_000L
            var isReady = false
            while (isActive && SystemClock.elapsedRealtime() < timeoutAt) {
                if (!queueAnchorMatches()) {
                    abortReason = "queue changed during prepare"
                    return@launch
                }
                if (standby.playbackState == Player.STATE_READY) {
                    isReady = true
                    break
                }
                if (standby.playbackState == Player.STATE_IDLE && standby.playerError != null) {
                    break
                }
                delay(20)
            }

            if (!isReady) {
                if (!isActive || !queueStillMatches()) {
                    abortReason = "queue changed before direct apply"
                    return@launch
                }
                TrackLog.w("LilyBloom Music", "version swap standby player failed to prepare, applying directly", about = mediaId)
                standby.stop()
                standby.clearMediaItems()
                standby.volume = standbyVolumeBeforeFade
                val pos = alignedPosition(activePlayer.currentPosition)
                activePlayer.replaceMediaItem(currentIndex, stampedTarget)
                activePlayer.seekTo(currentIndex, pos)
                if (wasPlaying) activePlayer.play()
                transferServiceLyrics(sourceSong.videoId, targetSong.videoId)
                committed = true
                onSwapCommitted?.invoke()
                onTrackBecameCurrent(
                    stampedTarget,
                    previousEnded = false,
                    reason = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
                    alreadyAudible = true,
                )
                refreshCustomLayouts()
                return@launch
            }

            standby.seekTo(currentIndex, alignedPosition(activePlayer.currentPosition))

            val willPlay = wasPlaying && activePlayer.playWhenReady
            if (willPlay) {
                standby.play()
                val runningTimeout = SystemClock.elapsedRealtime() + 600L
                while (isActive && !standby.isPlaying && SystemClock.elapsedRealtime() < runningTimeout) {
                    delay(10)
                }
                if (standby.isPlaying) {
                    standby.seekTo(currentIndex, alignedPosition(activePlayer.currentPosition))
                    val resyncTimeout = SystemClock.elapsedRealtime() + 300L
                    while (isActive && standby.playbackState != Player.STATE_READY && SystemClock.elapsedRealtime() < resyncTimeout) {
                        delay(10)
                    }
                }
            } else {
                val seekTimeout = SystemClock.elapsedRealtime() + 400L
                while (isActive && standby.playbackState != Player.STATE_READY && SystemClock.elapsedRealtime() < seekTimeout) {
                    delay(10)
                }
            }

            if (!isActive || !queueStillMatches()) {
                abortReason = "queue changed before fade"
                return@launch
            }

            val swapCrossfadeMs = 550L
            val fadeStart = SystemClock.elapsedRealtime()
            activeVolumeBeforeFade = activePlayer.volume
            fadeStarted = true
            if (!holdsSwitchBar) {
                AppSettings.smartMixInProgress.value = true
            }

            while (isActive) {
                val elapsed = SystemClock.elapsedRealtime() - fadeStart
                val progress = (elapsed.toFloat() / swapCrossfadeMs).coerceIn(0f, 1f)

                if (!queueAnchorMatches()) {
                    abortReason = "queue changed during fade"
                    return@launch
                }

                if (standby.playWhenReady != activePlayer.playWhenReady) {
                    standby.playWhenReady = activePlayer.playWhenReady
                }

                // Same track on both decks: linear fade keeps amplitude flat.
                standby.volume = progress * activeVolumeBeforeFade
                activePlayer.volume = (1f - progress) * activeVolumeBeforeFade
                loudnessA.setBlendTrim(1f)
                loudnessB.setBlendTrim(1f)

                if (progress >= 1f) break
                delay(16)
            }

            if (!isActive || !queueStillMatches()) {
                abortReason = "queue changed before adopt"
                return@launch
            }
            transferServiceLyrics(sourceSong.videoId, targetSong.videoId)
            // Adopt incoming player cleanly
            adopted = true
            adoptPlayerForVersionSwap(outgoing = activePlayer, incoming = standby)
            committed = true
            onSwapCommitted?.invoke()
        } catch (cancelled: CancellationException) {
            if (!committed) abortReason = "cancelled"
            throw cancelled
        } catch (failure: Exception) {
            if (!committed) abortReason = "failed: ${failure.message}"
            TrackLog.w(
                "LilyBloom Music",
                "version swap failed: ${failure.message}",
                about = sourceSong.videoId,
            )
        } finally {
            if (shouldRestoreSwapVolume(generation, versionSwapGeneration, adopted)) {
                // Every non-adopt exit restores the audible deck; a newer
                // swap owns both decks and is never touched from here.
                if (fadeStarted) activePlayer.volume = activeVolumeBeforeFade
                standbyPlayer?.takeIf { standbyTouched }?.let { standby ->
                    if (!committed) {
                        standby.stop()
                        standby.clearMediaItems()
                    }
                    standby.volume = standbyVolumeBeforeFade
                }
                loudnessA.setBlendTrim(1f)
                loudnessB.setBlendTrim(1f)
                if (!holdsSwitchBar) {
                    AppSettings.smartMixInProgress.value = false
                }
                if (swappingMediaId == mediaId) swappingMediaId = null
            }
            if (generation == versionSwapGeneration) {
                AppSettings.versionAlignmentInProgress.value = false
            }
            abortReason?.let { reason ->
                if (!committed) publishSwapRejection(mediaId, generation, reason)
            }
        }
    }
    return true
}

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

/** Goes looking for a better copy of the playing track because the listener asked for one. */
internal fun PlaybackService.upgradeQualityNow() {
    val player = player ?: return
    val mediaId = player.currentMediaItem?.mediaId ?: return
    if (mediaId in NerdStats.racingLossless.value ||
        (upgradeJob?.isActive == true && upgradeFor == mediaId)
    ) {
        TrackLog.d("LilyBloom Music", "manual upgrade ignored for $mediaId: upgrade already running", about = mediaId)
        return
    }
    val remaining = manualUpgradeThrottle.tryAcquire(SystemClock.elapsedRealtime())
    if (remaining > 0) {
        TrackLog.d(
            "LilyBloom Music",
            "manual upgrade ignored for $mediaId: ${remaining}ms cooldown remaining",
            about = mediaId,
        )
        return
    }
    OriginalVersion.unpin(mediaId)
    SourceRegistry.clearCompletedAddonTrackCalls()
    QualityUpgrade.askByHand(mediaId)
    TrackLog.d("LilyBloom Music", "upgrade asked for by hand for $mediaId", about = mediaId)
    lookForBetterCopy(player)
}

/** Decides whether a track nothing resolved is worth a second look. */
internal suspend fun PlaybackService.adoptCachedTrack(mediaId: String, uri: Uri, durationSec: Int?): Boolean {
    val format = withContext(Dispatchers.Main) {
        player
            ?.takeIf { it.currentMediaItem?.mediaId == mediaId && audioFormatFor == mediaId }
            ?.audioFormat
    } ?: return false
    val mime = format.sampleMimeType ?: return false
    val videoId = uri.getQueryParameter("v") ?: return false
    val downloaded = com.lilybloom.music.download.Downloads.savedUri(this, videoId) != null
    if (downloaded) return false
    val target = SourceResolver.targetIn(uri)
    val expectedSec = target.durationSec
    if (TrackMatcher.isSevereMismatch(expectedSec, durationSec)) {
        TrackLog.w(
            "LilyBloom Music",
            "cached rendition duration mismatch: playing ${durationSec}s vs catalogue ${expectedSec}s for $videoId; discarding cache rendition",
            about = mediaId,
        )
        withContext(Dispatchers.IO) { AudioCache.discardRendition(uri) }
    }
    return QualityUpgrade.adoptUnresolved(
        mediaId = mediaId,
        uri = uri,
        target = target,
        playingMime = mime,
        playing = withContext(Dispatchers.IO) { cachedFloor(uri, format, durationSec) },
    )
}

/** How good the bytes already on disk are, in the only terms a track nothing resolved can. */
internal fun PlaybackService.cachedFloor(uri: Uri, format: Format, durationSec: Int?): StreamFormat? {
    format.bitrate.takeIf { it != Format.NO_VALUE && it > 0 }?.let {
        return StreamFormat(kbps = it / 1000)
    }
    val seconds = durationSec?.takeIf { it > 0 } ?: return null
    val bytes = AudioCache.contentLengthOf(uri).takeIf { it > 0 } ?: return null
    return StreamFormat(kbps = (bytes * 8 / seconds / 1000).toInt())
}

/** Replaces the playing track's audio with [stream], keeping the position. */
internal suspend fun PlaybackService.swapIn(mediaId: String, stream: SourceStream) {
    if (!SourceRegistry.permitsForPlayback(stream.sourceConfigId)) {
        TrackLog.d("LilyBloom Music", "upgrade dropped: the quality ceiling no longer allows its source", about = mediaId)
        return
    }
    val at = withContext(Dispatchers.Main) { swapPointFor(mediaId) } ?: return
    if (at.duration > 0 && at.duration - at.position < UPGRADE_MIN_REMAINING_MS) {
        TrackLog.d("LilyBloom Music", "upgrade abandoned: only ${at.duration - at.position}ms of the track left")
        return
    }

    val upgradedUri = QualityUpgrade.upgradedUri(at.uri)
    val alreadyFilled = QualityUpgrade.forcedStream(Uri.parse(upgradedUri))?.url == stream.url
    QualityUpgrade.force(mediaId, stream)
    val warmedThrough = auditionUpgrade(mediaId, at, upgradedUri, stream, alreadyFilled)
        ?.takeIf { SourceRegistry.permitsForPlayback(stream.sourceConfigId) }
    if (warmedThrough == null) {
        QualityUpgrade.forget(mediaId)
        withContext(Dispatchers.IO) { AudioCache.discardRendition(Uri.parse(upgradedUri)) }
        return
    }

    var waitedForCrossfade = 0L
    while (withContext(Dispatchers.Main) { crossfade?.isTransitioning() } == true &&
        waitedForCrossfade < UPGRADE_CROSSFADE_WAIT_TIMEOUT_MS
    ) {
        delay(UPGRADE_CROSSFADE_POLL_MS)
        waitedForCrossfade += UPGRADE_CROSSFADE_POLL_MS
    }

    withContext(Dispatchers.Main) { crossfade?.msSinceTransition() }?.let { since ->
        if (since < UPGRADE_AFTER_CROSSFADE_MS) {
            val settle = UPGRADE_AFTER_CROSSFADE_MS - since
            TrackLog.d("LilyBloom Music", "upgrade for $mediaId holding ${settle}ms; a transition just ended")
            delay(settle)
        }
    }

    withContext(Dispatchers.Main) {
        val now = swapPointFor(mediaId)
        if (crossfade?.isTransitioning() == true) {
            QualityUpgrade.shelve(mediaId, stream)
            TrackLog.d("LilyBloom Music", "upgrade for $mediaId shelved: a crossfade was still running")
            return@withContext
        }
        if (now == null) {
            QualityUpgrade.shelve(mediaId, stream)
            TrackLog.d("LilyBloom Music", "upgrade for $mediaId proved but the queue moved on; shelved")
            return@withContext
        }
        val player = player ?: return@withContext
        if (now.duration > 0 && now.duration - now.position < UPGRADE_MIN_REMAINING_MS) {
            TrackLog.d("LilyBloom Music", "upgrade abandoned: only ${now.duration - now.position}ms of the track left")
            QualityUpgrade.forget(mediaId)
            return@withContext
        }
        if (QualityUpgrade.forcedStream(Uri.parse(upgradedUri)) == null) {
            TrackLog.d("LilyBloom Music", "upgrade abandoned: its stream was dropped while it was being proved")
            return@withContext
        }
        if (now.position > warmedThrough) {
            TrackLog.d(
                "LilyBloom Music",
                "upgrade landing at ${now.position}ms, past the ${warmedThrough}ms warmed for it",
            )
        }

        val previousFormat = NerdStats.declaredFormat(mediaId)
        swappingMediaId = mediaId
        swapCutAt = SystemClock.elapsedRealtime()
        val upgradedMetadata = now.item.mediaMetadata.buildUpon()
            .setExtras(Bundle(now.item.mediaMetadata.extras ?: Bundle()).apply {
                putBoolean(EXTRA_QUALITY_UPGRADED, true)
            })
            .build()
        player.replaceMediaItem(
            player.currentMediaItemIndex,
            now.item.buildUpon()
                .setUri(upgradedUri)
                .setMediaMetadata(upgradedMetadata)
                .withResolvedStreamType(stream.url)
                .build(),
        )
        val upgradedSourceName = stream.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
            ?: "Upgrade"
        NerdStats.onSourceStream(mediaId, stream.format, upgradedSourceName)
        NerdStats.recordSource(mediaId, upgradedSourceName)
        player.seekTo(player.currentMediaItemIndex, now.position)
        player.prepare()
        QualityUpgrade.unshelve(mediaId)
        TrackLog.d("LilyBloom Music", "upgraded to ${stream.format.summary} at ${now.position}ms ($upgradedSourceName)")
        watchUpgrade(mediaId, now.uri, now.position, now.duration, previousFormat)
        if (QualityUpgrade.continueAfterLossySwap(mediaId)) {
            val firstPass = upgradeJob
            scope.launch {
                firstPass?.join()
                lookForBetterCopy(player)
            }
        }
        if (!ListenTogether.state.value.inParty) {
            launch(Dispatchers.IO) {
                AudioCache.warmRange(Uri.parse(upgradedUri), 0, ANALYSIS_HEAD_BYTES)
            }
        }
    }
}

/** Main thread. */
internal fun PlaybackService.swapPointFor(mediaId: String): SwapPoint? {
    val player = player ?: return null
    val item = player.currentMediaItem ?: return null
    if (item.mediaId != mediaId) return null
    val uri = item.localConfiguration?.uri?.toString() ?: return null
    if (uri.contains("${QualityUpgrade.MARKER}=hifi-")) return null
    if (OriginalVersion.isPinned(mediaId)) {
        TrackLog.d("LilyBloom Music", "no swap for $mediaId: it is held on the original", about = mediaId)
        return null
    }
    return SwapPoint(item, uri, player.currentPosition, player.duration)
}

/** Proves the upgraded stream on a second, silent player before a note of the one playing. */
internal suspend fun PlaybackService.auditionUpgrade(
    mediaId: String,
    at: SwapPoint,
    upgradedUri: String,
    stream: SourceStream,
    renditionAlreadyFilled: Boolean,
): Long? {
    QualityUpgrade.beginAudition(mediaId)
    val startedAt = SystemClock.elapsedRealtime()
    val meter = CountingBandwidthMeter(DefaultBandwidthMeter.getSingletonInstance(this))
    withContext(Dispatchers.IO) {
        if (!renditionAlreadyFilled) AudioCache.discardRendition(Uri.parse(upgradedUri))
        AudioCache.warmRange(Uri.parse(upgradedUri), 0, UPGRADE_HEADER_BYTES)
    }
    val audition = withContext(Dispatchers.Main) {
        buildAuditionPlayer(meter).apply {
            setMediaItem(
                at.item.buildUpon()
                    .setUri(upgradedUri)
                    .withResolvedStreamType(stream.url)
                    .build(),
            )
            seekTo(at.position)
            prepare()
        }
    }
    val warmedThrough: Long?
    try {
        warmedThrough = withTimeoutOrNull(UPGRADE_AUDITION_MS) {
            while (true) {
                val verdict = withContext(Dispatchers.Main) {
                    auditionVerdict(audition, at.duration, stream, meter.bytes.get())
                }
                when (verdict) {
                    is Audition.Ready -> return@withTimeoutOrNull verdict.bufferedTo
                    is Audition.Rejected -> {
                        TrackLog.w("LilyBloom Music", "upgrade dropped before it was heard: ${verdict.why}")
                        return@withTimeoutOrNull null
                    }
                    Audition.Waiting -> delay(UPGRADE_PROVE_STEP_MS)
                }
            }
            @Suppress("UNREACHABLE_CODE") null
        }
    } finally {
        withContext(NonCancellable + Dispatchers.Main) { audition.release() }
        QualityUpgrade.endAudition(mediaId)
    }
    val took = SystemClock.elapsedRealtime() - startedAt
    if (warmedThrough == null) {
        TrackLog.d("LilyBloom Music", "upgrade for $mediaId never proved itself in ${took}ms")
        return null
    }
    TrackLog.d(
        "LilyBloom Music",
        "upgrade to ${stream.format.summary} proved in ${took}ms, buffered through ${warmedThrough}ms",
    )
    delay(AUDITION_RELEASE_MS)
    TrackLog.d("LilyBloom Music", AudioCache.cachedSummary(Uri.parse(upgradedUri)))
    return warmedThrough
}

/** Tells Media3 the type of a stream found behind one of our virtual `lilybloom://`. */
internal fun MediaItem.Builder.withResolvedStreamType(streamUrl: String): MediaItem.Builder =
    StreamContainer.manifestMimeOf(streamUrl)?.let(::setMimeType) ?: this

/** Main thread. */
internal fun PlaybackService.auditionVerdict(
    audition: ExoPlayer,
    previousDuration: Long,
    stream: SourceStream,
    bytesLoaded: Long,
): Audition {
    audition.playerError?.let {
        return Audition.Rejected("${it.errorCodeName} opening ${stream.format.summary}")
    }
    if (audition.playbackState == Player.STATE_ENDED) {
        return Audition.Rejected("replacement ended immediately")
    }
    if (audition.playbackState != Player.STATE_READY) return Audition.Waiting
    val length = audition.duration
    if (length <= 0) return Audition.Waiting
    if (previousDuration > 0 && abs(length - previousDuration) > upgradeLengthSlackMs) {
        return Audition.Rejected("replacement is ${length}ms against ${previousDuration}ms")
    }
    val mime = audition.audioFormat?.sampleMimeType
    if (mime != null && stream.format.isLossless == true && !NerdStats.isLosslessMime(mime)) {
        return Audition.Rejected("promised ${stream.format.summary}, decoder was handed $mime")
    }
    val buffered = audition.bufferedPosition
    val wantedThrough = (player?.currentPosition ?: 0L) + UPGRADE_PREBUFFER_MS
    if (buffered >= wantedThrough || audition.bufferedPercentage >= 100) {
        if (bytesLoaded < MIN_PROVEN_LOAD_BYTES) return Audition.Waiting
        return Audition.Ready(buffered)
    }
    return Audition.Waiting
}

/** The throwaway player an upgrade is proved on. */
internal fun PlaybackService.buildAuditionPlayer(meter: BandwidthMeter): ExoPlayer = ExoPlayer.Builder(this)
    .setRenderersFactory(FfmpegFallbackRenderersFactory(this))
    .setMediaSourceFactory(requireNotNull(mediaSourceFactory))
    .setBandwidthMeter(meter)
    .setLoadControl(
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                AUDITION_BUFFER_MS,
                AUDITION_BUFFER_MS,
                START_PLAYBACK_MS,
                START_PLAYBACK_MS,
            )
            .setTargetBufferBytes(AUDITION_BUFFER_BYTES)
            .build(),
    )
    .build()
    .apply {
        playWhenReady = false
        volume = 0f
    }

/** Puts the old stream back if the upgraded one turns out to be broken. */
internal fun PlaybackService.watchUpgrade(
    mediaId: String,
    previousUri: String,
    position: Long,
    previousDuration: Long,
    previousFormat: StreamFormat?,
) {
    if (previousDuration <= 0) return
    scope.launch(TrackLog.about(mediaId)) {
        val agreed = withTimeoutOrNull(UPGRADE_PROVE_MS) {
            while (true) {
                val current = player?.takeIf { it.currentMediaItem?.mediaId == mediaId }
                    ?: return@withTimeoutOrNull false
                val now = current.duration
                if (now > 0) return@withTimeoutOrNull abs(now - previousDuration) <= upgradeLengthSlackMs
                if (current.playbackState == Player.STATE_ENDED) return@withTimeoutOrNull false
                delay(UPGRADE_PROVE_STEP_MS)
            }
            @Suppress("UNREACHABLE_CODE") false
        }
        if (agreed == true) return@launch
        val player = player ?: return@launch
        val item = player.currentMediaItem ?: return@launch
        if (item.mediaId != mediaId) return@launch
        TrackLog.w(
            "LilyBloom Music",
            "upgrade reverted: replacement reports ${player.duration}ms against " +
                "${previousDuration}ms (state=${player.playbackState}, " +
                "buffered=${player.bufferedPosition}ms)",
        )
        QualityUpgrade.forget(mediaId)
        if (previousFormat != null) {
            val prevSource = StreamChoice.of(mediaId)?.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
                ?: if (StreamChoice.isSubstitute(mediaId)) "Module" else "YouTube"
            NerdStats.onSourceStream(mediaId, previousFormat, prevSource)
        } else {
            NerdStats.clearDeclared(mediaId)
        }
        swappingMediaId = mediaId
        val abandoned = item.localConfiguration?.uri
        player.replaceMediaItem(
            player.currentMediaItemIndex,
            item.buildUpon()
                .setUri(previousUri)
                .setMimeType(null)
                .build(),
        )
        player.seekTo(player.currentMediaItemIndex, position)
        player.prepare()
        abandoned?.let {
            launch(Dispatchers.IO) {
                delay(RECOVERY_DELAY_MS)
                AudioCache.discardRendition(it)
            }
        }
    }
}

/** Resolves a YouTube-queued track by racing the higher-ranked modules against YouTube. */
internal suspend fun PlaybackService.resolveWithModulePriority(
    videoId: String,
    target: TrackMatcher.Target,
): Resolved {
    if (StreamChoice.substitutesRefused(videoId)) {
        return Resolved.YouTube(StreamResolver.resolve(videoId))
    }
    if (DirectSourceGate.isActive()) return resolveDirect(videoId, target)
    NerdStats.onLosslessRaceStart(videoId)
    val lookup = scope.async(Dispatchers.IO + TrackLog.about(videoId)) {
        withTimeoutOrNull(SUBSTITUTE_TIMEOUT_MS) { SourceResolver.substituteForYouTube(target) }
    }
    val fallback = scope.async(Dispatchers.IO + TrackLog.about(videoId)) {
        runCatching { StreamResolver.resolve(videoId) }
    }

    val quick: SourceStream? = select {
        lookup.onAwait { it }
        fallback.onAwait { resolved -> if (resolved.isSuccess) null else lookup.await() }
    }

    if (quick != null && StreamContainer.isManifest(quick.url)) {
        val url = runCatching { fallback.await().getOrThrow() }.getOrNull()
        if (url != null) {
            TrackLog.d(
                "LilyBloom Music",
                "'${target.title}' was offered ${quick.format.summary} as a manifest; " +
                    "starting on YouTube and swapping to it under the music",
                about = videoId,
            )
            val handed = QualityUpgrade.settledForLess(
                mediaId = videoId,
                target = target,
                inFlight = CompletableDeferred(quick),
                playing = NerdStats.pickedBitrateKbps(videoId)?.let { StreamFormat(kbps = it) },
            )
            if (!handed) NerdStats.onLosslessRaceEnd(videoId)
            return Resolved.YouTube(url)
        }
        TrackLog.w(
            "LilyBloom Music",
            "'${target.title}' has only a manifest and YouTube cannot serve it; " +
                "letting it fail once to declare its type",
            about = videoId,
        )
        NerdStats.onLosslessRaceEnd(videoId)
        return Resolved.Module(quick)
    }

    if (quick != null) {
        fallback.cancel()
        if (!quick.belowRequest) {
            NerdStats.onLosslessRaceEnd(videoId)
            return Resolved.Module(quick)
        }
        val settled = QualityUpgrade.settledForLess(
            mediaId = videoId,
            target = target,
            playing = quick.format,
            servedBy = quick.sourceConfigId,
        )
        if (!settled) NerdStats.onLosslessRaceEnd(videoId)
        return Resolved.Module(quick)
    }

    val url = fallback.await().getOrThrow()
    val pending = QualityUpgrade.settledForLess(
        mediaId = videoId,
        target = target,
        inFlight = lookup.takeIf { lookup.isActive },
        playing = NerdStats.pickedBitrateKbps(videoId)?.let { StreamFormat(kbps = it) },
    )
    if (!pending) NerdStats.onLosslessRaceEnd(videoId)
    return Resolved.YouTube(url)
}
