package com.lilybloom.music.playback

import kotlin.random.Random

internal fun QueueWindow.moveWithinCycle(position: Int): QueueWindowEntry {
    check(position in logicalOrder.indices) { "logical position $position is outside the active order" }
    val previousBoundaryFinal = boundaryFinal()
    if (shuffled && position > logicalCursor) {
        for (skipped in (logicalCursor + 1)..position) consumed += logicalOrder[skipped]
    }
    logicalCursor = position
    currentIndex = logicalOrder[position]
    consumed += logicalOrder[position]
    if (boundaryFinal() != previousBoundaryFinal) plannedCycles.clear()
    return QueueWindowEntry(logicalOrder[position], activeCycleId)
}

internal fun QueueWindow.transitionToNextCycle(): QueueWindowEntry {
    val nextCycle = followingCycleId(activeCycleId)
    val nextOrder = plannedOrder(nextCycle)
    selectPlannedCycle(nextCycle, nextOrder, 0)
    return current!!
}

internal fun QueueWindow.selectPlannedCycle(cycle: Long, permutation: IntArray, position: Int) {
    lastCycleFinal = currentIndex
    activeCycleId = cycle
    excludedEntries.removeAll { it.cycleId < cycle }
    logicalOrder = permutation
    plannedCycles.remove(cycle)
    rebuildInverse()
    logicalCursor = position
    currentIndex = logicalOrder[position]
    consumed.clear()
    for (consumedPosition in 0..position) consumed += logicalOrder[consumedPosition]
}

internal fun QueueWindow.plannedOrder(cycle: Long): IntArray {
    plannedCycles[cycle]?.let { return it }
    val previousCycle = cycle - 1L
    val previousFinal = if (previousCycle == activeCycleId) {
        boundaryFinal()
    } else {
        plannedOrder(previousCycle).lastOrNull()
    }
    return orderForCycle(cycle, previousFinal).also { plannedCycles[cycle] = it }
}

internal fun QueueWindow.boundaryFinal(): Int? {
    for (position in logicalOrder.lastIndex downTo (logicalCursor + 1)) {
        val canonical = logicalOrder[position]
        if (!shuffled || canonical !in consumed) return canonical
    }
    return currentIndex
}

internal fun QueueWindow.followingCycleId(cycle: Long): Long {
    check(cycle < Long.MAX_VALUE) { "cycleId exhausted" }
    return cycle + 1L
}

internal fun QueueWindow.freshOrder(firstNew: Int, cycle: Long): IntArray {
    val fresh = (firstNew until canonicalCount).toList()
    return if (shuffled && currentIndex != null) {
        fresh.shuffled(Random(seedForExtension(cycle, firstNew))).toIntArray()
    } else {
        fresh.toIntArray()
    }
}

internal fun QueueWindow.shuffledOrderAnchoredAt(anchor: Int, cycle: Long): IntArray {
    val rest = (0 until canonicalCount).filter { it != anchor }
        .shuffled(Random(seedForCycle(cycle)))
    return (listOf(anchor) + rest).toIntArray()
}

internal fun QueueWindow.orderForCycle(cycle: Long, previousFinal: Int?): IntArray {
    if (!shuffled) return IntArray(canonicalCount) { it }

    val result = (0 until canonicalCount).toMutableList()
    result.shuffle(Random(seedForCycle(cycle)))
    if (canonicalCount >= 2 && previousFinal != null && result.firstOrNull() == previousFinal) {
        val swapWith = result.indexOfFirst { it != previousFinal }
        if (swapWith >= 0) {
            val first = result[0]
            result[0] = result[swapWith]
            result[swapWith] = first
        }
    }
    return result.toIntArray()
}

internal fun QueueWindow.seedForCycle(cycle: Long): Long =
    seed xor (cycle * -7046029254386353131L)

internal fun QueueWindow.seedForExtension(cycle: Long, firstNew: Int): Long =
    seed xor (cycle * -3335678366873096957L) xor canonicalCount.toLong() xor
        (firstNew.toLong() shl 32)

internal fun QueueWindow.rebuildInverse() {
    inversePositions = IntArray(canonicalCount) { -1 }
    validatePermutation(logicalOrder)
    logicalOrder.forEachIndexed { position, canonical -> inversePositions[canonical] = position }
}

internal fun QueueWindow.validatePermutation(permutation: IntArray) {
    require(permutation.size == canonicalCount) {
        "logical order size ${permutation.size} does not match canonical size $canonicalCount"
    }
    val seen = BooleanArray(canonicalCount)
    permutation.forEach { canonical ->
        require(canonical in 0 until canonicalCount) { "invalid canonical index $canonical" }
        require(!seen[canonical]) { "logical order contains duplicate canonical index $canonical" }
        seen[canonical] = true
    }
}
