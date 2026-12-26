package com.lilybloom.music.ui.player

import kotlin.math.abs

/** Pure lifecycle decisions for the video engine; unit-tested without Android. */
internal object VideoLifecyclePolicy {
    const val PLAY_BUDGET_MS = 15_000L
    const val RESOLVE_TIMEOUT_MS = 7_000L
    const val FIRST_FRAME_TIMEOUT_MS = 5_000L
    const val CAP_UPGRADE_DEBOUNCE_MS = 250L
    const val CAP_DOWNGRADE_HYSTERESIS_MS = 1_500L
    const val CAP_FALLBACK_SUPPRESS_MS = 60_000L
    const val ENDED_REVIVE_COOLDOWN_MS = 1_000L
    const val MAX_ENDED_REVIVES = 2
    const val MAX_CACHED_STREAMS = 24
    const val MAX_REMEMBERED_VIDEOS = 64

    enum class Phase { Idle, Resolving, Prepared, Shown, Deferred }

    enum class EndedRevive { Revive, NoSurface, PastEnd, CoolingDown, Exhausted }

    /** The no-surface invariant, checked again at every async completion. */
    fun canPrepare(
        generation: Int,
        currentGeneration: Int,
        surfaceCount: Int,
        playerAlive: Boolean,
        controllerValid: Boolean,
        wantedId: String?,
        videoId: String,
    ): Boolean = generation == currentGeneration && surfaceCount > 0 &&
        playerAlive && controllerValid && wantedId == videoId

    /** First-frame timing starts only once a prepared source has a surface. */
    fun firstFrameWatchdogArmed(phase: Phase, surfaceCount: Int): Boolean =
        phase == Phase.Prepared && surfaceCount > 0

    fun resolveWatchdogArmed(phase: Phase): Boolean = phase == Phase.Resolving

    /** One deadline covers every retry for a play. */
    fun remainingBudgetMs(deadlineMs: Long, nowMs: Long): Long =
        (deadlineMs - nowMs).coerceAtLeast(0L)

    fun attemptTimeoutMs(deadlineMs: Long, nowMs: Long, limitMs: Long): Long =
        minOf(limitMs, remainingBudgetMs(deadlineMs, nowMs))

    /** A resolved picture must obey the requested HD cap. */
    fun streamFitsCap(height: Int, cap: Int): Boolean = height in 1..cap

    /** Recovery keeps HD first, then steps down once. */
    fun recoveryCap(currentCap: Int, recoveryAttempt: Int): Int? = when {
        currentCap <= 0 -> null
        recoveryAttempt == 0 -> currentCap
        recoveryAttempt == 1 && currentCap > 480 -> 480
        else -> null
    }

    /** Quality labels describe shown frames, not failed attempts. */
    fun shownQualityHeight(frameShown: Boolean, pendingHeight: Int?): Int? =
        pendingHeight?.takeIf { frameShown }

    /** Bounded ended revival; unknown duration is allowed but never loops. */
    fun endedRevive(
        audioPositionMs: Long,
        videoDurationMs: Long,
        surfaceCount: Int,
        attempts: Int,
        lastReviveAtMs: Long,
        nowMs: Long,
    ): EndedRevive = when {
        surfaceCount <= 0 -> EndedRevive.NoSurface
        videoDurationMs > 0L && audioPositionMs >= videoDurationMs - 250L -> EndedRevive.PastEnd
        attempts >= MAX_ENDED_REVIVES -> EndedRevive.Exhausted
        lastReviveAtMs > 0L && nowMs - lastReviveAtMs <= ENDED_REVIVE_COOLDOWN_MS ->
            EndedRevive.CoolingDown
        else -> EndedRevive.Revive
    }

    fun endedReviveTargetMs(audioPositionMs: Long, videoDurationMs: Long): Long {
        val floor = audioPositionMs.coerceAtLeast(0L)
        return if (videoDurationMs > 250L) minOf(floor, videoDurationMs - 250L) else floor
    }

    /** Delay before a cap change applies; null means no change is owed. */
    fun capChangeDelayMs(
        currentCap: Int,
        desiredCap: Int,
        suppressedUntilMs: Long,
        nowMs: Long,
        phase: Phase = Phase.Shown,
    ): Long? =
        when {
            phase != Phase.Shown -> null
            currentCap <= 0 || desiredCap == currentCap -> null
            nowMs < suppressedUntilMs -> null
            desiredCap > currentCap -> CAP_UPGRADE_DEBOUNCE_MS
            else -> CAP_DOWNGRADE_HYSTERESIS_MS
        }

