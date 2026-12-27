package com.lilybloom.music.ui.player

/** Which path may unload the one video player and install its source. */
internal enum class VideoSourceOwnerKind {
    PREPARATION,
    FOREGROUND_LOAD,
}

/** Identity of one source-install session: preparation session, video, cap. */
internal data class VideoSourceClaimKey(
    val sessionGeneration: Int?,
    val sourceVideoId: String?,
    val videoId: String,
    val cap: Int,
)

/**
 * One ownership token. [foreground] is deliberately mutable and read at
 * completion time: a Video tap promotes the active preparation token
 * instead of leaving the value captured when its coroutine was created.
 */
internal class VideoSourceClaim internal constructor(
    val id: Long,
    val kind: VideoSourceOwnerKind,
    val key: VideoSourceClaimKey,
    foreground: Boolean,
) {
    var foreground: Boolean = foreground
        internal set

    var installedGeneration: Int? = null
        internal set

    val installed: Boolean get() = installedGeneration != null
}

internal enum class VideoSourceInstallDecision {
    INSTALL_FOREGROUND,
    INSTALL_BACKGROUND,

    /** The same video/cap is already installed; warming is the only work left. */
    WARM_INSTALLED,

    /** Another owner holds the player; do not unload, cancel, or install. */
    YIELD,
}

/**
 * Single owner for MediaSource installation and load generation.
 *
 * Fetch ownership stays with SingleFlight: preparation and a foreground
 * load may await the same stream. Installation ownership is separate.
 * A foreground load claim supersedes preparation, so whichever
 * continuation runs first after the fetch, preparation yields without
 * unloading (which would cancel the foreground job and bump its
 * generation) and the foreground owner installs exactly once. If a tap
 * promotes preparation before any foreground load claims the player,
 * preparation itself installs as foreground. A superseded preparation
 * token is kept pending only until it completes or is invalidated, so
 * an Audio reversal that releases the foreground owner before the
 * preparation fetch lands can still leave a prepared picture; a token
 * that already yielded is spent and never resurrects.
 */
internal class VideoSourceOwnership {
    private var nextClaimId = 0L
    private var current: VideoSourceClaim? = null
    private var pendingPreparation: VideoSourceClaim? = null

    fun currentClaim(): VideoSourceClaim? = current

    fun isCurrent(claim: VideoSourceClaim): Boolean = claim === current

    private fun newClaim(
        kind: VideoSourceOwnerKind,
        key: VideoSourceClaimKey,
        foreground: Boolean,
    ): VideoSourceClaim = VideoSourceClaim(++nextClaimId, kind, key, foreground)

    /**
     * Claims preparation ownership, joins the identical active claim,
     * or parks behind a foreground/other owner as pending. An already
     * installed claim for the same video/cap is returned for warming.
     */
    fun beginPreparation(
        key: VideoSourceClaimKey,
        foreground: Boolean,
    ): VideoSourceClaim {
        current?.let { existing ->
            if (existing.kind == VideoSourceOwnerKind.PREPARATION &&
                existing.key == key
            ) {
                if (foreground) existing.foreground = true
                return existing
            }
            if (existing.installed && existing.key.videoId == key.videoId &&
                existing.key.cap == key.cap
            ) {
                if (foreground) existing.foreground = true
                return existing
            }
            val claim = newClaim(VideoSourceOwnerKind.PREPARATION, key, foreground)
            pendingPreparation = claim
            return claim
        }
        val claim = newClaim(VideoSourceOwnerKind.PREPARATION, key, foreground)
        current = claim
        pendingPreparation = null
        return claim
    }

    /**
     * Tap promotion, readable by the running preparation coroutine at
     * completion. A promotion for a different cap than the running
     * preparation invalidates that preparation instead: the foreground
     * load for the desired fixed/manual cap owns installation, and the
     * stale-cap preparation must not install first.
     */
    fun promotePreparation(
        sessionGeneration: Int,
        sourceOrVideoId: String,
        desiredCap: Int? = null,
    ): Boolean {
        val claim = listOf(current, pendingPreparation).firstOrNull {
            it?.kind == VideoSourceOwnerKind.PREPARATION &&
                it.key.sessionGeneration == sessionGeneration &&
                (it.key.videoId == sourceOrVideoId ||
                    it.key.sourceVideoId == sourceOrVideoId)
        } ?: return false
        if (desiredCap != null && claim.key.cap != desiredCap) {
            invalidate(claim)
            return false
        }
        claim.foreground = true
        return true
    }

    /** Foreground intent for a preparation token, raised or lowered. */
    fun setPreparationForeground(
        claim: VideoSourceClaim,
        foreground: Boolean,
        desiredCap: Int? = null,
    ): Boolean {
        if (claim.kind != VideoSourceOwnerKind.PREPARATION) return false
        if (claim !== current && claim !== pendingPreparation) return false
        if (foreground && desiredCap != null && claim.key.cap != desiredCap) {
            invalidate(claim)
            return false
        }
        claim.foreground = foreground
        return true
    }

