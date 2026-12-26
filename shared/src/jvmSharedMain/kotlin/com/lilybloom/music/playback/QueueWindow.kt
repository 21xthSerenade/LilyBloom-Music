package com.lilybloom.music.playback


/** Number of CONTEXT tracks to expose ahead of the currently playing track. */
const val WINDOW_AHEAD = 25

/** Refill the materialized CONTEXT window when fewer than this many are ahead. */
const val WINDOW_LOW_WATER = 12

/** Short name for the upcoming-window refill threshold. */
const val LOW_WATER = WINDOW_LOW_WATER

/** A logical queue item. */
data class QueueWindowEntry(
    val canonicalIndex: Int,
    val cycleId: Long,
)

/** A cycle planned for look-ahead but not yet selected for playback. */
data class QueueWindowCycleSnapshot(
    val cycleId: Long,
    val order: List<Int>,
)

/** Serializable-in-spirit state for a [QueueWindow]. */
data class QueueWindowSnapshot(
    val canonicalSize: Int,
    val order: List<Int>,
    val cursor: Int,
    val currentCanonicalIndex: Int?,
    val shuffleEnabled: Boolean,
    val shuffleSeed: Long,
    val cycleId: Long,
    val consumedThisCycle: List<Int>,
    val lastCycleFinalCanonicalIndex: Int?,
    val plannedCycles: List<QueueWindowCycleSnapshot> = emptyList(),
    val excludedEntries: List<QueueWindowEntry> = emptyList(),
)

