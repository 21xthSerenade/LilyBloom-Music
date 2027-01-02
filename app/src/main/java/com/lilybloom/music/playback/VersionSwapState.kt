package com.lilybloom.music.playback

import com.lilybloom.music.data.model.QueueTier

/** One queue row as a version swap saw it; duplicates stay distinct by occurrence. */
data class QueueFingerprintEntry(
    val mediaId: String,
    val queueEntryId: String?,
    val tier: QueueTier,
    val canonicalIndex: Int?,
    val contextCycleId: Long?,
)

/** The whole queue a swap was prepared against, plus where playback sat in it. */
data class QueueFingerprint(
    val entries: List<QueueFingerprintEntry>,
    val currentIndex: Int,
    val repeatMode: Int,
)

/** True while the live queue is still the one the swap was prepared against. */
fun QueueFingerprint.matches(current: QueueFingerprint): Boolean = this == current

/** O(1) anchor for poll loops: count, position, repeat, and the current row. */
fun QueueFingerprint.matchesAnchor(
    mediaItemCount: Int,
    currentIndex: Int,
    repeatMode: Int,
    current: QueueFingerprintEntry?,
): Boolean =
    entries.size == mediaItemCount &&
        this.currentIndex == currentIndex &&
        this.repeatMode == repeatMode &&
        entries.getOrNull(currentIndex) == current

/** A refused or aborted swap, named by generation so a stale refusal is ignored. */
data class VersionSwapRejection(
    val targetId: String,
    val generation: Int,
    val reason: String,
)

/** Only the swap that still owns the decks may restore their volumes. */
fun shouldRestoreSwapVolume(
    generation: Int,
    currentGeneration: Int,
    adopted: Boolean,
): Boolean = !adopted && generation == currentGeneration

/** A superseding swap inherits the pre-fade baseline, never a transient deck volume. */
fun versionSwapBaselineVolume(previousBaseline: Float?, activeVolume: Float): Float =
    previousBaseline ?: activeVolume

/** Only the current swap generation may clear its transient UI state. */
fun shouldClearVersionSwapUiState(generation: Int, currentGeneration: Int): Boolean =
    generation == currentGeneration

/** Only the current swap may publish a refusal the UI rolls back on. */
fun shouldPublishSwapRejection(generation: Int, currentGeneration: Int): Boolean =
    generation == currentGeneration

/** Whether alignment may hold a swap. */
fun versionAlignmentBlocksSwap(
    toVideo: Boolean,
    smartAlignment: Boolean,
    hasOfficialMap: Boolean,
    hasCachedOffset: Boolean,
): Boolean =
    smartAlignment && !hasOfficialMap && !(toVideo && !hasCachedOffset)

/** One swap's alignment bookkeeping, confined to the main thread: the offset the swap landed with. */
class AlignmentCorrectionState {
    var measuredOffsetMs: Long? = null
    var appliedOffsetMs: Long? = null
    var aborted: Boolean = false

    val effectiveOffsetMs: Long get() = measuredOffsetMs ?: appliedOffsetMs ?: 0L
    val committed: Boolean get() = appliedOffsetMs != null
}

/** Below this, a late measurement is not worth an audible seek. */
const val ALIGNMENT_CORRECTION_MIN_MS = 120L

/** Where the active deck must seek when a measurement lands after the swap committed at [appliedOffsetMs]. */
fun alignmentCorrectionTargetMs(
    currentPositionMs: Long,
    appliedOffsetMs: Long,
    measuredOffsetMs: Long,
): Long? {
    val delta = measuredOffsetMs - appliedOffsetMs
    if (kotlin.math.abs(delta) <= ALIGNMENT_CORRECTION_MIN_MS) return null
    return currentPositionMs + delta
}

/** A late measurement may only move the deck its own swap landed on. */
fun shouldApplyAlignmentCorrection(
    generation: Int,
    currentGeneration: Int,
    activeMediaId: String?,
    targetMediaId: String,
    activeQueueEntryId: String?,
    targetQueueEntryId: String?,
): Boolean =
    generation == currentGeneration &&
        activeMediaId == targetMediaId &&
        !queueEntriesProveMismatch(activeQueueEntryId, targetQueueEntryId)

/** How far the source must advance before a target shifted by [offsetMs] has content for [positionMs]; zero when it can play now. */
fun alignmentHoldMs(positionMs: Long, offsetMs: Long): Long =
    (-(positionMs + offsetMs)).coerceAtLeast(0L)

/** Queue entries prove a mismatch only when both identities are known. */
fun queueEntriesProveMismatch(first: String?, second: String?): Boolean =
    first != null && second != null && first != second

/** The pending swap has landed in playback: the playing row is the target rendition on the same queue entry. */
fun pendingSwapLanded(
    pendingTargetId: String?,
    pendingIsVideo: Boolean?,
    playingId: String?,
    playingIsVideo: Boolean?,
    pendingQueueEntryId: String? = null,
    playingQueueEntryId: String? = null,
): Boolean =
    pendingTargetId != null && pendingTargetId == playingId &&
        pendingIsVideo != null && pendingIsVideo == playingIsVideo &&
        !queueEntriesProveMismatch(pendingQueueEntryId, playingQueueEntryId)

/** A stored original may be returned to only when its rendition is the tapped direction and it belongs to the current queue entry. */
fun canReturnToOriginal(
    originalIsVideo: Boolean,
    toVideo: Boolean,
    originalQueueEntryId: String?,
    currentQueueEntryId: String?,
): Boolean =
    originalIsVideo == toVideo &&
        !queueEntriesProveMismatch(originalQueueEntryId, currentQueueEntryId)

/** What an Audio/Video tap may do right now. */
enum class VersionTapAction {
    Proceed, Blocked, AlreadyThere, ClearLandedAndProceed, ReversePendingAndProceed,
    ClearStalePendingAndProceed,
}

/** A tap is only "already there" when the playing row and the shown row agree: an optimistic label left by a failed swap must not swallow the retry. */
fun versionTapAction(
    toVideo: Boolean,
    shownIsVideo: Boolean,
    playingIsVideo: Boolean,
    switching: Boolean,
    checking: Boolean,
    pendingTargetId: String?,
    pendingIsVideo: Boolean? = null,
    playingId: String?,
    pendingQueueEntryId: String? = null,
    playingQueueEntryId: String? = null,
): VersionTapAction {
    // Pending exists while checking even before a target id is known.
    val hasPending = pendingTargetId != null || pendingIsVideo != null
    return when {
        hasPending &&
            queueEntriesProveMismatch(pendingQueueEntryId, playingQueueEntryId) ->
            VersionTapAction.ClearStalePendingAndProceed
        pendingSwapLanded(
            pendingTargetId, pendingIsVideo, playingId, playingIsVideo,
            pendingQueueEntryId, playingQueueEntryId,
        ) -> VersionTapAction.ClearLandedAndProceed
        // The optimistic row can show the pending version before playback lands it.
        hasPending && pendingIsVideo != null && pendingIsVideo != toVideo ->
            VersionTapAction.ReversePendingAndProceed
        hasPending -> VersionTapAction.Blocked
        switching || checking -> VersionTapAction.Blocked
        shownIsVideo == toVideo && playingIsVideo == toVideo ->
            VersionTapAction.AlreadyThere
        else -> VersionTapAction.Proceed
    }
}
