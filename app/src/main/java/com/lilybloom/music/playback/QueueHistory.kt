package com.lilybloom.music.playback

import androidx.media3.common.Player

/** Number of completed queue entries retained behind the current song. */
internal const val MAX_QUEUE_HISTORY = 25

/** How many entries at the head of the live queue are older than its history window. */
internal fun queueHistoryTrimCount(currentIndex: Int): Int =
    (currentIndex - MAX_QUEUE_HISTORY).coerceAtLeast(0)

/** Sends the [count] oldest entries to the end of the queue, order intact. One call, however many
 * entries move. */
internal fun Player.rotateExpiredHistory(count: Int) {
    if (count > 0) moveMediaItems(0, count, mediaItemCount - count)
}

/** Entries bypassed when a listener chooses a later row directly from the queue. The current song
 * is deliberately not included: it has actually been current, while the rows between it and
 * [targetIndex] have never played. */
internal fun skippedByQueueJump(currentIndex: Int, targetIndex: Int): IntRange? =
    if (targetIndex > currentIndex + 1) (currentIndex + 1) until targetIndex else null

/** Starts a new queue at the row the listener selected. Rows before it have not played in this
 * session, so putting them behind the current item would make the player present them as history. */
internal fun <T> queueStartingAt(items: List<T>, startIndex: Int): List<T> {
    if (items.isEmpty()) return emptyList()
    return items.drop(startIndex.coerceIn(items.indices))
}
