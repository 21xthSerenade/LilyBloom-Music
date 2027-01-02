package com.lilybloom.music.playback

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.os.bundleOf
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.Song
import kotlinx.coroutines.guava.await

/** Routes the player-screen AutoPlay button through the playback service. */
fun MediaController.toggleAutoplay() {
    sendCustomCommand(
        SessionCommand(ACTION_TOGGLE_AUTOPLAY, Bundle.EMPTY),
        Bundle.EMPTY,
    )
}

/** Routes Shuffle through the playback service so changing its state and reordering the. */
fun MediaController.toggleShuffle() {
    sendCustomCommand(
        SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY),
        Bundle.EMPTY,
    )
}

/** Starts an album/playlist through the service-owned bounded context window. */
suspend fun MediaController.playBoundedContext(
    songs: List<Song>,
    startIndex: Int,
    source: QueueSource,
    continuationToken: String?,
    shuffle: Boolean = QueueShuffle.enabled.value,
) {
    val token = BoundedContextRequests.put(
        BoundedContextRequests.Request(
            songs = songs,
            startIndex = startIndex,
            source = source,
            continuationToken = continuationToken,
            shuffle = shuffle,
        ),
    )
    try {
        sendCustomCommand(
            SessionCommand(ACTION_START_BOUNDED_CONTEXT, Bundle.EMPTY),
            bundleOf(EXTRA_BOUNDED_CONTEXT_SONGS to token),
        ).await()
    } catch (error: Throwable) {
        BoundedContextRequests.discard(token)
        throw error
    }
}

/** Clears the previous queue's service and restart state before starting radio. */
suspend fun MediaController.beginRadioQueue() {
    sendCustomCommand(
        SessionCommand(ACTION_BEGIN_RADIO_QUEUE, Bundle.EMPTY),
        Bundle.EMPTY,
    ).await()
}

/** Asks the service to go looking for a better copy of the playing track, now. */
fun MediaController.upgradeQuality() {
    sendCustomCommand(
        SessionCommand(ACTION_UPGRADE_QUALITY, Bundle.EMPTY),
        Bundle.EMPTY,
    )
}

/** Asks the service to revert the playing track to YouTube's original stream. */
fun MediaController.revertToOriginal() {
    sendCustomCommand(
        SessionCommand(ACTION_REVERT_TO_ORIGINAL, Bundle.EMPTY),
        Bundle.EMPTY,
    )
}

/** Asks the service to smoothly transition the playing track to another version/rendition. */
fun MediaController.swapToVersion(targetSong: Song) {
    sendCustomCommand(
        SessionCommand(ACTION_SWAP_VERSION, Bundle.EMPTY),
        bundleOf(EXTRA_SWAP_MEDIA_ITEM to targetSong.toSongBundle()),
    )
}

/** Cancels a pending version swap, keeping [keepSong] as the playing version. */
fun MediaController.cancelVersionSwap(keepSong: Song) {
    sendCustomCommand(
        SessionCommand(ACTION_CANCEL_VERSION_SWAP, Bundle.EMPTY),
        bundleOf(EXTRA_SWAP_MEDIA_ITEM to keepSong.toSongBundle()),
    )
}

/** Flushes the current radio queue to disk before reporting that it started. */
suspend fun MediaController.commitRadioQueue() {
    sendCustomCommand(
        SessionCommand(ACTION_COMMIT_RADIO_QUEUE, Bundle.EMPTY),
        Bundle.EMPTY,
    ).await()
}


/** Marks the span of a queue-row drag — see [PartySync.beginQueueDrag]. */
fun MediaController.setQueueDragActive(active: Boolean) {
    sendCustomCommand(
        SessionCommand(ACTION_QUEUE_DRAG, Bundle.EMPTY),
        bundleOf(EXTRA_QUEUE_DRAG_ACTIVE to active),
    )
}

/** A queue-screen swipe moves this occurrence rather than adding a second copy. */
suspend fun MediaController.moveQueueEntryToUser(index: Int, song: Song): Boolean =
    try {
        sendCustomCommand(
            SessionCommand(ACTION_QUEUE_MOVE_TO_USER, Bundle.EMPTY),
            bundleOf(
                EXTRA_QUEUE_MOVE_INDEX to index,
                EXTRA_QUEUE_MOVE_ENTRY to song.queueEntryId,
                EXTRA_QUEUE_MOVE_MEDIA to song.videoId,
            ),
        ).await().resultCode == SessionResult.RESULT_SUCCESS
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

/** A queue-screen tap on a history row: played again at the playhead. */
suspend fun MediaController.replayFromHistory(index: Int, song: Song): Boolean =
    try {
        sendCustomCommand(
            SessionCommand(ACTION_QUEUE_REPLAY_HISTORY, Bundle.EMPTY),
            bundleOf(
                EXTRA_QUEUE_MOVE_INDEX to index,
                EXTRA_QUEUE_MOVE_ENTRY to song.queueEntryId,
                EXTRA_QUEUE_MOVE_MEDIA to song.videoId,
            ),
        ).await().resultCode == SessionResult.RESULT_SUCCESS
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

/** Only queue-screen removals enter the service's transient Undo history. */
suspend fun MediaController.removeQueueItemWithUndo(index: Int, song: Song): Boolean =
    acknowledgedQueueEdit(
        ACTION_QUEUE_REMOVE_WITH_UNDO,
        bundleOf(
            EXTRA_QUEUE_MOVE_INDEX to index,
            EXTRA_QUEUE_MOVE_ENTRY to song.queueEntryId,
            EXTRA_QUEUE_MOVE_MEDIA to song.videoId,
        ),
    )

suspend fun MediaController.removeQueueEntriesWithUndo(entries: List<QueueEntryIdentity>): Boolean {
    if (entries.isEmpty()) return false
    val args = Bundle().apply {
        putStringArrayList(EXTRA_QUEUE_BULK_MEDIA_IDS, ArrayList(entries.map { it.mediaId }))
        putStringArrayList(EXTRA_QUEUE_BULK_ENTRY_IDS, ArrayList(entries.map { it.queueEntryId.orEmpty() }))
        putBooleanArray(EXTRA_QUEUE_BULK_ENTRY_ID_PRESENT, entries.map { it.queueEntryId != null }.toBooleanArray())
        putIntArray(EXTRA_QUEUE_BULK_OCCURRENCES, entries.map { it.occurrence }.toIntArray())
    }
    return acknowledgedQueueEdit(ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO, args)
}

suspend fun MediaController.clearUserQueueWithUndo(): Boolean =
    acknowledgedQueueEdit(ACTION_QUEUE_CLEAR_WITH_UNDO, Bundle.EMPTY)

suspend fun MediaController.undoQueueEdit(token: String): Boolean =
    acknowledgedQueueEdit(ACTION_QUEUE_UNDO, bundleOf(EXTRA_QUEUE_UNDO_TOKEN to token))

private suspend fun MediaController.acknowledgedQueueEdit(action: String, args: Bundle): Boolean =
    try {
        sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args).await().resultCode ==
            SessionResult.RESULT_SUCCESS
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }
