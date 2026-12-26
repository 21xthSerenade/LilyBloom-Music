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
 * The pending swap has landed in playback: the playing row is the target
 * in the pending direction. Same-id pairs settle on [pendingIsVideo] too:
 * the id alone is already equal before the swap moves. The UI settles on
 * this even when the media-item transition callback was missed, because
 * the player state still reports the new row.
 */
fun pendingSwapLanded(
    pendingTargetId: String?,
    pendingIsVideo: Boolean?,
    playingId: String?,
    playingIsVideo: Boolean?,
): Boolean =
    pendingTargetId != null && pendingTargetId == playingId &&
        pendingIsVideo != null && pendingIsVideo == playingIsVideo

/**
 * A stored original may only be returned to when it is the asked version:
 * a same-id original MV is not an Audio target, however well its id
 * matches the playing row.
 */
fun canReturnToOriginal(
    toVideo: Boolean,
    originalIsVideo: Boolean?,
    counterpartId: String?,
    displayedId: String?,
    playingId: String?,
): Boolean =
    originalIsVideo == toVideo &&
        counterpartId != null &&
        (counterpartId == displayedId || counterpartId == playingId)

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
    // Landed first, on id and direction: a same-id pending target whose
    // direction has not landed yet must not consume this tap.
    pendingSwapLanded(pendingTargetId, pendingIsVideo, playingId, playingIsVideo) ->
        VersionTapAction.ClearLandedAndProceed
    // Tapping back reverses even while checking/switching, before any
    // pending target id exists: one tap cancels, never a blocked repeat.
    pendingIsVideo != null && pendingIsVideo != toVideo &&
        (switching || checking || pendingTargetId != null) ->
        VersionTapAction.ReversePendingAndProceed
    switching || checking || pendingTargetId != null -> VersionTapAction.Blocked
    shownIsVideo == toVideo && playingIsVideo == toVideo -> VersionTapAction.AlreadyThere
    else -> VersionTapAction.Proceed
}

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
