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


/** Keeps Previous and Next in their places even while there is nowhere to go. */
internal fun PlaybackService.transportSlotReservations() = Bundle().apply {
    putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
    putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
}

internal fun PlaybackService.newSessionPlayer(player: Player, crossfade: CrossfadeController) = SessionPlayer(
    player,
    crossfade,
    onUserIntent = { invalidateQueueUndo(); partySync?.onLocalIntent() },
    onQueueUndoRouteChanged = { queueUndoRouteRevision++; invalidateQueueUndo() },
    onManualPlaybackState = { playing -> manuallyPaused = !playing },
    deferPlayToParty = { partySync?.shouldDeferPlay() == true },
    lockedTransport = { playing -> partySync?.onLockedTransport(playing) == true },
    cast = speakers,
    onShuffleRequest = { toggleShuffleFromSession() },
    onLockedRefusal = { reportPartyLocked() },
) { lastPublishedSubtitle }

/** Moves the controller-visible facade to the new deck. */
internal fun PlaybackService.switchSessionPlayer(player: Player, crossfade: CrossfadeController) {
    val next = newSessionPlayer(player, crossfade)
    updateLyricSubtitle()
    val facade = sessionFacade
    if (facade != null) {
        facade.switchTo(next)
    } else {
        val replacement = StableSessionPlayer(next, artwork = { squareStills(it) }, shownParameters = { carSpeed(it) }, reportOwnJumps = { !inCar })
        sessionFacade = replacement
        StableSessionPlayer.running = replacement
        mediaSession?.player = replacement
    }
}

/** The stream a Cast receiver can open for [item]. */
internal suspend fun PlaybackService.resolveForCast(item: MediaItem): CastStream? = withContext(Dispatchers.IO) {
    val uri = item.localConfiguration?.uri ?: return@withContext null
    val resolver = streamResolver ?: return@withContext null
    val resolved = DirectSourceGate.ungated { resolver.resolveDataSpec(DataSpec(uri)) }.uri
    if (resolved.scheme == "http" || resolved.scheme == "https") {
        CastStream(resolved.toString(), CastPlayback.mimeTypeOf(resolved))
    } else {
        val fallback = if (uri.scheme == "content" || uri.scheme == "file") {
            item.mediaId.takeIf { it.isNotBlank() }?.let { vid ->
                if (Downloads.saved.value.containsKey(vid)) "lilybloom://watch?v=$vid" else null
            }
        } else null
        if (fallback != null) {
            runCatching {
                DirectSourceGate.ungated { resolver.resolveDataSpec(DataSpec(fallback.toUri())) }.uri
                    .takeIf { it.scheme == "http" || it.scheme == "https" }
            }.getOrNull()?.let { url ->
                CastStream(url.toString(), CastPlayback.mimeTypeOf(url))
            }
        } else null
    }
}

internal fun PlaybackService.allowsAutoMixArtwork(generation: Long, mini: Boolean = false): Boolean =
    AppSettings.autoMixArtwork.value.allows(AppSettings.smartFadeEnabled.value, generation, mini)

internal fun PlaybackService.allowsAnyAutoMixArtwork(generation: Long): Boolean =
    allowsAutoMixArtwork(generation) || allowsAutoMixArtwork(generation, mini = true)

