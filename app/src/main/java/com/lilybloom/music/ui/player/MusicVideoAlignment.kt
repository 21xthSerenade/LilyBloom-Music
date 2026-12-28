package com.lilybloom.music.ui.player

import com.lilybloom.music.data.model.VersionTimeMap
import com.lilybloom.music.playback.ALIGNMENT_CORRECTION_MIN_MS
import com.lilybloom.music.playback.alignmentHoldMs
import com.lilybloom.music.playback.isPlausibleAlignmentDeltaMs
import kotlin.math.abs

/**
 * Explicit alignment ownership for one Audio/Video pair. The Audio
 * clock is always master; this only decides how its position maps
 * into the candidate cut. Lyrics are never refetched for alignment.
 */
internal enum class VideoAlignmentState {
    MAP_READY,
    CACHED_OFFSET_READY,
    MEASURING,
    FALLBACK,
    FAILED,
    NOT_REQUIRED,
}

/** One preparation session's pair; a song change is a different key. */
internal data class VideoAlignmentKey(
    val preparationGeneration: Int,
    val sourceVideoId: String,
    val candidateVideoId: String,
    val queueEntryId: String?,
)

internal data class VideoAlignmentSnapshot(
    val key: VideoAlignmentKey,
    val state: VideoAlignmentState,
    val offsetMs: Long? = null,
    val map: VersionTimeMap? = null,
    val measurementInFlight: Boolean = false,
    val lockedLoadGeneration: Int? = null,
    val correctionApplied: Boolean = false,
    val tapped: Boolean = false,
    val detail: String = "",
) {
    val isReady: Boolean
        get() = state == VideoAlignmentState.MAP_READY ||
            state == VideoAlignmentState.CACHED_OFFSET_READY ||
            state == VideoAlignmentState.NOT_REQUIRED

    val isLocked: Boolean get() = lockedLoadGeneration != null

    /**
     * Musical position in the candidate cut. Measuring, fallback, and
     * failed all map raw: the locked fallback a tap starts with, until
     * the one controlled correction replaces it.
     */
    fun musicalPositionMs(masterPositionMs: Long): Long = when (state) {
        VideoAlignmentState.MAP_READY -> map?.mapMusical(masterPositionMs)
            ?: masterPositionMs
        VideoAlignmentState.CACHED_OFFSET_READY,
        VideoAlignmentState.NOT_REQUIRED,
        -> masterPositionMs + (offsetMs ?: 0L)
        VideoAlignmentState.MEASURING,
        VideoAlignmentState.FALLBACK,
        VideoAlignmentState.FAILED,
        -> masterPositionMs
    }

    fun holdMs(masterPositionMs: Long): Long = when (state) {
        VideoAlignmentState.MAP_READY -> map?.holdMsAt(masterPositionMs) ?: 0L
        VideoAlignmentState.CACHED_OFFSET_READY ->
            alignmentHoldMs(masterPositionMs, offsetMs ?: 0L)
        else -> 0L
    }

    /** Frame to hold while the target content has not begun. */
    fun holdPositionMs(masterPositionMs: Long): Long {
        val musical = musicalPositionMs(masterPositionMs)
        if (musical >= 0L) return musical
        return if (state == VideoAlignmentState.MAP_READY) {
            map?.holdPositionMsAt(masterPositionMs) ?: 0L
        } else {
            0L
        }
    }
}

internal enum class VideoAlignmentCorrectionKind {
    /** Stale pair, map already owns mapping, or correction already spent. */
    NONE,

    /** Result landed before activation; the initial seek uses it. */
    MAPPING_UPDATED,

    /** Locked fallback replaced by one controlled seek. */
    SEEK_ONCE,

    /** Locked fallback replaced; sync speed nudge is correction enough. */
    NUDGE_ONCE,
}

internal data class VideoAlignmentCorrection(
    val kind: VideoAlignmentCorrectionKind,
    val snapshot: VideoAlignmentSnapshot?,
    val deltaMs: Long = 0L,
)

internal data class VideoAlignmentBegin(
    val snapshot: VideoAlignmentSnapshot,
    val shouldMeasure: Boolean,
    val correction: VideoAlignmentCorrection,
    val isNewSession: Boolean,
)

/**
 * Deterministic tap strategy: a tap never waits on measurement. It
 * locks the best mapping known at activation (map, cached offset, or
 * raw fallback) for that load generation, and a measurement landing
 * afterwards may replace a locked fallback exactly once, as one
 * controlled seek or nudge. Initial seek, first frame, and the sync
 * loop all read the same locked snapshot.
 */
