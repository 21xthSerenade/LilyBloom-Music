package com.lilybloom.music.data.sources

import android.net.Uri
import android.util.Log
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.settings.DownloadQuality
import com.lilybloom.music.playback.StreamContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** Weighing the sources against each other and opening the best stream they offer. */
/** The best stream the configured [sources] can serve for [target]. */
internal suspend fun SourceResolver.bestAcross(
    sources: List<MusicSource>,
    target: TrackMatcher.Target,
    request: StreamRequest,
    waitForAll: Boolean = false,
    strictLength: Boolean = false,
    requireSharedArtist: Boolean = false,
    driftSec: Int = UPGRADE_DRIFT_SEC,
    lengthLater: (suspend () -> Int?)? = null,
    checkFileLength: Boolean = false,
    refine: suspend (MusicSource, SourceStream) -> SourceStream? = { _, stream -> stream },
    timeoutMs: Long? = null,
    accept: (MusicSource, SourceStream) -> Boolean = { _, _ -> true },
): Pair<MusicSource, SourceStream>? = coroutineScope {
    val until = timeoutMs?.let { System.nanoTime() + it * 1_000_000 }
    val rank = sources.withIndex().associate { (index, source) -> source to index }
    val running: MutableList<Deferred<Pair<MusicSource, SourceStream?>>> = sources
        .map { source ->
            async {
                source to matchAndStream(
                    source,
                    target,
                    request,
                    waitForAll,
                    strictLength,
                    requireSharedArtist,
                    driftSec,
                    lengthLater,
                    checkFileLength,
                )?.let { refine(source, it) }
            }
        }
        .toMutableList()
    var best: Pair<MusicSource, SourceStream>? = null
    try {
        while (running.isNotEmpty()) {
            val awaiting = suspend {
                select {
                    running.forEach { candidate -> candidate.onAwait { candidate } }
                }
            }
            val first = if (until == null) {
                awaiting()
            } else {
                withTimeoutOrNull(remainingMs(until)) { awaiting() } ?: break
            }
            val ready = listOf(first) + running.filter { it !== first && it.isCompleted }
            running -= ready.toSet()
            for (done in ready) {
                val (source, stream) = done.await()
                if (stream == null) continue
                if (!accept(source, stream)) continue
                val held = best
                val wins = held == null || isBetter(stream.format, held.second.format) ||
                    (!isBetter(held.second.format, stream.format) && rank.getValue(source) < rank.getValue(held.first))
                if (wins) best = source to stream
            }
            if (best != null && !waitForAll) break
        }
    } finally {
        running.forEach { it.cancel() }
    }
    best
}

/** Searches [source] for the recording in [target] and streams it if one of the answers. */
internal suspend fun SourceResolver.matchAndStream(
    source: MusicSource,
    target: TrackMatcher.Target,
    request: StreamRequest,
    waitForAll: Boolean = false,
    strictLength: Boolean = false,
    requireSharedArtist: Boolean = false,
    driftSec: Int = UPGRADE_DRIFT_SEC,
    lengthLater: (suspend () -> Int?)? = null,
    checkFileLength: Boolean = false,
): SourceStream? {
    var matchOn = target
    for (query in TrackMatcher.queries(target)) {
        val candidates = attempt(source) {
            source.search(
                query,
                limit = MATCH_CANDIDATES,
                waitForAll = waitForAll,
                request = request,
                target = target,
            )
        } ?: return null
        if (matchOn.durationSec == null && lengthLater != null) {
            lengthLater()?.let { matchOn = matchOn.copy(durationSec = it) }
        }
        val strict = strictLength && matchOn.durationSec != null
        var matches = TrackMatcher.ranked(candidates, matchOn)
        if (requireSharedArtist) {
            matches = matches.filter { TrackMatcher.sharesArtist(matchOn.artist, it.artist) }
        }
        if (source.kind == SourceKind.JIOSAAVN &&
            TrackMatcher.hasConflictingAlbums(matches, matchOn)
        ) {
            val canonical = TrackMatcher.uniquelyMostCreditedCloseMatch(matches, matchOn)
            if (canonical == null) {
                TrackLog.w(
                    TAG,
                    "${source.displayName} returned conflicting albums for '${matchOn.title}'; refusing to guess",
                )
                continue
            }
            TrackLog.d(
                TAG,
                "${source.displayName} resolved conflicting albums for '${matchOn.title}' " +
                    "using the uniquely fullest credit: '${canonical.artist}'",
            )
            matches = listOf(canonical)
        }
        if (strict) {
            val (sameLength, otherLength) = matches.partition {
                TrackMatcher.withinSeconds(it, matchOn, driftSec)
            }
            if (otherLength.isNotEmpty()) {
                TrackLog.d(
                    TAG,
                    "${source.displayName}: ${otherLength.size} match(es) for '${matchOn.title}' outside " +
                        "±${driftSec}s of ${matchOn.durationSec}s: " +
                        otherLength.joinToString { "'${it.title}' ${it.durationText ?: "?"}" },
                )
            }
            matches = sameLength
        }
        if (matches.isEmpty()) continue
        return streamBest(
            source,
            matches,
            matchOn,
            request,
            sameLengthSec = if (strict) maxOf(SAME_RECORDING_SEC, driftSec) else SAME_RECORDING_SEC,
            compareRows = waitForAll,
            checkFileLength = checkFileLength,
        )
    }
    return null
}

