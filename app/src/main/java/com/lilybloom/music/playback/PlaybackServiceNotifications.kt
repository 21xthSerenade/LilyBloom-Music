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

/** Adds Radio and the party for Android Auto. */
internal fun PlaybackService.carButtons(): List<CommandButton> {
    if (ListenTogether.state.value.inParty) {
        val armed = SystemClock.elapsedRealtime() < partyLeaveArmedUntil
        return notificationButtons(forCar = true) + CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(if (armed) R.drawable.ic_auto_party_leave_confirm else R.drawable.ic_auto_party_leave)
            .setSessionCommand(partyLeaveCommand)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .setDisplayName(getString(if (armed) R.string.auto_party_leave_confirm else R.string.listen_together_leave))
            .build()
    }
    val current = player?.currentMediaItem?.toSong()
    val station = current
        ?.takeIf { it.canStartStation() }
        ?.let {
            CommandButton.Builder(CommandButton.ICON_RADIO)
                .setSessionCommand(startStationCommand)
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .setDisplayName(getString(R.string.start_radio))
                .build()
        }
    val party = if (!ListenTogether.hasServer || !ListenTogether.canJoin()) null else {
        val creating = partyStartJob?.isActive == true
        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(if (creating) R.drawable.ic_auto_party_creating else R.drawable.ic_auto_party_start)
            .setSessionCommand(partyStartCommand)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .setDisplayName(getString(if (creating) R.string.listen_together_creating else R.string.listen_together_create))
            .build()
    }
    return notificationButtons(forCar = true) + listOfNotNull(station, party)
}

/** Posts the ambient notification when every condition holds: ambient on. */
internal fun PlaybackService.postAmbient(
    context: Context,
    screenOff: Boolean,
    current: androidx.media3.common.Player? = player,
) {
    current ?: return
    val playing = current.playWhenReady &&
        current.playbackState != androidx.media3.common.Player.STATE_ENDED
    if (!playing) return
    if (!screenOff && !AmbientFullScreen.isLocked(context)) return
    val track = current.currentMediaItem?.mediaId ?: return
    if (ambientFiredFor == track) return
    if (AmbientFullScreen.isShowing) {
        ambientFiredFor = track
        return
    }
    val metadata = current.currentMediaItem?.mediaMetadata
    if (AmbientFullScreen.post(
            context,
            metadata?.title?.toString(),
            metadata?.artist?.toString(),
        )
    ) {
        ambientFiredFor = track
    }
}

/** Media3's provider, wrapped only as a clock. */
internal fun PlaybackService.ambientNotificationProvider(
    delegate: DefaultMediaNotificationProvider,
): MediaNotification.Provider = object : MediaNotification.Provider {
    override fun createNotification(
        session: MediaSession,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val created = delegate.createNotification(
            session,
            mediaButtonPreferences,
            actionFactory,
        ) { changed ->
            onMediaNotificationBuilt(session)
            onNotificationChangedCallback.onNotificationChanged(changed)
        }
        onMediaNotificationBuilt(session)
        return created
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: android.os.Bundle,
    ): Boolean = delegate.handleCustomCommand(session, action, extras)

    override fun getNotificationChannelInfo():
        MediaNotification.Provider.NotificationChannelInfo =
        delegate.notificationChannelInfo
}

/** A media notification was built: playing on the locked phone posts the separate ambient. */
internal fun PlaybackService.onMediaNotificationBuilt(session: MediaSession) {
    val sessionPlayer = session.player
    val playing = sessionPlayer.playWhenReady &&
        sessionPlayer.playbackState != androidx.media3.common.Player.STATE_ENDED
    val ambientState = AmbientFullScreen.isLocked(this) ||
        !AmbientFullScreen.isScreenOn(this)
    if (!playing || !ambientState) {
        ambientFiredFor = null
        AmbientFullScreen.cancel(this)
        return
    }
    postAmbient(
        this,
        screenOff = !AmbientFullScreen.isScreenOn(this),
        current = sessionPlayer,
    )
}

