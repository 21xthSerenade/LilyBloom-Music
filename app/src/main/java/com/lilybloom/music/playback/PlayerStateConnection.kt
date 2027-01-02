package com.lilybloom.music.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.rememberIsForeground
import kotlinx.coroutines.delay

/** Mirrors the controller into Compose state, polling position while playing. */
@Composable
fun rememberPlayerState(controller: MediaController?): PlayerState {
    val position = remember { PlaybackPosition() }
    var state by remember { mutableStateOf(PlayerState(position = position)) }
    val queueRefreshRevision = queueSnapshotRefreshRevision.longValue

    DisposableEffect(controller, queueRefreshRevision) {
        val player = controller ?: return@DisposableEffect onDispose {}

        var queueSnapshot = emptyList<Song>()

        var queueChanged = false
        var authoritativeQueueChange = false
        val session = StableSessionPlayer.running

        fun queuePresentation(mirroredIndex: Int): Pair<Int, Boolean> {
            val confirmed = session?.takeIf { it === StableSessionPlayer.running }
            val current = confirmed?.currentMediaItem
            val mirrored = queueSnapshot.getOrNull(mirroredIndex)
            val entryId = current?.queueEntryId
            val sameAnchor = confirmed != null &&
                confirmed.currentMediaItemIndex == mirroredIndex &&
                current?.mediaId == mirrored?.videoId &&
                (entryId == null || mirrored?.queueEntryId == null || entryId == mirrored.queueEntryId)
            val pending = sameAnchor && confirmed?.mediaItemCount != queueSnapshot.size
            val mode = resolveQueueRepeatMode(state.queueRepeatMode, player.repeatMode, confirmed?.repeatMode, !pending)
            return mode to pending
        }

        fun sync(
            error: String? = null,
            rebuildQueue: Boolean = false,
            refreshCurrentQueueItem: Boolean = false,
        ) {
            val item = player.currentMediaItem
            if (rebuildQueue) {
                queueSnapshot = java.util.Collections.unmodifiableList(
                    (0 until player.mediaItemCount)
                    .map { player.getMediaItemAt(it).toSong() }
                    .map { song ->
                        val override = song.queueEntryId?.let { queueTierOverrides[song.videoId to it] }
                        if (override == null) song else song.copy(queueTier = override)
                    },
                )
            } else if (refreshCurrentQueueItem && item != null) {
                val index = player.currentMediaItemIndex
                if (index in queueSnapshot.indices) {
                    queueSnapshot = java.util.Collections.unmodifiableList(
                        queueSnapshot.toMutableList().also { it[index] = item.toSong() },
                    )
                }
            }
            val playing = player.isPlaying
            val index = player.currentMediaItemIndex
            val (queueRepeat, queuePending) = queuePresentation(index)
            position.report(player.currentPosition.coerceAtLeast(0L), isPlaying = playing)
            state = state.copy(
                song = item?.toSong(),
                isPlaying = playing,
                durationMs = player.duration.coerceAtLeast(0L),
                error = error,
                isLoading = player.playbackState == Player.STATE_BUFFERING,
                bufferedPercentage = player.bufferedPercentage.coerceIn(0, 100),
                repeatMode = player.repeatMode,
                queueRepeatMode = queueRepeat,
                queuePresentationPending = queuePending,
                queue = queueSnapshot,
                queueIndex = index,
                hasPrevious = player.hasPreviousMediaItem(),
                hasNext = player.hasNextMediaItem(),
                isQualityUpgraded = item?.mediaMetadata?.extras
                    ?.getBoolean(EXTRA_QUALITY_UPGRADED) == true,
            )
        }

        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED ||
                    timeline.windowCount != queueSnapshot.size
                ) {
                    queueChanged = true
                    authoritativeQueueChange = true
                } else if (timeline.windowCount > 0 && queueSnapshot.isNotEmpty()) {
                    val window = Timeline.Window()
                    for (i in 0 until timeline.windowCount) {
                        timeline.getWindow(i, window)
                        val item = window.mediaItem
                        val entryId = item.mediaMetadata.extras?.getString(EXTRA_QUEUE_ENTRY_ID)
                            ?: mediaItemEntryIds[item]
                        if (item.mediaId != queueSnapshot[i].videoId ||
                            (entryId != null && entryId != queueSnapshot[i].queueEntryId) ||
                            item.queueTier != queueSnapshot[i].queueTier
                        ) {
                            queueChanged = true
                            break
                        }
                    }
                }
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                val reanchor = reason == Player.DISCONTINUITY_REASON_INTERNAL &&
                    newPosition.positionMs > oldPosition.positionMs
                if (!reanchor) position.seeks++
            }
            override fun onEvents(p: Player, events: Player.Events) {
                if (authoritativeQueueChange) queueTierOverrides.clear()
                authoritativeQueueChange = false
                val rebuildQueue = queueChanged.also { queueChanged = false }
                sync(
                    error = state.error,
                    rebuildQueue = rebuildQueue,
                    refreshCurrentQueueItem = events.contains(Player.EVENT_MEDIA_METADATA_CHANGED),
                )
            }
            override fun onPlayerErrorChanged(error: androidx.media3.common.PlaybackException?) {
                sync(error?.let { "Playback failed: ${it.errorCodeName}" })
            }
        }
        val repeatListener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.contains(Player.EVENT_REPEAT_MODE_CHANGED) || events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                    val (mode, pending) = queuePresentation(state.queueIndex)
                    if (mode != state.queueRepeatMode || pending != state.queuePresentationPending) {
                        state = state.copy(queueRepeatMode = mode, queuePresentationPending = pending)
                    }
                }
            }
        }
        player.addListener(listener)
        session?.addListener(repeatListener)
        sync(rebuildQueue = true)
        onDispose {
            player.removeListener(listener)
            session?.removeListener(repeatListener)
        }
    }

    val foreground = rememberIsForeground()
    LaunchedEffect(controller, state.isPlaying, foreground) {
        var tick = 0
        var settledSongId: String? = null
        while (controller != null && state.isPlaying && foreground) {
            val live = StableSessionPlayer.running?.currentPosition ?: controller.currentPosition
            position.report(live.coerceAtLeast(0L), isPlaying = true)
            val songId = state.song?.videoId
            if (shouldReadDuration(tick, state.durationMs, settledSongId == songId)) {
                val duration = controller.duration.coerceAtLeast(0L)
                if (duration != state.durationMs) state = state.copy(durationMs = duration)
                if (duration > 0L) settledSongId = songId
            }
            tick++
            delay(100)
        }
    }
    // Paused or buffering right after a track change: settle the new
    // duration promptly instead of leaving scrub and lyric taps on 0.
    LaunchedEffect(controller, state.song?.videoId, foreground) {
        val songId = state.song?.videoId ?: return@LaunchedEffect
        var attempts = 0
        while (controller != null && foreground && state.song?.videoId == songId &&
            state.durationMs <= 0L && attempts < 40
        ) {
            val duration = controller.duration.coerceAtLeast(0L)
            if (duration > 0L) {
                state = state.copy(durationMs = duration)
                break
            }
            attempts++
            delay(250)
        }
    }
    return state
}
