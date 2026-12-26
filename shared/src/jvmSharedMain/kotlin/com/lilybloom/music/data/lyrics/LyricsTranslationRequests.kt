package com.lilybloom.music.data.lyrics

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.Response

internal fun LyricsTranslation.flatten(lines: List<LyricLine>): List<LyricsTranslation.TextSlot> = buildList {
    lines.forEachIndexed { index, line ->
        if (line.text.isNotBlank()) {
            val header = Genius.isSectionHeader(line.text)
            add(
                LyricsTranslation.TextSlot(
                    lineIndex = index,
                    background = false,
                    text = if (header) line.text.removePrefix("[").removeSuffix("]").trim() else line.text,
                    sectionHeader = header,
                ),
            )
        }
        line.background?.takeIf { it.text.isNotBlank() }?.let { background ->
            add(LyricsTranslation.TextSlot(index, background = true, background.text, sectionHeader = false))
        }
    }
}

internal fun LyricsTranslation.batches(slots: List<LyricsTranslation.TextSlot>): List<LyricsTranslation.Batch> {
    val result = mutableListOf<LyricsTranslation.Batch>()
    var current = mutableListOf<LyricsTranslation.TextSlot>()
    var length = 0

    fun flush() {
        if (current.isEmpty()) return
        result += LyricsTranslation.Batch(current.toList(), payload(current))
        current = mutableListOf()
        length = 0
    }

    slots.forEach { slot ->
        val added = slot.text.length + if (current.isEmpty()) 0 else 8
        if (current.isNotEmpty() &&
            (length + added > MAX_BATCH_CHARS || current.size >= MAX_BATCH_SLOTS)
        ) {
            flush()
        }
        current += slot
        length += added
    }
    flush()
    return result
}

internal fun LyricsTranslation.payload(slots: List<LyricsTranslation.TextSlot>): String = buildString {
    slots.forEachIndexed { index, slot ->
        if (index > 0) append('\n').append(marker(index)).append('\n')
        append(slot.text)
    }
}

internal fun LyricsTranslation.marker(index: Int): String = "\uE000${index.toString().padStart(4, '0')}\uE001"

private fun String.cleanPart(): String =
    replace("\uE000", "").replace("\uE001", "").trim()

private fun String.markerIndex(): Int? =
    map { if (it in '\uFF10'..'\uFF19') '0' + (it - '\uFF10') else it }
        .filter { it.isDigit() }
        .joinToString("")
        .toIntOrNull()

/**
 * Cut a translated body back into one part per slot.
 *
 * The endpoint does not promise to keep the private-use markers: it may
 * strip them and leave the bare number, space the digits out, convert them
 * to fullwidth, drop a marker entirely, or collapse the separators to blank
 * lines. Parts are therefore assembled by marker index, so one lost marker
 * blanks only its own slot instead of failing the whole batch. Null means
 * the body cannot be aligned at all and the caller should split the batch.
 */
