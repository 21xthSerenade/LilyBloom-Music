package com.lilybloom.music.playback

import android.os.SystemClock
import com.lilybloom.music.data.TrackLog

/** One tap-to-audible request; stale generations never complete a newer request. */
internal object AudioStartupTelemetry {
    internal var clock: () -> Long = { SystemClock.elapsedRealtime() }
    private var generation = 0
    private var mediaId: String? = null
    private var kind: String? = null
    private val stages = LinkedHashMap<String, Long>()
    private var completed = false

    @Synchronized
    fun begin(mediaId: String?, kind: String): Int {
        generation++
        this.mediaId = mediaId
        this.kind = kind
        stages.clear()
        completed = false
        stages["tap"] = clock()
        return generation
    }

    @Synchronized
    fun stage(name: String, mediaId: String? = this.mediaId, detail: String = "") {
        if (completed || mediaId == null || mediaId != this.mediaId) return
        if (name in stages) return
        val now = clock()
        stages[name] = now
        val tap = stages["tap"] ?: now
        TrackLog.d(
            "AudioStartup",
            "generation=$generation kind=$kind stage=$name elapsedMs=${now - tap} $detail".trim(),
            about = mediaId,
        )
        if (name == "audio-position-advancing") {
            completed = true
            val summary = stages.entries.joinToString(" ") { (stage, at) ->
                "$stage=${at - tap}ms"
            }
            TrackLog.d(
                "AudioStartup",
                "generation=$generation kind=$kind summary $summary",
                about = mediaId,
            )
        }
    }

    @Synchronized
    fun fail(mediaId: String?, detail: String) {
        if (completed || mediaId == null || mediaId != this.mediaId) return
        completed = true
        TrackLog.w(
            "AudioStartup",
            "generation=$generation kind=$kind failed lastStage=${stages.keys.lastOrNull()} $detail",
            about = mediaId,
        )
    }

    @Synchronized
    internal fun snapshotForTest(): Triple<Int, String?, Map<String, Long>> =
        Triple(generation, mediaId, stages.toMap())

    @Synchronized
    internal fun resetForTest() {
        generation = 0
        mediaId = null
        kind = null
        stages.clear()
        completed = false
        clock = { SystemClock.elapsedRealtime() }
    }
}
