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


/** What the MediaSession, and so every control surface, actually talks to. */
internal class SessionPlayer(
    player: Player,
    private val crossfade: CrossfadeController,
    /** Reports that what just came through here was the *user's* doing. */
    private val onUserIntent: () -> Unit,
    /** Reports whether playback was just started (true) or paused (false) by the user. */
    private val onManualPlaybackState: (Boolean) -> Unit = {},
    /** @see PartySync.shouldDeferPlay */
    private val deferPlayToParty: () -> Boolean,
    /** @see PartySync.onLockedTransport */
    private val lockedTransport: (Boolean) -> Boolean,
    /** Cast or the watch, whichever is the speaker — its clock is what this reports. */
    private val cast: RemoteSpeaker,
    private val onQueueUndoRouteChanged: () -> Unit,
    /** Flips the app's own shuffle — the queue edit in [QueueShuffle]. */
    private val onShuffleRequest: () -> Unit,
    /** A locked listener's action was refused here; tell them why. */
    private val onLockedRefusal: () -> Unit,
    private val getSubtitle: () -> String?,
) : ForwardingPlayer(player), CastSink {

    private val listeners = CopyOnWriteArraySet<Player.Listener>()
    private var reportedPlayWhenReady = false
    private var reportedPlaybackState = Player.STATE_IDLE
    private var reportedIsPlaying = false

    init {
        cast.sink = this
    }

    private companion object {
        val CAST_DEVICE: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
            .setMinVolume(0)
            .setMaxVolume(100)
            .build()

        /** A hardware key press, as a share of the receiver's range. */
        const val VOLUME_STEP = 0.05f

        /** A DAC on direct USB output, whose volume is its own hardware attenuator: remote. */
        val DAC_DEVICE: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
            .setMinVolume(0)
            .setMaxVolume(100)
            .build()

        val DEVICE_VOLUME_COMMANDS = intArrayOf(
            Player.COMMAND_GET_DEVICE_VOLUME,
            Player.COMMAND_SET_DEVICE_VOLUME,
            Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
            Player.COMMAND_ADJUST_DEVICE_VOLUME,
            Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
        )
    }

    /** The DAC's own volume stands in for the device's, unless a receiver is the speaker. */
    private val dac: Boolean get() = !cast.active && DacVolume.level.value != null

    private fun dacVolume(): Int = ((DacVolume.level.value ?: 0f) * 100).roundToInt()

    private val hasRemoteVolume: Boolean get() = cast.active || dac

    override fun getAvailableCommands(): Player.Commands =
        if (hasRemoteVolume) super.getAvailableCommands().buildUpon().addAll(*DEVICE_VOLUME_COMMANDS).build()
        else super.getAvailableCommands()

    override fun isCommandAvailable(command: Int): Boolean =
        (hasRemoteVolume && command in DEVICE_VOLUME_COMMANDS) || super.isCommandAvailable(command)

    /** The DAC volume came or went ([routeChanged]), or moved. */
    fun onDacVolumeChanged(routeChanged: Boolean) {
        if (cast.active) return
        if (routeChanged) {
            onRemoteRouteChanged()
        } else {
            onRemoteVolumeChanged()
        }
    }

    override fun addListener(listener: Player.Listener) {
        listeners += listener
        super.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners -= listener
        super.removeListener(listener)
    }

    override fun getPlayWhenReady() = if (cast.active) cast.playWhenReady else super.getPlayWhenReady()

    override fun isPlaying() = if (cast.active) cast.isPlaying else super.isPlaying()

    override fun getPlaybackState() = if (cast.active) cast.playbackState else super.getPlaybackState()

    override fun getCurrentPosition() =
        if (cast.active) cast.positionMs else crossfade.loopPositionMs() ?: super.getCurrentPosition()

    override fun getContentPosition() =
        if (cast.active) cast.positionMs else crossfade.loopPositionMs() ?: super.getContentPosition()

    private var lastMixPositionMs = C.TIME_UNSET

    /** Re-anchors every controller on the loop mix's playhead. */
    fun announceMixPosition(wrapped: Boolean) {
        val now = currentPosition
        val before = if (wrapped && lastMixPositionMs != C.TIME_UNSET) lastMixPositionMs else (now - 1).coerceAtLeast(0L)
        lastMixPositionMs = now
        fun info(position: Long) = Player.PositionInfo(
            null,
            currentMediaItemIndex,
            currentMediaItem,
            null,
            currentPeriodIndex,
            position,
            position,
            C.INDEX_UNSET,
            C.INDEX_UNSET,
        )
        val old = info(before)
        val new = info(now)
        listeners.forEach { it.onPositionDiscontinuity(old, new, Player.DISCONTINUITY_REASON_INTERNAL) }
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_POSITION_DISCONTINUITY).build())
        listeners.forEach { it.onEvents(this, events) }
    }

    override fun getBufferedPosition() = if (cast.active) cast.positionMs else super.getBufferedPosition()

    override fun getContentBufferedPosition() =
        if (cast.active) cast.positionMs else super.getContentBufferedPosition()

    override fun getDuration(): Long =
        if (cast.active && cast.durationMs != C.TIME_UNSET) cast.durationMs else super.getDuration()

    override fun getContentDuration(): Long =
        if (cast.active && cast.durationMs != C.TIME_UNSET) cast.durationMs else super.getContentDuration()

    override fun getDeviceInfo(): DeviceInfo = when {
        cast.active -> CAST_DEVICE
        dac -> DAC_DEVICE
        else -> super.getDeviceInfo()
    }

    override fun getDeviceVolume(): Int = when {
        cast.active -> cast.deviceVolume
        dac -> dacVolume()
        else -> super.getDeviceVolume()
    }

    override fun isDeviceMuted(): Boolean = if (cast.active || dac) false else super.isDeviceMuted()

    override fun setDeviceVolume(volume: Int, flags: Int) {
        when {
            cast.active -> cast.setVolume(volume / 100f)
            dac -> DacVolume.set(volume / 100f)
            else -> super.setDeviceVolume(volume, flags)
        }
    }

    @Suppress("DEPRECATION")
    override fun setDeviceVolume(volume: Int) {
        when {
            cast.active -> cast.setVolume(volume / 100f)
            dac -> DacVolume.set(volume / 100f)
            else -> super.setDeviceVolume(volume)
        }
    }

    override fun increaseDeviceVolume(flags: Int) {
        when {
            cast.active -> nudgeReceiverVolume(+VOLUME_STEP)
            dac -> DacVolume.step(+1)
            else -> super.increaseDeviceVolume(flags)
        }
    }

    @Suppress("DEPRECATION")
    override fun increaseDeviceVolume() {
        when {
            cast.active -> nudgeReceiverVolume(+VOLUME_STEP)
            dac -> DacVolume.step(+1)
            else -> super.increaseDeviceVolume()
        }
    }

    override fun decreaseDeviceVolume(flags: Int) {
        when {
            cast.active -> nudgeReceiverVolume(-VOLUME_STEP)
            dac -> DacVolume.step(-1)
            else -> super.decreaseDeviceVolume(flags)
        }
    }

    @Suppress("DEPRECATION")
    override fun decreaseDeviceVolume() {
        when {
            cast.active -> nudgeReceiverVolume(-VOLUME_STEP)
            dac -> DacVolume.step(-1)
            else -> super.decreaseDeviceVolume()
        }
    }

    override fun setDeviceMuted(muted: Boolean, flags: Int) {
        if (!cast.active && !dac) super.setDeviceMuted(muted, flags)
    }

    @Suppress("DEPRECATION")
    override fun setDeviceMuted(muted: Boolean) {
        if (!cast.active && !dac) super.setDeviceMuted(muted)
    }

    private fun nudgeReceiverVolume(delta: Float) =
        cast.setVolume(cast.deviceVolume / 100f + delta)

    override fun onRemotePlaybackChanged() {
        val flags = FlagSet.Builder()
        val playWhenReady = getPlayWhenReady()
        val state = getPlaybackState()
        val playing = isPlaying()
        if (playWhenReady != reportedPlayWhenReady) {
            reportedPlayWhenReady = playWhenReady
            flags.add(Player.EVENT_PLAY_WHEN_READY_CHANGED)
            listeners.forEach {
                it.onPlayWhenReadyChanged(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            }
        }
        if (state != reportedPlaybackState) {
            reportedPlaybackState = state
            flags.add(Player.EVENT_PLAYBACK_STATE_CHANGED)
            listeners.forEach { it.onPlaybackStateChanged(state) }
        }
        if (playing != reportedIsPlaying) {
            reportedIsPlaying = playing
            flags.add(Player.EVENT_IS_PLAYING_CHANGED)
            listeners.forEach { it.onIsPlayingChanged(playing) }
        }
        flags.add(Player.EVENT_POSITION_DISCONTINUITY)
        val position = Player.PositionInfo(
            null,
            currentMediaItemIndex,
            currentMediaItem,
            null,
            currentPeriodIndex,
            currentPosition,
            contentPosition,
            C.INDEX_UNSET,
            C.INDEX_UNSET,
        )
        listeners.forEach {
            it.onPositionDiscontinuity(position, position, Player.DISCONTINUITY_REASON_INTERNAL)
        }
        val events = Player.Events(flags.build())
        listeners.forEach { it.onEvents(this, events) }
    }

    override fun onRemoteRouteChanged() {
        onQueueUndoRouteChanged()
        val commands = availableCommands
        listeners.forEach { it.onAvailableCommandsChanged(commands) }
        val info = getDeviceInfo()
        listeners.forEach { it.onDeviceInfoChanged(info) }
        val events = Player.Events(
            FlagSet.Builder()
                .add(Player.EVENT_AVAILABLE_COMMANDS_CHANGED)
                .add(Player.EVENT_DEVICE_INFO_CHANGED)
                .build()
        )
        listeners.forEach { it.onEvents(this, events) }
        onRemoteVolumeChanged()
    }

    override fun onRemoteVolumeChanged() {
        val volume = getDeviceVolume()
        val muted = isDeviceMuted()
        listeners.forEach { it.onDeviceVolumeChanged(volume, muted) }
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_DEVICE_VOLUME_CHANGED).build())
        listeners.forEach { it.onEvents(this, events) }
    }

    /** Back, on a receiver: restart past the first seconds, else the previous track. */
    private fun castPrevious() {
        if (cast.positionMs > wrappedPlayer.maxSeekToPreviousPosition || !wrappedPlayer.hasPreviousMediaItem()) {
            cast.seekTo(0L)
        } else {
            wrappedPlayer.seekToPreviousMediaItem()
        }
    }

    /** Whether this device is a listener in a party its host has taken control of. */
    private fun locked(): Boolean = ListenTogether.state.value.controlsLocked

    /** [locked], for an action being refused: the surface that asked hears why. */
    private fun refused(): Boolean = locked().also { if (it) onLockedRefusal() }

    /** A locked play while the host has paused does nothing here; say so, as the phone does. */
    private fun explainLockedPlay() {
        if (locked() && !ListenTogether.state.value.playback.isPlaying) onLockedRefusal()
    }

    override fun play() {
        if (lockedTransport(true)) {
            explainLockedPlay()
            return
        }
        onUserIntent()
        onManualPlaybackState(true)
        if (deferPlayToParty()) return
        if (cast.active) {
            cast.play()
            return
        }
        super.play()
    }

    override fun pause() {
        if (lockedTransport(false)) return
        onAutoMixInterruptingIntent()
        onManualPlaybackState(false)
        if (cast.active) {
            cast.pause()
            return
        }
        super.pause()
    }

    override fun stop() {
        crossfade.cancelAutoMixVisual()
        if (locked()) { super.stop(); return }
        onUserIntent()
        onManualPlaybackState(false)
        super.stop()
    }

    /** A shuffle button outside the app — a car, a Bluetooth headset, Android Auto. */
    override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled != QueueShuffle.enabled.value) onShuffleRequest()
    }

    /** The app's shuffle, not ExoPlayer's (always off). */
    override fun getShuffleModeEnabled(): Boolean = QueueShuffle.enabled.value

    /** [QueueShuffle] changed; tell the controllers, which never hear it from ExoPlayer. */
    fun onShuffleChanged(enabled: Boolean) {
        listeners.forEach { it.onShuffleModeEnabledChanged(enabled) }
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED).build())
        listeners.forEach { it.onEvents(this, events) }
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (lockedTransport(playWhenReady)) {
            if (playWhenReady) explainLockedPlay()
            return
        }
        if (playWhenReady) onUserIntent() else onAutoMixInterruptingIntent()
        onManualPlaybackState(playWhenReady)
        if (playWhenReady && deferPlayToParty()) return
        if (cast.active) {
            if (playWhenReady) cast.play() else cast.pause()
            return
        }
        super.setPlayWhenReady(playWhenReady)
    }

    private fun onAutoMixInterruptingIntent() {
        crossfade.cancelAutoMixVisual()
        onUserIntent()
    }

    override fun seekTo(positionMs: Long) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        if (cast.active) {
            cast.seekTo(positionMs)
            return
        }
        super.seekTo(positionMs)
    }

    override fun seekBack() {
        if (refused()) return
        onAutoMixInterruptingIntent()
        if (cast.active) {
            cast.seekTo(cast.positionMs - seekBackIncrement)
            return
        }
        super.seekBack()
    }

    override fun seekForward() {
        if (refused()) return
        onAutoMixInterruptingIntent()
        if (cast.active) {
            cast.seekTo(cast.positionMs + seekForwardIncrement)
            return
        }
        super.seekForward()
    }

    override fun seekToPrevious() {
        if (refused()) return
        onAutoMixInterruptingIntent()
        if (cast.active) {
            castPrevious()
            return
        }
        super.seekToPrevious()
    }

    override fun seekToDefaultPosition() {
        if (refused()) return
        onAutoMixInterruptingIntent()
        if (cast.active) {
            cast.seekTo(0L)
            return
        }
        super.seekToDefaultPosition()
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.seekToDefaultPosition(mediaItemIndex)
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.setMediaItems(mediaItems, resetPosition)
    }

    override fun setMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.setMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.addMediaItems(index, mediaItems)
    }

    override fun addMediaItems(mediaItems: List<MediaItem>) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.addMediaItems(mediaItems)
    }

    override fun removeMediaItem(index: Int) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.removeMediaItem(index)
    }

    override fun removeMediaItems(fromIndex: Int, toIndex: Int) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.removeMediaItems(fromIndex, toIndex)
    }

    override fun moveMediaItem(currentIndex: Int, newIndex: Int) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.moveMediaItem(currentIndex, newIndex)
    }

    override fun moveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.moveMediaItems(fromIndex, toIndex, newIndex)
    }

    override fun replaceMediaItems(
        fromIndex: Int,
        toIndex: Int,
        mediaItems: List<MediaItem>,
    ) {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.replaceMediaItems(fromIndex, toIndex, mediaItems)
    }

    override fun clearMediaItems() {
        if (refused()) return
        onAutoMixInterruptingIntent()
        super.clearMediaItems()
    }

    override fun getMediaMetadata(): MediaMetadata {
        val base = wrappedPlayer.mediaMetadata
        val subtitle = getSubtitle()?.takeIf { wrappedPlayer.currentMediaItem != null }
        return if (!subtitle.isNullOrBlank()) {
            base.buildUpon().setSubtitle(subtitle).build()
        } else {
            base
        }
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        if (refused()) return
        onUserIntent()
        crossfade.onSkipRequested()
        if (mediaItemIndex !in 0 until wrappedPlayer.mediaItemCount) return
        if (cast.active && mediaItemIndex == wrappedPlayer.currentMediaItemIndex) {
            cast.seekTo(positionMs)
            return
        }
        if (mediaItemIndex <= wrappedPlayer.currentMediaItemIndex) {
            wrappedPlayer.seekTo(mediaItemIndex, positionMs)
            return
        }
        QueueCoordinator.jumpToQueueItem(
            wrappedPlayer,
            mediaItemIndex,
            positionMs = positionMs,
            play = false,
        )
    }

    /** The queue screen's history tap: [QueueCoordinator.replayFromHistory] on the native. */
    fun replayFromHistory(index: Int): Boolean {
        if (refused()) return false
        if (index !in 0 until wrappedPlayer.currentMediaItemIndex) return false
        onUserIntent()
        crossfade.onSkipRequested()
        return QueueCoordinator.replayFromHistory(wrappedPlayer, index)
    }

    override fun seekToPreviousMediaItem() {
        if (refused()) return
        onUserIntent()
        crossfade.onSkipRequested()
        if (cast.active) {
            castPrevious()
            return
        }
        wrappedPlayer.seekToPrevious()
    }

    override fun seekToNextMediaItem() {
        if (refused()) return
        onUserIntent()
        crossfade.onSkipRequested()
        wrappedPlayer.seekToNextMediaItem()
    }

    override fun seekToNext() {
        if (refused()) return
        onUserIntent()
        crossfade.onSkipRequested()
        wrappedPlayer.seekToNext()
    }
}