/** The playback channel, created here before Media3's provider can create it. */
internal fun PlaybackService.ensurePlaybackChannel() {
    val manager = getSystemService(android.app.NotificationManager::class.java) ?: return
    val channel = android.app.NotificationChannel(
        CHANNEL_ID,
        getString(R.string.playback_channel_name),
        android.app.NotificationManager.IMPORTANCE_LOW,
    ).apply {
        setSound(null, null)
        enableVibration(false)
        setShowBadge(false)
        lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
    }
    runCatching { manager.createNotificationChannel(channel) }
    runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
    runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID_V2) }
}

internal fun PlaybackService.refreshCarConnection() {
    scope.launch(Dispatchers.IO) {
        val connected = packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_AUTOMOTIVE) ||
            runCatching {
                contentResolver.query(CAR_CONNECTION_URI, arrayOf(CAR_CONNECTION_STATE), null, null, null)
                    ?.use { it.moveToFirst() && it.getInt(0) != CAR_CONNECTION_NONE }
            }.getOrNull() == true
        withContext(Dispatchers.Main) {
            if (connected == inCar) return@withContext
            inCar = connected
            refreshCustomLayouts()
            updateLyricSubtitle()
        }
    }
}

/** Pushes the current button state to every surface: Favorite/Shuffle on the phone. */
internal fun PlaybackService.refreshCustomLayouts() {
    val session = mediaSession ?: return
    val buttons = if (!inCar) notificationButtons() else carButtons()
    val controller = session.getMediaNotificationControllerInfo()
    if (buttons == publishedButtons && session === publishedButtonsSession && controller === publishedButtonsController) return
    publishedButtons = buttons
    publishedButtonsSession = session
    publishedButtonsController = controller
    session.setMediaButtonPreferences(buttons)
    controller?.let { session.setMediaButtonPreferences(it, buttons) }
}

/** Replaces everything around the current track with its YouTube Music radio. */
internal fun PlaybackService.startStationFromSession() {
    if (ListenTogether.state.value.inParty) return
    val originalPlayer = player ?: return
    val currentItem = originalPlayer.currentMediaItem ?: return
    val seed = currentItem.toSong().takeIf { it.canStartStation() } ?: return
    val originalManualQueue = (0 until originalPlayer.mediaItemCount)
        .map { originalPlayer.getMediaItemAt(it) }
        .filterNot { it.fromAutoplay }
        .map { it.mediaId }

    stationActionJob?.cancel()
    stationActionJob = scope.launch {
        val radioSeed = seed.copy(radioName = seed.title)
        val related = loadAutoplayTracks(
            existing = listOf(radioSeed),
            seedSong = radioSeed,
            limit = INITIAL_STATION_TRACKS,
        ).getOrElse {
            TrackLog.w(
                "LilyBloom Music",
                "Android Auto station failed: ${it.message}",
                about = seed.videoId,
            )
            return@launch
        }
        if (related.isEmpty()) return@launch

        val activePlayer = player ?: return@launch
        val activeManualQueue = (0 until activePlayer.mediaItemCount)
            .map { activePlayer.getMediaItemAt(it) }
            .filterNot { it.fromAutoplay }
            .map { it.mediaId }
        if (activePlayer.currentMediaItem?.mediaId != currentItem.mediaId ||
            activeManualQueue != originalManualQueue
        ) {
            return@launch
        }

        beginRadioQueue()
        val currentIndex = activePlayer.currentMediaItemIndex
        activePlayer.addMediaItems(currentIndex + 1, related.map { it.toMediaItem() })
        val oldTail = currentIndex + 1 + related.size
        if (oldTail < activePlayer.mediaItemCount) {
            activePlayer.removeMediaItems(oldTail, activePlayer.mediaItemCount)
        }
        if (currentIndex > 0) activePlayer.removeMediaItems(0, currentIndex)
        saveQueueSnapshotImmediately(activePlayer)
    }
}
