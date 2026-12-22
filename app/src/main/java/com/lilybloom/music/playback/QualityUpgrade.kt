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

/** The second look: a track that started on less than was asked for gets the question asked again,
 * properly, while it plays. */
object QualityUpgrade {

    private const val TAG = "LilyBloom Music"

    /** The marker that distinguishes an upgraded item from the one it replaced. */
    const val MARKER = "q"
    private const val UPGRADED = "hifi"

    /** What a revert tags its rendition with — see [Song.toDirectYouTubeMediaItem]. */
    private const val ORIGINAL = "original"

    /** A track playing on less than was asked for. [inFlight] is the live lookup that lost the race
     * rather than ran out of answers — still running, and worth waiting on rather than repeating. */
    private data class Pending(
        val target: TrackMatcher.Target,
        val inFlight: Deferred<SourceStream?>? = null,
        /** What the listener is actually hearing — the yardstick a lossy candidate is measured
         * against in [SourceResolver.worthSwapping]. */
        val playing: StreamFormat? = null,
        /** The source already serving this track, if known — see [SourceResolver.upgradeFor]'s own
         * `servedBy`. Left out of the second look so a deterministic catalogue isn't asked the
         * same question twice for a rejection it already gave the first time. */
        val servedBy: String? = null,
    )

    private val pending = ConcurrentHashMap<String, Pending>()
    /** A second pass to make after a worthwhile lossy upgrade. The first pass intentionally takes
     * the first source that beats Opus so playback improves quickly; with lossless requested. */
    private val followUps = ConcurrentHashMap<String, Pending>()
    private val forced = ConcurrentHashMap<String, SourceStream>()

    internal fun needsLosslessFollowUp(format: StreamFormat): Boolean =
        SourceResolver.requestForNow() is StreamRequest.Lossless &&
            format.isLossless != true &&
            !format.isDolbyAtmos

    /** Tracks whose upgraded stream is being *proved* rather than played — see
     * [PlaybackService][com.lilybloom.music.playback.PlaybackService]'s audition. */
    private val auditioning = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    fun beginAudition(mediaId: String) {
        auditioning += mediaId
    }

    fun endAudition(mediaId: String) {
        auditioning -= mediaId
    }

    /** Whether the fetch about to happen for [videoId] is an audition, not playback. */
    fun isAuditioning(videoId: String?): Boolean = videoId != null && videoId in auditioning

    /** Upgrades that were found, proved and cached, and then never got to happen because the queue
     * moved on in the last moments before the swap. */
    private val shelved = ConcurrentHashMap<String, SourceStream>()

    /** Keeps a proved-but-unused upgrade for [mediaId] against a return visit. */
    fun shelve(mediaId: String, stream: SourceStream) {
        shelved[mediaId] = stream
        // The answer was yes. Recording it as a settled question is what would
        // stop [couldStillUpgrade] ever offering the track again.
        asked -= mediaId
    }

    /** The upgrade already proved for [mediaId], if one ran out of track. */
    fun shelvedFor(mediaId: String): SourceStream? = shelved[mediaId]

    /** Takes [mediaId]'s upgrade off the shelf — it has happened. Without this the entry outlives
     * the swap it describes, and the next time the listener comes back to the track it is offered
     * again: the item URI already carries the marker. */
    fun unshelve(mediaId: String) {
        shelved.remove(mediaId)
    }

