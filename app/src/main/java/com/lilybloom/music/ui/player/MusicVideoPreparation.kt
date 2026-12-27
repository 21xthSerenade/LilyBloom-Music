package com.lilybloom.music.ui.player

import android.os.SystemClock
import kotlin.math.ceil

/**
 * Readiness is deliberately finer than "found": candidate, stream,
 * prepared player, buffer, rendered frame, and a verified full file
 * in cache are different states and none implies another.
 */
internal enum class VideoReadiness {
    SEARCHING,
    CANDIDATE_FOUND,
    RESOLVING_STREAM,
    STREAM_RESOLVED,
    PREPARING_MEDIA,
    PLAYER_PREPARED,
    BUFFERING,
    BUFFER_PROGRESSING,
    BUFFER_READY,
    DECODER_INITIALIZED,
    PLAYER_READY,
    READY_TO_RENDER,
    FIRST_FRAME_RENDERED,
    PARTIAL_PREFETCHING,
    PARTIAL_PREFETCH_CACHED,
    FULL_FILE_PREFETCHING,
    FULL_FILE_CACHED,
    SEGMENTED_STREAM,
    FAILED,
    CANCELLED,
    SUPERSEDED,
}

internal data class VideoPreparationSession(
    val trackGeneration: Int = 0,
    val sourceVideoId: String? = null,
    val officialVideoId: String? = null,
    val queueEntryId: String? = null,
    val cap: Int = 0,
    val readiness: VideoReadiness = VideoReadiness.CANCELLED,
    val failureStage: String? = null,
    val failureReason: String? = null,
    val updatedAtElapsedMs: Long = 0L,
)

internal data class VideoPreparationEvent(
    val elapsedMs: Long,
    val trackGeneration: Int,
    val sourceVideoId: String?,
    val officialVideoId: String?,
    val queueEntryId: String?,
    val cap: Int,
    val readiness: VideoReadiness,
    val stage: String,
    val detail: String,
)

internal fun sanitizeVideoDiagnostic(detail: String): String = detail
    .replace(Regex("https?://\\S+"), "<url>")
    .replace(Regex("(?i)(token|cookie|authorization|signature|sig)=\\S+"), "$1=<redacted>")
    .take(500)

/** One monotonic timeline per preparation session; no signed URLs or secrets. */
internal class VideoPreparationTimeline(
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val maxEvents: Int = 240,
) {
    private val recorded = ArrayDeque<VideoPreparationEvent>()
    private var sessionGeneration: Int? = null

    val events: List<VideoPreparationEvent> get() = recorded.toList()

    fun record(
        session: VideoPreparationSession,
        stage: String,
        detail: String = "",
    ): VideoPreparationEvent {
        if (sessionGeneration != session.trackGeneration) {
            recorded.clear()
            sessionGeneration = session.trackGeneration
        }
        val event = VideoPreparationEvent(
            elapsedMs = clock(),
            trackGeneration = session.trackGeneration,
            sourceVideoId = session.sourceVideoId,
            officialVideoId = session.officialVideoId,
            queueEntryId = session.queueEntryId,
            cap = session.cap,
            readiness = session.readiness,
            stage = stage,
            detail = sanitizeVideoDiagnostic(detail),
        )
        recorded.addLast(event)
        while (recorded.size > maxEvents) recorded.removeFirst()
        return event
    }

    fun durationMs(fromStage: String, toStage: String): Long? {
        val from = recorded.firstOrNull { it.stage == fromStage } ?: return null
        val to = recorded.firstOrNull { it.stage == toStage && it.elapsedMs >= from.elapsedMs }
            ?: return null
        return to.elapsedMs - from.elapsedMs
    }

    fun exportText(): String = buildString {
        appendLine("LilyBloom Music video preparation benchmark")
        appendLine("generation=${sessionGeneration ?: 0}")
        recorded.forEach { event ->
            append(event.elapsedMs)
            append(" stage=").append(event.stage)
            append(" readiness=").append(event.readiness)
            append(" source=").append(event.sourceVideoId)
            append(" official=").append(event.officialVideoId)
            append(" queue=").append(event.queueEntryId)
            append(" cap=").append(event.cap)
            if (event.detail.isNotBlank()) append(" detail=").append(event.detail)
            appendLine()
        }
        appendLine("audio-start-to-candidate-ms=${durationMs("audio-track-start", "video-candidate-found")}")
        appendLine("candidate-to-stream-ms=${durationMs("video-candidate-found", "stream-resolved")}")
        appendLine("stream-to-prepare-ms=${durationMs("stream-resolved", "prepare-start")}")
        appendLine("prepare-to-decoder-ms=${durationMs("prepare-start", "decoder-init")}")
        appendLine("decoder-to-first-frame-ms=${durationMs("decoder-init", "first-frame-rendered")}")
        appendLine("tap-to-first-frame-ms=${durationMs("video-tap", "first-frame-rendered")}")
        appendLine("audio-start-to-first-frame-ms=${durationMs("audio-track-start", "first-frame-rendered")}")
        appendLine("alignment-start-to-ready-ms=${durationMs("alignment-eager-start", "alignment-ready")}")
        appendLine("tap-to-alignment-ready-ms=${durationMs("video-tap", "alignment-ready")}")
        appendLine("alignment-events=" + recorded
            .filter { it.stage.startsWith("alignment-") }
            .joinToString(",") { it.stage })
    }
}