/** Opens the best of [matches] that can actually serve [request]. */
/** The matching rows, in the order they are worth opening. */
internal fun SourceResolver.preferred(
    matches: List<Song>,
    target: TrackMatcher.Target,
    wantsLossless: Boolean,
    sameLengthSec: Int = SAME_RECORDING_SEC,
): List<Song> {
    val sameLength = matches.filter { TrackMatcher.withinSeconds(it, target, sameLengthSec) }
    val eligible = sameLength.ifEmpty { matches }
    if (atmosWanted()) {
        val immersiveFirst = eligible.sortedByDescending { it.sourceQuality == ModuleSource.DOLBY }
        if (immersiveFirst.firstOrNull()?.sourceQuality == ModuleSource.DOLBY) return immersiveFirst
    }
    if (!wantsLossless) return eligible
    return eligible.sortedByDescending {
        when {
            it.sourceQuality != ModuleSource.LOSSLESS -> 0
            it.sourceHiRes -> 2
            else -> 1
        }
    }
}

/** Whether an immersive mix is worth preferring right now. */
internal fun SourceResolver.atmosWanted(): Boolean = DeviceCodecs.atmosWanted

internal suspend fun SourceResolver.streamBest(
    source: MusicSource,
    matches: List<Song>,
    target: TrackMatcher.Target,
    request: StreamRequest,
    sameLengthSec: Int = SAME_RECORDING_SEC,
    compareRows: Boolean = false,
    checkFileLength: Boolean = false,
): SourceStream? {
    val wantsLossless = request is StreamRequest.Lossless
    val ordered = preferred(matches, target, wantsLossless, sameLengthSec)
    var settleFor: SourceStream? = null
    var best: SourceStream? = null
    for (match in ordered.take(STREAM_ATTEMPTS)) {
        if (best != null) {
            if (best.format.isDolbyAtmos || match.sourceQuality != ModuleSource.LOSSLESS) break
        }
        val trackId = SourceRegistry.parseTrackKey(match.videoId)?.second ?: match.videoId
        val opened = attempt(source) { source.stream(trackId, request) } ?: continue
        val stream = opened.copy(
            durationSec = TrackMatcher.secondsOf(match.durationText),
            sourceConfigId = source.configId,
        )
        if (checkFileLength && cutShort(source, match, stream, target)) continue
        val served = stream.format
        if (!wantsLossless || served.isLossless == true || served.isDolbyAtmos || served.statesNothingLossy) {
            TrackLog.d(
                TAG,
                "${source.displayName} matched '${match.title}' by '${match.artist}' " +
                    "id='${match.videoId}' album='${match.albumName ?: "?"}' " +
                    "duration=${match.durationText ?: "?"} explicit=${match.isExplicit ?: "?"} " +
                    "→ ${served.summary}",
            )
            if (!compareRows) return stream
            if (best == null || isBetter(stream.format, best.format)) best = stream
            continue
        }
        TrackLog.d(
            TAG,
            "${source.displayName} offered ${served.summary} for '${match.title}' " +
                "by '${match.artist}' id='${match.videoId}' album='${match.albumName ?: "?"}' " +
                "duration=${match.durationText ?: "?"} explicit=${match.isExplicit ?: "?"}; looking further",
        )
        settleFor = betterOf(settleFor, stream.copy(belowRequest = true))
    }
    return best ?: settleFor
}

/** Whether the file behind [stream] is too small to hold the recording. */
internal suspend fun SourceResolver.cutShort(
    source: MusicSource,
    match: Song,
    stream: SourceStream,
    target: TrackMatcher.Target,
): Boolean {
    val expectedSec = target.durationSec ?: TrackMatcher.secondsOf(match.durationText) ?: return false
    if (StreamContainer.isManifest(stream.url)) return false
    val bytes = StreamLengthProbe.bytesOf(stream) ?: return false
    if (!StreamLengthProbe.tooShort(bytes, stream.format, expectedSec, upgradeSlackSec())) return false
    TrackLog.w(
        TAG,
        "${source.displayName} served ${bytes / 1024}kB of ${stream.format.summary} for " +
            "'${match.title}', too little to hold ${expectedSec}s — a preview or a cut-off file; looking further",
    )
    return true
}

/** Whether [candidate] is a better rendition than [current]. */
internal fun SourceResolver.isBetter(candidate: StreamFormat, current: StreamFormat?): Boolean {
    if (current == null) return true
    if (candidate.isDolbyAtmos != current.isDolbyAtmos) return candidate.isDolbyAtmos
    if (candidate.isLossless != current.isLossless) return candidate.isLossless == true
    if (candidate.isLossless == true) {
        val depth = (candidate.bitDepth ?: 0).compareTo(current.bitDepth ?: 0)
        if (depth != 0) return depth > 0
        val rate = (candidate.sampleRateHz ?: 0).compareTo(current.sampleRateHz ?: 0)
        if (rate != 0) return rate > 0
    }
    return (candidate.kbps ?: 0) > (current.kbps ?: 0)
}

/** The higher-quality of two streams — see [isBetter]. */
internal fun SourceResolver.betterOf(current: SourceStream?, candidate: SourceStream): SourceStream =
    if (current == null || isBetter(candidate.format, current.format)) candidate else current

/** Whether a format has said nothing that rules lossless out. */
internal val StreamFormat.statesNothingLossy: Boolean
    get() = isLossless == null && kbps == null

/** Runs [block], turning any failure into null and a log line. */
/** Milliseconds left before [until], a [System.nanoTime] instant; never negative. */
internal fun SourceResolver.remainingMs(until: Long): Long =
    ((until - System.nanoTime()) / 1_000_000).coerceAtLeast(0)

internal suspend fun <T> SourceResolver.attempt(source: MusicSource, block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    TrackLog.w(TAG, "${source.displayName} failed: ${e.javaClass.simpleName}: ${e.message}")
    null
}

/** How many answers per query are worth weighing. */
