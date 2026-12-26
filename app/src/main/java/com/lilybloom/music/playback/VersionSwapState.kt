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

/** Only the current swap may publish a refusal the UI rolls back on. */
fun shouldPublishSwapRejection(generation: Int, currentGeneration: Int): Boolean =
    generation == currentGeneration

/**
 * The pending swap has landed in playback: the playing row is the target.
 * The UI settles on this even when the media-item transition callback was
 * missed, because the player state still reports the new row.
 */
fun pendingSwapLanded(pendingTargetId: String?, playingId: String?): Boolean =
    pendingTargetId != null && pendingTargetId == playingId

/** What an Audio/Video tap may do right now. */
enum class VersionTapAction {
    Proceed, Blocked, AlreadyThere, ClearLandedAndProceed, ReversePendingAndProceed,
}

/**
 * A tap is only "already there" when the playing row and the shown row
 * agree: an optimistic label left by a failed swap must not swallow the
 * retry. A pending target that already landed is cleared, not a block.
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
): VersionTapAction = when {
    switching || checking -> VersionTapAction.Blocked
    pendingTargetId != null && pendingTargetId == playingId ->
        VersionTapAction.ClearLandedAndProceed
    // The optimistic row can show the pending version before playback
    // lands it. Tapping back is a reversal, not a blocked repeat: the
    // first tap cancels the pending swap instead of being swallowed.
    pendingTargetId != null && pendingIsVideo != null && pendingIsVideo != toVideo ->
        VersionTapAction.ReversePendingAndProceed
    pendingTargetId != null -> VersionTapAction.Blocked
    shownIsVideo == toVideo && playingIsVideo == toVideo -> VersionTapAction.AlreadyThere
    else -> VersionTapAction.Proceed
}
