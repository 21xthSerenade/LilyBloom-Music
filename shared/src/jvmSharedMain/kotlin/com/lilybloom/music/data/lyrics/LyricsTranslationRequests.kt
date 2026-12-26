package com.lilybloom.music.data.lyrics

import com.lilybloom.music.data.Http
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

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
        if (current.isNotEmpty() && length + added > MAX_BATCH_CHARS) flush()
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

internal suspend fun LyricsTranslation.requestBatch(
    batch: LyricsTranslation.Batch,
    target: String,
    sourceLanguage: String = "auto",
): LyricsTranslation.BatchAnswer? {
    val body = FormBody.Builder()
        .add("client", "dict-chrome-ex")
        .add("sl", sourceLanguage)
        .add("tl", target)
        .add("dt", "t")
        .add("q", batch.payload)
        .build()
    val request = Request.Builder()
        .url(ENDPOINT)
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
        val translatedBody = root[0].jsonArray.joinToString(separator = "") { segment ->
            segment.jsonArray.getOrNull(0)?.jsonPrimitive?.contentOrNull.orEmpty()
        }
        val source = root.getOrNull(2)?.jsonPrimitive?.contentOrNull.orEmpty()
        val parts = withOriginalFallback(
            splitMarked(translatedBody), batch.slots.map { it.text },
        ) ?: return@runCatching null
        LyricsTranslation.BatchAnswer(parts, source, batch.payload.length)
    }.getOrNull()
}

internal suspend fun LyricsTranslation.requestRomanizationBatch(batch: LyricsTranslation.Batch, target: String): LyricsTranslation.BatchAnswer? {
    val body = FormBody.Builder()
        .add("client", "dict-chrome-ex")
        .add("sl", "auto")
        .add("tl", target)
        .add("dt", "rm")
        .add("q", batch.payload)
        .build()
    val request = Request.Builder()
        .url(ENDPOINT)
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
        val romanizedBody = root[0].jsonArray.joinToString(separator = "") { segment ->
            segment.jsonArray.getOrNull(3)?.jsonPrimitive?.contentOrNull.orEmpty()
        }
        val source = root.getOrNull(2)?.jsonPrimitive?.contentOrNull.orEmpty()
        val parts = withOriginalFallback(
            splitMarked(romanizedBody), batch.slots.map { it.text },
        )
        if (source.isBlank() || parts == null) return@runCatching null
        LyricsTranslation.BatchAnswer(parts, source, batch.payload.length)
    }.getOrNull()
}

internal suspend fun LyricsTranslation.retryRomanizedTranslation(
    batches: List<LyricsTranslation.Batch>,
    sourceLanguage: String,
    target: String,
): List<String>? = coroutineScope {
    val source = canonicalLanguage(sourceLanguage)
    if (source.isBlank() || source == "en") return@coroutineScope null
    val answers = batches.chunked(MAX_PARALLEL_REQUESTS).flatMap { group ->
        group.map { batch ->
            async {
                val nativePayload = requestNativeScript(batch.payload, source) ?: return@async null
                requestBatch(batch.copy(payload = nativePayload), target, source)
            }
        }.awaitAll()
    }
    if (answers.any { it == null }) null else answers.filterNotNull().flatMap { it.translations }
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

internal fun LyricsTranslation.predominantlyLatin(slots: List<LyricsTranslation.TextSlot>): Boolean {
    var latin = 0
    var other = 0
    slots.forEach { slot ->
        slot.text.codePoints().forEach { codePoint ->
            if (Character.isLetter(codePoint)) {
                if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.LATIN) latin++
                else other++
            }
        }
    }
    return latin > 0 && latin >= other * 4
}

internal fun LyricsTranslation.hasNonLatinLetters(slots: List<LyricsTranslation.TextSlot>): Boolean = slots.any { slot ->
    slot.text.codePoints().anyMatch { codePoint ->
        Character.isLetter(codePoint) &&
            Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.LATIN
    }
}

internal fun LyricsTranslation.unchangedWeight(slots: List<LyricsTranslation.TextSlot>, transformed: List<String>): Int =
    slots.zip(transformed).sumOf { (slot, text) ->
        if (comparable(slot.text) == comparable(text)) slot.text.length else 0
    }

internal fun LyricsTranslation.comparable(text: String): String = text
    .trim()
    .lowercase(Locale.ROOT)
    .replace(Regex("\\s+"), " ")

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
