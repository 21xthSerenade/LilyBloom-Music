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

/**
 * O(1) anchor for poll loops: count, position, repeat, and the current row.
 * A queue edit elsewhere is still caught by the full [matches] check at
 * every commit point, without rebuilding an O(queue) fingerprint per tick.
 */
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

/** Only the current swap generation may clear its transient UI state. */
fun shouldClearVersionSwapUiState(generation: Int, currentGeneration: Int): Boolean =
    generation == currentGeneration

/** Only the current swap may publish a refusal the UI rolls back on. */
fun shouldPublishSwapRejection(generation: Int, currentGeneration: Int): Boolean =
    generation == currentGeneration

/**
 * Whether alignment may hold a swap. A first Video swap with no measured
 * offset and no official map never waits: it lands at once and the
 * measurement runs in the background for the next swap.
 */
fun versionAlignmentBlocksSwap(
    toVideo: Boolean,
    smartAlignment: Boolean,
    hasOfficialMap: Boolean,
    hasCachedOffset: Boolean,
): Boolean =
    smartAlignment && !hasOfficialMap && !(toVideo && !hasCachedOffset)

/**
 * One swap's alignment bookkeeping, confined to the main thread: the
 * offset the swap landed with, and the measured offset whenever the
 * eager/background measurement finishes. A measurement that lands
 * before commit is read through [effectiveOffsetMs] by the pending
 * swap; one that lands after commit corrects the active deck.
 */
class AlignmentCorrectionState {
    var measuredOffsetMs: Long? = null
    var appliedOffsetMs: Long? = null
    var aborted: Boolean = false

    val effectiveOffsetMs: Long get() = measuredOffsetMs ?: appliedOffsetMs ?: 0L
    val committed: Boolean get() = appliedOffsetMs != null
}

/** Below this, a late measurement is not worth an audible seek. */
const val ALIGNMENT_CORRECTION_MIN_MS = 120L

/** Positive delta: the target opening runs long; 40s is a real intro. */
const val ALIGNMENT_CORRECTION_MAX_POSITIVE_MS = 40_000L

/** Negative delta magnitude: a rewind past 20s is a bad measurement. */
const val ALIGNMENT_CORRECTION_MAX_NEGATIVE_MS = 20_000L

/** Whether a late alignment delta is plausible for its direction. */
fun isPlausibleAlignmentDeltaMs(deltaMs: Long): Boolean =
    deltaMs in -ALIGNMENT_CORRECTION_MAX_NEGATIVE_MS..ALIGNMENT_CORRECTION_MAX_POSITIVE_MS

/**
 * Where the active deck must seek when a measurement lands after the
 * swap committed at [appliedOffsetMs], or null when the correction is
 * too small to seek for. A negative result means the target content
 * for the musical position has not begun yet and must be held.
 */
fun alignmentCorrectionTargetMs(
    currentPositionMs: Long,
    appliedOffsetMs: Long,
    measuredOffsetMs: Long,
): Long? {
    val delta = measuredOffsetMs - appliedOffsetMs
    if (kotlin.math.abs(delta) <= ALIGNMENT_CORRECTION_MIN_MS) return null
    if (!isPlausibleAlignmentDeltaMs(delta)) return null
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

/**
 * How far the source must advance before a target shifted by
 * [offsetMs] has content for [positionMs]; zero when it can play now.
 */
fun alignmentHoldMs(positionMs: Long, offsetMs: Long): Long =
    (-(positionMs + offsetMs)).coerceAtLeast(0L)

/** Queue entries prove a mismatch only when both identities are known. */
fun queueEntriesProveMismatch(first: String?, second: String?): Boolean =
    first != null && second != null && first != second

/**
 * The pending swap has landed in playback: the playing row is the target
 * rendition on the same queue entry. Identity is videoId + isVideo +
 * queueEntryId, so a same-id row still in the old rendition, or a
 * duplicate queue entry with the same id and rendition, never settles
 * the pending swap. A null entry on either side proves no mismatch and
 * keeps legacy rows settling on id + rendition.
 */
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

/**
 * A stored original may be returned to only when its rendition is the
 * tapped direction and it belongs to the current queue entry.
 */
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

/**
 * A tap is only "already there" when the playing row and the shown row
 * agree: an optimistic label left by a failed swap must not swallow the
 * retry. A pending target that already landed is cleared, not a block.
 * A pending swap from another queue entry is stale: it is cleared
 * identity-safely and the tap on the playing entry proceeds in the same
 * action, never as a reversal of the old entry. A pending rendition in
 * the opposite direction reverses in one tap even while the resolve is
 * still switching or checking; repeating the pending direction stays
 * blocked so no duplicate request is launched.
 */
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
        // The optimistic row can show the pending version before playback
        // lands it. Tapping back is a reversal, not a blocked repeat:
        // the first tap cancels the pending swap instead of being
        // swallowed by the switching/checking guard.
        hasPending && pendingIsVideo != null && pendingIsVideo != toVideo ->
            VersionTapAction.ReversePendingAndProceed
        hasPending -> VersionTapAction.Blocked
        switching || checking -> VersionTapAction.Blocked
        shownIsVideo == toVideo && playingIsVideo == toVideo ->
            VersionTapAction.AlreadyThere
        else -> VersionTapAction.Proceed
    }
}