/** Everything the service books against the player it is currently on. */
internal fun PlaybackService.createPlaybackListener(): Player.Listener = object : Player.Listener {
    override fun onEvents(player: Player, events: Player.Events) {
        val activePlayer = this@createPlaybackListener.player ?: return
        if (player === activePlayer) updateAudioEffectSession(activePlayer)
        if (player === activePlayer) {
            queueUndoMutationSettled?.complete(Unit)
            queueUndoRestoreBatch?.takeIf { it.matches(activePlayer) }?.settled?.complete(Unit)
        }
        checkQueueUndoValidity()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        val exoPlayer = player ?: return
        if (isPlaying) {
            trackSelectedAt?.let {
                TrackLog.d(
                    "LilyBloom Music",
                    "TIMING first audio: ${SystemClock.elapsedRealtime() - it}ms since track selected",
                    about = exoPlayer.currentMediaItem?.mediaId,
                )
                trackSelectedAt = null
            }
            audibleMediaId = exoPlayer.currentMediaItem?.mediaId
            consecutiveErrorSkips = 0
        }
        if (isPlaying) registerCurrentPlay()
        if (isPlaying) prefetchAround(exoPlayer) else cancelPrefetch()
        if (isPlaying) lookForBetterCopy(exoPlayer)
        savePlaybackState(exoPlayer)
        publishWidgetState()

        val song = exoPlayer.currentMediaItem?.toSong()
        val durationMs = exoPlayer.duration.takeIf { it > 0 }
        scrobbleManager?.onPlayerStateChanged(isPlaying, song, durationMs)

        if (!isPlaying) ListeningRecorder.onStopped()
        if (!isPlaying) resonanceThresholdJob?.cancel()

        if (isPlaying && song != null) {
            if (listenBrainzSong?.videoId != song.videoId || listenBrainzStartMs == 0L) {
                listenBrainzSong = song
                listenBrainzStartMs = System.currentTimeMillis()
                listenBrainzDurationMs = durationMs
            } else if (listenBrainzDurationMs == null) {
                listenBrainzDurationMs = durationMs
            }
            submitListenBrainzPlayingNow(song, exoPlayer.currentPosition, durationMs)
            submitResonancePlayingNow(song, exoPlayer.currentPosition, durationMs)
        }

        if (isPlaying) {
            pushDiscordPresence(exoPlayer)
            startLyricsTicker()
        } else {
            clearDiscordPresence()
            stopLyricsTicker()
        }
    }

    /** The one callback the home-screen widget can be driven from. `onIsPlayingChanged` is too. */
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            playbackHaptics.playPlayback(if (playWhenReady) Haptic.Resume else Haptic.Pause)
        }
        if (!playWhenReady && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            crossfade?.cancelAutoMixVisual()
        }
        if (playWhenReady) player?.let(speakers::onLocalStartedPlaying)
        publishWidgetState(playing = playWhenReady)
        partySync?.onPlayWhenReadyChanged(playWhenReady, reason)
    }

    /** A seek is the one change to a playing track that no other callback reports. */
    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        val exoPlayer = player ?: return
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            invalidateQueueUndo()
            lastSeekAt = SystemClock.elapsedRealtime()
            if (exoPlayer.isPlaying) pushDiscordPresence(exoPlayer)
            updateLyricSubtitle()
            publishWidgetState()
            WearBridge.republish(this@createPlaybackListener, exoPlayer)
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        invalidateQueueUndo()
        val exoPlayer = player ?: return
        updateLyricSubtitle()
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
            mediaItem?.mediaId != null &&
            mediaItem.mediaId == swappingMediaId
        ) {
            swappingMediaId = null
            return
        }

        if (!isQueueUndoRestoring(exoPlayer) &&
            mediaItem != null &&
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
        ) {
            playbackHaptics.playPlayback(Haptic.TrackChange)
        }

        if (!isQueueUndoRestoring(exoPlayer)) speakers.onLocalTransition(mediaItem, reason)

        onTrackBecameCurrent(
            mediaItem,
            previousEnded = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
            reason = reason,
        )
        if (!isQueueUndoRestoring(exoPlayer)) QueueCoordinator.consumePlayedUserQueue(exoPlayer)

        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        ) {
            partySync?.onLocalIntent(userInitiated = false)
        }
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        loadAutoplayForCurrentTrack()
        loadLyricsForCurrentTrack()
        if (exoPlayer.isPlaying) startLyricsTicker()
        refreshCustomLayouts()
    }

    /** A failed stream is not a failed track: nothing else in this service ever calls. */
    override fun onPlayerError(error: PlaybackException) {
        crossfade?.cancelAutoMixVisual()
        val exoPlayer = player ?: return
        recoverFrom(error, exoPlayer)
    }

    override fun onPlaybackStateChanged(state: Int) {
        if (state == Player.STATE_IDLE) crossfade?.cancelAutoMixVisual()
        val exoPlayer = player ?: return
        // Duration is known by READY: a lyrics ask deferred for lack
        // of it retries here; the load itself dedupes when settled.
        if (state == Player.STATE_READY) loadLyricsForCurrentTrack()
        if (state == Player.STATE_ENDED) {
            partySync?.onTrackEnded()
            SleepTimer.cancel()
            PlaybackTracker.onPlaybackFinished(lastPositionSeconds)
            lastPositionSeconds = 0
            val lastSong = listenBrainzSong
            if (lastSong != null && listenBrainzStartMs > 0L) {
                val lastStart = listenBrainzStartMs
                val lastDuration = listenBrainzDurationMs
                    ?: exoPlayer.duration.takeIf { it > 0 }
                submitListenBrainzFinished(lastSong, lastStart, lastDuration)
                if (!resonanceAlreadyCounted(lastStart)) {
                    submitResonanceFinished(lastSong, lastStart, lastDuration)
                }
                resonanceThresholdJob?.cancel()
            }
            listenBrainzSong = null
            listenBrainzStartMs = 0L
            listenBrainzDurationMs = null
            refreshAutoplayIfQueueEmpty()
        }
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        invalidateQueueUndo()
        val previous = lastRepeatMode
        lastRepeatMode = repeatMode
        speakers.onLocalRepeatChanged(repeatMode)
        player?.let { WearBridge.republish(this@createPlaybackListener, it) }
        player?.let { activeLoudness().nextMediaId = nextMediaIdOf(it) }
        when {
            repeatMode == Player.REPEAT_MODE_ALL -> {
                stashAutoplayTracks()
                if (boundedContextWindow != null) scheduleBoundedContextTopUp()
            }
            previous == Player.REPEAT_MODE_ALL -> restoreAutoplayTracks()
        }
        loadAutoplayForCurrentTrack()
    }

    /** AutoPlay appends to the queue after the transition that ran it dry. */
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        val exoPlayer = player ?: return
        checkQueueUndoValidity()
        syncKaraoke()
        convertVideosAround(exoPlayer)
        if (exoPlayer.isPlaying) prefetchAround(exoPlayer)
        activeLoudness().nextMediaId = nextMediaIdOf(exoPlayer)
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            crossfade?.checkAutoMixVisualTimeline(exoPlayer)
            speakers.onLocalQueueChanged()
            saveQueueSnapshot(exoPlayer)
            refreshCustomLayouts()
            refreshAutoplayIfQueueEmpty()
        }
    }
}