internal fun LyricsTranslation.parseMarkedParts(body: String, expected: Int): List<String>? {
    if (expected <= 0) return null
    if (expected == 1) {
        // A single line cannot misalign; just drop any marker remnant.
        val stripped = body.replace(
            Regex("[\\uE000\\uE001]\\s*[0-9\\uFF10-\\uFF19\\s]*[\\uE000\\uE001]?"),
            " ",
        )
        return listOf(stripped.cleanPart().replace(Regex("\\s+"), " "))
    }

    val tokenRegex = Regex(
        "[\\uE000\\uE001]\\s*([0-9\\uFF10-\\uFF19](?:\\s*[0-9\\uFF10-\\uFF19]){0,3})?" +
            "\\s*[\\uE000\\uE001]?" +
            "|(?m)^[ \\t]*([0-9\\uFF10-\\uFF19]{4})[ \\t]*$" +
            "|(?<=\\s)([0-9]{4})(?=\\s)",
    )
    data class Token(val range: IntRange, val index: Int)

    val tokens = mutableListOf<Token>()
    var next = 1
    for (match in tokenRegex.findAll(body)) {
        val hasMarkerChar = match.value.any { it == '\uE000' || it == '\uE001' }
        val index = match.groupValues.drop(1)
            .firstOrNull { it.isNotEmpty() }
            ?.markerIndex()
        when {
            hasMarkerChar && index == null -> {
                if (next < expected) {
                    tokens += Token(match.range, next)
                    next++
                }
            }
            index == null -> Unit
            index == 0 && hasMarkerChar && tokens.isEmpty() -> tokens += Token(match.range, 0)
            index in next until expected -> {
                tokens += Token(match.range, index)
                next = index + 1
            }
            // A marker that repeats or goes backwards cannot be trusted;
            // a bare number out of sequence is lyric text, e.g. a year.
            hasMarkerChar -> return null
            else -> Unit
        }
    }

    if (tokens.isEmpty()) {
        val blankSplit = body.split(Regex("\\n\\s*\\n")).map { it.cleanPart() }
        if (blankSplit.size == expected && blankSplit.all { it.isNotEmpty() }) return blankSplit
        val lineSplit = body.lines().map { it.cleanPart() }.filter { it.isNotEmpty() }
        if (lineSplit.size == expected) return lineSplit
        return null
    }

    val parts = MutableList(expected) { "" }
    var segmentStart = 0
    var segmentIndex = 0
    for (token in tokens) {
        parts[segmentIndex] = body.substring(segmentStart, token.range.first).cleanPart()
        segmentIndex = token.index
        segmentStart = token.range.last + 1
    }
    parts[segmentIndex] = body.substring(segmentStart).cleanPart()
    return parts
}

internal enum class BatchFailure { Network, Timeout, HttpTransient, HttpRejected, Malformed }

internal data class BatchAttempt(
    val answer: LyricsTranslation.BatchAnswer?,
    val failure: BatchFailure?,
)

private fun LyricsTranslation.answerFromParts(
    parts: List<String>,
    batch: LyricsTranslation.Batch,
    source: String,
): LyricsTranslation.BatchAnswer {
    val complete = parts.zip(batch.slots).all { (part, slot) ->
        part.isNotBlank() || slot.text.none { it.isLetterOrDigit() }
    }
    return LyricsTranslation.BatchAnswer(
        translations = withOriginalFallback(parts, batch.slots.map { it.text })
            ?: batch.slots.map { it.text },
        sourceLanguage = source,
        sourceWeight = batch.payload.length,
        complete = complete,
        answered = true,
    )
}

internal fun LyricsTranslation.parseBatchAnswer(
    response: String,
    batch: LyricsTranslation.Batch,
): LyricsTranslation.BatchAnswer? = runCatching {
    val root = json.parseToJsonElement(response).jsonArray
    val translatedBody = root[0].jsonArray.joinToString(separator = "") { segment ->
        segment.jsonArray.getOrNull(0)?.jsonPrimitive?.contentOrNull.orEmpty()
    }
    val source = root.getOrNull(2)?.jsonPrimitive?.contentOrNull.orEmpty()
    val parts = parseMarkedParts(translatedBody, batch.slots.size)
        ?: return@runCatching null
    answerFromParts(parts, batch, source)
}.getOrNull()

internal fun LyricsTranslation.parseRomanizationAnswer(
    response: String,
    batch: LyricsTranslation.Batch,
): LyricsTranslation.BatchAnswer? = runCatching {
    val root = json.parseToJsonElement(response).jsonArray
    val romanizedBody = root[0].jsonArray.joinToString(separator = "") { segment ->
        segment.jsonArray.getOrNull(3)?.jsonPrimitive?.contentOrNull.orEmpty()
    }
    val source = root.getOrNull(2)?.jsonPrimitive?.contentOrNull.orEmpty()
    val parts = parseMarkedParts(romanizedBody, batch.slots.size)
        ?: return@runCatching null
    if (source.isBlank()) return@runCatching null
    answerFromParts(parts, batch, source)
}.getOrNull()

