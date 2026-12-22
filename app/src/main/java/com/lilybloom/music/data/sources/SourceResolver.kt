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

/** Turns a queued track into an openable stream, using whichever source can best serve it. */
object SourceResolver {

    private const val TAG = "LilyBloom Music"

    /** What to ask a source for, right now, from the connection's ceiling alone. */
    fun requestForNow(): StreamRequest {
        val ceiling = AppSettings.effectiveAudioQuality
        return when {
            ceiling == AudioQuality.LOSSLESS -> StreamRequest.Lossless
            ceiling.maxKbps == Int.MAX_VALUE -> StreamRequest.Best
            else -> StreamRequest.Capped(ceiling.maxKbps)
        }
    }

    /** What to ask a source for on behalf of a file being kept. */
    fun requestForDownload(
        quality: DownloadQuality = AppSettings.downloadQuality.value,
    ): StreamRequest = when {
        quality.keepsLossless -> StreamRequest.Lossless
        quality.maxKbps == Int.MAX_VALUE -> StreamRequest.Best
        else -> StreamRequest.Capped(quality.maxKbps)
    }

    suspend fun resolve(uri: Uri): SourceStream? {
        val configId = uri.getQueryParameter("s") ?: return null
        val trackId = uri.getQueryParameter("t") ?: return null
        return resolve(
            configId = configId,
            trackId = trackId,
            target = targetIn(uri),
            pickedMix = uri.getQueryParameter(MIX_PARAM),
        )
    }

    /** `&mix=` on an addon row's playback URI: which mix the row itself was. */
    const val MIX_PARAM = "mix"
    const val MIX_STEREO = "stereo"
    const val MIX_ATMOS = "atmos"
    const val MIX_ANY = "any"

    /** Whether [uri] is an addon row played as itself — see [MIX_PARAM]. */
    fun isPickedAddonRow(uri: Uri): Boolean =
        uri.authority == "source" && uri.getQueryParameter(MIX_PARAM) != null

    /** The [MIX_PARAM] value for an addon row whose search answer tagged it [sourceQuality]. */
    fun mixOf(sourceQuality: String?): String = when (sourceQuality) {
        null -> MIX_ANY
        ModuleSource.DOLBY -> MIX_ATMOS
        else -> MIX_STEREO
    }

    /** The stream for downloading a source row as itself. */
    suspend fun forDownloadOfRow(
        configId: String,
        trackId: String,
        sourceQuality: String?,
        request: StreamRequest = requestForDownload(),
    ): SourceStream? {
        val source = SourceRegistry.activeForDownload().firstOrNull { it.configId == configId } ?: return null
        return attempt(source) {
            if (source is AddonSource) {
                source.stream(trackId, request, stereoOnly = mixOf(sourceQuality) == MIX_STEREO)
            } else {
                source.stream(trackId, request)
            }
        }?.copy(sourceConfigId = source.configId)
    }

    /** The recording a playback URI describes, for matching it elsewhere. */
    fun targetIn(uri: Uri) = TrackMatcher.Target(
        title = uri.getQueryParameter("n").orEmpty(),
        artist = uri.getQueryParameter("a").orEmpty(),
        durationSec = uri.getQueryParameter("d")?.toIntOrNull(),
        album = uri.getQueryParameter("l"),
        isExplicit = uri.getQueryParameter("e")?.let { it == "1" },
        isVideo = uri.getQueryParameter("m") == "1",
    )