internal fun PlaybackService.prefetchAutoMixIncoming(item: MediaItem) {
    autoMixArtworkJob?.cancel()
    val uiVisible = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState
        .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    val coverGeneration = AutoMixVisualFeed.state.value?.takeIf {
        uiVisible && it.phase == AutoMixVisualPhase.ARMED && allowsAnyAutoMixArtwork(it.generation)
    }?.generation
    autoMixArtworkGeneration = coverGeneration
    if (coverGeneration == null) return
    autoMixArtworkJob = scope.launch {
        val song = item.toSong()
        launch {
            if (allowsAutoMixArtwork(coverGeneration) &&
                AppSettings.animatedCanvas.value &&
                (AppSettings.meteredConnection.value != true || AppSettings.canvasOverCellular.value)
            ) {
                CanvasRepository.canvasFor(song)
            }
        }

        try {
            val artUrl = song.thumbnailUrl ?: if (
                song.videoId.startsWith("webdav:") || song.videoId.startsWith("smb:")
            ) {
                withContext(Dispatchers.IO) { RemoteArtworkStore.resolveArt(this@prefetchAutoMixIncoming, song) }
            } else {
                null
            }
            if (artUrl != null) {
                prefetchAutoMixArtwork(
                    this@prefetchAutoMixIncoming, artUrl, coverGeneration,
                    prepareCover = { allowsAutoMixArtwork(it) },
                    prepareMiniCover = { allowsAutoMixArtwork(it, mini = true) },
                ) { generation ->
                    AutoMixVisualFeed.pending(generation)?.phase == AutoMixVisualPhase.ARMED
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("LilyBloom Music", "AutoMix artwork prefetch failed", e)
        }
    }
}

internal fun PlaybackService.createCrossfadeController() = CrossfadeController(
        scope,
        active = { requireNotNull(player) },
        standby = { requireNotNull(spare) },
        onHandoff = { a, b -> adoptPlayer(a, b) },
        analysisFor = { item -> trackAnalyzer.analysisFor(item.mediaId) },
        requestAnalysis = { item, durationMs ->
            item.localConfiguration?.uri?.let { uri ->
                trackAnalyzer.request(item.mediaId, uri, durationMs / 1000.0)
            }
        },
        filters = object : TransitionFilters {
            override fun incoming(lowPassHz: Float, highPassHz: Float) =
                activeFilter.setCutoffs(lowPassHz, highPassHz)

            override fun outgoing(lowPassHz: Float, highPassHz: Float) =
                spareFilter.setCutoffs(lowPassHz, highPassHz)

            override fun incomingLeadMs(): Long = activeFilter.leadUs / 1000

            override fun outgoingLeadMs(): Long = spareFilter.leadUs / 1000

            override fun incomingEcho(delaySeconds: Float, send: Float, dry: Float) =
                activeFilter.setEcho(delaySeconds, send, dry)

            override fun outgoingEcho(delaySeconds: Float, send: Float, dry: Float) =
                spareFilter.setEcho(delaySeconds, send, dry)

            override fun parkEchoes() {
                transitionFilterA.parkEcho()
                transitionFilterB.parkEcho()
            }
        },
        analysisRunningFor = { item -> trackAnalyzer.isAnalysing(item.mediaId) },
        onArmIncoming = { item, nextId -> spareLoudness().track(item.mediaId, nextId) },
        onArmAutoMixIncoming = { prefetchAutoMixIncoming(it) },
        onBlendHeadroom = { trim ->
            loudnessA.setBlendTrim(trim)
            loudnessB.setBlendTrim(trim)
        },
        onSettled = {
            if (boundedEditState.hasPendingEdits) {
                scope.launch {
                    applyDeferredBoundedQueueEdit()
                }
            }
        },
        versionSwapActive = { versionSwapJob?.isActive == true },
        nextStreamReady = { item ->
            !MusicOnlyPlayback.wants(item) &&
                (!DirectSourceGate.isActive() || DirectSourceGate.isStreamReady(item))
        },
        mixWaveform = { item, durationMs, from, to, bins ->
            item.localConfiguration?.uri?.let { uri ->
                trackAnalyzer.mixWaveform(item.mediaId, uri, durationMs / 1000.0, from, to, bins)
            }
        },
        loopPortOf = { target ->
            when {
                target === player -> activeFilter.loop
                target === spare -> spareFilter.loop
                else -> null
            }
        },
        loopRegion = { item, durationMs, from, to, rate ->
            item.localConfiguration?.uri?.let { uri ->
                trackAnalyzer.loopRegion(item.mediaId, uri, durationMs / 1000.0, from, to, rate)
            }
        },
        syncedLines = { a, b -> loopMixLyrics(a, b) },
        loudnessGain = { loudnessGainFor(it) },
        onMixPositionJump = { wrapped -> activeSessionPlayer?.announceMixPosition(wrapped) },
    )

/** A track's synced lyrics for the loop mix, which lets a loop be vouched instrumental by. */
internal suspend fun PlaybackService.loopMixLyrics(item: MediaItem, durationMs: Long): List<LyricLine>? {
    if (!AppSettings.syncedLyrics.value) return null
    val song = item.toSong()
    return kotlinx.coroutines.withTimeoutOrNull(LOOP_MIX_LYRICS_TIMEOUT_MS) {
        song.localUri?.let { EmbeddedLyrics.forUri(this@loopMixLyrics, it) }
            ?.takeIf(EmbeddedLyrics::isSynced)
            ?: LyricsRepository.lyrics(
                videoId = song.videoId,
                title = song.title,
                artist = song.artist,
                durationMs = durationMs,
                album = song.albumName,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
            )?.lines
    }
}

/** Whether Like is offered for [item] — the player's own rule. */
internal fun PlaybackService.canLike(item: MediaItem?): Boolean =
    item != null && (item.toSong().localUri != null || SignedIn.state(this).value)

/** Whether [item] is liked, by whichever of the two records owns it. */
internal fun PlaybackService.isLiked(item: MediaItem?): Boolean {
    val song = item?.toSong() ?: return false
    return if (song.localUri != null) {
        OfflinePlaylists.isLiked(song)
    } else {
        LikeState.overrides.value[song.videoId] == LikeStatus.LIKE
    }
}

/** Favorite and Shuffle: the only actions shown on the phone notification. */
internal fun PlaybackService.notificationButtons(forCar: Boolean = false): List<CommandButton> {
    val liked = isLiked(player?.currentMediaItem)
    val favorite = if (!canLike(player?.currentMediaItem)) null else CommandButton.Builder(
        if (liked) CommandButton.ICON_STAR_FILLED else CommandButton.ICON_STAR_UNFILLED,
    )
        .setCustomIconResId(if (liked) R.drawable.ic_notification_star_filled else R.drawable.ic_notification_star)
        .setSessionCommand(favoriteCommand)
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .setDisplayName(getString(if (liked) R.string.remove_from_liked else R.string.like))
        .build()
    val shuffleEnabled = QueueShuffle.enabled.value
    val shuffle = CommandButton.Builder(
        if (shuffleEnabled) {
            CommandButton.ICON_SHUFFLE_ON
        } else {
            CommandButton.ICON_SHUFFLE_OFF
        },
    )
        .setCustomIconResId(
            when {
                forCar && shuffleEnabled -> R.drawable.ic_auto_shuffle_on
                forCar || shuffleEnabled -> R.drawable.ic_notification_shuffle
                else -> R.drawable.ic_notification_shuffle_off
            },
        )
        .setSessionCommand(shuffleCommand)
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .setDisplayName(getString(if (shuffleEnabled) R.string.shuffle_off else R.string.shuffle_on))
        .build()
    return listOfNotNull(favorite, shuffle)
}