    /** Any real picture shape plays, square and narrow included. */
    fun acceptsAspect(aspect: Float): Boolean = aspect.isFinite() && aspect > 0f

    /** Error belongs to the source still set on the player. */
    fun errorIsCurrent(loadedUrl: String?, playerUrl: String?): Boolean =
        loadedUrl != null && playerUrl != null && loadedUrl == playerUrl

    /** Surface or codec runtime failure worth one fresh player. */
    fun runtimeRecovery(errorCode: Int, causeNames: List<String>, alreadyRecovered: Boolean): Boolean =
        errorCode == 1004 && !alreadyRecovered && causeNames.any {
            it.contains("IllegalArgument") || it.contains("CodecException") ||
                it.contains("IllegalState")
        }

    /** A shown stream stays up while its replacement resolves. */
    fun keepCurrentWhileResolving(sameVideo: Boolean, frameShown: Boolean, sourceCurrent: Boolean): Boolean =
        sameVideo && frameShown && sourceCurrent

    /** Explicit buffered-byte ceiling by height, beside the duration window. */
    fun targetBufferBytes(capHeight: Int): Int = when {
        capHeight <= 144 -> 2 * 1024 * 1024
        capHeight <= 480 -> 8 * 1024 * 1024
        capHeight <= 720 -> 16 * 1024 * 1024
        else -> 24 * 1024 * 1024
    }

    /** Video share of the shared cache pool: a quarter, at most 128 MiB. */
    fun videoCacheQuotaBytes(poolBytes: Long): Long =
        minOf(128L * 1024 * 1024, (poolBytes / 4).coerceAtLeast(0L))

    /** Keys to evict, oldest first, until [entries] fit [quotaBytes]. */
    fun cacheEvictions(entries: List<Triple<String, Long, Long>>, quotaBytes: Long): List<String> {
        var total = entries.sumOf { it.second }
        if (total <= quotaBytes) return emptyList()
        val evict = ArrayList<String>()
        for (entry in entries.sortedBy { it.third }) {
            if (total <= quotaBytes) break
            evict += entry.first
            total -= entry.second
        }
        return evict
    }
}

/** Seek kinds kept apart so sync never fights the user or a cache restore. */
internal class VideoSeekGate {
    private var lastUserSeekAt = 0L
    private var lastCacheRestoreAt = 0L
    private var lastSyncSeekAt = 0L
    private var syncSeekStartedAt = 0L

    fun onUserSeek(nowMs: Long) {
        lastUserSeekAt = nowMs
        syncSeekStartedAt = 0L
    }

    fun onCacheRestore(nowMs: Long) {
        lastCacheRestoreAt = nowMs
        syncSeekStartedAt = 0L
    }

    fun onSyncSeek(nowMs: Long) {
        lastSyncSeekAt = nowMs
        syncSeekStartedAt = nowMs
    }

    fun reset() {
        lastUserSeekAt = 0L
        lastCacheRestoreAt = 0L
        lastSyncSeekAt = 0L
        syncSeekStartedAt = 0L
    }

    fun canSyncSeek(nowMs: Long, playing: Boolean, driftMs: Long): Boolean {
        val drift = abs(driftMs)
        // A fresh user seek or restore owns the position unless drift is gross.
        if (lastUserSeekAt > 0L && nowMs - lastUserSeekAt <= USER_SEEK_GUARD_MS &&
            drift <= GROSS_DRIFT_MS
        ) return false
        if (lastCacheRestoreAt > 0L && nowMs - lastCacheRestoreAt <= CACHE_RESTORE_GUARD_MS &&
            drift <= GROSS_DRIFT_MS
        ) return false
        val cooldown = if (playing) PLAYING_SYNC_COOLDOWN_MS else PAUSED_SYNC_COOLDOWN_MS
        return lastSyncSeekAt == 0L || nowMs - lastSyncSeekAt > cooldown
    }

    /** Landing sample for seekLead; only sync seeks produce a valid one. */
    fun syncSeekSampleMs(nowMs: Long): Long? {
        if (syncSeekStartedAt <= 0L) return null
        val took = nowMs - syncSeekStartedAt
        syncSeekStartedAt = 0L
        return took.takeIf { it in 0..MAX_SAMPLE_MS }
    }

    companion object {
        const val USER_SEEK_GUARD_MS = 700L
        const val CACHE_RESTORE_GUARD_MS = 700L
        const val PLAYING_SYNC_COOLDOWN_MS = 4_000L
        const val PAUSED_SYNC_COOLDOWN_MS = 700L
        const val GROSS_DRIFT_MS = 4_000L
        const val MAX_SAMPLE_MS = 4_000L
    }
}