    suspend fun resolve(
        configId: String,
        trackId: String,
        target: TrackMatcher.Target,
        pickedMix: String? = null,
    ): SourceStream? {
        val request = requestForNow()
        val active = SourceRegistry.activeForPlayback()
        val pinned = active.firstOrNull { it.configId == configId }

        val picked = pickedMix != null && pinned is AddonSource
        if (!picked && request is StreamRequest.Lossless && pinned?.kind?.canServeLossless != true) {
            for (source in rankedAbove(configId, active)) {
                if (!source.kind.canServeLossless) continue
                val upgraded = matchAndStream(source, target, request) ?: continue
                if (upgraded.format.isLossless != true) continue
                TrackLog.d(TAG, "lossless upgrade: '${target.title}' served by ${source.displayName}")
                return upgraded
            }
        }

        if (pinned != null) {
            attempt(pinned) {
                if (picked) {
                    (pinned as AddonSource).stream(trackId, request, stereoOnly = pickedMix == MIX_STEREO)
                } else {
                    pinned.stream(trackId, request)
                }
            }
                ?.let { return it.copy(sourceConfigId = pinned.configId) }
        }

        val fallbacks = active.filterNot {
            it.configId == configId || (pickedMix != null && it.kind == SourceKind.YOUTUBE)
        }
        val (fallbackSource, stream) = bestAcross(fallbacks, target, request) ?: return null
        TrackLog.d(TAG, "fallback: '${target.title}' served by ${fallbackSource.displayName}")
        return stream
    }

    /** The stream for a YouTube track from a source the user ranked above YouTube. */
    suspend fun substituteForYouTube(target: TrackMatcher.Target): SourceStream? {
        if (target.title.isBlank() || target.isVideo) return null
        val active = SourceRegistry.activeForPlayback()
        val youtube = active.firstOrNull { it.kind == SourceKind.YOUTUBE } ?: return null
        val request = requestForNow()
        val (source, stream) = bestAcross(rankedAbove(youtube.configId, active), target, request)
            ?: return null
        TrackLog.d(
            TAG,
            "substituted: '${target.title}' served by ${source.displayName} over YouTube" +
                " at ${stream.format.summary}" + if (stream.belowRequest) " (below request)" else "",
        )
        return stream
    }

    /** The audio row an enabled addon holds for [target]. */
    suspend fun addonAudioFor(target: TrackMatcher.Target): Song? {
        if (target.title.isBlank()) return null
        val addons = SourceRegistry.activeForPlayback().filter { it.kind == SourceKind.ADDON }
        if (addons.isEmpty()) return null
        return audioTrackAcross(addons, target)
    }

    /** The same lookup as [addonAudioFor], over [sources] rather than the registry. */
    internal suspend fun audioTrackAcross(
        sources: List<MusicSource>,
        target: TrackMatcher.Target,
    ): Song? = coroutineScope {
        val queries = TrackMatcher.queries(target)
        if (queries.isEmpty()) return@coroutineScope null
        val rank = sources.withIndex().associate { (index, source) -> source to index }
        val request = requestForNow()
        val running: MutableList<Deferred<Pair<MusicSource, Song?>>> = sources.map { source ->
            async {
                source to searchAudioTrack(source, queries, target, request)
            }
        }.toMutableList()
        try {
            while (running.isNotEmpty()) {
                val first = select<Deferred<Pair<MusicSource, Song?>>> {
                    running.forEach { candidate -> candidate.onAwait { candidate } }
                }
                val ready = listOf(first) + running.filter { it !== first && it.isCompleted }
                running.removeAll(ready.toSet())
                val winner = ready
                    .map { it.await() }
                    .filter { it.second != null }
                    .minByOrNull { rank.getValue(it.first) }
                if (winner != null) return@coroutineScope winner.second
            }
            null
        } finally {
            running.forEach { it.cancel() }
        }
    }

    private suspend fun searchAudioTrack(
        source: MusicSource,
        queries: List<String>,
        target: TrackMatcher.Target,
        request: StreamRequest,
    ): Song? {
        for (query in queries) {
            val candidates = attempt(source) {
                source.search(
                    query,
                    limit = MATCH_CANDIDATES,
                    request = request,
                    target = target,
                )
            } ?: return null
            val audio = candidates.filterNot { it.isVideo }
            TrackMatcher.best(audio, target)?.let { return it }
            if (target.isVideo) {
                TrackMatcher.bestOfficialAudioForVideo(audio, target)?.let { return it }
            }
        }
        return null
    }