    /**
     * A foreground load takes installation ownership before it unloads.
     * The displaced preparation token becomes pending; it can only
     * reclaim if the foreground owner is released before it completes.
     */
    fun beginForegroundLoad(key: VideoSourceClaimKey): VideoSourceClaim {
        current?.takeIf { it.kind == VideoSourceOwnerKind.PREPARATION }
            ?.let { pendingPreparation = it }
        val claim = newClaim(VideoSourceOwnerKind.FOREGROUND_LOAD, key, foreground = true)
        current = claim
        return claim
    }

    /**
     * What a preparation continuation may do now. Yield and warm spend
     * a pending token. Install decisions are idempotent until the
     * owner marks the source installed, so a claim taken while the
     * preparation waits (for example on Audio buffering) is honoured
     * by re-asking before unload.
     */
    fun preparationDecision(
        claim: VideoSourceClaim,
        surfacePresent: Boolean,
    ): VideoSourceInstallDecision {
        if (claim === pendingPreparation && current == null) {
            current = claim
            pendingPreparation = null
        }
        if (claim !== current) {
            if (claim === pendingPreparation) pendingPreparation = null
            val owner = current
            return if (owner != null && owner.installed &&
                owner.key.videoId == claim.key.videoId &&
                owner.key.cap == claim.key.cap
            ) {
                VideoSourceInstallDecision.WARM_INSTALLED
            } else {
                VideoSourceInstallDecision.YIELD
            }
        }
        if (claim.installed) return VideoSourceInstallDecision.WARM_INSTALLED
        return if (claim.foreground && surfacePresent) {
            VideoSourceInstallDecision.INSTALL_FOREGROUND
        } else {
            VideoSourceInstallDecision.INSTALL_BACKGROUND
        }
    }

    /** Only the current foreground claim for the current generation installs. */
    fun foregroundMayInstall(
        claim: VideoSourceClaim,
        generation: Int,
        currentGeneration: Int,
    ): Boolean = claim === current &&
        claim.kind == VideoSourceOwnerKind.FOREGROUND_LOAD &&
        generation == currentGeneration &&
        !claim.installed

    fun markInstalled(claim: VideoSourceClaim, generation: Int): Boolean {
        if (claim !== current) return false
        claim.installedGeneration = generation
        return true
    }

    /**
     * Tap/surface activation of an already installed prepared source:
     * the installed claim becomes foreground so no background path can
     * unload it. Creates the claim if installation predates ownership.
     */
    fun promoteInstalled(
        videoId: String,
        cap: Int,
        generation: Int,
        sessionGeneration: Int? = null,
        sourceVideoId: String? = null,
    ): VideoSourceClaim? {
        current?.let { existing ->
            if (!existing.installed || existing.key.videoId != videoId) return null
            existing.foreground = true
            return existing
        }
        val claim = newClaim(
            VideoSourceOwnerKind.PREPARATION,
            VideoSourceClaimKey(sessionGeneration, sourceVideoId, videoId, cap),
            foreground = true,
        )
        claim.installedGeneration = generation
        current = claim
        return claim
    }

    /** Audio reversal / surface release: installed picture stays, priority drops. */
    fun demoteCurrent() {
        current?.foreground = false
        pendingPreparation?.foreground = false
    }

    /** Drops [claim]; a pending preparation reclaims a released player. */
    fun release(claim: VideoSourceClaim) {
        when {
            claim === current -> {
                current = pendingPreparation
                pendingPreparation = null
            }
            claim === pendingPreparation -> pendingPreparation = null
        }
    }

    fun invalidate(claim: VideoSourceClaim) = release(claim)

    /** Terminal verdicts must not be resurrected by a pending preparation. */
    fun invalidatePending(videoId: String) {
        if (pendingPreparation?.key?.videoId == videoId) {
            pendingPreparation = null
        }
    }

    /** Drops preparation tokens for a superseded session, never a foreground owner. */
    fun invalidatePreparationSession(sessionGeneration: Int) {
        if (pendingPreparation?.key?.sessionGeneration == sessionGeneration) {
            pendingPreparation = null
        }
        val owner = current
        if (owner != null && owner.kind == VideoSourceOwnerKind.PREPARATION &&
            owner.key.sessionGeneration == sessionGeneration &&
            !(owner.installed && owner.foreground)
        ) {
            current = pendingPreparation
            pendingPreparation = null
        }
    }

    /**
     * External unload clears the current owner, except the owner
     * performing its own unload/install. A pending preparation then
     * reclaims unless [clearPending] marks a terminal verdict.
     */
    fun clearCurrent(
        preserve: VideoSourceClaim? = null,
        clearPending: Boolean = false,
    ) {
        if (clearPending) pendingPreparation = null
        if (current === preserve) return
        current = pendingPreparation?.takeIf { it !== preserve }
        pendingPreparation = null
    }
}