/** Registered alongside [playbackListener], and moved with it. */
internal fun PlaybackService.createAnalyticsListener(): AnalyticsListener = object : AnalyticsListener {
    override fun onAudioInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        audioFormatFor = eventTime.mediaId()
        val measured = format.measure()
        val khz = measured.sampleRateHz
            ?.let { "%.1fkHz".format(Locale.ROOT, it / 1000.0) } ?: "?kHz"
        val kbps = format.bitrate.takeIf { it > 0 }
            ?.let { "${it / 1000}kbps" } ?: "bitrate n/a"
        val depth = measured.bitDepth?.let { "${it}-bit" } ?: "?-bit"
        val channels = measured.channels?.let { "${it}ch" } ?: "?ch"
        TrackLog.i(
            "DECODE",
            "$audioFormatFor <- ${format.sampleMimeType} $khz $kbps $depth $channels",
            about = audioFormatFor,
        )
        activeTrackIsDolbyAtmos = NerdStats.isDolbyAtmosMime(format.sampleMimeType)
        applySpatialAudioEnabled()
        publishNerdStats()
        currentAudioInputFormat = format
        applyOutputRoute()
    }

    /** The seam, measured rather than described. */
    override fun onAudioPositionAdvancing(
        eventTime: AnalyticsListener.EventTime,
        playoutStartSystemTimeMs: Long,
    ) {
        val cutAt = swapCutAt ?: return
        swapCutAt = null
        TrackLog.d(
            "LilyBloom Music",
            "swap seam: ${SystemClock.elapsedRealtime() - cutAt}ms of silence",
            about = eventTime.mediaId(),
        )
    }

    /** The three legs the seam breaks into, logged separately because they have entirely. */
    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        val cutAt = swapCutAt ?: return
        if (state == Player.STATE_READY) {
            TrackLog.d(
                "LilyBloom Music",
                "swap leg: ready ${SystemClock.elapsedRealtime() - cutAt}ms after the cut",
                about = eventTime.mediaId(),
            )
        }
    }

    override fun onAudioDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {
        AudioOutputStatus.publishDecoder(decoderName)
        TrackLog.i(
            "AUDIO_OUT",
            "decoder=$decoderName initialized in ${initializationDurationMs}ms",
            about = eventTime.mediaId(),
        )
        val cutAt = swapCutAt ?: return
        TrackLog.d(
            "LilyBloom Music",
            "swap leg: $decoderName stood up in ${initializationDurationMs}ms, " +
                "${SystemClock.elapsedRealtime() - cutAt}ms after the cut",
            about = eventTime.mediaId(),
        )
    }

    override fun onAudioTrackInitialized(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: AudioSink.AudioTrackConfig,
    ) {
        AudioOutputStatus.publishAudioTrack(
            encoding = audioTrackConfig.encoding,
            sampleRateHz = audioTrackConfig.sampleRate,
            bufferSize = audioTrackConfig.bufferSize,
        )
        TrackLog.i(
            "AUDIO_OUT",
            "AudioTrack ${audioTrackConfig.sampleRate}Hz encoding=${audioTrackConfig.encoding}",
            about = eventTime.mediaId(),
        )
    }

}

/** Which track an analytics event is about, taken off the event's own window. */
internal fun AnalyticsListener.EventTime.mediaId(): String? = timeline
    .takeIf { windowIndex < it.windowCount }
    ?.getWindow(windowIndex, Timeline.Window())
    ?.mediaItem
    ?.mediaId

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