internal class VideoAlignmentOwnership {
    var snapshot: VideoAlignmentSnapshot? = null
        private set

    fun begin(
        key: VideoAlignmentKey,
        officialMap: VersionTimeMap?,
        cachedOffsetMs: Long?,
        measurementAllowed: Boolean,
        smartAlignmentEnabled: Boolean,
        masterPositionMs: Long? = null,
    ): VideoAlignmentBegin {
        val existing = snapshot?.takeIf { it.key == key }
        if (existing != null) {
            // A map or cached offset appearing after a fallback lock
            // is a result like any other: one controlled correction,
            // never a silent mapping change under the sync loop.
            if (officialMap != null && existing.state != VideoAlignmentState.MAP_READY) {
                val correction = applyMap(existing, officialMap, masterPositionMs)
                return VideoAlignmentBegin(
                    snapshot = snapshot!!,
                    shouldMeasure = false,
                    correction = correction,
                    isNewSession = false,
                )
            }
            if (cachedOffsetMs != null && !existing.isReady) {
                val correction = applyOffset(existing, cachedOffsetMs)
                return VideoAlignmentBegin(
                    snapshot = snapshot!!,
                    shouldMeasure = false,
                    correction = correction,
                    isNewSession = false,
                )
            }
            if (existing.isReady ||
                existing.state == VideoAlignmentState.MEASURING ||
                existing.state == VideoAlignmentState.FAILED
            ) {
                return VideoAlignmentBegin(
                    existing,
                    shouldMeasure = false,
                    correction = VideoAlignmentCorrection(
                        VideoAlignmentCorrectionKind.NONE,
                        existing,
                    ),
                    isNewSession = false,
                )
            }
            // Deferred or smart-off fallback may start measuring when
            // policy now allows it (a tap, or smart alignment on).
            if (measurementAllowed && smartAlignmentEnabled &&
                !existing.measurementInFlight
            ) {
                val measuring = existing.copy(
                    state = if (existing.isLocked) {
                        VideoAlignmentState.FALLBACK
                    } else {
                        VideoAlignmentState.MEASURING
                    },
                    measurementInFlight = true,
                    detail = "measuring",
                )
                snapshot = measuring
                return VideoAlignmentBegin(
                    measuring,
                    shouldMeasure = true,
                    correction = VideoAlignmentCorrection(
                        VideoAlignmentCorrectionKind.NONE,
                        measuring,
                    ),
                    isNewSession = false,
                )
            }
            return VideoAlignmentBegin(
                existing,
                shouldMeasure = false,
                correction = VideoAlignmentCorrection(
                    VideoAlignmentCorrectionKind.NONE,
                    existing,
                ),
                isNewSession = false,
            )
        }
        val created = when {
            key.sourceVideoId == key.candidateVideoId -> VideoAlignmentSnapshot(
                key = key,
                state = VideoAlignmentState.NOT_REQUIRED,
                offsetMs = 0L,
                detail = "same cut",
            )
            officialMap != null -> VideoAlignmentSnapshot(
                key = key,
                state = VideoAlignmentState.MAP_READY,
                map = officialMap,
                detail = "official map",
            )
            cachedOffsetMs != null -> VideoAlignmentSnapshot(
                key = key,
                state = VideoAlignmentState.CACHED_OFFSET_READY,
                offsetMs = cachedOffsetMs,
                detail = "cached offset",
            )
            !smartAlignmentEnabled -> VideoAlignmentSnapshot(
                key = key,
                state = VideoAlignmentState.FALLBACK,
                detail = "smart alignment off",
            )
            measurementAllowed -> VideoAlignmentSnapshot(
                key = key,
                state = VideoAlignmentState.MEASURING,
                measurementInFlight = true,
                detail = "measuring",
            )
            else -> VideoAlignmentSnapshot(
                key = key,
                state = VideoAlignmentState.FALLBACK,
                detail = "measurement deferred until tap",
            )
        }
        snapshot = created
        return VideoAlignmentBegin(
            snapshot = created,
            shouldMeasure = created.state == VideoAlignmentState.MEASURING,
            correction = VideoAlignmentCorrection(
                VideoAlignmentCorrectionKind.NONE,
                created,
            ),
            isNewSession = true,
        )
    }

