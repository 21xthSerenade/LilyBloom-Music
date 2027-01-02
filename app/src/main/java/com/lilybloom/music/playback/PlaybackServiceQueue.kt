package com.lilybloom.music.playback

import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.guava.await
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.R
import com.lilybloom.music.data.model.QueueEntryIdentity
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.sources.SourceRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID


internal data class QueueUndoFingerprint(
    val player: ExoPlayer,
    val items: List<MediaItem>,
    val currentIndex: Int,
    val repeatMode: Int,
    val playWhenReady: Boolean,
    val contextToken: String?,
    val contextRegistryToken: String?,
    val contextVersion: Long?,
    val window: QueueWindowSnapshot?,
    val edits: BoundedQueueEditState,
    val source: QueueSource?,
    val sourceConfigs: List<*>,
    val routeRevision: Long,
    val castActive: Boolean,
    val watchActive: Boolean,
    val outputId: Int?,
    val selectedOutputId: Int?,
    val partyCode: String?,
    val partyQueueSeq: Long,
    val partyPlaybackSeq: Long,
    val partyPlaybackQueueSeq: Long,
    val controlsLocked: Boolean,
)

internal data class QueueUndoEdit(
    val token: String,
    val before: QueueUndoFingerprint,
    val positionMs: Long,
    val removedCurrent: Boolean,
    val after: QueueUndoFingerprint,
    val expiresAt: Long,
)

/** Only a matching restoration event batch may bypass pruning/cursor advancement. */
internal data class QueueUndoRestoreBatch(val player: ExoPlayer, val items: List<MediaItem>, val index: Int) {
    var applying = true
    val settled = CompletableDeferred<Unit>()
    fun matches(active: ExoPlayer): Boolean = player === active &&
        active.currentMediaItemIndex == index && active.mediaItemCount == items.size &&
        items.indices.all { active.getMediaItemAt(it) === items[it] }
}

internal fun PlaybackService.queueUndoFingerprint(): QueueUndoFingerprint? {
    val raw = player ?: return null
    val party = ListenTogether.state.value
    val context = boundedContextRegistry.snapshot()
    return QueueUndoFingerprint(
        player = raw,
        items = (0 until raw.mediaItemCount).map(raw::getMediaItemAt),
        currentIndex = raw.currentMediaItemIndex,
        repeatMode = raw.repeatMode,
        playWhenReady = if (speakers.active) speakers.playWhenReady else raw.playWhenReady,
        contextToken = boundedContextToken,
        contextRegistryToken = context?.contextToken,
        contextVersion = context?.version,
        window = boundedContextWindow?.snapshot(),
        edits = boundedEditState,
        source = boundedContextSource,
        sourceConfigs = SourceRegistry.configs.value.toList(),
        routeRevision = queueUndoRouteRevision,
        castActive = castPlayback.active,
        watchActive = watchSpeaker.active,
        outputId = resolveActiveOutputDevice()?.id,
        selectedOutputId = AudioRouting.selectedId.value,
        partyCode = party.code,
        partyQueueSeq = party.queue.seq,
        partyPlaybackSeq = party.playback.seq,
        partyPlaybackQueueSeq = party.playback.queueSeq,
        controlsLocked = party.controlsLocked,
    )
}

internal fun PlaybackService.invalidateQueueUndo() {
    queueUndoInvalidationRevision++
    queueUndoEdit = null
    queueUndoExpiryJob?.cancel()
    queueUndoExpiryJob = null
    QueueScreenUndo.clear()
}

internal fun PlaybackService.checkQueueUndoValidity() {
    val edit = queueUndoEdit ?: return
    if (SystemClock.elapsedRealtime() >= edit.expiresAt ||
        crossfade?.isTransitioning() == true || versionSwapJob?.isActive == true ||
        queueUndoFingerprint() != edit.after
    ) invalidateQueueUndo()
}

internal fun PlaybackService.isQueueUndoRestoring(raw: ExoPlayer): Boolean = queueUndoRestoreBatch?.let {
    it.player === raw && (it.applying || it.matches(raw))
} == true

internal suspend fun PlaybackService.settleQueueUndoEdit(): Boolean = withTimeoutOrNull(5_000L) {
    versionSwapJob?.join()
    if (crossfade?.isTransitioning() == true) crossfade?.onSkipRequested()
    while (crossfade?.isTransitioning() == true || versionSwapJob?.isActive == true) delay(16L)
    true
} ?: false

