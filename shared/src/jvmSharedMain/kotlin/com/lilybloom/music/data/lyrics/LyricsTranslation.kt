package com.lilybloom.music.data.lyrics

import com.lilybloom.music.data.Http
import com.lilybloom.music.data.TrackLog
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Lightweight, on-demand lyric translation. */
object LyricsTranslation {
    sealed interface Result {
        data class Translated(
            val lines: List<LyricLine>,
            val sourceLanguage: String,
            val fromCache: Boolean,
        ) : Result

        data class SameLanguage(val language: String) : Result
        data object Unavailable : Result
    }

    sealed interface RomanizationResult {
        data class Romanized(
            val lines: List<LyricLine>,
            val sourceLanguage: String,
            val fromCache: Boolean,
        ) : RomanizationResult

        data object AlreadyRomanized : RomanizationResult
        data object Unavailable : RomanizationResult
    }

    internal enum class UnavailableReason {
        EmptyLyrics, BlankTarget, BatchFailed, MissingSourceLanguage,
        MalformedBatch, UnchangedText, WrongSameLanguage,
    }

    @Volatile
    internal var lastUnavailableReason: UnavailableReason? = null
        private set

    @Volatile
    internal var lastRomanizationUnavailableReason: UnavailableReason? = null
        private set

    internal const val TAG = "LyricsTranslation"
    internal const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
    internal const val INPUT_TOOLS_ENDPOINT = "https://inputtools.google.com/request"
    // v4 drops entries written before marker-tolerant parsing and partial
    // results stopped being cached; some v3 entries are silently poisoned.
    internal const val CACHE_VERSION = 4
    internal const val CACHE_DIRECTORY = "lyrics_translation_v4"
    internal const val MAX_CACHE_BYTES = 2L * 1024L * 1024L
    internal const val MAX_BATCH_CHARS = 2_000
    internal const val MAX_BATCH_SLOTS = 32
    internal const val MAX_PARALLEL_REQUESTS = 2
    internal const val MAX_FALLBACK_REQUESTS = 40

    /** Test seam: point translation requests at a local server. */
    @Volatile
    internal var endpointOverride: String? = null

    internal val endpoint: String get() = endpointOverride ?: ENDPOINT

    /** Internal only: the user sees the plain unavailable toast. */
    internal fun unavailable(reason: UnavailableReason, detail: String = ""): Result {
        lastUnavailableReason = reason
        TrackLog.w(TAG, "translation unavailable reason=$reason $detail".trim())
        return Result.Unavailable
    }

    internal fun romanizationUnavailable(
        reason: UnavailableReason,
        detail: String = "",
    ): RomanizationResult {
        lastRomanizationUnavailableReason = reason
        TrackLog.w(TAG, "romanization unavailable reason=$reason $detail".trim())
        return RomanizationResult.Unavailable
    }

    private val markerRegex = Regex(
        "[\\uE000\\uE001][\\s0-9\\uFF10-\\uFF19]*[\\uE000\\uE001]" +
            "|[\\uE000\\uE001]+|(?m)^[ \\t]*[0-9\\uFF10-\\uFF19]{4}[ \\t]*$",
    )

    /** A batch's answer, cut back into one string per line it was sent. */
    internal fun splitMarked(body: String): List<String> = body.split(markerRegex).map(String::trim)