    /** One promoted retry after failure, on an explicit tap. */
    fun beginRetry(key: VideoAlignmentKey): Boolean {
        val existing = snapshot?.takeIf { it.key == key } ?: return false
        if (existing.state != VideoAlignmentState.FAILED ||
            existing.correctionApplied
        ) {
            return false
        }
        snapshot = existing.copy(
            state = if (existing.isLocked) {
                VideoAlignmentState.FALLBACK
            } else {
                VideoAlignmentState.MEASURING
            },
            measurementInFlight = true,
            tapped = true,
            detail = "retry measuring",
        )
        return true
    }

    /**
     * Locks the current mapping for [loadGeneration] at activation.
     * Measuring becomes the locked raw fallback; the measurement may
     * still land as the one controlled correction.
     */
    fun lockForActivation(
        key: VideoAlignmentKey,
        loadGeneration: Int,
    ): VideoAlignmentSnapshot? {
        val existing = snapshot?.takeIf { it.key == key } ?: return null
        val locked = existing.copy(
            state = if (existing.state == VideoAlignmentState.MEASURING) {
                VideoAlignmentState.FALLBACK
            } else {
                existing.state
            },
            lockedLoadGeneration = loadGeneration,
            tapped = true,
            detail = when {
                existing.isReady -> existing.detail
                existing.measurementInFlight -> "locked fallback; measuring"
                else -> "locked fallback"
            },
        )
        snapshot = locked
        return locked
    }

    /**
     * Recovery/step-down loads keep the same pair mapping; only the
     * generation label moves, so initial seek, first frame, and sync
     * stay on one mapping and the correction stays spent.
     */
    fun relockLoadGeneration(loadGeneration: Int): VideoAlignmentSnapshot? {
        val existing = snapshot ?: return null
        if (!existing.isLocked || existing.lockedLoadGeneration == loadGeneration) {
            return existing
        }
        val relocked = existing.copy(lockedLoadGeneration = loadGeneration)
        snapshot = relocked
        return relocked
    }

    fun markTapped(key: VideoAlignmentKey) {
        val existing = snapshot?.takeIf { it.key == key } ?: return
        snapshot = existing.copy(tapped = true)
    }

    /** Pause/downgrade stops measurement; mapping stays as locked. */
    fun onMeasurementCancelled(key: VideoAlignmentKey) {
        val existing = snapshot?.takeIf { it.key == key } ?: return
        if (!existing.measurementInFlight) return
        snapshot = existing.copy(
            state = if (existing.state == VideoAlignmentState.MEASURING) {
                VideoAlignmentState.FALLBACK
            } else {
                existing.state
            },
            measurementInFlight = false,
            detail = "measurement cancelled; fallback kept",
        )
    }

    /** A measurement result for [key]; stale pairs change nothing. */
    fun onMeasured(
        key: VideoAlignmentKey,
        offsetMs: Long?,
    ): VideoAlignmentCorrection {
        val existing = snapshot?.takeIf { it.key == key }
            ?: return VideoAlignmentCorrection(
                VideoAlignmentCorrectionKind.NONE,
                snapshot,
            )
        if (offsetMs == null) {
            if (existing.isReady) {
                return VideoAlignmentCorrection(
                    VideoAlignmentCorrectionKind.NONE,
                    existing,
                )
            }
            val failed = existing.copy(
                state = VideoAlignmentState.FAILED,
                measurementInFlight = false,
                detail = "measurement failed; locked fallback kept",
            )
            snapshot = failed
            return VideoAlignmentCorrection(
                VideoAlignmentCorrectionKind.NONE,
                failed,
            )
        }
        return applyOffset(existing, offsetMs)
    }

    private fun applyOffset(
        existing: VideoAlignmentSnapshot,
        offsetMs: Long,
    ): VideoAlignmentCorrection {
        // The official map outranks a measured offset, and a spent
        // correction is never replaced by a second one.
        if (existing.state == VideoAlignmentState.MAP_READY ||
            existing.correctionApplied
        ) {
            return VideoAlignmentCorrection(
                VideoAlignmentCorrectionKind.NONE,
                existing,
            )
        }
        val previousOffset = if (
            existing.state == VideoAlignmentState.CACHED_OFFSET_READY
        ) {
            existing.offsetMs ?: 0L
        } else {
            0L
        }
        val delta = offsetMs - previousOffset
        val wasLocked = existing.isLocked
        if (wasLocked && !isPlausibleAlignmentDeltaMs(delta)) {
            val rejected = existing.copy(measurementInFlight = false)
            snapshot = rejected
            return VideoAlignmentCorrection(
                VideoAlignmentCorrectionKind.NONE,
                rejected,
            )
        }
        val updated = existing.copy(
            state = VideoAlignmentState.CACHED_OFFSET_READY,
            offsetMs = offsetMs,
            measurementInFlight = false,
            correctionApplied = existing.correctionApplied || wasLocked,
            detail = "measured offset",
        )
        snapshot = updated
        return VideoAlignmentCorrection(
            kind = when {
                !wasLocked -> VideoAlignmentCorrectionKind.MAPPING_UPDATED
                abs(delta) > ALIGNMENT_CORRECTION_MIN_MS ->
                    VideoAlignmentCorrectionKind.SEEK_ONCE
                else -> VideoAlignmentCorrectionKind.NUDGE_ONCE
            },
            snapshot = updated,
            deltaMs = delta,
        )
    }