internal fun PlaybackService.queueEntryIdentities(args: Bundle): List<QueueEntryIdentity>? {
    val mediaIds = args.getStringArrayList(EXTRA_QUEUE_BULK_MEDIA_IDS) ?: return null
    val entryIds = args.getStringArrayList(EXTRA_QUEUE_BULK_ENTRY_IDS) ?: return null
    val hasEntryIds = args.getBooleanArray(EXTRA_QUEUE_BULK_ENTRY_ID_PRESENT) ?: return null
    val occurrences = args.getIntArray(EXTRA_QUEUE_BULK_OCCURRENCES) ?: return null
    if (mediaIds.isEmpty() || mediaIds.size != entryIds.size ||
        mediaIds.size != hasEntryIds.size || mediaIds.size != occurrences.size
    ) return null
    if (mediaIds.indices.any {
            mediaIds[it].isBlank() || occurrences[it] < 0 ||
                (hasEntryIds[it] && entryIds[it].isEmpty()) ||
                (!hasEntryIds[it] && entryIds[it].isNotEmpty())
        }
    ) return null
    return mediaIds.indices.map { index ->
        QueueEntryIdentity(
            mediaIds[index],
            entryIds[index].takeIf { hasEntryIds[index] },
            occurrences[index],
        )
    }
}

internal fun PlaybackService.resolveQueueEntryIndices(
    before: QueueUndoFingerprint,
    identities: List<QueueEntryIdentity>,
    window: QueueWindow?,
): List<Int> {
    val candidates = HashMap<Pair<String, String?>, MutableList<Int>>()
    before.items.forEachIndexed { index, item ->
        candidates.getOrPut(item.mediaId to item.queueEntryId) { mutableListOf() } += index
    }
    val requested = HashSet<QueueEntryIdentity>()
    val indices = mutableListOf<Int>()
    identities.forEach { identity ->
        if (!requested.add(identity)) return@forEach
        val index = candidates[identity.mediaId to identity.queueEntryId]
            ?.getOrNull(identity.occurrence) ?: return@forEach
        val item = before.items[index]
        if (index > before.currentIndex && item.queueTier == QueueTier.CONTEXT) {
            val canonicalIndex = item.canonicalIndex
            val cycleId = item.contextCycleId
            if (window == null || canonicalIndex == null || cycleId == null ||
                !window.exclude(QueueWindowEntry(canonicalIndex, cycleId))
            ) return@forEach
        }
        indices += index
    }
    return indices.sorted()
}

internal fun PlaybackService.sameQueueUndoRoute(
    before: QueueUndoFingerprint,
    current: QueueUndoFingerprint,
): Boolean = before.player === current.player &&
    before.contextToken == current.contextToken &&
    before.contextRegistryToken == current.contextRegistryToken &&
    before.source == current.source &&
    before.sourceConfigs == current.sourceConfigs &&
    before.routeRevision == current.routeRevision &&
    before.castActive == current.castActive &&
    before.watchActive == current.watchActive &&
    before.outputId == current.outputId &&
    before.selectedOutputId == current.selectedOutputId &&
    before.partyCode == current.partyCode &&
    before.controlsLocked == current.controlsLocked

