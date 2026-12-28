package com.lilybloom.music.ui.player

import com.lilybloom.music.data.settings.VideoQualityMode

/** How the resolved picture is delivered; only progressive has one file. */
internal enum class VideoStreamKind {
    PROGRESSIVE,
    HLS,
    DASH,
}

internal fun videoStreamKind(mimeType: String, url: String): VideoStreamKind = when {
    mimeType.contains("mpegurl", ignoreCase = true) || url.contains(".m3u8") ->
        VideoStreamKind.HLS
    mimeType.contains("dash", ignoreCase = true) || url.contains(".mpd") ->
        VideoStreamKind.DASH
    else -> VideoStreamKind.PROGRESSIVE
}

/**
 * What may be fetched before a Video tap. FULL_FILE is only ever a
 * progressive resource written to completion and verified in cache;
 * a segmented stream is prepared and buffered by the player, and is
 * never reported as a full file.
 */
internal enum class VideoPrefetchKind {
    NONE,
    PARTIAL,
    FULL_FILE,
    SEGMENTED,
}

internal data class VideoPrefetchDecision(
    val kind: VideoPrefetchKind,
    val cap: Int,
    val streamKind: VideoStreamKind,
    val manualCap: Boolean,
)

/**
 * Modes choose preparation only: Off fetches nothing before the tap,
 * Low/Data Saver warms a partial head, Medium and High prefetch the
 * whole file. Automatic height stays locked at 480p. An explicit
 * manual cap replaces that height exactly; nothing upgrades past it, and a
 * step-down ceiling still wins over both.
 */
internal fun videoPrefetchDecision(
    mode: VideoQualityMode,
    heldCap: Int?,
    stepDownCeiling: Int?,
    streamKind: VideoStreamKind,
): VideoPrefetchDecision {
    val cap = videoPreparationCap(mode, heldCap, stepDownCeiling, null)
    val kind = when {
        mode == VideoQualityMode.OFF -> VideoPrefetchKind.NONE
        streamKind != VideoStreamKind.PROGRESSIVE -> VideoPrefetchKind.SEGMENTED
        mode == VideoQualityMode.DATA_SAVER -> VideoPrefetchKind.PARTIAL
        else -> VideoPrefetchKind.FULL_FILE
    }
    return VideoPrefetchDecision(
        kind = kind,
        cap = cap,
        streamKind = streamKind,
        manualCap = heldCap != null,
    )
}

/** Hard ceiling for one prefetched picture, whatever the pool size. */
internal const val VIDEO_FULL_PREFETCH_MAX_BYTES = 256L * 1024 * 1024

/**
 * One picture may take at most half the shared song-cache pool, and
 * never more than [VIDEO_FULL_PREFETCH_MAX_BYTES], so a long video
 * cannot evict the audio cache to hold itself.
 */
internal fun videoPrefetchBoundBytes(cacheLimitBytes: Long): Long {
    if (cacheLimitBytes <= 0L || cacheLimitBytes == Long.MAX_VALUE) {
        return VIDEO_FULL_PREFETCH_MAX_BYTES
    }
    return minOf(VIDEO_FULL_PREFETCH_MAX_BYTES, cacheLimitBytes / 2L)
        .coerceAtLeast(1L)
}

/** Full file means the writer finished and every byte is in cache. */
internal fun fullFileVerified(
    contentLength: Long,
    cachedBytes: Long,
    writerCompleted: Boolean,
): Boolean = writerCompleted && contentLength > 0L && cachedBytes >= contentLength

/**
 * Verified full-file total from cache spans, or null. Spans must
 * cover [0, total) contiguously with nothing beyond it. A cache hit
 * from an earlier process must know its total from the stream or
 * cache metadata; a contiguous span alone does not prove EOF.
 */
internal fun fullFileSpanVerifiedTotal(
    spans: List<Pair<Long, Long>>,
    contentLength: Long,
    metadataLength: Long,
    requireKnownTotal: Boolean = false,
): Long? {
    var contiguous = 0L
    var maxEnd = 0L
    for ((position, length) in spans.sortedBy { it.first }) {
        if (position < 0L || length <= 0L) continue
        maxEnd = maxOf(maxEnd, position + length)
        if (position <= contiguous) {
            contiguous = maxOf(contiguous, position + length)
        }
    }
    val knownTotal = when {
        contentLength > 0L -> contentLength
        metadataLength > 0L -> metadataLength
        else -> 0L
    }
    val total = if (knownTotal > 0L) knownTotal else contiguous
    if (requireKnownTotal && knownTotal <= 0L) return null
    return total.takeIf {
        fullFileVerified(it, contiguous, writerCompleted = true) &&
            contiguous >= it && maxEnd <= it
    }
}