    private fun applyMap(
        existing: VideoAlignmentSnapshot,
        officialMap: VersionTimeMap,
        masterPositionMs: Long?,
    ): VideoAlignmentCorrection {
        // One controlled correction per lock: a map arriving after
        // that correction never moves the active mapping again.
        if (existing.correctionApplied) {
            return VideoAlignmentCorrection(
                VideoAlignmentCorrectionKind.NONE,
                existing,
            )
        }
        // Any locked mapping, cached offset included, is already
        // driving the picture. The map outranks it, but only through
        // the same one controlled correction as a late measurement.
        val wasLocked = existing.isLocked
        val deltaMs = masterPositionMs?.let { master ->
            officialMap.mapMusical(master) - existing.musicalPositionMs(master)
        }
        val updated = existing.copy(
            state = VideoAlignmentState.MAP_READY,
            map = officialMap,
            offsetMs = null,
            measurementInFlight = false,
            correctionApplied = existing.correctionApplied || wasLocked,
            detail = "official map",
        )
        snapshot = updated
        return VideoAlignmentCorrection(
            kind = when {
                !wasLocked -> VideoAlignmentCorrectionKind.MAPPING_UPDATED
                deltaMs == null || abs(deltaMs) > ALIGNMENT_CORRECTION_MIN_MS ->
                    VideoAlignmentCorrectionKind.SEEK_ONCE
                else -> VideoAlignmentCorrectionKind.NUDGE_ONCE
            },
            snapshot = updated,
            deltaMs = deltaMs ?: 0L,
        )
    }

    /** Song change: the old pair's snapshot and correction die with it. */
    fun clear() {
        snapshot = null
    }
}

/** Publishes the ownership snapshot; the flow is its only mirror. */
internal fun MusicVideoEngine.publishVideoAlignment() {
    _videoAlignment.value = videoAlignment.snapshot
}

internal fun MusicVideoEngine.alignmentKey(): VideoAlignmentKey? {
    val source = preparationSource ?: return null
    val candidate = preparationCandidate ?: return null
    return VideoAlignmentKey(
        preparationGeneration = preparationGeneration,
        sourceVideoId = source.videoId,
        candidateVideoId = candidate.videoId,
        queueEntryId = preparationIdentity?.queueEntryId,
    )
}

/**
 * The snapshot sync, initial seek, and first frame all read. Derived
 * once from the official map or cached offset; a later cache entry
 * only enters through startEagerAlignment as a controlled
 * correction, never by the sync loop noticing it mid-play.
 */
internal fun MusicVideoEngine.currentAlignmentSnapshot(): VideoAlignmentSnapshot? {
    val key = alignmentKey() ?: return null
    videoAlignment.snapshot?.takeIf { it.key == key }?.let { return it }
    val begin = videoAlignment.begin(
        key = key,
        officialMap = com.lilybloom.music.data.YtMusicRepository
            .versionTimeMap(key.sourceVideoId, key.candidateVideoId),
        cachedOffsetMs = com.lilybloom.music.playback.smart.VersionAudioAligner
            .getCachedOffsetMs(key.sourceVideoId, key.candidateVideoId),
        measurementAllowed = false,
        smartAlignmentEnabled = true,
        masterPositionMs = masterPositionMs(),
    )
    publishVideoAlignment()
    return begin.snapshot
}

/**
 * Locks the mapping for this load generation at activation or
 * foreground prepare. A measuring pair locks its raw fallback; the
 * tap never waits, and the result may correct exactly once.
 */
