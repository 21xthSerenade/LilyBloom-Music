package com.lilybloom.music.playback

import android.net.Uri
import android.util.Log
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.data.sources.StreamRequest
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.Deferred
import java.util.concurrent.ConcurrentHashMap

/** The second look: a track that started on less than was asked for gets the question. */
object QualityUpgrade {

    private const val TAG = "LilyBloom Music"

    /** The marker that distinguishes an upgraded item from the one it replaced. */
    const val MARKER = "q"
    private const val UPGRADED = "hifi"

    /** What a revert tags its rendition with — see [Song.toDirectYouTubeMediaItem]. */
    private const val ORIGINAL = "original"

    /** A track playing on less than was asked for. */
    private data class Pending(
        val target: TrackMatcher.Target,
        val inFlight: Deferred<SourceStream?>? = null,
        /** What the listener is actually hearing — the yardstick a lossy candidate is measured. */
        val playing: StreamFormat? = null,
        /** The source already serving this track, if known. */
        val servedBy: String? = null,
    )

    private val pending = ConcurrentHashMap<String, Pending>()
    /** A second pass to make after a worthwhile lossy upgrade. */
    private val followUps = ConcurrentHashMap<String, Pending>()
    private val forced = ConcurrentHashMap<String, SourceStream>()

    internal fun needsLosslessFollowUp(format: StreamFormat): Boolean =
        SourceResolver.requestForNow() is StreamRequest.Lossless &&
            format.isLossless != true &&
            !format.isDolbyAtmos

    /** Tracks whose upgraded stream is being *proved* rather than played. */
    private val auditioning = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    fun beginAudition(mediaId: String) {
        auditioning += mediaId
    }

    fun endAudition(mediaId: String) {
        auditioning -= mediaId
    }

    /** Whether the fetch about to happen for [videoId] is an audition, not playback. */
    fun isAuditioning(videoId: String?): Boolean = videoId != null && videoId in auditioning

    /** Upgrades that were found, proved and cached. */
    private val shelved = ConcurrentHashMap<String, SourceStream>()

    /** Keeps a proved-but-unused upgrade for [mediaId] against a return visit. */
    fun shelve(mediaId: String, stream: SourceStream) {
        shelved[mediaId] = stream
        asked -= mediaId
    }

    /** The upgrade already proved for [mediaId], if one ran out of track. */
    fun shelvedFor(mediaId: String): SourceStream? = shelved[mediaId]

    /** Takes [mediaId]'s upgrade off the shelf — it has happened. */
    fun unshelve(mediaId: String) {
        shelved.remove(mediaId)
    }

    /** Records that [mediaId] is playing on less than was asked for. */
    fun settledForLess(
        mediaId: String,
        target: TrackMatcher.Target,
        inFlight: Deferred<SourceStream?>? = null,
        playing: StreamFormat? = null,
        servedBy: String? = null,
    ): Boolean {
        if (target.title.isBlank() || target.isVideo ||
            mediaId in refused ||
            !SourceResolver.canSubstituteForYouTube()
        ) {
            inFlight?.cancel()
            return false
        }
        pending[mediaId] = Pending(target, inFlight, playing, servedBy)
        NerdStats.onLosslessRaceStart(mediaId)
        TrackLog.d(
            TAG,
            if (inFlight != null) {
                "'${target.title}' started on the fallback; its lookup is still running"
            } else {
                "below request for '${target.title}'; will look again during playback"
            },
            about = mediaId,
        )
        return true
    }

    /** Whether [mediaId] is worth a second look — and hasn't already had one. */
    fun isPending(mediaId: String?) = mediaId != null && pending.containsKey(mediaId)

    /** Tracks whose upgrade broke the playback it was supposed to improve. */
    private val refused = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /** Stops offering [mediaId] any further upgrades this session. */
    fun refuseUpgrades(mediaId: String) {
        refused += mediaId
        TrackLog.d(TAG, "$mediaId broke on its upgrade; no more swaps for it", about = mediaId)
    }

    /** Tracks that have already had their second look, whether it found anything or not. */
    private val asked = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /** Whether [mediaId] is worth *evaluating* for a second look. */
    fun couldStillUpgrade(mediaId: String, uri: Uri?): Boolean {
        if (uri == null || uri.getQueryParameter("v") == null ||
            uri.getQueryParameter("m") == "1"
        ) return false
        if (mediaId !in handAsked && uri.getQueryParameter(MARKER) != null) return false
        if (mediaId in asked || mediaId in refused || pending.containsKey(mediaId)) return false
        if (mediaId !in handAsked && DirectSourceGate.isActive() && !StreamChoice.isYouTube(mediaId)) {
            return false
        }
        return SourceResolver.canSubstituteForYouTube()
    }

