package com.lilybloom.music.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import kotlinx.coroutines.guava.await
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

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