/** Orphaned picture generations in the shared pool, minus the keepers. */
internal fun videoPrefetchPruneKeys(
    cacheKeys: Collection<String>,
    keepKeys: Collection<String>,
): List<String> {
    val keep = keepKeys.toSet()
    return cacheKeys
        .filter { it.startsWith("music-video:") && it !in keep }
        .distinct()
}

/** A running prefetch only survives while it is still the wanted one. */
internal fun shouldCancelVideoPrefetch(
    runningVideoId: String?,
    runningCap: Int,
    desiredVideoId: String,
    desiredCap: Int,
    desiredKind: VideoPrefetchKind,
): Boolean = runningVideoId != null &&
    (desiredKind == VideoPrefetchKind.NONE ||
        runningVideoId != desiredVideoId ||
        runningCap != desiredCap)

internal enum class VideoPrefetchState {
    IDLE,
    PARTIAL_PREFETCHING,
    PARTIAL_CACHED,
    FULL_FILE_PREFETCHING,
    FULL_FILE_CACHED,
    SEGMENTED_NOT_FULL_FILE,
    SUSPENDED,
    CANCELLED,
    FAILED,
    BOUND_EXCEEDED,
}

/**
 * The prefetch dimension of readiness, kept apart from candidate,
 * stream, prepared, buffer, and first-frame state so none of those
 * can overwrite or impersonate a full-file claim.
 */
internal data class VideoPrefetchSession(
    val videoId: String? = null,
    val cap: Int = 0,
    val kind: VideoPrefetchKind = VideoPrefetchKind.NONE,
    val state: VideoPrefetchState = VideoPrefetchState.IDLE,
    val cachedBytes: Long = 0L,
    val contentLength: Long = 0L,
    val cacheKey: String? = null,
    val detail: String = "",
) {
    val isFullFileCached: Boolean
        get() = state == VideoPrefetchState.FULL_FILE_CACHED &&
            fullFileVerified(contentLength, cachedBytes, writerCompleted = true)

    val isRunning: Boolean
        get() = state == VideoPrefetchState.PARTIAL_PREFETCHING ||
            state == VideoPrefetchState.FULL_FILE_PREFETCHING
}

/**
 * Ownership for the one running prefetch: progress, completion, and
 * cancellation only apply to the generation that claimed the session,
 * so a superseded writer cannot mark its replacement ready.
 */
internal class VideoPrefetchTracker {
    var session: VideoPrefetchSession = VideoPrefetchSession()
        private set

    private fun matches(cacheKey: String): Boolean = session.cacheKey == cacheKey

    /**
     * Claims the session for [cacheKey]. Returns false when the same
     * generation is already running or already fully cached, so a
     * second asker joins instead of starting a duplicate writer.
     * A suspended, cancelled, or failed generation may restart.
     */
    fun begin(
        videoId: String,
        cap: Int,
        kind: VideoPrefetchKind,
        cacheKey: String,
        contentLength: Long,
        cachedBytes: Long = 0L,
        force: Boolean = false,
    ): Boolean {
        val current = session
        if (current.cacheKey == cacheKey && current.kind == kind) {
            if (current.isFullFileCached) return false
            if (current.isRunning) return false
            if (current.state == VideoPrefetchState.FAILED && !force) return false
            if (current.state == VideoPrefetchState.BOUND_EXCEEDED && !force) return false
        }
        session = VideoPrefetchSession(
            videoId = videoId,
            cap = cap,
            kind = kind,
            state = when (kind) {
                VideoPrefetchKind.FULL_FILE -> VideoPrefetchState.FULL_FILE_PREFETCHING
                VideoPrefetchKind.PARTIAL -> VideoPrefetchState.PARTIAL_PREFETCHING
                VideoPrefetchKind.SEGMENTED -> VideoPrefetchState.SEGMENTED_NOT_FULL_FILE
                VideoPrefetchKind.NONE -> VideoPrefetchState.IDLE
            },
            cachedBytes = cachedBytes.coerceAtLeast(0L),
            contentLength = contentLength.coerceAtLeast(0L),
            cacheKey = cacheKey,
        )
        return kind == VideoPrefetchKind.FULL_FILE || kind == VideoPrefetchKind.PARTIAL
    }

