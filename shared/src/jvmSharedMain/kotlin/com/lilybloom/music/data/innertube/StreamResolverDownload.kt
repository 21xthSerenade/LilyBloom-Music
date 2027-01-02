package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.TrackLog
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager


internal suspend fun StreamResolver.downloadStream(videoId: String, maxKbps: Int, requireM4a: Boolean): StreamResolver.Stream =
    withContext(TrackLog.about(videoId)) {
        init

        var offered = false

        val found = innerTubeXStreamAllowingUploads(videoId, maxKbps, requireM4a)
            ?.takeIf { if (requireM4a) it.downloadExtension == "m4a" else it.downloadExtension == "webm" }
        if (found != null) {
            offered = true
            if (found.kbps <= maxKbps) return@withContext found
            TrackLog.d(TAG, "InnerTubeX's ${found.kbps}kbps is over the ${maxKbps}kbps download ceiling for $videoId")
        }

        val format = if (requireM4a) "MP4" else "Opus"
        if (found == null) TrackLog.w(TAG, "InnerTubeX found no usable $format for $videoId; extracting")
        runCatching {
            newPipeStream(videoId) { candidates ->
                val matching = candidates.filter {
                    if (requireM4a) it.second.isM4a else it.second.isWebmOpus
                }
                underCeiling(matching, maxKbps)
                    ?.also { offered = true }
            }
        }.onSuccess { return@withContext it }
            .onFailure { TrackLog.w(TAG, "extraction found no $format for $videoId: ${it.message}") }

        found?.let { return@withContext it }
        if (offered) error("Couldn't reach a downloadable copy just now — try again")
        error("No downloadable audio for this track")
    }

/** Highest stream at or under the ceiling set for the connection in use. */
internal fun <T> StreamResolver.pickForQuality(candidates: List<Pair<Int, T>>): T? =
    underCeiling(candidates, maxKbps())

/** Highest of [candidates] at or under [maxKbps]. */
internal fun <T> StreamResolver.underCeiling(candidates: List<Pair<Int, T>>, maxKbps: Int): T? {
    if (candidates.isEmpty()) return null
    val withinBudget = candidates.filter { it.first <= maxKbps }
    return (withinBudget.maxByOrNull { it.first } ?: candidates.minByOrNull { it.first })
        ?.second
}

/** Guards every call into [YoutubeJavaScriptPlayerManager]. */
