package com.lilybloom.music.ui.player

import android.os.SystemClock
import kotlin.math.ceil

/** Readiness is deliberately finer than "found": only a rendered frame is ready. */
internal enum class VideoReadiness {
    SEARCHING,
    CANDIDATE_FOUND,
    RESOLVING_STREAM,
    STREAM_RESOLVED,
    PREPARING_MEDIA,
    BUFFERING,
    PLAYER_READY,
    READY_TO_RENDER,
    FIRST_FRAME_RENDERED,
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
