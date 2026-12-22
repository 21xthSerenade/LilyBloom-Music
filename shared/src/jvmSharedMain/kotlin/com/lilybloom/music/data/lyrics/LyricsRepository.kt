package com.lilybloom.music.data.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Where the player gets its lyrics.
 *
 * Sources tried in [order] — the user's own priority list in Settings,
 * defaulting to [LyricsSource.offered]; a [hidden][LyricsSource.hidden] one is
 * never asked, whatever the saved settings say:
 *
 *  - [LrcRed] — Apple Music TTML filed by ISRC, and the catalogue
 *    [BiniLyrics] itself answers from.
 *  - [BetterLyrics] and [BiniLyrics] — Apple Music TTML,
 *    per-syllable, from independent hosts so one having a bad day
 *    doesn't cost the timing.
 *  - [LyricsPlus] — the YouLy+ backend; finest timing of the lot, flakiest hosting.
 *  - [SimpMusicLyrics] — keyed on the video id, so it can't fetch the wrong edit.
 *  - [Unison] — contributed rather than licensed; thin, and occasionally the
 *    only place a track exists.
 *  - [LrcLib], [KuGou] — line-synced only, but between them
 *    almost always up, and [KuGou] carries a lot that the others don't.
 *  - [NetEase] — line-synced, behind [LrcLib] and ahead of [Genius], for the
 *    Japanese, Korean and Chinese catalogue the others miss.
 *
 * Every enabled source is asked *at the same time*, but their answers are
 * taken in [order]: the loop awaits them one at a time in that sequence, so a
 * lower-priority source finishing first never preempts one still pending
 * ahead of it. Asked one after another instead, a miss on each source would
 * cost its own round trip before the next was even tried, and a track with no
 * lyrics anywhere would spend the best part of a minute finding that out with
 * eight of them. Run together, a miss costs whatever the slowest one needed
 * to still be waited on took.
 *
 * A word-timed answer wins outright. Failing that, a line-timed one is taken
 * from the highest-priority source that had it — better a whole line lighting
 * up in sync than the right animation on lyrics that don't exist.
 *
 * ### Matching on the recording
 *
 * Everything above matches a *name*, and a name is ambiguous in a way that
 * matters: a single and its album cut share a title, an artist and very nearly
 * a length, and routinely differ in the words. An ISRC names one recording and
 * settles it. Two sources accept one — [BiniLyrics] and [LyricsPlus] — and
 * [BiniLyrics] is also the one that hands them out, reporting the ISRC of
 * whatever its own search matched.
 *
 * So the recording is settled *before* anybody is asked for words: one small
 * search against [BiniLyrics], whose answer is a name every other source can
 * use. It costs a round trip at the head of the lookup, which is why it is
 * capped at [IDENTIFY_TIMEOUT_MS] and why its result is kept against the video
 * id — a track asked about twice pays for this once. A downloaded or local file
 * can skip it entirely: its own tags name the recording, which is what the
 * [isrc] parameter is for.
 *
 * Only run when the user has [LyricsSource.BINI_LYRICS] enabled. It is a
 * request to a third party like any other, and a source somebody has turned off
 * is a source this app does not contact — not even for something it would only
 * use to help the sources they left on.
 */
object LyricsRepository {

    /** Lyrics, and which source they turned out to come from. */
    data class Result(val source: LyricsSource, val lines: List<LyricLine>)

