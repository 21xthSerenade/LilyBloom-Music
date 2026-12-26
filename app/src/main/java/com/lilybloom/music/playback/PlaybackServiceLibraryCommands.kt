package com.lilybloom.music.playback

import android.os.Bundle
import kotlinx.coroutines.sync.withLock
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.future
import com.lilybloom.music.data.OfflinePlaylists

internal fun PlaybackService.libraryCustomCommand(
    session: MediaSession,
    controller: MediaSession.ControllerInfo,
    customCommand: SessionCommand,
    args: Bundle,
): ListenableFuture<SessionResult> {
    when (customCommand.customAction) {
        ACTION_QUEUE_REMOVE_WITH_UNDO, ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO,
        ACTION_QUEUE_CLEAR_WITH_UNDO, ACTION_QUEUE_UNDO -> {
            val editArgs = Bundle(args)
            return scope.future {
                queueMoveMutex.withLock {
                    val success = when (customCommand.customAction) {
                        ACTION_QUEUE_UNDO -> undoQueueEdit(editArgs)
                        ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO ->
                            removeQueueEntriesWithUndo(editArgs)
                        else -> removeQueueWithUndo(
                            editArgs,
                            customCommand.customAction == ACTION_QUEUE_CLEAR_WITH_UNDO,
                        )
                    }
                    SessionResult(if (success) SessionResult.RESULT_SUCCESS else SessionError.ERROR_INVALID_STATE)
                }
            }
        }
        ACTION_QUEUE_MOVE_TO_USER -> {
            val moveArgs = Bundle(args)
            return scope.future {
                queueMoveMutex.withLock {
                    SessionResult(
                        if (moveQueueEntryToUser(moveArgs)) SessionResult.RESULT_SUCCESS
                        else SessionError.ERROR_INVALID_STATE,
                    )
                }
            }
        }
        ACTION_QUEUE_REPLAY_HISTORY -> {
            val replayArgs = Bundle(args)
            return scope.future {
                queueMoveMutex.withLock {
                    SessionResult(
                        if (replayFromHistory(replayArgs)) SessionResult.RESULT_SUCCESS
                        else SessionError.ERROR_INVALID_STATE,
                    )
                }
            }
        }
        ACTION_START_BOUNDED_CONTEXT -> startBoundedContext(args)
        ACTION_CLEAR_BOUNDED_CONTEXT -> clearBoundedContext()
        ACTION_TOGGLE_AUTOPLAY -> toggleAutoplayFromNotification()
        ACTION_TOGGLE_SHUFFLE -> toggleShuffleFromSession()
        ACTION_START_STATION -> startStationFromSession()
        ACTION_PARTY_START -> startPartyFromCar()
        ACTION_PARTY_LEAVE -> leavePartyFromCar()
        ACTION_REVERT_TO_ORIGINAL -> revertCurrentToOriginal()
        ACTION_SWAP_TO_VERSION -> swapCurrentToVersion(args)
        ACTION_BEGIN_RADIO_QUEUE -> beginRadioQueue()
        ACTION_COMMIT_RADIO_QUEUE -> player?.let({ saveQueueSnapshotImmediately(it) })
        ACTION_UPGRADE_QUALITY -> upgradeQualityNow()
        ACTION_SWAP_VERSION -> {
            val bundle = args.getBundle(EXTRA_SWAP_MEDIA_ITEM)
            if (bundle != null) {
                val targetSong = songFromBundle(bundle)
                val accepted = smoothSwapCurrentTrackVersion(targetSong.toMediaItem())
                if (accepted) {
                    if (targetSong.isVideo) {
                        MusicOnlyPlayback.keep(targetSong.videoId)
                    } else {
                        session.player.currentMediaItem?.mediaId?.let(MusicOnlyPlayback::letGo)
                    }
                } else {
                    publishSwapRejection(
                        targetSong.videoId, versionSwapGeneration, "refused",
                    )
                }
            }
        }
        ACTION_CANCEL_VERSION_SWAP -> {
            // Listener reversed a pending swap: cancel it without a
            // refusal rollback, and restore the picture verdict for
            // the version that stays playing.
            versionSwapSuppressedRejectionGeneration = versionSwapGeneration
            versionSwapJob?.cancel()
            args.getBundle(EXTRA_SWAP_MEDIA_ITEM)?.let { bundle ->
                val keepSong = songFromBundle(bundle)
                if (keepSong.isVideo) {
                    MusicOnlyPlayback.keep(keepSong.videoId)
                } else {
                    session.player.currentMediaItem?.mediaId
                        ?.let(MusicOnlyPlayback::letGo)
                }
            }
        }
        ACTION_QUEUE_DRAG -> {
            if (args.getBoolean(EXTRA_QUEUE_DRAG_ACTIVE, false)) {
                partySync?.beginQueueDrag()
            } else {
                partySync?.endQueueDrag()
            }
        }
        ACTION_TOGGLE_FAVORITE -> session.player.currentMediaItem
            ?.takeIf({ canLike(it) })
            ?.let { item ->
                val song = item.toSong()
                if (song.localUri != null) {
                    OfflinePlaylists.toggleLike(song)
                } else {
                    toggleFavoriteFromNotification(item.mediaId)
                }
            }
        else -> return Futures.immediateFuture(
            SessionResult(SessionError.ERROR_NOT_SUPPORTED),
        )
    }
    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
}