    /** Records that [mediaId] is playing on less than was asked for — whether that is a lossy
     * stream a module handed over, or YouTube's own because no module answered in time. */
    fun settledForLess(
        mediaId: String,
        target: TrackMatcher.Target,
        inFlight: Deferred<SourceStream?>? = null,
        playing: StreamFormat? = null,
        servedBy: String? = null,
    ): Boolean {
        // Not gated on the request being lossless. A source ranked above YouTube can be worth
        // swapping to on bitrate alone — see [SourceResolver.worthSwapping].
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

    /** Stops offering [mediaId] any further upgrades this session — its last one is what killed it.
     * Called from the recovery path; see
     * [PlaybackService][com.lilybloom.music.playback.PlaybackService]. */
    fun refuseUpgrades(mediaId: String) {
        refused += mediaId
        TrackLog.d(TAG, "$mediaId broke on its upgrade; no more swaps for it", about = mediaId)
    }

    /** Tracks that have already had their second look, whether it found anything or not. */
    private val asked = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /** Whether [mediaId] is worth *evaluating* for a second look, given that nothing has resolved
     * it. */
    fun couldStillUpgrade(mediaId: String, uri: Uri?): Boolean {
        if (uri == null || uri.getQueryParameter("v") == null ||
            uri.getQueryParameter("m") == "1"
        ) return false
        // Already upgraded: this *is* the better copy. Except when the listener
        // has asked by hand, where the marker is on a *reverted* item and
        // saying "this is the copy that was chosen" is the very thing being
        // overruled — see [askByHand].
        if (mediaId !in handAsked && uri.getQueryParameter(MARKER) != null) return false
        if (mediaId in asked || mediaId in refused || pending.containsKey(mediaId)) return false
        // Direct Source Stream never swaps an addon's answer on its own. A track
        // it had to start on YouTube is still looked for, as it is with the
        // setting off. Asking by hand always works: that is the listener
        // overruling the copy, not a background hunt.
        if (mediaId !in handAsked && DirectSourceGate.isActive() && !StreamChoice.isYouTube(mediaId)) {
            return false
        }
        // Same widening as [settledForLess]: a track playing off the cache is
        // worth a second look whenever anything outranks YouTube, not only
        // when lossless was asked for.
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
        // [asked] is set only on the two *verdicts* below, not on adoption. Both are facts about
        // the bytes on disk and the row that queued them, neither changes while the track plays,
        // and neither is worth re-deciding every five seconds.
        if (NerdStats.isLosslessMime(playingMime) || NerdStats.isDolbyAtmosMime(playingMime)) {
            asked += mediaId
            // The codec is named because this line is a dead end — the track is
            // in [asked] by now and will never be offered an upgrade again — and
            // without it there is no way to tell a correct verdict from one
            // reached on the previous track's format.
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

    /** Looks for a stream that actually satisfies the request, for a track already playing. The
     * track stays in [NerdStats.racingLossless] when this returns a stream — the caller ends it
     * once the swap has landed or been given up on. */
    /** Computes the duration to match against during an upgrade. When runtime decoder duration
     * differs severely from the known catalogue duration (e.g. a 3:29 video edit playing for a
     * 5:02 album track). */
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
        /** Whether the search got as far as an answer, as opposed to being cancelled on its way to
         * one. The difference is the whole of what [asked] is allowed to mean. */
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
            // The lookup that was still running when the fallback won the race gets first refusal:
            // what it returns is the stream that would have played with no seam at all had it been
            // a few seconds quicker.
            waiting.inFlight?.let { lookup ->
                val late = runCatching { lookup.await() }.getOrNull()
                val slack = SourceResolver.upgradeSlackSec()
                val sameLength = late != null &&
                    SourceResolver.sameRecordingAs(late.durationSec, effectiveDurationSec, slack)
                // The live lookup logs "substituted … at <format>" on finding
                // this, so a refusal that said nothing read as a swap that had
                // happened. Named, with both runtimes and the bar between them.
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
            // It finished with nothing better, so the question gets asked
            // again from scratch — this time waiting on every module, which is
            // what the live path could not afford to do. The source already
            // serving the track is left out — see [SourceResolver.upgradeFor].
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
                // The question has now been asked, whatever the answer. Leaving it pending would
                // re-run the whole search on every pause and resume, and leaving it out of [asked]
                // would let [adoptUnresolved] offer the same track again at the next progress
                pending.remove(mediaId)
                asked += mediaId
            }
            // Otherwise the search was cancelled — the queue moved on while it was still running —
            // and *nothing was learned*. The track is left exactly as it was found: still pending,
            // still worth asking about if the listener comes back to it.
            if (found == null) NerdStats.onLosslessRaceEnd(mediaId)
        }
    }

    /** A fresh play of [mediaId] has begun on [uri] — re-open a verdict that no longer describes
     * what is playing. */
    fun onPlaybackStarted(mediaId: String, rendition: String?) {
        if (rendition != null) return
        asked -= mediaId
    }

    /** Whether [mediaId] is *known* to be playing YouTube's own copy, so the player menu should
     * offer to upgrade it rather than to revert it. */
    fun isKnownToBePlayingYouTubesOwn(
        mediaId: String,
        rendition: String?,
        cachedOrigin: AudioCache.Origin? = null,
    ): Boolean {
        if (rendition != null) return false
        if (StreamChoice.of(mediaId) != null) return !StreamChoice.isSubstitute(mediaId)
        return cachedOrigin == AudioCache.Origin.YOUTUBE
    }

    /** Test seam. [couldStillUpgrade] cannot answer this on its own — it also consults
     * [SourceResolver.canSubstituteForYouTube], which needs a populated registry. */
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
        // A request made by hand is about the track the listener was listening
        // to. Once the queue has moved off it there is nothing left to honour,
        // and an exemption that outlived its moment would let the next visit to
        // the track re-run a search that has already been answered.
        handAsked -= mediaId
        NerdStats.onLosslessRaceEnd(mediaId)
    }