    /** Marks a track that is playing without ever having been resolved. */
    fun adoptUnresolved(
        mediaId: String,
        uri: Uri,
        target: TrackMatcher.Target,
        playingMime: String?,
        playing: StreamFormat?,
    ): Boolean {
        if (!couldStillUpgrade(mediaId, uri)) return false
        if (NerdStats.isLosslessMime(playingMime) || NerdStats.isDolbyAtmosMime(playingMime)) {
            asked += mediaId
            TrackLog.d(
                TAG,
                "'${target.title}' is already playing $playingMime from cache; no second look needed",
                about = mediaId,
            )
            return false
        }
        if (target.title.isBlank()) {
            asked += mediaId
            return false
        }
        pending[mediaId] = Pending(target, inFlight = null, playing = playing)
        NerdStats.onLosslessRaceStart(mediaId)
        TrackLog.d(
            TAG,
            "'${target.title}' is playing ${playing?.summary ?: "an unmeasured stream"} from cache " +
                "and was never resolved; looking for a better copy",
            about = mediaId,
        )
        return true
    }

    /** Looks for a stream that actually satisfies the request, for a track already playing. */
    /** Computes the duration to match against during an upgrade. */
    fun effectiveTargetDuration(expectedSec: Int?, playingSec: Int?): Int? {
        return if (expectedSec != null && playingSec != null &&
            TrackMatcher.isSevereMismatch(expectedSec, playingSec)
        ) {
            expectedSec
        } else {
            playingSec ?: expectedSec
        }
    }

    suspend fun lookAgain(mediaId: String, playingDurationSec: Int?): SourceStream? {
        val waiting = pending[mediaId] ?: return null
        var found: SourceStream? = null
        /** Whether the search got as far as an answer. */
        var answered = false
        val expectedSec = waiting.target.durationSec
        val effectiveDurationSec = effectiveTargetDuration(expectedSec, playingDurationSec)
        if (expectedSec != null && playingDurationSec != null &&
            TrackMatcher.isSevereMismatch(expectedSec, playingDurationSec)
        ) {
            TrackLog.w(
                TAG,
                "playing duration ($playingDurationSec s) drifted severely from catalogue duration ($expectedSec s); preserving catalogue duration for upgrade",
                about = mediaId,
            )
        }
        return try {
            waiting.inFlight?.let { lookup ->
                val late = runCatching { lookup.await() }.getOrNull()
                val slack = SourceResolver.upgradeSlackSec()
                val sameLength = late != null &&
                    SourceResolver.sameRecordingAs(late.durationSec, effectiveDurationSec, slack)
                if (late != null && !sameLength) {
                    TrackLog.d(
                        TAG,
                        "'${waiting.target.title}': the live lookup's ${late.format.summary} runs " +
                            "${late.durationSec ?: "?"}s against ${effectiveDurationSec ?: "?"}s playing, " +
                            "outside the ±${slack}s tolerance; searching again",
                        about = mediaId,
                    )
                }
                if (late != null && sameLength &&
                    SourceResolver.worthSwapping(late.format, waiting.playing)
                ) {
                    found = late
                    if (needsLosslessFollowUp(late.format)) {
                        followUps[mediaId] = waiting.copy(
                            target = waiting.target.copy(durationSec = effectiveDurationSec),
                            inFlight = null,
                            playing = late.format,
                            servedBy = late.sourceConfigId,
                        )
                    }
                    answered = true
                    return late
                }
            }
            SourceResolver.upgradeFor(
                waiting.target.copy(durationSec = effectiveDurationSec),
                playing = waiting.playing,
                servedBy = waiting.servedBy,
            ).also {
                found = it
                if (it != null && needsLosslessFollowUp(it.format)) {
                    followUps[mediaId] = waiting.copy(
                        target = waiting.target.copy(durationSec = effectiveDurationSec),
                        inFlight = null,
                        playing = it.format,
                        servedBy = it.sourceConfigId,
                    )
                }
                answered = true
            }
        } finally {
            if (answered) {
                pending.remove(mediaId)
                asked += mediaId
            }
            if (found == null) NerdStats.onLosslessRaceEnd(mediaId)
        }
    }