internal fun MusicVideoEngine.lockAlignmentForActivation(): VideoAlignmentSnapshot? {
    val key = alignmentKey() ?: return null
    val current = currentAlignmentSnapshot()
    if (current?.lockedLoadGeneration == loadGeneration && current.tapped) {
        return current
    }
    val locked = videoAlignment.lockForActivation(key, loadGeneration) ?: return null
    publishVideoAlignment()
    recordPreparation(
        _preparation.value.readiness,
        "alignment-locked",
        "state=${locked.state} offsetMs=${locked.offsetMs} " +
            "measurementInFlight=${locked.measurementInFlight} " +
            "lockedGeneration=${locked.lockedLoadGeneration} " +
            "strategy=locked-fallback-one-correction",
        officialVideoId = key.candidateVideoId,
        sourceVideoId = key.sourceVideoId,
        queueEntryId = key.queueEntryId,
    )
    return locked
}

/** Sync/first-frame generation label follows the load; mapping does not move. */
internal fun MusicVideoEngine.ensureAlignmentLockedForLoad(): VideoAlignmentSnapshot? {
    val snapshot = currentAlignmentSnapshot() ?: return null
    if (!snapshot.isLocked) return snapshot
    val relocked = videoAlignment.relockLoadGeneration(loadGeneration)
    publishVideoAlignment()
    return relocked
}

/**
 * Applies the one controlled correction a late result earned. The
 * Audio master clock and lyrics are untouched; only the picture
 * seeks or nudges onto the corrected mapping.
 */
internal fun MusicVideoEngine.applyAlignmentCorrection(
    correction: VideoAlignmentCorrection,
) {
    val snapshot = correction.snapshot ?: return
    publishVideoAlignment()
    when (correction.kind) {
        VideoAlignmentCorrectionKind.NONE -> return
        VideoAlignmentCorrectionKind.MAPPING_UPDATED -> {
            recordPreparation(
                _preparation.value.readiness,
                "alignment-mapping-updated",
                "state=${snapshot.state} offsetMs=${snapshot.offsetMs} " +
                    "before activation; initial seek uses it",
                officialVideoId = snapshot.key.candidateVideoId,
                sourceVideoId = snapshot.key.sourceVideoId,
                queueEntryId = snapshot.key.queueEntryId,
            )
            return
        }
        VideoAlignmentCorrectionKind.SEEK_ONCE,
        VideoAlignmentCorrectionKind.NUDGE_ONCE,
        -> Unit
    }
    val exo = player
    val targetMs = audioPositionMs()
    val holdMs = musicalHoldMs()
    val clock = audioMasterClock()
    val active = exo != null && loadedId == snapshot.key.candidateVideoId &&
        sourceGeneration == loadGeneration &&
        !(clock.mediaId == snapshot.key.candidateVideoId && clock.isVideo)
    if (active && exo != null &&
        correction.kind == VideoAlignmentCorrectionKind.SEEK_ONCE
    ) {
        if (holdMs > 0L) {
            exo.playWhenReady = false
            seek(exo, targetMs)
        } else if (kotlin.math.abs(exo.currentPosition - targetMs) >
            com.lilybloom.music.playback.ALIGNMENT_CORRECTION_MIN_MS
        ) {
            seek(exo, targetMs + seekLeadMs)
        }
        if (_shownVideoId.value == snapshot.key.candidateVideoId) {
            alignmentDiagnostics.onAppliedToActiveSwap()
        }
    }
    recordPreparation(
        _preparation.value.readiness,
        "alignment-controlled-correction",
        "kind=${correction.kind} state=${snapshot.state} " +
            "offsetMs=${snapshot.offsetMs} deltaMs=${correction.deltaMs} " +
            "targetMs=$targetMs holdMs=$holdMs active=$active " +
            "lockedGeneration=${snapshot.lockedLoadGeneration}",
        officialVideoId = snapshot.key.candidateVideoId,
        sourceVideoId = snapshot.key.sourceVideoId,
        queueEntryId = snapshot.key.queueEntryId,
    )
}

/** Pause/downgrade: measurement stops, locked mapping stays. */
internal fun MusicVideoEngine.cancelAlignmentMeasurement(reason: String) {
    val key = alignmentKey() ?: return
    val before = videoAlignment.snapshot?.takeIf { it.key == key } ?: return
    if (!before.measurementInFlight) return
    videoAlignment.onMeasurementCancelled(key)
    publishVideoAlignment()
    recordPreparation(
        _preparation.value.readiness,
        "alignment-measurement-cancelled",
        "reason=$reason state=${videoAlignment.snapshot?.state} " +
            "lockedGeneration=${videoAlignment.snapshot?.lockedLoadGeneration}",
        officialVideoId = key.candidateVideoId,
        sourceVideoId = key.sourceVideoId,
        queueEntryId = key.queueEntryId,
    )
}