/**
 * Session counters for eager alignment: how often the offset was ready
 * before a tap, only after it, fell back to the best estimate, failed,
 * or had to correct an already-active swap. Rates are over eager starts.
 */
internal class AlignmentDiagnostics {
    var eagerStarted = 0
        private set
    var readyBeforeTap = 0
        private set
    var readyAfterTap = 0
        private set
    var fallback = 0
        private set
    var failed = 0
        private set
    var appliedToActiveSwap = 0
        private set
    var joinedOnTap = 0
        private set

    fun onEagerStarted() { eagerStarted++ }
    fun onReady(beforeTap: Boolean) {
        if (beforeTap) readyBeforeTap++ else readyAfterTap++
    }
    fun onFallback() { fallback++ }
    fun onFailed() { failed++ }
    fun onAppliedToActiveSwap() { appliedToActiveSwap++ }
    fun onJoinedOnTap() { joinedOnTap++ }

    private fun rate(count: Int): String =
        if (eagerStarted == 0) "n/a"
        else "%.3f".format(java.util.Locale.ROOT, count.toDouble() / eagerStarted)

    fun exportText(): String = buildString {
        appendLine("alignment-eager-started=$eagerStarted")
        appendLine("alignment-ready-before-tap=$readyBeforeTap rate=${rate(readyBeforeTap)}")
        appendLine("alignment-ready-after-tap=$readyAfterTap rate=${rate(readyAfterTap)}")
        appendLine("alignment-joined-on-tap=$joinedOnTap rate=${rate(joinedOnTap)}")
        appendLine("alignment-fallback=$fallback rate=${rate(fallback)}")
        appendLine("alignment-failed=$failed rate=${rate(failed)}")
        append("alignment-applied-to-active-swap=$appliedToActiveSwap")
        appendLine(" rate=${rate(appliedToActiveSwap)}")
    }
}

internal data class VideoBenchmarkStats(
    val count: Int,
    val medianMs: Long?,
    val p95Ms: Long?,
)

internal fun videoBenchmarkStats(samplesMs: List<Long>): VideoBenchmarkStats {
    val sorted = samplesMs.filter { it >= 0L }.sorted()
    if (sorted.isEmpty()) return VideoBenchmarkStats(0, null, null)
    val median = if (sorted.size % 2 == 1) {
        sorted[sorted.lastIndex / 2]
    } else {
        (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2L
    }
    val p95Index = (ceil(sorted.size * 0.95).toInt() - 1).coerceIn(sorted.indices)
    return VideoBenchmarkStats(sorted.size, median, sorted[p95Index])
}