internal suspend fun PlaybackService.finishQueueUndoRemoval(
    before: QueueUndoFingerprint,
    raw: ExoPlayer,
    oldPosition: Long,
    removedCurrent: Boolean,
    mutationSettled: CompletableDeferred<Unit>,
    removedCount: Int,
    messageForCount: (Int) -> String,
): Boolean {
    partySync?.onLocalIntent()
    saveQueueSnapshotImmediately(raw)
    val synchronousAfter = queueUndoFingerprint() ?: return true
    val settlingRevision = queueUndoInvalidationRevision
    boundedTopUpJob?.join()
    val settled = withTimeoutOrNull(1_000L) { mutationSettled.await(); true } ?: false
    if (queueUndoMutationSettled === mutationSettled) queueUndoMutationSettled = null
    if (!settled) return true
    delay(1L)
    val after = queueUndoFingerprint() ?: return true
    if (queueUndoInvalidationRevision != settlingRevision ||
        after != synchronousAfter.copy(items = after.items, window = after.window, edits = after.edits) ||
        after.edits.contextGeneration != synchronousAfter.edits.contextGeneration ||
        !isQueueUndoSubsequence(synchronousAfter.items, after.items)
    ) return true
    val token = UUID.randomUUID().toString()
    val edit = QueueUndoEdit(
        token, before, oldPosition, removedCurrent, after,
        SystemClock.elapsedRealtime() + 4_500L,
    )
    queueUndoEdit = edit
    QueueScreenUndo.publish(QueueUndoNotice(token, messageForCount(removedCount)))
    queueUndoExpiryJob = scope.launch {
        while (queueUndoEdit === edit) {
            delay(minOf(100L, (edit.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(1L)))
            checkQueueUndoValidity()
        }
    }
    return true
}

internal suspend fun PlaybackService.removeQueueEntriesWithUndo(args: Bundle): Boolean {
    if (ListenTogether.state.value.controlsLocked) return false
    val requested = queueUndoFingerprint() ?: return false
    val identities = queueEntryIdentities(args) ?: return false
    if (!settleQueueUndoEdit()) return false
    val before = queueUndoFingerprint() ?: return false
    if (!sameQueueUndoRoute(requested, before) || ListenTogether.state.value.controlsLocked) return false
    if (before.window != null &&
        (before.contextToken != before.contextRegistryToken || boundedContextWindow == null)
    ) return false

    val contextWindow = before.window?.let { QueueWindow.restore(it) }
    val indices = resolveQueueEntryIndices(before, identities, contextWindow)
    if (indices.isEmpty()) return false
    val raw = before.player
    val oldPosition = (if (speakers.active) speakers.positionMs else raw.currentPosition).coerceAtLeast(0L)
    val removedCurrent = before.currentIndex in indices
    invalidateQueueUndo()
    boundedContextWindow = contextWindow
    val mutationSettled = CompletableDeferred<Unit>()
    queueUndoMutationSettled = mutationSettled
    try {
        var end = indices.size
        while (end > 0) {
            var start = end - 1
            while (start > 0 && indices[start - 1] == indices[start] - 1) start--
            raw.removeMediaItems(indices[start], indices[end - 1] + 1)
            end = start
        }
    } catch (error: Exception) {
        queueUndoMutationSettled = null
        boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
        throw error
    }
    val removedCount = before.items.size - raw.mediaItemCount
    if (removedCount <= 0) {
        queueUndoMutationSettled = null
        boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
        return false
    }
    return finishQueueUndoRemoval(
        before = before,
        raw = raw,
        oldPosition = oldPosition,
        removedCurrent = removedCurrent,
        mutationSettled = mutationSettled,
        removedCount = removedCount,
        messageForCount = { count ->
            resources.getQuantityString(R.plurals.queue_removed_count, count, count)
        },
    )
}

/** Same native remove/clear semantics as before; only this command records an inverse. */
internal suspend fun PlaybackService.removeQueueWithUndo(args: Bundle, clear: Boolean): Boolean {
    if (ListenTogether.state.value.controlsLocked) return false
    val requested = queueUndoFingerprint() ?: return false
    val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
    if (!clear) {
        val item = requested.items.getOrNull(requestedIndex) ?: return false
        if (item.mediaId != args.getString(EXTRA_QUEUE_MOVE_MEDIA) ||
            item.queueEntryId != args.getString(EXTRA_QUEUE_MOVE_ENTRY)
        ) return false
    }
    if (!settleQueueUndoEdit() || queueUndoFingerprint() != requested) return false
    val before = queueUndoFingerprint() ?: return false
    if (before.window != null && before.contextToken != before.contextRegistryToken) return false
    val raw = before.player
    val indices = if (clear) {
        (before.currentIndex + 1 until before.items.size).filter {
            before.items[it].queueTier == QueueTier.USER_QUEUE
        }
    } else listOf(requestedIndex)
    if (indices.isEmpty()) return false
    val oldPosition = (if (speakers.active) speakers.positionMs else raw.currentPosition).coerceAtLeast(0L)
    val removedCurrent = before.currentIndex in indices
    invalidateQueueUndo()
    val mutationSettled = CompletableDeferred<Unit>()
    queueUndoMutationSettled = mutationSettled
    try {
        if (clear) QueueCoordinator.clearUserQueue(raw) else raw.removeMediaItem(requestedIndex)
    } catch (error: Exception) {
        queueUndoMutationSettled = null
        throw error
    }
    if (raw.mediaItemCount == before.items.size) {
        queueUndoMutationSettled = null
        boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
        return false
    }
    val removedCount = before.items.size - raw.mediaItemCount
    return finishQueueUndoRemoval(
        before = before,
        raw = raw,
        oldPosition = oldPosition,
        removedCurrent = removedCurrent,
        mutationSettled = mutationSettled,
        removedCount = removedCount,
        messageForCount = {
            if (clear) getString(R.string.queue_cleared)
            else getString(
                R.string.queue_removed_song,
                before.items[requestedIndex].mediaMetadata.title?.toString().orEmpty(),
            )
        },
    )
}
