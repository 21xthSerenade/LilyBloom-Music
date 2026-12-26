package com.lilybloom.music.data.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Where the player gets its lyrics. */
object LyricsRepository {

    /** Lyrics, and which source they turned out to come from. */
    data class Result(val source: LyricsSource, val lines: List<LyricLine>)

    private val flightScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** One shared lookup; every subscriber hears every provider event. */
    private class Flight {
        val subscribers = mutableListOf<Subscriber>()
        val started = mutableListOf<LyricsSource>()
        val finished = mutableListOf<Pair<LyricsSource, Result?>>()
        val cancelled = mutableListOf<LyricsSource>()
        lateinit var deferred: Deferred<Result?>
    }

    private class Subscriber(
        val onStarted: ((LyricsSource) -> Unit)?,
        val onResult: ((LyricsSource, Result?) -> Unit)?,
        val onCancelled: ((LyricsSource) -> Unit)?,
    )

    private val inFlight = ConcurrentHashMap<String, Flight>()

    /** [sources] is the user's pick from Settings; anything not in it is not contacted at all. */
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
        onSourceStarted: ((LyricsSource) -> Unit)? = null,
        onSourceResult: ((LyricsSource, Result?) -> Unit)? = null,
        onSourceCancelled: ((LyricsSource) -> Unit)? = null,
    ): Result? {
        val key = cacheKey(
            videoId, title, artist, durationMs, sequence(sources, order), prioritizeSyllableSync,
        ) ?: return lyricsRace(
            videoId, title, artist, durationMs, album, sources, order,
            prioritizeSyllableSync, isrc, onSourceStarted, onSourceResult, onSourceCancelled,
        )
        val subscriber = Subscriber(onSourceStarted, onSourceResult, onSourceCancelled)
        val flight = synchronized(inFlight) {
            inFlight.getOrPut(key) {
                val created = Flight()
                created.deferred = flightScope.async {
                    lyricsRace(
                        videoId, title, artist, durationMs, album, sources, order,
                        prioritizeSyllableSync, isrc,
                        onSourceStarted = { source -> publishStarted(created, source) },
                        onSourceResult = { source, result ->
                            publishFinished(created, source, result)
                        },
                        onSourceCancelled = { source -> publishCancelled(created, source) },
                    )
                }
                created.deferred.invokeOnCompletion {
                    synchronized(inFlight) {
                        if (inFlight[key] === created) inFlight.remove(key)
                    }
                }
                created
            }.also { existing ->
                // Replay events a late subscriber missed, then join the fan-out.
                val replayStarted: List<LyricsSource>
                val replayFinished: List<Pair<LyricsSource, Result?>>
                val replayCancelled: List<LyricsSource>
                synchronized(existing) {
                    replayStarted = existing.started.toList()
                    replayFinished = existing.finished.toList()
                    replayCancelled = existing.cancelled.toList()
                    existing.subscribers += subscriber
                }
                replayStarted.forEach { subscriber.onStarted?.invoke(it) }
                replayFinished.forEach { (source, result) ->
                    subscriber.onResult?.invoke(source, result)
                }
                replayCancelled.forEach { subscriber.onCancelled?.invoke(it) }
            }
        }
        return try {
            // The flight runs on a supervisor scope: one caller cancelling
            // never cancels the lookup for the subscribers still waiting.
            flight.deferred.await()
        } finally {
            synchronized(flight) { flight.subscribers.remove(subscriber) }
        }
    }

    private fun publishStarted(flight: Flight, source: LyricsSource) {
        val targets = synchronized(flight) {
            flight.started += source
            flight.subscribers.toList()
        }
        targets.forEach { it.onStarted?.invoke(source) }
    }

    private fun publishFinished(flight: Flight, source: LyricsSource, result: Result?) {
        val targets = synchronized(flight) {
            flight.finished += source to result
            flight.subscribers.toList()
        }
        targets.forEach { it.onResult?.invoke(source, result) }
    }

    private fun publishCancelled(flight: Flight, source: LyricsSource) {
        val targets = synchronized(flight) {
            flight.cancelled += source
            flight.subscribers.toList()
        }
        targets.forEach { it.onCancelled?.invoke(source) }
    }

    private suspend fun lyricsRace(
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
        /** Reports a completed provider attempt. */
        onSourceResult: ((LyricsSource, Result?) -> Unit)? = null,
        /** Lets callers turn a cancelled race loser back into "not fetched". */
        onSourceCancelled: ((LyricsSource) -> Unit)? = null,
    ): Result? = coroutineScope {
        val sequence = sequence(sources, order)

        val cacheKey = cacheKey(
            videoId, title, artist, durationMs, sequence, prioritizeSyllableSync,
        )
        if (cacheKey != null) {
            results[cacheKey]?.let { cached ->
                if (fitsTrack(cached.lines, durationMs)) {
                    onSourceStarted?.invoke(cached.source)
                    onSourceResult?.invoke(cached.source, cached)
                    return@coroutineScope cached
                }
                // A hit that cannot belong to this cut is not served.
                results.remove(cacheKey)
            }
        }

        val searchTitle = title.forLyricsSearch()
        val searchArtist = artist.artistForLyricsSearch()

        val known = isrc?.takeIf { it.isNotBlank() } ?: isrcs[videoId]
        val identifyJob = if (known == null) {
            async(Dispatchers.IO) {
                identify(videoId, searchTitle, searchArtist, durationMs, album, sequence)
            }
        } else {
            null
        }
        val documents = SharedDocuments(this)

        val racing: List<Pair<LyricsSource, Deferred<Result?>>> = sequence.map { source ->
            val startMode = if (source == LyricsSource.GENIUS) kotlinx.coroutines.CoroutineStart.LAZY else kotlinx.coroutines.CoroutineStart.DEFAULT
            source to async(Dispatchers.IO, start = startMode) {
                onSourceStarted?.invoke(source)
                try {
                    val hit = if (source == LyricsSource.BINI_LYRICS) {
                        identifyJob?.await()
                    } else {
                        null
                    }
                    val recording = known ?: hit?.isrc?.takeIf { it.isNotBlank() }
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
            pick(racing, prioritizeSyllableSync, durationMs).also { picked ->
                if (cacheKey != null && picked != null && fitsTrack(picked.lines, durationMs)) {
                    results[cacheKey] = picked
                }
            }
        } finally {
            identifyJob?.cancel()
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

    /** Identity of one ask: track, stated metadata, duration bucket, and source policy. */
    fun cacheKeyFor(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
    ): String? = cacheKey(
        videoId, title, artist, durationMs, sequence(sources, order), prioritizeSyllableSync,
    )

    private fun cacheKey(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        sequence: List<LyricsSource>,
        prioritizeSyllableSync: Boolean,
    ): String? = if (videoId.isEmpty()) {
        null
    } else {
        val durationBucket = if (durationMs > 0L) (durationMs + 1_000L) / 2_000L else 0L
        listOf(
            videoId,
            title.trim().lowercase(),
            artist.trim().lowercase(),
            durationBucket.toString(),
            sequence.joinToString(",") { it.name },
            prioritizeSyllableSync.toString(),
        ).joinToString("|")
    }

    /** The settled answer for this exact ask, if one is already in hand and fits. */
    fun cached(
        videoId: String,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
        title: String = "",
        artist: String = "",
        durationMs: Long = 0L,
    ): Result? {
        val exact = cacheKeyFor(
            videoId, title, artist, durationMs, sources, order, prioritizeSyllableSync,
        )?.let { results[it] }
        if (exact != null) return exact.takeIf { fitsTrack(it.lines, durationMs) }
        if (title.isNotEmpty() || artist.isNotEmpty() || durationMs > 0L) return null
        // Legacy callers without metadata: only an unambiguous fitting hit.
        val prefix = "$videoId|"
        val matches = synchronized(results) {
            results.entries.filter { it.key.startsWith(prefix) }.map { it.value }
        }
        return matches.singleOrNull()
    }

    /**
     * The winner in completion order, never list order: the first plausible
     * word-synced result wins outright (any plausible synced result does,
     * when syllable sync is not prioritized), so a slow source listed first
     * cannot hold a finished one hostage. Weaker hits are kept as fallbacks
     * in the established precedence while the rest finish. Genius is plain
     * text, so it stays lazy: it is grace-started in parallel only while
     * nothing at all has been found, started at once when it is all that is
     * left, and never waited on once a fallback is in hand. The caller
     * cancels every loser, Genius included, when this returns a winner.
     */
    internal suspend fun pick(
        racing: List<Pair<LyricsSource, Deferred<Result?>>>,
        prioritizeSyllableSync: Boolean,
        durationMs: Long = 0L,
        geniusGraceMs: Long = GENIUS_GRACE_MS,
    ): Result? = coroutineScope {
        var lineSynced: Result? = null
        var wordSyncedImplausible: Result? = null
        var lineSyncedImplausible: Result? = null
        var plain: Result? = null
        fun fallback(): Result? =
            lineSynced ?: wordSyncedImplausible ?: lineSyncedImplausible ?: plain

        val pending = racing.toMutableList()
        val genius = racing.firstOrNull { it.first == LyricsSource.GENIUS }?.second
        val foundAny = AtomicBoolean(false)
        val geniusStarter = if (genius != null && pending.size > 1) {
            launch {
                delay(geniusGraceMs)
                if (!foundAny.get()) genius.start()
            }
        } else {
            null
        }
        try {
            while (pending.isNotEmpty()) {
                if (pending.all { it.first == LyricsSource.GENIUS }) {
                    fallback()?.let { return@coroutineScope it }
                    genius?.start()
                }
                // An unstarted Genius must not be selected on: registering
                // onAwait is not what starts it, the grace starter is.
                val selectable = pending.filter {
                    it.first != LyricsSource.GENIUS || it.second.isActive || it.second.isCompleted
                }
                val done = select {
                    selectable.forEach { (_, job) -> job.onAwait { job } }
                }
                pending.removeAll { it.second === done }
                val found = runCatching { done.await() }.getOrNull() ?: continue
                foundAny.set(true)
                val plausible = fitsTrack(found.lines, durationMs)
                when {
                    found.lines.any { it.isWordSynced } -> when {
                        plausible -> return@coroutineScope found
                        wordSyncedImplausible == null -> wordSyncedImplausible = found
                    }
                    found.lines.any { it.timeMs > 0 } -> when {
                        !plausible ->
                            if (lineSyncedImplausible == null) lineSyncedImplausible = found
                        !prioritizeSyllableSync -> return@coroutineScope found
                        lineSynced == null -> lineSynced = found
                    }
                    plain == null -> plain = found
                }
            }
            fallback()
        } finally {
            geniusStarter?.cancel()
        }
    }

    /** Whether timed [lines] can belong to a track of [durationMs]. */
    fun fitsTrack(lines: List<LyricLine>, durationMs: Long): Boolean {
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

    /** How long Genius waits for a synced winner before starting in parallel. */
    private const val GENIUS_GRACE_MS = 750L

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
        return found?.takeUnless(KuGou::isInstrumentalNotice)
    }

    /** Whichever source won, its lines get the same last pass. */
    private fun result(source: LyricsSource, lines: List<LyricLine>) =
        Result(source, lines.withBackgroundVocals())

    /** Longest the lookup will wait to find out which recording this is. */
    private const val IDENTIFY_TIMEOUT_MS = 2_500L

    /** The one request made before the race: which recording is this? */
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

    /** The recording behind a video id, once something has worked it out. */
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

    /** Settled lyrics per exact ask, least-recently-used and in memory only. */
    private val results: MutableMap<String, Result> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Result>(REMEMBERED_RESULTS, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, Result>) =
                size > REMEMBERED_RESULTS
        },
    )

    /** Documents fetched during one lookup, by URL. */
    private class SharedDocuments(private val scope: CoroutineScope) {
        private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()

        suspend fun get(url: String): String? =
            inFlight.computeIfAbsent(url) { scope.async(Dispatchers.IO) { lyricsGet(url) } }.await()

        fun cancel() = inFlight.values.forEach { it.cancel() }
    }
}
