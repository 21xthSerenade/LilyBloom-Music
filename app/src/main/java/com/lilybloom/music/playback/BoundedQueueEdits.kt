package com.lilybloom.music.playback

/** Pending logical edits for a bounded context queue. */
data class BoundedQueueEditState(
    val contextGeneration: Long = 0L,
    val desiredShuffle: Boolean? = null,
    val refreshPending: Boolean = false,
    val topUpPending: Boolean = false,
) {
    val hasPendingEdits: Boolean
        get() = desiredShuffle != null || refreshPending || topUpPending
}

/** The coalesced work a settled queue may apply once. */
data class BoundedQueueEdit(
    val contextGeneration: Long,
    val desiredShuffle: Boolean?,
    val refresh: Boolean,
    val topUp: Boolean,
)

/** Result of an explicit settlement attempt. */
data class BoundedQueueSettlement(
    val state: BoundedQueueEditState,
    val edit: BoundedQueueEdit?,
) {
    val drained: Boolean
        get() = edit != null
}

/** Pure coalescing and settlement policy for bounded queue edits. */
object BoundedQueueEdits {

    fun requestShuffle(
        state: BoundedQueueEditState,
        desiredShuffle: Boolean,
        contextGeneration: Long = state.contextGeneration,
    ): BoundedQueueEditState = state.accepts(contextGeneration).let { accepted ->
        if (!accepted) state else state.copy(desiredShuffle = desiredShuffle)
    }

    fun requestRefresh(
        state: BoundedQueueEditState,
        contextGeneration: Long = state.contextGeneration,
    ): BoundedQueueEditState = state.accepts(contextGeneration).let { accepted ->
        if (!accepted) state else state.copy(refreshPending = true)
    }

    fun requestTopUp(
        state: BoundedQueueEditState,
        contextGeneration: Long = state.contextGeneration,
    ): BoundedQueueEditState = state.accepts(contextGeneration).let { accepted ->
        if (!accepted) state else state.copy(topUpPending = true)
    }

    /** Invalidate all work belonging to the old context and advance its token. */
    fun invalidateContext(state: BoundedQueueEditState): BoundedQueueEditState {
        check(state.contextGeneration < Long.MAX_VALUE) { "context generation exhausted" }
        return BoundedQueueEditState(contextGeneration = state.contextGeneration + 1L)
    }

    /** An unsafe transition leaves every pending request intact. */
    fun defer(state: BoundedQueueEditState): BoundedQueueSettlement =
        BoundedQueueSettlement(state = state, edit = null)

    /** Drain pending work at an explicit safe settlement. */
    fun settle(
        state: BoundedQueueEditState,
        settledGeneration: Long,
    ): BoundedQueueSettlement {
        if (settledGeneration != state.contextGeneration || !state.hasPendingEdits) {
            return BoundedQueueSettlement(state = state, edit = null)
        }

        return BoundedQueueSettlement(
            state = state.copy(
                desiredShuffle = null,
                refreshPending = false,
                topUpPending = false,
            ),
            edit = BoundedQueueEdit(
                contextGeneration = state.contextGeneration,
                desiredShuffle = state.desiredShuffle,
                refresh = state.refreshPending,
                topUp = state.topUpPending,
            ),
        )
    }

    private fun BoundedQueueEditState.accepts(contextGeneration: Long): Boolean =
        contextGeneration == this.contextGeneration
}