internal suspend fun LyricsTranslation.requestAttempt(
    batch: LyricsTranslation.Batch,
    target: String,
    sourceLanguage: String = "auto",
    romanize: Boolean = false,
): BatchAttempt {
    val body = FormBody.Builder()
        .add("client", "dict-chrome-ex")
        .add("sl", if (romanize) "auto" else sourceLanguage)
        .add("tl", target)
        .add("dt", if (romanize) "rm" else "t")
        .add("q", batch.payload)
        .build()
    val request = Request.Builder()
        .url(endpoint)
        .header("User-Agent", "LilyBloomMusic/1.7.1")
        .header("Accept", "application/json")
        .post(body)
        .build()
    val response = try {
        client.newCall(request).awaitBody()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: IOException) {
        val httpCode = error.message
            ?.takeIf { it.startsWith("Translation HTTP ") }
            ?.removePrefix("Translation HTTP ")
            ?.toIntOrNull()
        val failure = when {
            httpCode == 429 || (httpCode != null && httpCode >= 500) -> BatchFailure.HttpTransient
            httpCode != null -> BatchFailure.HttpRejected
            error is SocketTimeoutException -> BatchFailure.Timeout
            else -> BatchFailure.Network
        }
        return BatchAttempt(null, failure)
    }
    val answer = if (romanize) {
        parseRomanizationAnswer(response, batch)
    } else {
        parseBatchAnswer(response, batch)
    }
    return BatchAttempt(answer, if (answer == null) BatchFailure.Malformed else null)
}

internal suspend fun LyricsTranslation.requestBatch(
    batch: LyricsTranslation.Batch,
    target: String,
    sourceLanguage: String = "auto",
): LyricsTranslation.BatchAnswer? = requestAttempt(batch, target, sourceLanguage).answer

internal suspend fun LyricsTranslation.requestRomanizationBatch(
    batch: LyricsTranslation.Batch,
    target: String,
): LyricsTranslation.BatchAnswer? =
    requestAttempt(batch, target, romanize = true).answer

internal fun LyricsTranslation.mergeAnswers(
    answers: List<LyricsTranslation.BatchAnswer>,
    slots: List<LyricsTranslation.TextSlot>,
): LyricsTranslation.BatchAnswer {
    val translations = answers.flatMap { it.translations }
    val source = answers
        .filter { it.sourceLanguage.isNotBlank() }
        .groupBy { canonicalLanguage(it.sourceLanguage) }
        .maxByOrNull { (_, values) -> values.sumOf { it.sourceWeight } }
        ?.key
        .orEmpty()
    return LyricsTranslation.BatchAnswer(
        translations = withOriginalFallback(translations, slots.map { it.text })
            ?: slots.map { it.text },
        sourceLanguage = source,
        sourceWeight = answers.sumOf { it.sourceWeight },
        complete = translations.size == slots.size && answers.all { it.complete },
        answered = answers.any { it.answered },
    )
}

private fun LyricsTranslation.unanswered(batch: LyricsTranslation.Batch) =
    LyricsTranslation.BatchAnswer(
        translations = batch.slots.map { it.text },
        sourceLanguage = "",
        sourceWeight = batch.payload.length,
        complete = false,
        answered = false,
    )

/**
 * One batch, with fallback: a malformed or rejected batch is split in half
 * down to single lines (which carry no marker to lose), a transient failure
 * is retried once at the same size first, and a slot that still fails keeps
 * its original text. The batch as a whole only goes unanswered when every
 * request in it failed.
 */
internal suspend fun LyricsTranslation.requestBatchWithFallback(
    batch: LyricsTranslation.Batch,
    target: String,
    sourceLanguage: String = "auto",
    romanize: Boolean = false,
): LyricsTranslation.BatchAnswer {
    val budget = AtomicInteger(MAX_FALLBACK_REQUESTS)
    return requestWithFallback(batch, target, sourceLanguage, romanize, budget, retried = false)
}