/** Pure logical state for the bounded CONTEXT part of a playback queue. */
class QueueWindow(
    canonicalSize: Int,
    shuffleSeed: Long = DEFAULT_SHUFFLE_SEED,
) {

    init {
        require(canonicalSize >= 0) { "canonicalSize must be non-negative" }
    }

    internal var canonicalCount = canonicalSize
    internal var seed = shuffleSeed
    internal var logicalOrder: IntArray = IntArray(canonicalSize) { it }
    internal var inversePositions: IntArray = IntArray(canonicalSize) { it }
    internal var logicalCursor: Int = -1
    internal var currentIndex: Int? = null
    internal var shuffled: Boolean = false
    internal var activeCycleId: Long = 0L
    internal val consumed = LinkedHashSet<Int>()
    internal var lastCycleFinal: Int? = null
    internal val plannedCycles = LinkedHashMap<Long, IntArray>()
    internal val excludedEntries = LinkedHashSet<QueueWindowEntry>()

    /** Number of canonical tracks currently registered. */
    val canonicalSize: Int
        get() = canonicalCount

    /** Alias that reads naturally in code dealing with the canonical registry. */
    val canonicalN: Int
        get() = canonicalCount

    /** Compact alias for the canonical registry size used in queue-window notes. */
    val n: Int
        get() = canonicalCount

    /** The active logical permutation, copied so callers cannot mutate queue state. */
    val order: List<Int>
        get() = logicalOrder.toList()

    /** Inverse permutation: canonical index -> position in [order], or -1 if absent. */
    val posOf: List<Int>
        get() = inversePositions.toList()

    /** Current logical position, or -1 before [startAt] has been called. */
    val cursor: Int
        get() = logicalCursor

    /** Canonical index currently selected, or null before a context has started. */
    val currentCanonicalIndex: Int?
        get() = currentIndex

    /** Active cycle identity. */
    val cycleId: Long
        get() = activeCycleId

    /** Root seed used to derive deterministic shuffled cycle permutations. */
    val shuffleSeed: Long
        get() = seed

    val isShuffleEnabled: Boolean
        get() = shuffled

    /** Alias useful at call sites that use the setting name rather than the predicate form. */
    val shuffle: Boolean
        get() = shuffled

    /** Tracks consumed in the active cycle, exposed as a stable read-only copy. */
    val consumedThisCycle: Set<Int>
        get() = consumed.toSet()

    val current: QueueWindowEntry?
        get() = currentIndex?.let { QueueWindowEntry(it, activeCycleId) }

    /** Start (or restart) the logical context at a canonical item. */
    fun startAt(canonicalIndex: Int, shuffle: Boolean = shuffled): QueueWindow {
        require(canonicalIndex in 0 until canonicalCount) {
            "canonicalIndex $canonicalIndex is outside 0 until $canonicalCount"
        }

        shuffled = shuffle
        activeCycleId = 0L
        currentIndex = canonicalIndex
        consumed.clear()
        lastCycleFinal = null
        plannedCycles.clear()
        excludedEntries.clear()
        logicalOrder = if (shuffle) {
            shuffledOrderAnchoredAt(canonicalIndex, activeCycleId)
        } else {
            IntArray(canonicalCount) { it }
        }
        rebuildInverse()
        logicalCursor = inversePositions[canonicalIndex]
        consumed += canonicalIndex
        return this
    }

    /** Convenience factory for callers that want a fully started window in one expression. */
    companion object {
        const val WINDOW_AHEAD: Int = com.lilybloom.music.playback.WINDOW_AHEAD
        const val WINDOW_LOW_WATER: Int = com.lilybloom.music.playback.WINDOW_LOW_WATER
        const val LOW_WATER: Int = com.lilybloom.music.playback.LOW_WATER

        fun startAt(
            canonicalSize: Int,
            canonicalIndex: Int,
            shuffle: Boolean = false,
            shuffleSeed: Long = DEFAULT_SHUFFLE_SEED,
        ): QueueWindow = QueueWindow(canonicalSize, shuffleSeed).startAt(canonicalIndex, shuffle)

        fun restore(snapshot: QueueWindowSnapshot): QueueWindow {
            require(snapshot.canonicalSize >= 0) { "canonicalSize must be non-negative" }
            require(snapshot.order.size == snapshot.canonicalSize) {
                "snapshot order must contain every canonical index exactly once"
            }
            require(snapshot.cycleId >= 0L) { "cycleId must be non-negative" }
            require(snapshot.cursor in -1 until snapshot.canonicalSize) {
                "snapshot cursor is outside the canonical range"
            }

            val restored = QueueWindow(snapshot.canonicalSize, snapshot.shuffleSeed)
            restored.logicalOrder = snapshot.order.toIntArray()
            restored.validatePermutation(restored.logicalOrder)
            restored.rebuildInverse()
            restored.logicalCursor = snapshot.cursor
            restored.currentIndex = snapshot.currentCanonicalIndex
            restored.shuffled = snapshot.shuffleEnabled
            restored.activeCycleId = snapshot.cycleId
            restored.lastCycleFinal = snapshot.lastCycleFinalCanonicalIndex
            restored.consumed += snapshot.consumedThisCycle

            require((restored.logicalCursor == -1) == (restored.currentIndex == null)) {
                "snapshot cursor and current item disagree"
            }
            if (restored.currentIndex != null) {
                val current = restored.currentIndex!!
                require(restored.logicalCursor in restored.logicalOrder.indices) {
                    "started snapshots need a valid cursor"
                }
                require(restored.logicalOrder[restored.logicalCursor] == current) {
                    "snapshot cursor does not point at currentCanonicalIndex"
                }
            }
            require(restored.consumed.all { it in 0 until snapshot.canonicalSize }) {
                "snapshot consumed state contains an invalid canonical index"
            }
            require(restored.currentIndex == null || restored.currentIndex in restored.consumed) {
                "the current item must be consumed in its active cycle"
            }
            require(restored.lastCycleFinal == null || restored.lastCycleFinal in 0 until snapshot.canonicalSize) {
                "snapshot last-cycle item is outside the canonical range"
            }
            require(snapshot.consumedThisCycle.size == restored.consumed.size) {
                "snapshot consumed state contains duplicate indices"
            }
            require(restored.currentIndex != null || restored.consumed.isEmpty()) {
                "an unstarted snapshot cannot have consumed tracks"
            }
            require(restored.shuffled || restored.logicalOrder.indices.all {
                restored.logicalOrder[it] == it
            }) { "shuffle-off snapshots must use canonical order" }
            if (restored.shuffled) {
                require((0 until restored.logicalCursor).all {
                    restored.logicalOrder[it] in restored.consumed
                }) { "shuffled snapshots cannot leave unconsumed tracks behind the cursor" }
            }
            var expectedCycle = snapshot.cycleId
            snapshot.plannedCycles.forEach { planned ->
                require(expectedCycle < Long.MAX_VALUE && planned.cycleId == expectedCycle + 1L) {
                    "planned cycles must be consecutive and follow the active cycle"
                }
                val permutation = planned.order.toIntArray()
                restored.validatePermutation(permutation)
                require(restored.shuffled || permutation.indices.all { permutation[it] == it }) {
                    "shuffle-off planned cycles must use canonical order"
                }
                restored.plannedCycles[planned.cycleId] = permutation
                expectedCycle = planned.cycleId
            }
            require(snapshot.excludedEntries.all {
                it.canonicalIndex in 0 until snapshot.canonicalSize && it.cycleId >= snapshot.cycleId
            }) { "snapshot exclusions contain an invalid canonical index or past cycle" }
            restored.excludedEntries += snapshot.excludedEntries
            require(restored.excludedEntries.size == snapshot.excludedEntries.size) {
                "snapshot exclusions contain duplicate occurrences"
            }
            require(restored.currentIndex != null || restored.excludedEntries.isEmpty()) {
                "an unstarted snapshot cannot have excluded occurrences"
            }
            return restored
        }

        fun fromSnapshot(snapshot: QueueWindowSnapshot): QueueWindow = restore(snapshot)
    }

    /** Add canonical indices. */
    fun extendTo(newCanonicalSize: Int): QueueWindow {
        require(newCanonicalSize >= canonicalCount) {
            "cannot shrink a QueueWindow from $canonicalCount to $newCanonicalSize"
        }
        if (newCanonicalSize == canonicalCount) return this

        val firstNew = canonicalCount
        canonicalCount = newCanonicalSize
        logicalOrder += freshOrder(firstNew, activeCycleId)
        plannedCycles.entries.forEach { planned ->
            planned.setValue(planned.value + freshOrder(firstNew, planned.key))
        }
        rebuildInverse()
        return this
    }

    /** Return logical entries beginning at an order position. */
    fun slice(
        fromPos: Int,
        count: Int,
        repeatAll: Boolean = false,
    ): List<QueueWindowEntry> {
        require(fromPos in 0..logicalOrder.size) {
            "fromPos $fromPos is outside 0..${logicalOrder.size}"
        }
        if (count <= 0 || logicalOrder.isEmpty()) return emptyList()

        val result = ArrayList<QueueWindowEntry>(count)
        var cycle = activeCycleId
        var orderForCycle = logicalOrder
        var position = fromPos

        while (result.size < count && orderForCycle.isNotEmpty()) {
            if (position == orderForCycle.size) {
                if (!repeatAll) break
                cycle = followingCycleId(cycle)
                orderForCycle = plannedOrder(cycle)
                position = 0
                continue
            }
            result += QueueWindowEntry(orderForCycle[position], cycle)
            position += 1
        }
        return result
    }

    /** Upcoming logical entries, excluding the current item and bounded to [WINDOW_AHEAD]. */
    fun upcoming(
        count: Int = WINDOW_AHEAD,
        repeatAll: Boolean = false,
    ): List<QueueWindowEntry> {
        val boundedCount = count.coerceAtMost(WINDOW_AHEAD)
        if (boundedCount <= 0 || currentIndex == null || logicalOrder.isEmpty()) return emptyList()

        val result = ArrayList<QueueWindowEntry>(boundedCount)
        var cycle = activeCycleId
        var orderForCycle = logicalOrder
        var position = logicalCursor + 1

        while (result.size < boundedCount && orderForCycle.isNotEmpty()) {
            while (position < orderForCycle.size && result.size < boundedCount) {
                val canonical = orderForCycle[position]
                val entry = QueueWindowEntry(canonical, cycle)
                if (entry !in excludedEntries &&
                    (cycle != activeCycleId || !shuffled || canonical !in consumed)
                ) {
                    result += entry
                }
                position += 1
            }

            if (result.size >= boundedCount || !repeatAll) break

            cycle = followingCycleId(cycle)
            orderForCycle = plannedOrder(cycle)
            position = 0
        }
        return result
    }

    /** Alias that makes the current-track exclusion explicit at call sites. */
    fun upcomingContext(
        count: Int = WINDOW_AHEAD,
        repeatAll: Boolean = false,
    ): List<QueueWindowEntry> = upcoming(count, repeatAll)

    /** Number of entries currently available to [upcoming] without changing state. */
    fun upcomingCount(repeatAll: Boolean = false): Int = upcoming(WINDOW_AHEAD, repeatAll).size

    /** Exclude an upcoming occurrence from materialization. */
    fun exclude(entry: QueueWindowEntry): Boolean {
        if (currentIndex == null || entry.canonicalIndex !in 0 until canonicalCount) return false
        if (entry.cycleId < activeCycleId) return false
        if (entry in excludedEntries) return true
        if (entry.cycleId == activeCycleId) {
            if (inversePositions[entry.canonicalIndex] <= logicalCursor) return false
            if (shuffled && entry.canonicalIndex in consumed) return false
        } else if (entry.cycleId !in plannedCycles) {
            return false
        }
        excludedEntries.add(entry)
        return true
    }

    /** Automatic forward traversal. */
    fun advanceAutomatically(repeatAll: Boolean = false): QueueWindowEntry? {
        currentIndex ?: return null
        if (logicalOrder.isEmpty()) return null

        if (shuffled) {
            for (position in (logicalCursor + 1) until logicalOrder.size) {
                val candidate = logicalOrder[position]
                if (candidate !in consumed) {
                    return moveWithinCycle(position)
                }
            }
        } else if (logicalCursor + 1 < logicalOrder.size) {
            return moveWithinCycle(logicalCursor + 1)
        }

        if (!repeatAll) return null
        return transitionToNextCycle()
    }

    /** Short alias for automatic player-driven advancement. */
    fun advance(repeatAll: Boolean = false): QueueWindowEntry? = advanceAutomatically(repeatAll)

    /** Alias used by integrations that name the operation after the player event. */
    fun nextAutomatic(repeatAll: Boolean = false): QueueWindowEntry? = advanceAutomatically(repeatAll)

    /** Explicit Next. */
    fun next(repeatAll: Boolean = false): QueueWindowEntry? {
        if (currentIndex == null || logicalOrder.isEmpty()) return null
        val nextPosition = logicalCursor + 1
        if (nextPosition < logicalOrder.size) return moveWithinCycle(nextPosition)
        if (!repeatAll) return null
        return transitionToNextCycle()
    }

    /** Explicit Previous. */
    fun previous(): QueueWindowEntry? {
        if (currentIndex == null || logicalCursor <= 0) return null
        return moveWithinCycle(logicalCursor - 1)
    }

    /** Explicitly select a canonical track without rebuilding the active permutation. */
    fun jumpTo(canonicalIndex: Int): QueueWindowEntry {
        require(canonicalIndex in 0 until canonicalCount) {
            "canonicalIndex $canonicalIndex is outside 0 until $canonicalCount"
        }
        check(currentIndex != null) { "startAt must be called before jumpTo" }
        val position = inversePositions[canonicalIndex]
        check(position >= 0) { "canonical index $canonicalIndex is absent from logical order" }
        return moveWithinCycle(position)
    }

    /** Alias for integrations that call direct selection a seek. */
    fun seekTo(canonicalIndex: Int): QueueWindowEntry = jumpTo(canonicalIndex)

    /** Rebuild the upcoming logical order while pinning the current item. */
    fun setShuffle(enabled: Boolean, shuffleSeed: Long = seed): QueueWindow {
        if (enabled == shuffled) return this
        shuffled = enabled
        if (enabled) seed = shuffleSeed
        plannedCycles.clear()
        val current = currentIndex ?: run {
            logicalOrder = IntArray(canonicalCount) { it }
            rebuildInverse()
            return this
        }

        logicalOrder = if (enabled) {
            shuffledOrderAnchoredAt(current, activeCycleId)
        } else {
            IntArray(canonicalCount) { it }
        }
        rebuildInverse()
        logicalCursor = inversePositions[current]
        consumed += current
        return this
    }

    /** Toggle shuffle and return this window for fluent state transitions. */
    fun toggleShuffle(enabled: Boolean = !shuffled): QueueWindow = setShuffle(enabled)

    /** Commit a previously planned entry. */
    fun commit(entry: QueueWindowEntry): Boolean {
        if (currentIndex == null || entry.canonicalIndex !in 0 until canonicalCount) return false

        if (entry.cycleId == activeCycleId) {
            val position = inversePositions[entry.canonicalIndex]
            if (position < 0) return false
            moveWithinCycle(position)
            return true
        }

        if (activeCycleId == Long.MAX_VALUE || entry.cycleId != activeCycleId + 1L) return false
        val nextOrder = plannedOrder(entry.cycleId)
        val position = nextOrder.indexOf(entry.canonicalIndex)
        if (position < 0) return false
        selectPlannedCycle(entry.cycleId, nextOrder, position)
        return true
    }

    /** Snapshot state for a later persistence layer without introducing player dependencies. */
    fun snapshot(): QueueWindowSnapshot = QueueWindowSnapshot(
        canonicalSize = canonicalCount,
        order = logicalOrder.toList(),
        cursor = logicalCursor,
        currentCanonicalIndex = currentIndex,
        shuffleEnabled = shuffled,
        shuffleSeed = seed,
        cycleId = activeCycleId,
        consumedThisCycle = consumed.toList(),
        lastCycleFinalCanonicalIndex = lastCycleFinal,
        plannedCycles = plannedCycles.map { (cycle, permutation) ->
            QueueWindowCycleSnapshot(cycle, permutation.toList())
        },
        excludedEntries = excludedEntries.toList(),
    )
}

private const val DEFAULT_SHUFFLE_SEED: Long = 0x4D59535155455545L