    /**
     * A blank part keeps its original slot instead of failing the batch;
     * only a size mismatch means the answer cannot be trusted.
     */
    internal fun withOriginalFallback(parts: List<String>, originals: List<String>): List<String>? =
        if (parts.size != originals.size) {
            null
        } else {
            parts.zip(originals).map { (part, original) -> part.ifBlank { original } }
        }
    internal val json = Json { ignoreUnknownKeys = true }
    internal val diskMutex = Mutex()
    private val memory = object {
        private val entries = object : LinkedHashMap<String, CachedTranslation>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, CachedTranslation>) = size > 12
        }

        @Synchronized fun get(key: String): CachedTranslation? = entries[key]

        @Synchronized fun put(key: String, value: CachedTranslation) {
            entries[key] = value
        }

        @Synchronized fun remove(key: String) {
            entries.remove(key)
        }

        @Synchronized fun clear() {
            entries.clear()
        }
    }

    internal fun forgetCached(key: String) = memory.remove(key)

    internal fun clearMemoryCache() = memory.clear()

    /** Shared lookups, so a prefetch and an on-demand ask are one request. */
    private val flightScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flights = ConcurrentHashMap<String, Deferred<*>>()

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> singleFlight(key: String, block: suspend () -> T): T {
        val flight = synchronized(flights) {
            flights.getOrPut(key) {
                flightScope.async { block() }.also { deferred ->
                    deferred.invokeOnCompletion {
                        synchronized(flights) {
                            if (flights[key] === deferred) flights.remove(key)
                        }
                    }
                }
            } as Deferred<T>
        }
        // Supervisor scope: one caller cancelling leaves the flight for others.
        return flight.await()
    }

    /**
     * Identity of one sublyrics set: the track plus every line, background
     * vocal, and word timing, so identical text on another track differs.
     */
    fun subLyricsIdentity(trackId: String, lines: List<LyricLine>): String {
        val source = buildString {
            append(trackId)
            lines.forEach { line ->
                append('\u0000').append(line.timeMs).append('\u0000').append(line.text)
                line.background?.let { append('\u0001').append(it.timeMs).append(it.text) }
                line.words.forEach { append('\u0002').append(it.startMs).append(it.endMs) }
            }
        }
        return "sub-" + MessageDigest.getInstance("SHA-256")
            .digest(source.toByteArray(Charsets.UTF_8))
            .take(12).joinToString("") { "%02x".format(it) }
    }

    /** Where translated lyrics are kept between runs. */
    @Volatile
    var cacheDir: File? = null
    internal val client by lazy {
        Http.client.newBuilder()
            .callTimeout(12, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    @Serializable
    internal data class CachedTranslation(
        val version: Int = CACHE_VERSION,
        val sourceLanguage: String,
        val targetLanguage: String,
        val texts: List<String>,
    )

    internal data class TextSlot(
        val lineIndex: Int,
        val background: Boolean,
        val text: String,
        val sectionHeader: Boolean,
    )

    internal data class Batch(
        val slots: List<TextSlot>,
        val payload: String,
    )

    internal data class BatchAnswer(
        val translations: List<String>,
        val sourceLanguage: String,
        val sourceWeight: Int,
        /** Every slot came back translated; only complete answers are cached. */
        val complete: Boolean = true,
        /** At least one request in this batch was answered and parsed. */
        val answered: Boolean = true,
    )

    suspend fun translate(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): Result {
        if (lines.isEmpty()) return unavailable(UnavailableReason.EmptyLyrics)
        val key = "translate|" + cacheKey(trackId, targetLanguageTag.trim(), flatten(lines))
        return singleFlight(key) { translateOnce(trackId, lines, targetLanguageTag) }
    }

    private suspend fun fetchBatches(
        slots: List<TextSlot>,
        target: String,
        sourceLanguage: String = "auto",
        romanize: Boolean = false,
    ): BatchAnswer {
        val answers = coroutineScope {
            batches(slots).chunked(MAX_PARALLEL_REQUESTS).flatMap { group ->
                group.map { batch ->
                    async { requestBatchWithFallback(batch, target, sourceLanguage, romanize) }
                }.awaitAll()
            }
        }
        return mergeAnswers(answers, slots)
    }

    private suspend fun translateOnce(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): Result {
        val target = targetLanguageTag.trim()
        if (target.isBlank()) return unavailable(UnavailableReason.BlankTarget)
        if (lines.isEmpty()) return unavailable(UnavailableReason.EmptyLyrics)
        val slots = flatten(lines)
        if (slots.isEmpty()) return unavailable(UnavailableReason.EmptyLyrics)

        val cacheKey = cacheKey(trackId, target, slots)
        val cached = memory.get(cacheKey) ?: readCache(cacheKey)?.also {
            memory.put(cacheKey, it)
        }
        if (cached != null) {
            if (!isPoisonedTranslationCache(slots, cached, target)) {
                lastUnavailableReason = null
                return if (sameLanguage(cached.sourceLanguage, target)) {
                    Result.SameLanguage(cached.sourceLanguage)
                } else {
                    Result.Translated(
                        lines = rebuild(lines, slots, cached.texts),
                        sourceLanguage = cached.sourceLanguage,
                        fromCache = true,
                    )
                }
            }
            // A poisoned entry must never block a fresh attempt.
            TrackLog.w(TAG, "evicting poisoned translation cache target=$target slots=${slots.size}")
            evictCache(cacheKey)
        }

        var merged = fetchBatches(slots, target)
        if (!merged.answered) {
            return unavailable(
                UnavailableReason.BatchFailed,
                "target=$target slots=${slots.size}",
            )
        }
        var source = merged.sourceLanguage
        var translated = merged.translations

        // Auto-detection sometimes reports the target language, or hands the
        // original back, for non-Latin lyrics. The script itself names a
        // likelier source; one explicit retry settles it.
        val hint = scriptLanguageHint(slots)
        val wrongSameLanguage = source.isNotBlank() && sameLanguage(source, target) &&
            hint != null && !sameLanguage(hint, target)
        val unchanged = source.isNotBlank() && !sameLanguage(source, target) &&
            isUnchangedTranslation(slots, translated)
        if ((wrongSameLanguage || unchanged || source.isBlank()) &&
            hint != null && !sameLanguage(hint, target)
        ) {
            val retry = fetchBatches(slots, target, sourceLanguage = hint)
            if (retry.answered && retry.sourceLanguage.isNotBlank() &&
                !isUnchangedTranslation(slots, retry.translations)
            ) {
                merged = retry
                source = retry.sourceLanguage
                translated = retry.translations
            } else if (wrongSameLanguage) {
                return unavailable(
                    UnavailableReason.WrongSameLanguage,
                    "detected=$source hint=$hint target=$target",
                )
            }
        }
        if (source.isBlank()) {
            return unavailable(
                UnavailableReason.MissingSourceLanguage,
                "target=$target slots=${slots.size}",
            )
        }

        if (sameLanguage(source, target)) {
            lastUnavailableReason = null
            if (merged.complete) {
                val entry = CachedTranslation(sourceLanguage = source, targetLanguage = target, texts = translated)
                memory.put(cacheKey, entry)
                writeCache(cacheKey, entry)
            }
            return Result.SameLanguage(source)
        }

        if (
            predominantlyLatin(slots) &&
            unchangedWeight(slots, translated) * 3 >= slots.sumOf { it.text.length }
        ) {
            val retried = retryRomanizedTranslation(batches(slots), source, target, translated)
            if (unchangedWeight(slots, retried.translations) <
                unchangedWeight(slots, translated)
            ) {
                translated = retried.translations
                merged = merged.copy(complete = merged.complete && retried.complete)
            }
        }
        if (isUnchangedTranslation(slots, translated)) {
            // Not cached: the next tap retries instead of replaying this.
            return unavailable(
                UnavailableReason.UnchangedText,
                "source=$source target=$target slots=${slots.size}",
            )
        }

        lastUnavailableReason = null
        if (merged.complete &&
            !hasSubstantialUnchangedNonLatin(slots, translated, source, target)
        ) {
            val entry = CachedTranslation(sourceLanguage = source, targetLanguage = target, texts = translated)
            memory.put(cacheKey, entry)
            writeCache(cacheKey, entry)
        } else {
            TrackLog.w(
                TAG,
                "translation partial or partly unchanged, not cached " +
                    "source=$source target=$target slots=${slots.size}",
            )
        }
        return Result.Translated(
            lines = rebuild(lines, slots, translated),
            sourceLanguage = source,
            fromCache = false,
        )
    }

    suspend fun romanize(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): RomanizationResult {
        if (lines.isEmpty()) return romanizationUnavailable(UnavailableReason.EmptyLyrics)
        val key = "romanize|" + cacheKey(trackId, "romanize", flatten(lines))
        return singleFlight(key) { romanizeOnce(trackId, lines, targetLanguageTag) }
    }

    private suspend fun romanizeOnce(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): RomanizationResult {
        if (lines.isEmpty()) return romanizationUnavailable(UnavailableReason.EmptyLyrics)
        val slots = flatten(lines)
        if (slots.isEmpty()) return romanizationUnavailable(UnavailableReason.EmptyLyrics)
        if (!hasNonLatinLetters(slots)) {
            lastRomanizationUnavailableReason = null
            return RomanizationResult.AlreadyRomanized
        }

        val cacheKey = cacheKey(trackId, "romanize", slots)
        val cached = memory.get(cacheKey) ?: readCache(cacheKey)?.also {
            memory.put(cacheKey, it)
        }
        if (cached != null) {
            if (!isPoisonedRomanizationCache(slots, cached)) {
                lastRomanizationUnavailableReason = null
                return RomanizationResult.Romanized(
                    lines = rebuild(lines, slots, cached.texts),
                    sourceLanguage = cached.sourceLanguage,
                    fromCache = true,
                )
            }
            TrackLog.w(TAG, "evicting poisoned romanization cache slots=${slots.size}")
            evictCache(cacheKey)
        }

        val target = targetLanguageTag.trim().ifBlank { "en" }
        val merged = fetchBatches(slots, target, romanize = true)
        if (!merged.answered) {
            return romanizationUnavailable(
                UnavailableReason.BatchFailed,
                "slots=${slots.size}",
            )
        }
        val source = merged.sourceLanguage
        val romanized = merged.translations
        if (source.isBlank()) {
            return romanizationUnavailable(
                UnavailableReason.MissingSourceLanguage,
                "slots=${slots.size}",
            )
        }
        if (unchangedWeight(slots, romanized) == slots.sumOf { it.text.length }) {
            return romanizationUnavailable(
                UnavailableReason.UnchangedText,
                "source=$source slots=${slots.size}",
            )
        }

        lastRomanizationUnavailableReason = null
        if (merged.complete) {
            val entry = CachedTranslation(sourceLanguage = source, targetLanguage = "Latn", texts = romanized)
            memory.put(cacheKey, entry)
            writeCache(cacheKey, entry)
        } else {
            TrackLog.w(TAG, "romanization partial, not cached slots=${slots.size}")
        }
        return RomanizationResult.Romanized(
            lines = rebuild(lines, slots, romanized),
            sourceLanguage = source,
            fromCache = false,
        )
    }
}