    /**
     * [sources] is the user's pick from Settings; anything not in it is not
     * contacted at all. An empty set means no lyrics, which is the same answer
     * as switching the feature off. [order] is tried first-to-last; a source
     * missing from it (an upgrade that added one after the order was last
     * saved) falls in after everything named, in [LyricsSource]'s own order.
     *
     * [prioritizeSyllableSync] decides what happens once *something* has come
     * back: off, the highest-priority source's own answer is taken as-is,
     * word-synced or not — priority is priority, and second-guessing it with
     * more network calls after it has already answered is not what "first"
     * was supposed to mean. On, a merely line-synced answer is kept only as a
     * fallback, and the search keeps going through the rest of [order] for a
     * word-synced one, taking the top-priority source that has one.
     */
    suspend fun lyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
        isrc: String? = null,
        /** Called from the provider job itself, including for lazily-started providers. */
        onSourceStarted: ((LyricsSource) -> Unit)? = null,
        /**
         * Reports a completed provider attempt. A null result is a genuine miss;
         * a cancelled race loser is deliberately not reported as one.
         */
        onSourceResult: ((LyricsSource, Result?) -> Unit)? = null,
        /** Lets callers turn a cancelled race loser back into "not fetched". */
        onSourceCancelled: ((LyricsSource) -> Unit)? = null,
    ): Result? = coroutineScope {
        val sequence = sequence(sources, order)

        // One cache for every surface: the island prefetches the queue
        // neighbours while a track plays, and the player, lock screen and
        // lyric video then land on that same answer in the same frame as
        // the artwork instead of starting their own race at the skip.
        // Keyed by the exact ask (track, enabled sources in order,
        // syllable preference) so a source the listener switched off is
        // never served back from memory. Hits only: a miss may be a
        // stated-duration mismatch on a prefetch and must not block the
        // real fetch when the track arrives.
        val cacheKey = cacheKey(videoId, sequence, prioritizeSyllableSync)
        if (cacheKey != null) {
            results[cacheKey]?.let { cached ->
                onSourceStarted?.invoke(cached.source)
                onSourceResult?.invoke(cached.source, cached)
                return@coroutineScope cached
            }
        }

        // Every source but [SimpMusicLyrics] is asked for a name, and
        // YouTube's is not the name anyone catalogued. Cleaned once, here,
        // rather than by whichever source thought to do it for itself.
        val searchTitle = title.forLyricsSearch()
        val searchArtist = artist.artistForLyricsSearch()

        // Settled before anyone is asked for words, so every source that can
        // name the recording does. What the caller knows beats what we worked
        // out last time, and both beat asking again.
        val known = isrc?.takeIf { it.isNotBlank() } ?: isrcs[videoId]
        val hit = if (known == null) {
            identify(videoId, searchTitle, searchArtist, durationMs, album, sequence)
        } else {
            null
        }
        val recording = known ?: hit?.isrc?.takeIf { it.isNotBlank() }
        val documents = SharedDocuments(this)

        // Genius is a plain text web scraper. To preserve bandwidth and avoid rate-limiting,
        // it starts lazily and is only contacted if all higher-priority synced sources miss.
        val racing: List<Pair<LyricsSource, Deferred<Result?>>> = sequence.map { source ->
            val startMode = if (source == LyricsSource.GENIUS) kotlinx.coroutines.CoroutineStart.LAZY else kotlinx.coroutines.CoroutineStart.DEFAULT
            source to async(Dispatchers.IO, start = startMode) {
                onSourceStarted?.invoke(source)
                try {
                    // A source is several calls deep in places (search, then
                    // the document), and each call already has its own short
                    // deadline — but stacked they could still hold the panel
                    // empty long after the fallbacks behind it answered. Cap
                    // the whole attempt: a mirror that has not produced words
                    // by then is treated as a miss, not waited out.
                    val found = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                        fetch(
                            source,
                            videoId,
                            searchTitle,
                            searchArtist,
                            durationMs,
                            album,
                            recording,
                            hit,
                            documents::get,
                        )
                    }?.let { result(source, it) }
                    onSourceResult?.invoke(source, found)
                    found
                } catch (cancelled: CancellationException) {
                    onSourceCancelled?.invoke(source)
                    throw cancelled
                } catch (_: Exception) {
                    onSourceResult?.invoke(source, null)
                    null
                }
            }
        }

        try {
            pick(
                racing.map { (source, job) -> source to suspend { job.await() } },
                prioritizeSyllableSync,
                durationMs,
            ).also { picked ->
                if (cacheKey != null && picked != null) results[cacheKey] = picked
            }
        } finally {
            // Whoever lost the race is no longer worth waiting on, and
            // coroutineScope will not return while they are still running.
            racing.forEach { it.second.cancel() }
            documents.cancel()
        }
    }

    /** The sources one ask actually contacts, in the order it takes them. */
    private fun sequence(
        sources: Set<LyricsSource>,
        order: List<LyricsSource>,
    ): List<LyricsSource> = (order + LyricsSource.offered)
        .distinct()
        .filter { it in sources && !it.hidden }

    private fun cacheKey(
        videoId: String,
        sequence: List<LyricsSource>,
        prioritizeSyllableSync: Boolean,
    ): String? = if (videoId.isEmpty()) {
        null
    } else {
        "$videoId|${sequence.joinToString(",") { it.name }}|$prioritizeSyllableSync"
    }

    /**
     * The settled answer for this exact ask, if one is already in
     * hand, without starting a lookup: the lock screen swaps a track
     * in the frame it is asked for when a neighbour prefetch or the
     * player already found the words, instead of holding the old
     * song while a coroutine round trip re-reads this same map.
     * A miss here says nothing; [lyrics] is still the way to ask.
     */
    fun cached(
        videoId: String,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
    ): Result? = cacheKey(videoId, sequence(sources, order), prioritizeSyllableSync)
        ?.let { results[it] }

    /**
     * The first word-synced result in [racing] order; failing that, the first
     * line-synced one; failing that, the first plain one. Without
     * [prioritizeSyllableSync], the first timed result wins outright.
     *
     * Plain and line-synced are kept apart: a plain result that happened to
     * arrive first must not shadow a line-synced one further down the order.
     * A timed result whose stamps cannot fit [durationMs] is kept apart too,
     * behind every answer that does fit — see [fitsTrack].
     */
    internal suspend fun pick(
        racing: List<Pair<LyricsSource, suspend () -> Result?>>,
        prioritizeSyllableSync: Boolean,
        durationMs: Long = 0L,
    ): Result? {
        var lineSynced: Result? = null
        // Timed answers whose stamps cannot belong to the track being played
        // — a cover, a different edit, another recording entirely. Kept only
        // as a last resort: taken at face value they are the lyrics that run
        // ahead of the singing or trail behind it, and a source further down
        // the order with stamps that fit the track is the better answer.
        // They still beat plain text: the words are usually the right song's,
        // and the player's timing offset can pull them into place.
        var wordSyncedImplausible: Result? = null
        var lineSyncedImplausible: Result? = null
        var plain: Result? = null
        for ((source, await) in racing) {
            // Plain text is only worth fetching when nothing timed that fits
            // the track has answered; an implausible timed answer does not
            // count, so Genius still gets asked behind one.
            if ((lineSynced ?: plain) != null && source == LyricsSource.GENIUS) continue

            val found = runCatching { await() }.getOrNull() ?: continue
            val plausible = fitsTrack(found.lines, durationMs)
            when {
                found.lines.any { it.isWordSynced } ->
                    if (plausible) return found
                    else if (wordSyncedImplausible == null) wordSyncedImplausible = found
                found.lines.any { it.timeMs > 0 } -> when {
                    !plausible ->
                        if (lineSyncedImplausible == null) lineSyncedImplausible = found
                    !prioritizeSyllableSync -> return found
                    lineSynced == null -> lineSynced = found
                }
                plain == null -> plain = found
            }
        }
        return lineSynced ?: wordSyncedImplausible ?: lineSyncedImplausible ?: plain
    }

    /**
     * Whether timed [lines] can belong to a track of [durationMs].
     *
     * The providers that search by name already refuse candidates whose
     * filed length is far from the track's, but the ones that answer by name
     * alone — or a search that matched a cover — hand back stamps for a
     * recording of a different length, and nothing downstream could tell.
     * The stamps themselves can: lyrics that run well past the end of the
     * track, or that finish before the track is half over, are timed for
     * something else. A long outro is allowed for; a different edit is not.
     * Unknown duration judges nothing.
     */
    internal fun fitsTrack(lines: List<LyricLine>, durationMs: Long): Boolean {
        if (durationMs <= 0) return true
        val lastMs = lines.maxOfOrNull { line ->
            maxOf(
                line.timeMs,
                line.sungUntilMs ?: 0L,
                line.words.maxOfOrNull { it.endMs } ?: 0L,
                line.background?.timeMs ?: 0L,
            )
        } ?: return false
        if (lastMs <= 0L) return true
        if (lastMs > durationMs + OVERRUN_TOLERANCE_MS) return false
        if (durationMs > LONG_TRACK_MS && lastMs < durationMs * MIN_COVERAGE_NUM / MIN_COVERAGE_DEN) {
            return false
        }
        return true
    }

    /** How far past the track's end the last stamp may sit and still fit. */
    private const val OVERRUN_TOLERANCE_MS = 15_000L

    /** Below this, finishing early is an outro, not a different recording. */
    private const val LONG_TRACK_MS = 90_000L

    /** The last stamp must reach at least this fraction of a long track. */
    private const val MIN_COVERAGE_NUM = 11L
    private const val MIN_COVERAGE_DEN = 20L

    /** Longest one source may take before it counts as a miss. */
    private const val SOURCE_TIMEOUT_MS = 10_000L

    private suspend fun fetch(
        source: LyricsSource,
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        isrc: String?,
        /** What [identify] already found, where it ran; saves a second search. */
        hit: BiniLyrics.Hit?,
        /** Fetches a document once per lookup, however many sources want it. */
        get: suspend (String) -> String?,
    ): List<LyricLine>? {
        val found = when (source) {
            LyricsSource.LRC_RED -> LrcRed.lyrics(title, artist, durationMs, isrc, get)
            LyricsSource.BETTER_LYRICS -> BetterLyrics.lyrics(title, artist, durationMs, album)
            LyricsSource.BETTER_LYRICS_PORTATO -> BetterLyrics.portato(title, artist, durationMs, album)
            LyricsSource.LYRICS_PLUS -> LyricsPlus.lyrics(title, artist, durationMs, album, isrc)
            LyricsSource.BINI_LYRICS ->
                (hit?.let { BiniLyrics.lyricsFor(it, get) }
                    ?: BiniLyrics.lyrics(title, artist, durationMs, album, isrc, get))
                    ?.also { remember(videoId, it.isrc) }
                    ?.lines
            LyricsSource.UNISON -> Unison.lyrics(title, artist, durationMs, album)
            LyricsSource.SIMP_MUSIC -> SimpMusicLyrics.lyrics(videoId, durationMs)
            LyricsSource.YOUTUBE_TRANSCRIPT -> YouTubeTranscriptLyrics.lyrics(videoId)
            LyricsSource.YOUTUBE_MUSIC -> YouTubeMusicLyrics.lyrics(videoId)
            LyricsSource.LRCLIB -> LrcLib.lyrics(title, artist, durationMs)
            LyricsSource.NETEASE -> NetEase.lyrics(title, artist, durationMs)
            LyricsSource.KUGOU -> KuGou.lyrics(title, artist, durationMs, album)
            LyricsSource.MEGALOBIZ -> Megalobiz.lyrics(title, artist)
            LyricsSource.GENIUS -> Genius.lyrics(title, artist)
        }
        // An instrumental's "pure music, please enjoy" is no lyrics, whoever relays it.
        return found?.takeUnless(KuGou::isInstrumentalNotice)
    }

    /**
     * Whichever source won, its lines get the same last pass: the answering
     * vocal split off the lead so it can be drawn under it. Done here rather
     * than in each parser because most of them write it as a bracket and only
     * [TtmlLyrics] knows it structurally — [withBackgroundVocals] leaves that
     * one's own split alone.
     */
    private fun result(source: LyricsSource, lines: List<LyricLine>) =
        Result(source, lines.withBackgroundVocals())

    /**
     * Longest the lookup will wait to find out which recording this is.
     *
     * Short on purpose. Knowing the recording makes every match better, but not
     * knowing it only puts things back where they were a release ago, and a
     * lyrics panel sitting empty because one host is having a slow morning is a
     * worse failure than a fuzzy match.
     */
    private const val IDENTIFY_TIMEOUT_MS = 2_500L

    /**
     * The one request made before the race: which recording is this?
     *
     * Skipped entirely when the source that answers it is switched off, and
     * given up on rather than waited out — see [IDENTIFY_TIMEOUT_MS]. What it
     * finds is remembered, so a track pays for this once rather than once per
     * lookup, and the hit is handed back so [BiniLyrics] need not search twice.
     */
    private suspend fun identify(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        sequence: List<LyricsSource>,
    ): BiniLyrics.Hit? {
        if (LyricsSource.BINI_LYRICS !in sequence) return null
        val hit = withTimeoutOrNull(IDENTIFY_TIMEOUT_MS) {
            runCatching { BiniLyrics.identify(title, artist, durationMs, album) }.getOrNull()
        }
        if (hit == null) return null
        remember(videoId, hit.isrc)
        return hit
    }

    /** How many recordings to keep in hand; see [isrcs]. */
    private const val REMEMBERED = 100

    /**
     * The recording behind a video id, once something has worked it out.
     *
     * Bounded, least-recently-used, and in memory only. This is a shortcut,
     * not a store: losing it costs one fuzzy match, which is what every lookup
     * did before any of this, and keeping it on disk would mean keeping a
     * wrong answer on disk too.
     */
    private val isrcs: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(REMEMBERED, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > REMEMBERED
        },
    )

    private fun remember(videoId: String, isrc: String?) {
        if (isrc.isNullOrBlank() || videoId.isEmpty()) return
        isrcs.put(videoId, isrc)
    }

    /** How many tracks' lyrics to keep in hand; see [results]. */
    private const val REMEMBERED_RESULTS = 32

    /**
     * Settled lyrics per exact ask, least-recently-used and in memory
     * only, shared by the player, island, lock screen and lyric video
     * so a neighbour prefetch on one surface is an instant hit on the
     * rest. Losing it costs one race, which is what every lookup did
     * before; keeping it on disk would keep a wrong match on disk too.
     */
    private val results: MutableMap<String, Result> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Result>(REMEMBERED_RESULTS, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, Result>) =
                size > REMEMBERED_RESULTS
        },
    )

    /**
     * Documents fetched during one lookup, by URL, so two sources after the
     * same file make one request between them. That is the ordinary case, not
     * an edge: [BiniLyrics]' search answers with an [LrcRed] URL, and [LrcRed],
     * handed the ISRC that search found, asks for exactly that URL too.
     *
     * Each download runs in the lookup's own scope rather than the asking
     * source's, so the source that started it losing the race doesn't take
     * the other one's copy down with it; [cancel] ends whatever is left.
     */
    private class SharedDocuments(private val scope: CoroutineScope) {
        private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()

        suspend fun get(url: String): String? =
            inFlight.computeIfAbsent(url) { scope.async(Dispatchers.IO) { lyricsGet(url) } }.await()

        fun cancel() = inFlight.values.forEach { it.cancel() }
    }
}
