package com.lilybloom.music.data.lyrics

import com.lilybloom.music.data.Http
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
        MalformedBatch, UnchangedText,
    }

    @Volatile
    internal var lastUnavailableReason: UnavailableReason? = null
        private set

    internal const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
    internal const val INPUT_TOOLS_ENDPOINT = "https://inputtools.google.com/request"
    internal const val CACHE_VERSION = 3
    internal const val CACHE_DIRECTORY = "lyrics_translation_v3"
    internal const val MAX_CACHE_BYTES = 2L * 1024L * 1024L
    internal const val MAX_BATCH_CHARS = 3_500
    internal const val MAX_PARALLEL_REQUESTS = 2
    private val markerRegex = Regex("\\uE000[^\\uE000\\uE001]*[\\uE000\\uE001]")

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
    }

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
    )

    suspend fun translate(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): Result {
        if (lines.isEmpty()) return Result.Unavailable
        val key = "translate|" + cacheKey(trackId, targetLanguageTag.trim(), flatten(lines))
        return singleFlight(key) { translateOnce(trackId, lines, targetLanguageTag) }
    }

    private suspend fun translateOnce(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): Result {
        val target = targetLanguageTag.trim()
        if (target.isBlank() || lines.isEmpty()) return Result.Unavailable

        val slots = flatten(lines)
        if (slots.isEmpty()) return Result.Unavailable
        val cacheKey = cacheKey(trackId, target, slots)
        val cached = memory.get(cacheKey) ?: readCache(cacheKey)?.also {
            memory.put(cacheKey, it)
        }
        if (cached != null && cached.version == CACHE_VERSION && cached.texts.size == slots.size) {
            if (
                !sameLanguage(cached.sourceLanguage, target) &&
                isUnchangedTranslation(slots, cached.texts)
            ) {
                lastUnavailableReason = UnavailableReason.UnchangedText
                return Result.Unavailable
            }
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

        val batches = batches(slots)
        val answers = coroutineScope {
            batches.chunked(MAX_PARALLEL_REQUESTS).flatMap { group ->
                group.map { batch -> async { requestBatch(batch, target) } }.awaitAll()
            }
        }
        if (answers.any { it == null }) {
            lastUnavailableReason = UnavailableReason.BatchFailed
            return Result.Unavailable
        }
        val complete = answers.filterNotNull()
        val source = complete
            .groupBy { canonicalLanguage(it.sourceLanguage) }
            .maxByOrNull { (_, values) -> values.sumOf { it.sourceWeight } }
            ?.key
            .orEmpty()
        if (source.isBlank()) {
            lastUnavailableReason = UnavailableReason.MissingSourceLanguage
            return Result.Unavailable
        }

        var translated = withOriginalFallback(
            complete.flatMap { it.translations }, slots.map { it.text },
        ) ?: run {
            lastUnavailableReason = UnavailableReason.MalformedBatch
            return Result.Unavailable
        }

        if (
            !sameLanguage(source, target) &&
            predominantlyLatin(slots) &&
            unchangedWeight(slots, translated) * 3 >= slots.sumOf { it.text.length }
        ) {
            val retried = retryRomanizedTranslation(batches, source, target)
            if (
                retried != null &&
                retried.size == slots.size &&
                unchangedWeight(slots, retried) < unchangedWeight(slots, translated)
            ) {
                translated = retried
            }
        }
        if (!sameLanguage(source, target) && isUnchangedTranslation(slots, translated)) {
            lastUnavailableReason = UnavailableReason.UnchangedText
            return Result.Unavailable
        }
        lastUnavailableReason = null
        val entry = CachedTranslation(
            sourceLanguage = source,
            targetLanguage = target,
            texts = translated,
        )
        memory.put(cacheKey, entry)
        writeCache(cacheKey, entry)

        return if (sameLanguage(source, target)) {
            Result.SameLanguage(source)
        } else {
            Result.Translated(
                lines = rebuild(lines, slots, translated),
                sourceLanguage = source,
                fromCache = false,
            )
        }
    }

    suspend fun romanize(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): RomanizationResult {
        if (lines.isEmpty()) return RomanizationResult.Unavailable
        val key = "romanize|" + cacheKey(trackId, "romanize", flatten(lines))
        return singleFlight(key) { romanizeOnce(trackId, lines, targetLanguageTag) }
    }

    private suspend fun romanizeOnce(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): RomanizationResult {
        if (lines.isEmpty()) return RomanizationResult.Unavailable
        val slots = flatten(lines)
        if (slots.isEmpty()) return RomanizationResult.Unavailable
        if (!hasNonLatinLetters(slots)) return RomanizationResult.AlreadyRomanized

        val cacheKey = cacheKey(trackId, "romanize", slots)
        val cached = memory.get(cacheKey) ?: readCache(cacheKey)?.also {
            memory.put(cacheKey, it)
        }
        if (cached != null && cached.version == CACHE_VERSION && cached.texts.size == slots.size) {
            return RomanizationResult.Romanized(
                lines = rebuild(lines, slots, cached.texts),
                sourceLanguage = cached.sourceLanguage,
                fromCache = true,
            )
        }

        val target = targetLanguageTag.trim().ifBlank { "en" }
        val batches = batches(slots)
        val answers = coroutineScope {
            batches.chunked(MAX_PARALLEL_REQUESTS).flatMap { group ->
                group.map { batch -> async { requestRomanizationBatch(batch, target) } }.awaitAll()
            }
        }
        if (answers.any { it == null }) return RomanizationResult.Unavailable
        val complete = answers.filterNotNull()
        val source = complete
            .groupBy { canonicalLanguage(it.sourceLanguage) }
            .maxByOrNull { (_, values) -> values.sumOf { it.sourceWeight } }
            ?.key
            .orEmpty()
        val romanized = withOriginalFallback(
            complete.flatMap { it.translations }, slots.map { it.text },
        )
        if (source.isBlank() || romanized == null) return RomanizationResult.Unavailable
        if (unchangedWeight(slots, romanized) == slots.sumOf { it.text.length }) {
            return RomanizationResult.Unavailable
        }

        val entry = CachedTranslation(
            sourceLanguage = source,
            targetLanguage = "Latn",
            texts = romanized,
        )
        memory.put(cacheKey, entry)
        writeCache(cacheKey, entry)
        return RomanizationResult.Romanized(
            lines = rebuild(lines, slots, romanized),
            sourceLanguage = source,
            fromCache = false,
        )
    }

}