    /** A fresh play of [mediaId] has begun on [uri]. */
    fun onPlaybackStarted(mediaId: String, rendition: String?) {
        if (rendition != null) return
        asked -= mediaId
    }

    /** Whether [mediaId] is *known* to be playing YouTube's own copy. */
    fun isKnownToBePlayingYouTubesOwn(
        mediaId: String,
        rendition: String?,
        cachedOrigin: AudioCache.Origin? = null,
    ): Boolean {
        if (rendition != null) return false
        if (StreamChoice.of(mediaId) != null) return !StreamChoice.isSubstitute(mediaId)
        return cachedOrigin == AudioCache.Origin.YOUTUBE
    }

    /** Test seam. */
    internal fun hasAnsweredFor(mediaId: String): Boolean = mediaId in asked

    /** Test seam: puts [mediaId] in the state a completed second look leaves it. */
    internal fun markAnsweredForTest(mediaId: String) {
        asked += mediaId
    }

    /** Abandons the second look for [mediaId] — the queue has moved on. */
    fun forget(mediaId: String) {
        pending.remove(mediaId)?.inFlight?.cancel()
        followUps.remove(mediaId)?.inFlight?.cancel()
        forced.remove(mediaId)
        shelved.remove(mediaId)
        auditioning -= mediaId
        handAsked -= mediaId
        NerdStats.onLosslessRaceEnd(mediaId)
    }

    /** Tracks the listener has asked to upgrade themselves. */
    private val handAsked = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /** Re-opens the upgrade question for [mediaId] because the listener asked it. */
    fun askByHand(mediaId: String) {
        handAsked += mediaId
        asked -= mediaId
        refused -= mediaId
    }

    /** Abandons the second look for every track at once. */
    fun forgetLastSession() {
        (pending.keys + followUps.keys + forced.keys + shelved.keys + auditioning).forEach(::forget)
        asked.clear()
        refused.clear()
    }

    /** The quality ceiling just dropped — Settings, a move onto mobile data. */
    fun onCeilingLowered(keep: Set<String>, permitted: (SourceStream) -> Boolean) {
        pending.replaceAll { _, waiting ->
            waiting.inFlight?.cancel()
            waiting.copy(inFlight = null)
        }
        followUps.values.forEach { it.inFlight?.cancel() }
        followUps.clear()
        shelved.entries.removeIf { !permitted(it.value) }
        forced.entries.removeIf { (mediaId, stream) -> mediaId !in keep && !permitted(stream) }
    }

    /** Parks [stream] for [mediaId], to be picked up when the item is reopened. */
    fun force(mediaId: String, stream: SourceStream) {
        forced[mediaId] = stream
    }

    /** Re-arms the lossless pass only after the lossy stream has actually swapped in. */
    fun continueAfterLossySwap(mediaId: String): Boolean {
        val next = followUps.remove(mediaId) ?: return false
        pending[mediaId] = next
        asked -= mediaId
        NerdStats.onLosslessRaceStart(mediaId)
        return true
    }

    /** The upgraded stream for a request carrying the [MARKER], or null. */
    fun forcedStream(uri: Uri): SourceStream? {
        if (uri.getQueryParameter(MARKER)?.startsWith(UPGRADED) != true) return null
        return uri.getQueryParameter("v")?.let(forced::get)
    }

    /** The same URI, marked so Media3 rebuilds it and each upgrade gets its own cache entry. */
    fun upgradedUri(uri: String): String {
        val markerStart = "&$MARKER="
        val previous = uri.substringAfter(markerStart, missingDelimiterValue = "")
            .substringBefore('&')
            .ifBlank { null }
            ?.takeUnless { it == ORIGINAL }
        val previousGeneration = previous
            ?.removePrefix("$UPGRADED-")
            ?.toIntOrNull()
            ?: 1
        val tag = if (previous == null) UPGRADED else "$UPGRADED-${previousGeneration + 1}"
        return uri.substringBefore(markerStart)
            .replace("&$DIRECT_YOUTUBE_PARAMETER=1", "") + "$markerStart$tag"
    }

    /** The suffix that keeps an upgraded track's bytes off the copy it replaced. */
    fun cacheTag(uri: Uri): String? = uri.getQueryParameter(MARKER)
}
