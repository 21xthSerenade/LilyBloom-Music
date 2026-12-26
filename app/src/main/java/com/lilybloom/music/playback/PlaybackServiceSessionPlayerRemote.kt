package com.lilybloom.music.playback

import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.Player

/** Re-anchors every controller on the loop mix's playhead. */
internal fun SessionPlayer.announceMixPositionImpl(wrapped: Boolean) {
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

internal fun SessionPlayer.onRemotePlaybackChangedImpl() {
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

internal fun SessionPlayer.onRemoteRouteChangedImpl() {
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
    onRemoteVolumeChangedImpl()
}

internal fun SessionPlayer.onRemoteVolumeChangedImpl() {
    val volume = getDeviceVolume()
    val muted = isDeviceMuted()
    listeners.forEach { it.onDeviceVolumeChanged(volume, muted) }
    val events = Player.Events(FlagSet.Builder().add(Player.EVENT_DEVICE_VOLUME_CHANGED).build())
    listeners.forEach { it.onEvents(this, events) }
}

internal fun SessionPlayer.seekToIndexImpl(mediaItemIndex: Int, positionMs: Long) {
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