private suspend fun LyricsTranslation.requestWithFallback(
    batch: LyricsTranslation.Batch,
    target: String,
    sourceLanguage: String,
    romanize: Boolean,
    budget: AtomicInteger,
    retried: Boolean,
): LyricsTranslation.BatchAnswer {
    val attempt = requestAttempt(batch, target, sourceLanguage, romanize)
    attempt.answer?.let { return it }

    suspend fun split(): LyricsTranslation.BatchAnswer {
        if (budget.getAndDecrement() <= 0) return unanswered(batch)
        val mid = batch.slots.size / 2
        val leftSlots = batch.slots.take(mid)
        val rightSlots = batch.slots.drop(mid)
        val left = requestWithFallback(
            LyricsTranslation.Batch(leftSlots, payload(leftSlots)),
            target, sourceLanguage, romanize, budget, retried = false,
        )
        val right = requestWithFallback(
            LyricsTranslation.Batch(rightSlots, payload(rightSlots)),
            target, sourceLanguage, romanize, budget, retried = false,
        )
        return mergeAnswers(listOf(left, right), batch.slots)
    }

    return when (attempt.failure) {
        BatchFailure.Malformed, BatchFailure.HttpRejected -> when {
            batch.slots.size > 1 -> split()
            !retried && budget.getAndDecrement() > 0 ->
                requestWithFallback(batch, target, sourceLanguage, romanize, budget, retried = true)
            else -> unanswered(batch)
        }
        BatchFailure.Network, BatchFailure.HttpTransient -> when {
            !retried -> {
                delay(250)
                requestWithFallback(batch, target, sourceLanguage, romanize, budget, retried = true)
            }
            batch.slots.size > 1 -> split()
            else -> unanswered(batch)
        }
        // Splitting after a timeout only multiplies the wait.
        BatchFailure.Timeout, null -> unanswered(batch)
    }
}

internal suspend fun LyricsTranslation.retryRomanizedTranslation(
    batches: List<LyricsTranslation.Batch>,
    sourceLanguage: String,
    target: String,
    fallback: List<String>,
): LyricsTranslation.BatchAnswer {
    val source = canonicalLanguage(sourceLanguage)
    val slots = batches.flatMap { it.slots }
    if (source.isBlank() || source == "en") {
        return LyricsTranslation.BatchAnswer(
            fallback, source, 0, complete = false, answered = false,
        )
    }
    var offset = 0
    val slices = batches.map { batch ->
        fallback.subList(offset, offset + batch.slots.size).also { offset += batch.slots.size }
    }
    val answers = coroutineScope {
        batches.chunked(MAX_PARALLEL_REQUESTS).flatMapIndexed { groupIndex, group ->
            group.mapIndexed { index, batch ->
                async {
                    val slice = slices[groupIndex * MAX_PARALLEL_REQUESTS + index]
                    val nativePayload = requestNativeScript(batch.payload, source)
                    val answer = nativePayload?.let {
                        requestBatch(batch.copy(payload = it), target, source)
                    }
                    answer ?: LyricsTranslation.BatchAnswer(
                        slice, source, batch.payload.length,
                        complete = false, answered = false,
                    )
                }
            }.awaitAll()
        }
    }
    return mergeAnswers(answers, slots)
}

internal suspend fun LyricsTranslation.requestNativeScript(text: String, sourceLanguage: String): String? {
    val body = FormBody.Builder()
        .add("text", text)
        .add("itc", "$sourceLanguage-t-i0-und")
        .add("num", "1")
        .add("cp", "0")
        .add("cs", "1")
        .add("ie", "utf-8")
        .add("oe", "utf-8")
        .build()
    val request = Request.Builder()
        .url(INPUT_TOOLS_ENDPOINT)
        .header("User-Agent", "LilyBloomMusic/1.7.1")
        .header("Accept", "application/json")
        .post(body)
        .build()
    val response = try {
        client.newCall(request).awaitBody()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IOException) {
        return null
    }
    return runCatching {
        val root = json.parseToJsonElement(response).jsonArray
        if (root.getOrNull(0)?.jsonPrimitive?.contentOrNull != "SUCCESS") return@runCatching null
        root[1].jsonArray[0].jsonArray[1].jsonArray[0].jsonPrimitive.contentOrNull
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()
}

internal suspend fun Call.awaitBody(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, error: IOException) {
            if (continuation.isActive) continuation.resumeWithException(error)
        }

        override fun onResponse(call: Call, response: Response) {
            response.use {
                val body = if (it.isSuccessful) it.body?.string() else null
                if (!continuation.isActive) return
                if (body != null) continuation.resume(body)
                else continuation.resumeWithException(IOException("Translation HTTP ${it.code}"))
            }
        }
    })
}