    /** The addons Direct Source Stream plays from: enabled, inside the connection's ceiling. */
    fun directAddons(): List<MusicSource> {
        val active = SourceRegistry.activeForPlayback()
        val youtube = active.firstOrNull { it.kind == SourceKind.YOUTUBE } ?: return emptyList()
        return rankedAbove(youtube.configId, active).filter { it.kind == SourceKind.ADDON }
    }

    /** The addon copy of a YouTube-queued track, for Direct Source Stream. */
    suspend fun directStream(
        target: TrackMatcher.Target,
        lengthOf: (suspend () -> Int?)? = null,
    ): SourceStream? = coroutineScope {
        if (target.title.isBlank() || target.isVideo) return@coroutineScope null
        val addons = directAddons()
        if (addons.isEmpty()) return@coroutineScope null
        val length = lengthOf?.takeIf { target.durationSec == null }?.let { fetch ->
            async {
                try {
                    fetch()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        }
        val found = try {
            bestAcross(
                addons,
                target,
                requestForNow(),
                strictLength = true,
                requireSharedArtist = target.artist.isNotBlank(),
                driftSec = upgradeSlackSec(),
                lengthLater = length?.let { pending -> { pending.await() } },
                checkFileLength = true,
            )
        } finally {
            length?.cancel()
        }
        val (source, stream) = found ?: return@coroutineScope null
        TrackLog.d(
            TAG,
            "direct: '${target.title}' from ${source.displayName} at ${stream.format.summary}" +
                if (stream.belowRequest) " (below request)" else "",
        )
        stream
    }

    /** The reliable last rung for a source-backed queue item whose chosen stream failed in the. */
    suspend fun youtubeFallback(target: TrackMatcher.Target): SourceStream? {
        if (target.title.isBlank() || target.isVideo) return null
        val youtube = SourceRegistry.activeForPlayback()
            .firstOrNull { it.kind == SourceKind.YOUTUBE }
            ?: return null
        return matchAndStream(
            source = youtube,
            target = target,
            request = StreamRequest.Best,
            strictLength = target.durationSec != null,
            requireSharedArtist = true,
        )?.also {
            TrackLog.d(TAG, "YouTube fallback matched '${target.title}' after its higher-quality source failed")
        }
    }

    /** The copy of [target] held by a source quick enough to ask about *before* the track is. */
    suspend fun prefetchSubstitute(target: TrackMatcher.Target): SourceStream? {
        if (target.title.isBlank() || target.isVideo) return null
        val active = SourceRegistry.activeForPlayback()
        val youtube = active.firstOrNull { it.kind == SourceKind.YOUTUBE } ?: return null
        val quick = rankedAbove(youtube.configId, active).filter { it.kind.worthPrefetching }
        if (quick.isEmpty()) return null
        val (source, stream) = bestAcross(quick, target, requestForNow()) ?: return null
        TrackLog.d(
            TAG,
            "warmed: '${target.title}' from ${source.displayName} at ${stream.format.summary}",
        )
        return stream
    }

    /** A stream that genuinely satisfies the current request. */
    suspend fun upgradeFor(
        target: TrackMatcher.Target,
        playing: StreamFormat? = null,
        servedBy: String? = null,
    ): SourceStream? {
        if (target.title.isBlank() || target.durationSec == null || target.isVideo) return null
        val request = requestForNow()
        val active = SourceRegistry.activeForPlayback()
        val youtube = active.firstOrNull { it.kind == SourceKind.YOUTUBE } ?: return null
        val (source, chosen) = bestAcross(
            rankedAbove(youtube.configId, active).filterNot { it.configId == servedBy },
            target,
            request,
            waitForAll = true,
            strictLength = true,
            requireSharedArtist = true,
            driftSec = upgradeSlackSec(),
        ) { candidate, stream ->
            worthSwapping(stream.format, playing).also { worth ->
                if (!worth) {
                    TrackLog.d(
                        TAG,
                        "${candidate.displayName}'s ${stream.format.summary} isn't worth swapping " +
                            "'${target.title}' off ${playing?.summary ?: "an unmeasured stream"}",
                    )
                }
            }
        } ?: return null
        TrackLog.d(TAG, "upgrade found: '${target.title}' at ${chosen.format.summary} from ${source.displayName}")
        return chosen
    }

    /** The copy of a track about to be downloaded that is worth keeping over YouTube's. */
    suspend fun forDownload(
        target: TrackMatcher.Target,
        request: StreamRequest = requestForDownload(),
        keep: suspend (SourceStream) -> SourceStream? = { it },
        budgetMs: Long? = null,
    ): SourceStream? = coroutineScope {
        val until = budgetMs?.let { System.nanoTime() + it * 1_000_000 }
        if (target.title.isBlank()) return@coroutineScope null
        val wantsLossless = when (request) {
            is StreamRequest.Lossless -> true
            is StreamRequest.Best -> false
            is StreamRequest.Capped -> return@coroutineScope null
        }
        val active = SourceRegistry.activeForDownload()
        val youtubeId = active.firstOrNull { it.kind == SourceKind.YOUTUBE }?.configId
        val ranked = rankedAbove(youtubeId.orEmpty(), active)
        val strictLength = target.durationSec != null

        val bitExact = if (wantsLossless) ranked.filter { it.kind.canServeLossless } else emptyList()
        val elsewhere = ranked - bitExact.toSet()

        var losslessOverBudget: Pair<MusicSource, SourceStream>? = null
        val elsewhereBest = async {
            bestAcross(
                elsewhere,
                target,
                StreamRequest.Best,
                waitForAll = true,
                strictLength = strictLength,
                refine = { _, stream -> keep(stream) },
                timeoutMs = budgetMs,
            ) { source, stream ->
                val ok = wantsLossless || stream.format.isLossless != true
                if (!ok) {
                    TrackLog.d(
                        TAG,
                        "${source.displayName} offered ${stream.format.summary}; " +
                            "more than this download asked for, kept in reserve",
                    )
                    if (losslessOverBudget == null) losslessOverBudget = source to stream
                }
                ok
            }
        }

        val bitExactRuns = bitExact.map { source ->
            source to async {
                matchAndStream(
                    source,
                    target,
                    request,
                    waitForAll = true,
                    strictLength = strictLength,
                )?.let { keep(it) }
            }
        }

        var best: Pair<MusicSource, SourceStream>? = null
        try {
            for ((source, run) in bitExactRuns) {
                val stream = when {
                    run.isCompleted || until == null -> run.await()
                    else -> withTimeoutOrNull(remainingMs(until)) { run.await() }.also {
                        if (it == null && !run.isCompleted) {
                            TrackLog.w(TAG, "${source.displayName} ran out of download lookup time")
                        }
                    }
                } ?: continue
                if (stream.format.isLossless == true || stream.format.isDolbyAtmos) {
                    TrackLog.d(
                        TAG,
                        "download: '${target.title}' from ${source.displayName} at ${stream.format.summary}",
                    )
                    elsewhereBest.cancel()
                    return@coroutineScope stream
                }
                TrackLog.d(
                    TAG,
                    "${source.displayName} offered ${stream.format.summary} to download; not lossless or Dolby",
                )
                if (isBetter(stream.format, best?.second?.format)) best = source to stream
            }
        } finally {
            bitExactRuns.forEach { (_, run) -> run.cancel() }
        }

        elsewhereBest.await()?.let { (source, stream) ->
            if (isBetter(stream.format, best?.second?.format)) best = source to stream
        }
        val lossy = best?.takeIf { beatsYouTubeAac(it.second.format) }
        if (lossy == null) {
            losslessOverBudget?.let { (source, stream) ->
                TrackLog.d(
                    TAG,
                    "download: nothing lossy for '${target.title}' beats YouTube's AAC; " +
                        "keeping ${source.displayName}'s ${stream.format.summary} instead",
                )
                return@coroutineScope stream
            }
        }
        val (winner, chosen) = lossy ?: run {
            best?.let { (source, stream) ->
                TrackLog.d(
                    TAG,
                    "best offered for '${target.title}' is ${source.displayName}'s " +
                        "${stream.format.summary}; taking YouTube's AAC over that",
                )
            }
            return@coroutineScope null
        }
        TrackLog.d(
            TAG,
            "download: '${target.title}' from ${winner.displayName} at ${chosen.format.summary}, " +
                "over YouTube's AAC",
        )
        chosen
    }

    /** Whether a lossy [candidate] is worth keeping as a file over whatever YouTube's own AAC. */
    internal fun beatsYouTubeAac(candidate: StreamFormat): Boolean =
        (candidate.kbps ?: 0) > YOUTUBE_BEST_AAC_KBPS

    /** Whether [candidate] is enough better than [playing] to be worth the break in the audio. */
    internal fun worthSwapping(candidate: StreamFormat, playing: StreamFormat?): Boolean {
        if (playing?.isDolbyAtmos == true && !candidate.isDolbyAtmos) return false
        if (candidate.isLossless == true || candidate.isDolbyAtmos) return true
        val gain = (candidate.kbps ?: return false) - (playing?.kbps ?: return false)
        return gain >= UPGRADE_MIN_GAIN_KBPS
    }

    /** Whether two runtimes are close enough to be the same recording. */
    fun sameRecordingAs(candidateSec: Int?, playingSec: Int?, slackSec: Int = UPGRADE_DRIFT_SEC): Boolean {
        if (candidateSec == null || playingSec == null) return false
        return kotlin.math.abs(candidateSec - playingSec) <= slackSec
    }

    /** How far a replacement's runtime may sit from the playing track's for a mid-song swap. */
    fun upgradeSlackSec(): Int = AppSettings.upgradeLengthSlackSeconds.value

    /** Whether anything outranks YouTube right now. */
    fun canSubstituteForYouTube(): Boolean =
        SourceRegistry.activeForPlayback().indexOfFirst { it.kind == SourceKind.YOUTUBE } > 0

    /** The sources ranked above [configId], in order. */
    private fun rankedAbove(configId: String, active: List<MusicSource>): List<MusicSource> =
        active.indexOfFirst { it.configId == configId }
            .let { if (it < 0) active.size else it }
            .let { active.take(it) }

    /** The best stream the configured [sources] can serve for [target]. */
    internal suspend fun bestAcross(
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
    private suspend fun matchAndStream(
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
    internal fun preferred(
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
    private fun atmosWanted(): Boolean = DeviceCodecs.atmosWanted

    private suspend fun streamBest(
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
    private suspend fun cutShort(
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
    internal fun isBetter(candidate: StreamFormat, current: StreamFormat?): Boolean {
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
    private fun betterOf(current: SourceStream?, candidate: SourceStream): SourceStream =
        if (current == null || isBetter(candidate.format, current.format)) candidate else current

    /** Whether a format has said nothing that rules lossless out. */
    private val StreamFormat.statesNothingLossy: Boolean
        get() = isLossless == null && kbps == null

    /** Runs [block], turning any failure into null and a log line. */
    /** Milliseconds left before [until], a [System.nanoTime] instant; never negative. */
    private fun remainingMs(until: Long): Long =
        ((until - System.nanoTime()) / 1_000_000).coerceAtLeast(0)

    private suspend fun <T> attempt(source: MusicSource, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        TrackLog.w(TAG, "${source.displayName} failed: ${e.javaClass.simpleName}: ${e.message}")
        null
    }

    /** How many answers per query are worth weighing. */
    private const val MATCH_CANDIDATES = 15

    /** How many of the matching rows are worth actually opening. */
    private const val STREAM_ATTEMPTS = 3

    /** How far a stand-in's runtime may sit from the recording asked for. */
    private const val UPGRADE_DRIFT_SEC = 2

    /** How close two runtimes have to be to be the same cut of a song. */
    private const val SAME_RECORDING_SEC = 3

    /** The top of YouTube's own AAC ladder, and so the bar a lossy source has to clear to be. */
    private const val YOUTUBE_BEST_AAC_KBPS = 256

    /** How many kbps a lossy stream has to gain before it earns a seam in the audio. */
    private const val UPGRADE_MIN_GAIN_KBPS = 96
}
