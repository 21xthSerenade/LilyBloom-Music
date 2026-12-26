package com.lilybloom.music.playback

import kotlinx.coroutines.Job

/**
 * Owns the one in-flight Audio/Video resolve request. The instance is
 * remembered by the composition, so recomposition keeps the same owner
 * and its job; only a real dispose, a newer request, a reversal, or a
 * track change cancels it. A generation token plus the source identity
 * (videoId + isVideo + queueEntryId) decides whether a finished resolve
 * may still apply its result or clear busy state.
 */
class VersionResolveOwner {

    /** Identity of the request that currently owns the resolve slot. */
    data class Request(
        val sourceVideoId: String,
        val sourceIsVideo: Boolean,
        val queueEntryId: String?,
        val toVideo: Boolean,
    )

    private var activeJob: Job? = null
    private var generation: Long = 0L
    private var activeRequest: Request? = null

    /**
     * Starts a request, cancelling the previous job, and returns the
     * token the new resolve must present before applying anything.
     */
    @Synchronized
    fun begin(
        sourceVideoId: String,
        sourceIsVideo: Boolean,
        queueEntryId: String?,
        toVideo: Boolean,
    ): Long {
        activeJob?.cancel()
        activeJob = null
        generation += 1
        activeRequest = Request(sourceVideoId, sourceIsVideo, queueEntryId, toVideo)
        return generation
    }

    /** Registers [job] under [token]; a stale token's job is cancelled. */
    @Synchronized
    fun attach(token: Long, job: Job) {
        if (token == generation && activeRequest != null) {
            activeJob = job
        } else {
            job.cancel()
        }
    }

    /** Cancels the current request, whatever entry it belongs to. */
    @Synchronized
    fun cancelCurrent() {
        generation += 1
        activeJob?.cancel()
        activeJob = null
        activeRequest = null
    }

    /**
     * Cancels only when the active request is exactly the named source
     * identity, returning the cancelled request. A request owned by
     * another queue entry is left untouched and null is returned, so
     * track-change cleanup never kills the new entry's resolve.
     */
    @Synchronized
    fun cancelIfOwnedBy(
        sourceVideoId: String,
        sourceIsVideo: Boolean,
        queueEntryId: String?,
    ): Request? {
        val request = activeRequest ?: return null
        if (request.sourceVideoId != sourceVideoId ||
            request.sourceIsVideo != sourceIsVideo ||
            request.queueEntryId != queueEntryId
        ) {
            return null
        }
        generation += 1
        activeJob?.cancel()
        activeJob = null
        activeRequest = null
        return request
    }

    /**
     * Cancels only when the active request belongs to [queueEntryId],
     * returning the cancelled request; other entries keep their job.
     */
    @Synchronized
    fun cancelIfOwnedByEntry(queueEntryId: String?): Request? {
        val request = activeRequest ?: return null
        if (queueEntryId == null || request.queueEntryId != queueEntryId) return null
        return cancelIfOwnedBy(
            request.sourceVideoId, request.sourceIsVideo, request.queueEntryId,
        )
    }

    /** True while [token] still owns the slot for the named source. */
    @Synchronized
    fun isCurrent(
        token: Long,
        sourceVideoId: String,
        sourceIsVideo: Boolean,
        queueEntryId: String?,
    ): Boolean {
        val request = activeRequest ?: return false
        return token == generation &&
            request.sourceVideoId == sourceVideoId &&
            request.sourceIsVideo == sourceIsVideo &&
            request.queueEntryId == queueEntryId
    }

    /** Releases the job slot when the owning resolve finishes. */
    @Synchronized
    fun finish(token: Long) {
        if (token == generation) activeJob = null
    }

    /** The request identity currently owning the slot, if any. */
    @Synchronized
    fun activeRequest(): Request? = activeRequest

    /** True while the owning resolve coroutine is still registered. */
    @Synchronized
    fun hasActiveJob(): Boolean = activeJob?.isActive == true

    /** Composition left for good: cancel and invalidate the request. */
    fun dispose() = cancelCurrent()
}