    fun progress(cacheKey: String, cachedBytes: Long, contentLength: Long) {
        if (!matches(cacheKey) || !session.isRunning) return
        session = session.copy(
            cachedBytes = maxOf(session.cachedBytes, cachedBytes.coerceAtLeast(0L)),
            contentLength = if (contentLength > 0L) contentLength else session.contentLength,
        )
    }

    /** Only verified bytes may claim the full file. */
    fun completeFullFile(cacheKey: String, cachedBytes: Long, contentLength: Long): Boolean {
        // Only the running progressive full-file writer may claim it:
        // partial, segmented, cancelled, and superseded sessions cannot.
        if (!matches(cacheKey) || session.kind != VideoPrefetchKind.FULL_FILE ||
            session.state != VideoPrefetchState.FULL_FILE_PREFETCHING
        ) {
            return false
        }
        if (!fullFileVerified(contentLength, cachedBytes, writerCompleted = true)) {
            session = session.copy(
                state = VideoPrefetchState.FAILED,
                cachedBytes = cachedBytes.coerceAtLeast(0L),
                contentLength = contentLength.coerceAtLeast(0L),
                detail = "full-file verification failed",
            )
            return false
        }
        session = session.copy(
            state = VideoPrefetchState.FULL_FILE_CACHED,
            cachedBytes = cachedBytes,
            contentLength = contentLength,
            detail = "",
        )
        return true
    }

    fun completePartial(cacheKey: String, cachedBytes: Long, contentLength: Long) {
        if (!matches(cacheKey) || session.kind != VideoPrefetchKind.PARTIAL ||
            session.state != VideoPrefetchState.PARTIAL_PREFETCHING
        ) {
            return
        }
        session = session.copy(
            state = VideoPrefetchState.PARTIAL_CACHED,
            cachedBytes = cachedBytes.coerceAtLeast(0L),
            contentLength = contentLength.coerceAtLeast(0L),
        )
    }

    fun boundExceeded(cacheKey: String, cachedBytes: Long, contentLength: Long) {
        if (!matches(cacheKey) || !session.isRunning) return
        session = session.copy(
            state = VideoPrefetchState.BOUND_EXCEEDED,
            cachedBytes = cachedBytes.coerceAtLeast(0L),
            contentLength = contentLength.coerceAtLeast(0L),
            detail = "prefetch storage bound",
        )
    }

    fun segmented(videoId: String, cap: Int, streamKind: VideoStreamKind) {
        session = VideoPrefetchSession(
            videoId = videoId,
            cap = cap,
            kind = VideoPrefetchKind.SEGMENTED,
            state = VideoPrefetchState.SEGMENTED_NOT_FULL_FILE,
            detail = "$streamKind prepared and buffered only; no full file",
        )
    }

    /** Pause keeps partial bytes for resume; it claims nothing ready. */
    fun suspend(reason: String) {
        if (!session.isRunning) return
        session = session.copy(state = VideoPrefetchState.SUSPENDED, detail = reason)
    }

    fun cancel(reason: String) {
        if (session.state == VideoPrefetchState.IDLE) return
        session = session.copy(state = VideoPrefetchState.CANCELLED, detail = reason)
    }

    fun fail(cacheKey: String, detail: String) {
        if (!matches(cacheKey) ||
            (session.state != VideoPrefetchState.FULL_FILE_PREFETCHING &&
                session.state != VideoPrefetchState.PARTIAL_PREFETCHING &&
                session.state != VideoPrefetchState.FULL_FILE_CACHED)
        ) {
            return
        }
        session = session.copy(state = VideoPrefetchState.FAILED, detail = detail)
    }

    /** A pruned generation takes its readiness claim with it. */
    fun pruned(cacheKeys: Collection<String>) {
        if (session.cacheKey != null && session.cacheKey in cacheKeys) {
            session = VideoPrefetchSession(detail = "pruned")
        }
    }

    fun clear(detail: String = "") {
        session = VideoPrefetchSession(detail = detail)
    }
}