    /** Tracks the listener has asked to upgrade themselves. The one exemption from
     * [couldStillUpgrade]'s marker rule, and it needs to be an exemption rather than a rewritten
     * item. */
    private val handAsked = java.util.Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /** Re-opens the upgrade question for [mediaId] because the listener asked it — the player
     * menu's "Upgrade quality", see
     * [PlaybackService.upgradeQualityNow][com.lilybloom.music.playback.PlaybackService]. */
    fun askByHand(mediaId: String) {
        handAsked += mediaId
        asked -= mediaId
        refused -= mediaId
    }

    /** Abandons the second look for every track at once, because the player all of it was about is
     * gone. */
    fun forgetLastSession() {
        // Via [forget] rather than by clearing the maps, so a track still being
        // auditioned or still holding a live lookup is torn down properly — and
        // so the badge for it goes out with it.
        (pending.keys + followUps.keys + forced.keys + shelved.keys + auditioning).forEach(::forget)
        asked.clear()
        refused.clear()
    }

    /** The quality ceiling just dropped — Settings, a move onto mobile data, or the watch taking
     * the music. Everything here that was found, or is still being looked for, under the old one
     * stops counting. */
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

    // ── Handing the stream to the player ────────────────────────────────────

    /** Parks [stream] for [mediaId], to be picked up when the item is reopened. */
    fun force(mediaId: String, stream: SourceStream) {
        forced[mediaId] = stream
    }

    /** Re-arms the lossless pass only after the lossy stream has actually swapped in. A failed
     * audition must leave the original search as the last word rather than triggering a second
     * interruption attempt. */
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
        // This marker is always appended by this method, so retaining the URI
        // as text avoids reparsing an otherwise opaque custom URI and keeps
        // the generation logic usable in plain JVM tests.
        val markerStart = "&$MARKER="
        val previous = uri.substringAfter(markerStart, missingDelimiterValue = "")
            .substringBefore('&')
            .ifBlank { null }
            // The rendition a revert installed is not a generation of upgrade to count from — it
            // is the thing being upgraded away from.
            ?.takeUnless { it == ORIGINAL }
        val previousGeneration = previous
            ?.removePrefix("$UPGRADED-")
            ?.toIntOrNull()
            ?: 1
        val tag = if (previous == null) UPGRADED else "$UPGRADED-${previousGeneration + 1}"
        // Upgrade markers are appended by this method and are always the final
        // parameter. Replacing rather than duplicating it matters: Android
        // returns the first duplicate, which would send the second stream back
        // into the first upgrade's cache entry.
        return uri.substringBefore(markerStart)
            // The one parameter that has to be dropped rather than carried over.
            .replace("&$DIRECT_YOUTUBE_PARAMETER=1", "") + "$markerStart$tag"
    }

    /** The suffix that keeps an upgraded track's bytes off the copy it replaced — see
     * [AudioCache]'s key factory for why sharing one entry between two renditions corrupts both. */
    fun cacheTag(uri: Uri): String? = uri.getQueryParameter(MARKER)
}
