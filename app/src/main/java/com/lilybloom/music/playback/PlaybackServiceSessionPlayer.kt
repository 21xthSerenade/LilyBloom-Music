package com.lilybloom.music.playback

import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.lilybloom.music.playback.cast.CastSink
import com.lilybloom.music.playback.cast.RemoteSpeaker
import com.lilybloom.music.playback.audio.bitperfect.DacVolume
import com.lilybloom.music.data.listentogether.ListenTogether
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/** What the MediaSession, and so every control surface, actually talks to. */
internal class SessionPlayer(
    player: Player,
    internal val crossfade: CrossfadeController,
    /** Reports that what just came through here was the *user's* doing. */
    internal val onUserIntent: () -> Unit,
    /** Reports whether playback was just started (true) or paused (false) by the user. */
    private val onManualPlaybackState: (Boolean) -> Unit = {},
    /** @see PartySync.shouldDeferPlay */
    private val deferPlayToParty: () -> Boolean,
    /** @see PartySync.onLockedTransport */
    private val lockedTransport: (Boolean) -> Boolean,
    /** Cast or the watch, whichever is the speaker — its clock is what this reports. */
    internal val cast: RemoteSpeaker,
    internal val onQueueUndoRouteChanged: () -> Unit,
    /** Flips the app's own shuffle — the queue edit in [QueueShuffle]. */
    private val onShuffleRequest: () -> Unit,
    /** A locked listener's action was refused here; tell them why. */
    private val onLockedRefusal: () -> Unit,
    private val getSubtitle: () -> String?,
) : ForwardingPlayer(player), CastSink {

    internal val listeners = CopyOnWriteArraySet<Player.Listener>()
    internal var reportedPlayWhenReady = false
    internal var reportedPlaybackState = Player.STATE_IDLE
    internal var reportedIsPlaying = false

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

    internal var lastMixPositionMs = C.TIME_UNSET

    /** Re-anchors every controller on the loop mix's playhead. */
    fun announceMixPosition(wrapped: Boolean) = announceMixPositionImpl(wrapped)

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

    override fun onRemotePlaybackChanged() = onRemotePlaybackChangedImpl()

    override fun onRemoteRouteChanged() = onRemoteRouteChangedImpl()

    override fun onRemoteVolumeChanged() = onRemoteVolumeChangedImpl()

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
    internal fun refused(): Boolean = locked().also { if (it) onLockedRefusal() }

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
        prepareRestoredQueueIfIdle()
        super.play()
    }

    private fun prepareRestoredQueueIfIdle() {
        if (shouldPrepareRestoredQueue(super.getPlaybackState(), super.getMediaItemCount())) {
            super.prepare()
        }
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
        if (playWhenReady) prepareRestoredQueueIfIdle()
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

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) =
        seekToIndexImpl(mediaItemIndex, positionMs)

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
        if (crossfade.onSkipToNextRequested()) return
        wrappedPlayer.seekToNextMediaItem()
    }

    override fun seekToNext() {
        if (refused()) return
        onUserIntent()
        if (crossfade.onSkipToNextRequested()) return
        wrappedPlayer.seekToNext()
    }
}

internal fun shouldPrepareRestoredQueue(playbackState: Int, mediaItemCount: Int): Boolean =
    playbackState == Player.STATE_IDLE && mediaItemCount > 0
